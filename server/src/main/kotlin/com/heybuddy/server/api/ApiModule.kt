package com.heybuddy.server.api

import com.heybuddy.server.devices.DeviceStore
import com.heybuddy.server.devices.PairedDevice
import com.heybuddy.server.pairing.PairingManager
import com.heybuddy.server.terminal.LiveTerminals
import com.heybuddy.server.terminal.TerminalPipeFactory
import com.heybuddy.server.terminal.TerminalSessionPolicy
import com.heybuddy.server.terminal.TerminalTicketStore
import com.heybuddy.server.terminal.terminalRoutes
import com.heybuddy.server.tmux.TmuxRunner
import com.heybuddy.shared.HeyBuddy
import com.heybuddy.shared.api.ApiError
import com.heybuddy.shared.api.ApiErrors
import com.heybuddy.shared.api.ApiRoutes
import com.heybuddy.shared.api.Hello
import com.heybuddy.shared.api.MacInfo
import com.heybuddy.shared.api.PairRequest
import com.heybuddy.shared.api.PairResponse
import com.heybuddy.shared.auth.MacProof
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

const val BAD_REQUEST = "bad_request"
const val UNKNOWN_TERMINAL = "unknown_terminal"

// A phone that drops off (tunnel down, app killed) is noticed within two pings.
private const val SOCKET_PING_SECONDS = 15

const val HELLO_DEVICE = "device"
const val HELLO_NONCE = "nonce"
const val MAX_NONCE_CHARS = 128

class ApiDependencies(
    val devices: DeviceStore,
    val pairing: PairingManager,
    val tmux: TmuxRunner,
    val tickets: TerminalTicketStore,
    val liveTerminals: LiveTerminals,
    val pipeFactory: TerminalPipeFactory,
    val macName: () -> String,
    val onPaired: (PairedDevice) -> Unit
)

val ApiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/** The HTTP API from docs/design.md. Network admission happens earlier, in the Netty pipeline. */
fun Application.heyBuddyApi(api: ApiDependencies) {
    install(ContentNegotiation) {
        json(ApiJson)
    }
    install(WebSockets) {
        pingPeriod = SOCKET_PING_SECONDS.seconds
        timeout = SOCKET_PING_SECONDS.seconds
    }
    guardRequests(api.devices)

    routing {
        get(ApiRoutes.HELLO) {
            val proof = macProof(
                devices = api.devices,
                deviceId = call.request.queryParameters[HELLO_DEVICE],
                nonce = call.request.queryParameters[HELLO_NONCE]
            )
            call.respond(Hello(app = HeyBuddy.APP_ID, protocol = HeyBuddy.PROTOCOL_VERSION, proof = proof))
        }
        post(ApiRoutes.PAIR) {
            pair(api)
        }
        get(ApiRoutes.MAC) {
            call.respond(MacInfo(macName = api.macName(), deviceName = call.device.name))
        }
        get(ApiRoutes.TERMINALS) {
            val sessions = withContext(Dispatchers.IO) { api.tmux.listSessions() }
            call.respond(sessions.filter { TerminalSessionPolicy.isListed(it.name) }.map(TerminalSessionPolicy::toTerminal))
        }
        post(ApiRoutes.UNPAIR) {
            api.devices.remove(call.device.id)
            api.liveTerminals.closeAll(call.device.id)
            call.respond(HttpStatusCode.NoContent)
        }
        terminalRoutes(api)
    }
}

/** Proves this is the Mac the phone paired with. Unknown device or bad nonce: no proof, and nothing else differs. */
private fun macProof(devices: DeviceStore, deviceId: String?, nonce: String?): String? {
    if (deviceId == null || nonce == null || nonce.length !in 1..MAX_NONCE_CHARS) return null
    return devices.keyHash(deviceId)?.let { MacProof.sign(keyHash = it, nonce = nonce) }
}

private suspend fun RoutingContext.pair(api: ApiDependencies) {
    val request = try {
        call.receive<PairRequest>()
    } catch (_: BadRequestException) {
        null
    } catch (_: ContentTransformationException) {
        null
    }
    if (request == null) {
        call.respond(HttpStatusCode.BadRequest, ApiError(error = BAD_REQUEST))
        return
    }

    when (val attempt = api.pairing.attempt(request.code)) {
        PairingManager.Attempt.Accepted -> {
            val (device, key) = api.devices.add(name = request.deviceName, platform = request.platform)
            api.onPaired(device)
            call.respond(PairResponse(deviceId = device.id, deviceKey = key, macName = api.macName()))
        }
        is PairingManager.Attempt.Wrong -> {
            call.respond(HttpStatusCode.Unauthorized, ApiError(error = ApiErrors.WRONG_CODE, attemptsLeft = attempt.attemptsLeft))
        }
        PairingManager.Attempt.Expired -> {
            call.respond(HttpStatusCode.Gone, ApiError(error = ApiErrors.CODE_EXPIRED))
        }
        PairingManager.Attempt.Burned -> {
            call.respond(HttpStatusCode.Gone, ApiError(error = ApiErrors.TOO_MANY_TRIES))
        }
    }
}
