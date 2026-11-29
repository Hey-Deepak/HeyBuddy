package com.heybuddy.server.api

import com.heybuddy.server.devices.DeviceStore
import com.heybuddy.server.devices.PairedDevice
import com.heybuddy.shared.api.ApiError
import com.heybuddy.shared.api.ApiErrors
import com.heybuddy.shared.api.ApiRoutes
import com.heybuddy.shared.auth.DeviceCredential
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.util.AttributeKey

const val FORBIDDEN_ORIGIN = "forbidden_origin"

private val DeviceKey = AttributeKey<PairedDevice>("HeyBuddyDevice")

/** The phone that made this keyed call. Only set on routes behind the key. */
val ApplicationCall.device: PairedDevice get() = attributes[DeviceKey]

object RequestGuard {

    private val OPEN_PATHS = setOf(ApiRoutes.HELLO, ApiRoutes.PAIR)

    // `/terminal/{id}`, not `/terminal/ticket/{id}`.
    private val TERMINAL_SOCKET = Regex("^/terminal/[^/]+$")

    fun isTerminalSocket(path: String) = TERMINAL_SOCKET.matches(path)

    /** Open = no key: `/hello`, `/pair`, and the terminal socket, which spends a ticket instead. */
    fun isOpen(path: String) = path in OPEN_PATHS || isTerminalSocket(path)
}

/** Before routing (an unknown path without a key is a 401 too). Any Origin = a web page, refused; the terminal
 * socket is exempt because the phone's web view sends `Origin: null`, and a ticket guards it. */
fun Application.guardRequests(devices: DeviceStore) {
    intercept(ApplicationCallPipeline.Plugins) {
        val path = call.request.path()
        val terminalSocket = RequestGuard.isTerminalSocket(path)
        if (call.request.headers[HttpHeaders.Origin] != null && !terminalSocket) {
            call.respond(HttpStatusCode.Forbidden, ApiError(error = FORBIDDEN_ORIGIN))
            finish()
            return@intercept
        }
        if (RequestGuard.isOpen(path)) return@intercept

        val credential = DeviceCredential.fromAuthorizationHeader(call.request.headers[HttpHeaders.Authorization])
        val device = credential?.let(devices::authenticate)
        if (device == null) {
            call.respond(HttpStatusCode.Unauthorized, ApiError(error = ApiErrors.UNKNOWN_DEVICE))
            finish()
            return@intercept
        }
        call.attributes.put(DeviceKey, device)
    }
}
