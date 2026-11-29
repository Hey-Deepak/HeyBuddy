package com.heybuddy.server.api

import com.heybuddy.server.devices.DeviceStore
import com.heybuddy.server.net.MacReachability
import com.heybuddy.server.pairing.PairingManager
import com.heybuddy.server.terminal.LiveTerminals
import com.heybuddy.server.terminal.REASON_FORBIDDEN
import com.heybuddy.server.terminal.TerminalTicketStore
import com.heybuddy.server.tmux.TmuxSession
import com.heybuddy.shared.HeyBuddy
import com.heybuddy.shared.api.ApiError
import com.heybuddy.shared.api.ApiErrors
import com.heybuddy.shared.api.DevicePlatform
import com.heybuddy.shared.api.Hello
import com.heybuddy.shared.api.MacInfo
import com.heybuddy.shared.api.PairRequest
import com.heybuddy.shared.api.PairResponse
import com.heybuddy.shared.api.TerminalSession
import com.heybuddy.shared.api.TicketResponse
import com.heybuddy.shared.auth.DeviceCredential
import com.heybuddy.shared.auth.MacProof
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readBytes
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApiTest {

    private val dir = Files.createTempDirectory("heybuddy-api").toFile()
    private val devices = DeviceStore(file = dir.resolve("devices.json"))
    private val pairing = PairingManager(
        macName = { "Test Mac" },
        reachability = { MacReachability(codeAddress = "100.64.0.9", hosts = emptyList()) }
    ).apply { start(HeyBuddy.DEFAULT_PORT) }
    private val tmux = FakeTmux(
        listOf(
            TmuxSession(name = "heybuddy-my-app-42", createdEpochSeconds = 1_700_000_000, attachedClients = 1, command = "2.1.331", path = "/Users/me/my-app"),
            TmuxSession(name = "buddy-mac-other-7", createdEpochSeconds = 1_700_000_000, attachedClients = 0, command = "zsh", path = "/tmp")
        )
    )
    private val pipes = mutableListOf<EchoPipe>()
    private val api = ApiDependencies(
        devices = devices,
        pairing = pairing,
        tmux = tmux,
        tickets = TerminalTicketStore(),
        liveTerminals = LiveTerminals(),
        pipeFactory = { _, _, _ -> EchoPipe().also { pipes.add(it) } },
        macName = { "Test Mac" },
        onPaired = {}
    )

    private fun apiTest(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { heyBuddyApi(api) }
        block()
    }

    private suspend inline fun <reified T> HttpResponse.body(): T = ApiJson.decodeFromString(bodyAsText())

    private suspend fun HttpClient.pair(code: String = pairing.code.value!!.text): HttpResponse {
        return post("/pair") {
            contentType(ContentType.Application.Json)
            setBody(Json.encodeToString(PairRequest.serializer(), PairRequest(code = code, deviceName = "Pixel", platform = DevicePlatform.Android)))
        }
    }

    private suspend fun ApplicationTestBuilder.pairedCredential(): DeviceCredential {
        val response = client.pair().body<PairResponse>()
        return DeviceCredential(deviceId = response.deviceId, key = response.deviceKey)
    }

    @Test
    fun helloNeedsNothing() = apiTest {
        val response = client.get("/hello")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(Hello(app = "hey-buddy", protocol = 1), response.body<Hello>())
    }

    @Test
    fun helloProvesTheMacOnlyToAPairedPhone() = apiTest {
        val response = client.pair().body<PairResponse>()
        val nonce = "n-${"x".repeat(MAX_NONCE_CHARS - 2)}"

        val proven = client.get("/hello?device=${response.deviceId}&nonce=$nonce").body<Hello>()

        assertEquals(MacProof.sign(keyHash = MacProof.keyHash(response.deviceKey), nonce = nonce), proven.proof)
        assertTrue(MacProof.verify(deviceKey = response.deviceKey, nonce = nonce, proof = proven.proof))
        assertFalse(MacProof.verify(deviceKey = response.deviceKey, nonce = "other", proof = proven.proof))
    }

    @Test
    fun helloRevealsNothingForAnUnknownDeviceOrABadNonce() = apiTest {
        val response = client.pair().body<PairResponse>()
        val plain = client.get("/hello").bodyAsText()

        val unknown = client.get("/hello?device=0011223344556677&nonce=abc").bodyAsText()
        val empty = client.get("/hello?device=${response.deviceId}&nonce=").bodyAsText()
        val long = client.get("/hello?device=${response.deviceId}&nonce=${"x".repeat(MAX_NONCE_CHARS + 1)}").bodyAsText()
        val noNonce = client.get("/hello?device=${response.deviceId}").bodyAsText()

        assertEquals("{\"app\":\"hey-buddy\",\"protocol\":1}", plain)
        assertEquals(listOf(plain, plain, plain, plain), listOf(unknown, empty, long, noNonce))
    }

    @Test
    fun refusesAnyRequestWithAnOrigin() = apiTest {
        val credential = pairedCredential()

        for (origin in listOf("http://evil.example", "null")) {
            assertEquals(HttpStatusCode.Forbidden, client.get("/hello") { header(HttpHeaders.Origin, origin) }.status)
            assertEquals(HttpStatusCode.Forbidden, client.post("/pair") { header(HttpHeaders.Origin, origin) }.status)
            val ticket = client.post("/terminal/ticket/heybuddy-my-app-42") {
                header(HttpHeaders.Authorization, credential.authorizationHeader())
                header(HttpHeaders.Origin, origin)
            }
            assertEquals(HttpStatusCode.Forbidden, ticket.status)
        }
    }

    @Test
    fun keyedCallsWithoutAValidKeyAre401BeforeRouting() = apiTest {
        for (path in listOf("/mac", "/terminals", "/no-such-path")) {
            val response = client.get(path)
            assertEquals(HttpStatusCode.Unauthorized, response.status)
            assertEquals(ApiErrors.UNKNOWN_DEVICE, response.body<ApiError>().error)
        }
        val forged = client.get("/mac") { header(HttpHeaders.Authorization, "Bearer 0011223344556677.not-the-key") }
        assertEquals(HttpStatusCode.Unauthorized, forged.status)
    }

    @Test
    fun pairingGivesAKeyThatOpensTheKeyedCalls() = apiTest {
        val credential = pairedCredential()

        val mac = client.get("/mac") { header(HttpHeaders.Authorization, credential.authorizationHeader()) }
        assertEquals(MacInfo(macName = "Test Mac", deviceName = "Pixel"), mac.body<MacInfo>())
        assertEquals(listOf("Pixel"), devices.devices.value.map { it.name })
    }

    @Test
    fun wrongCodesCountDownThenTheCodeIsGone() = apiTest {
        val good = pairing.code.value!!.text

        repeat(PairingManager.MAX_WRONG_TRIES) { index ->
            val response = client.pair(code = "0000-0000-0000")
            assertEquals(HttpStatusCode.Unauthorized, response.status)
            assertEquals(ApiError(error = ApiErrors.WRONG_CODE, attemptsLeft = 4 - index), response.body<ApiError>())
        }
        val burned = client.pair(code = good)
        assertEquals(HttpStatusCode.Gone, burned.status)
        assertEquals(ApiErrors.TOO_MANY_TRIES, burned.body<ApiError>().error)
    }

    @Test
    fun anExpiredCodeIsCodeExpired() {
        var now = 0L
        val expiring = PairingManager(
            macName = { "Test Mac" },
            reachability = { MacReachability(codeAddress = "100.64.0.9", hosts = emptyList()) },
            clock = { now }
        ).apply { start(HeyBuddy.DEFAULT_PORT) }
        val good = expiring.code.value!!.text
        val expiringApi = ApiDependencies(
            devices = devices,
            pairing = expiring,
            tmux = tmux,
            tickets = TerminalTicketStore(),
            liveTerminals = LiveTerminals(),
            pipeFactory = { _, _, _ -> EchoPipe() },
            macName = { "Test Mac" },
            onPaired = {}
        )

        testApplication {
            application { heyBuddyApi(expiringApi) }
            now += PairingManager.CODE_LIFETIME_MILLIS

            val response = client.pair(code = good)

            assertEquals(HttpStatusCode.Gone, response.status)
            assertEquals(ApiErrors.CODE_EXPIRED, response.body<ApiError>().error)
        }
    }

    @Test
    fun malformedPairRequestIs400AndCostsNoTry() = apiTest {
        val response = client.post("/pair") {
            contentType(ContentType.Application.Json)
            setBody("{\"code\":")
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(PairingManager.MAX_WRONG_TRIES, pairing.code.value!!.attemptsLeft)
    }

    @Test
    fun listsOnlyTheWrappersTerminals() = apiTest {
        val credential = pairedCredential()

        val terminals = client.get("/terminals") { header(HttpHeaders.Authorization, credential.authorizationHeader()) }
            .body<List<TerminalSession>>()

        assertEquals(
            listOf(
                TerminalSession(id = "heybuddy-my-app-42", folder = "my-app", command = "claude", startedAtEpochMs = 1_700_000_000_000, attachedClients = 1)
            ),
            terminals
        )
    }

    @Test
    fun ticketsOnlyForTheWrappersLiveTerminals() = apiTest {
        val credential = pairedCredential()

        for (id in listOf("buddy-mac-other-7", "heybuddy-gone-1", "-heybuddy")) {
            val response = client.post("/terminal/ticket/$id") { header(HttpHeaders.Authorization, credential.authorizationHeader()) }
            assertEquals(HttpStatusCode.NotFound, response.status, id)
        }
        val ok = client.post("/terminal/ticket/heybuddy-my-app-42") { header(HttpHeaders.Authorization, credential.authorizationHeader()) }
        assertEquals(HttpStatusCode.OK, ok.status)
        assertEquals("no-store", ok.headers[HttpHeaders.CacheControl])
    }

    @Test
    fun theTerminalSocketNeedsATicketEvenWithoutAnOrigin() = apiTest {
        val sockets = createClient { install(WebSockets) }

        sockets.webSocket("/terminal/heybuddy-my-app-42") {
            assertEquals(CloseReason(CloseReason.Codes.VIOLATED_POLICY, REASON_FORBIDDEN), closeReason.await())
        }
        sockets.webSocket("/terminal/heybuddy-my-app-42?ticket=made-up") {
            assertEquals(CloseReason.Codes.VIOLATED_POLICY.code, closeReason.await()?.code)
        }
        assertTrue(pipes.isEmpty())
    }

    @Test
    fun aTicketOpensTheTerminalOnceFromTheWebView() = apiTest {
        val credential = pairedCredential()
        val ticket = client.post("/terminal/ticket/heybuddy-my-app-42") { header(HttpHeaders.Authorization, credential.authorizationHeader()) }
            .body<TicketResponse>()
            .ticket
        val sockets = createClient { install(WebSockets) }

        sockets.webSocket("/terminal/heybuddy-my-app-42?ticket=$ticket&cols=100&rows=30", request = { header(HttpHeaders.Origin, "null") }) {
            send(Frame.Text("{\"resize\":{\"cols\":120,\"rows\":40}}"))
            // 7 lines = two wheel steps up, written into the pane (the echo pipe sends them back).
            send(Frame.Text("{\"scroll\":7}"))
            val wheel = incoming.receive() as Frame.Binary
            assertEquals("\u001b[<64;1;1M".repeat(2), String(wheel.readBytes()))
            send(Frame.Binary(true, "ls\r".toByteArray()))
            val echoed = incoming.receive() as Frame.Binary
            assertEquals("ls\r", String(echoed.readBytes()))
            assertEquals(setOf(credential.deviceId), api.liveTerminals.devices.value)
        }
        assertEquals(listOf(120 to 40), pipes.single().resizes)
        // The server notices the client left on its own schedule.
        withTimeout(CLOSE_TIMEOUT_MILLIS) {
            while (!pipes.single().closed || api.liveTerminals.devices.value.isNotEmpty()) delay(POLL_MILLIS)
        }

        sockets.webSocket("/terminal/heybuddy-my-app-42?ticket=$ticket") {
            assertEquals(CloseReason.Codes.VIOLATED_POLICY.code, closeReason.await()?.code)
        }
    }

    @Test
    fun unpairForgetsThePhone() = apiTest {
        val credential = pairedCredential()

        val response = client.post("/unpair") { header(HttpHeaders.Authorization, credential.authorizationHeader()) }

        assertEquals(HttpStatusCode.NoContent, response.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/mac") { header(HttpHeaders.Authorization, credential.authorizationHeader()) }.status)
        assertTrue(devices.devices.value.isEmpty())
    }

    @Test
    fun aTicketFromARemovedPhoneIsRefused() = apiTest {
        val credential = pairedCredential()
        val ticket = client.post("/terminal/ticket/heybuddy-my-app-42") { header(HttpHeaders.Authorization, credential.authorizationHeader()) }
            .body<TicketResponse>()
            .ticket
        devices.remove(credential.deviceId)

        createClient { install(WebSockets) }.webSocket("/terminal/heybuddy-my-app-42?ticket=$ticket") {
            assertEquals(CloseReason(CloseReason.Codes.VIOLATED_POLICY, REASON_FORBIDDEN), closeReason.await())
        }
        assertTrue(pipes.isEmpty())
    }

    private companion object {
        const val CLOSE_TIMEOUT_MILLIS = 5_000L
        const val POLL_MILLIS = 20L
    }
}
