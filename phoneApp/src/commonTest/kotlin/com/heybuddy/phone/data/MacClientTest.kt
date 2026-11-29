package com.heybuddy.phone.data

import com.heybuddy.base.BusinessException
import com.heybuddy.phone.platform.LoopbackGate
import com.heybuddy.shared.api.DevicePlatform
import com.heybuddy.shared.api.Hello
import com.heybuddy.shared.api.PairRequest
import com.heybuddy.shared.auth.DeviceCredential
import com.heybuddy.shared.auth.MacProof
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MacClientTest {

    private val hello = """{"app":"hey-buddy","protocol":1}"""
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    private fun client(
        loopbackOpen: Boolean = true,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData
    ): MacClient {
        val http = HttpClient(MockEngine(handler)) {
            expectSuccess = false
            install(ContentNegotiation) { json() }
            install(HttpTimeout)
        }
        return MacClient(http, LoopbackGate { loopbackOpen })
    }

    @Test
    fun theFirstHostToAnswerAsHeyBuddyWins() = runTest {
        val macClient = client { request ->
            when (request.url.host) {
                "slow" -> {
                    delay(1_000)
                    respond(hello, HttpStatusCode.OK, jsonHeaders)
                }
                "other-app" -> respond("""{"app":"something-else","protocol":1}""", HttpStatusCode.OK, jsonHeaders)
                "fast" -> {
                    delay(100)
                    respond(hello, HttpStatusCode.OK, jsonHeaders)
                }
                else -> respondError(HttpStatusCode.NotFound)
            }
        }

        assertEquals("fast", macClient.findMac(listOf("slow", "other-app", "fast", "dead"), 7337))
    }

    @Test
    fun pairingAsksLoopbackOnlyWhenNothingElseAnswers() = runTest {
        val bothAnswer = client { request ->
            if (request.url.host == "127.0.0.1") {
                respond(hello, HttpStatusCode.OK, jsonHeaders)
            } else {
                delay(500)
                respond(hello, HttpStatusCode.OK, jsonHeaders)
            }
        }
        val onlyLoopback = client { request ->
            if (request.url.host == "127.0.0.1") respond(hello, HttpStatusCode.OK, jsonHeaders) else respondError(HttpStatusCode.NotFound)
        }

        assertEquals("100.95.82.94", bothAnswer.findMac(listOf("127.0.0.1", "100.95.82.94"), 7337))
        assertEquals("127.0.0.1", onlyLoopback.findMac(listOf("127.0.0.1", "100.95.82.94"), 7337))
    }

    @Test
    fun onlyAHostThatProvesItKnowsTheKeyIsAccepted() = runTest {
        val credential = DeviceCredential(deviceId = "d1", key = "the-real-key")
        val sentKeys = mutableListOf<String?>()
        val macClient = client { request ->
            sentKeys += request.headers[DeviceCredential.HEADER]
            val nonce = request.url.parameters["nonce"].orEmpty()
            val proof = when (request.url.host) {
                "real-mac" -> MacProof.sign(MacProof.keyHash("the-real-key"), nonce)
                "wrong-key" -> MacProof.sign(MacProof.keyHash("another-key"), nonce)
                else -> null
            }
            if (request.url.host == "real-mac") delay(300)
            respond(Json.encodeToString(Hello(app = "hey-buddy", protocol = 1, proof = proof)), HttpStatusCode.OK, jsonHeaders)
        }

        val search = macClient.findLinkedMac(listOf("127.0.0.1", "wrong-key", "real-mac"), 7337, credential)

        assertEquals(MacSearch.Proven("real-mac"), search)
        assertTrue(sentKeys.all { it == null }, "the key must never travel with /hello")
    }

    @Test
    fun answersWithoutProofMeanTheMacForgotThisPhone() = runTest {
        val credential = DeviceCredential(deviceId = "d1", key = "k1")
        val unproven = client { respond(hello, HttpStatusCode.OK, jsonHeaders) }
        val silent = client { respondError(HttpStatusCode.ServiceUnavailable) }

        assertEquals(MacSearch.Unproven, unproven.findLinkedMac(listOf("mac"), 7337, credential))
        assertEquals(MacSearch.NoAnswer, silent.findLinkedMac(listOf("mac"), 7337, credential))
    }

    @Test
    fun aClosedGateNeverAsksLoopback() = runTest {
        val asked = mutableListOf<String>()
        val credential = DeviceCredential(deviceId = "d1", key = "k1")
        val macClient = client(loopbackOpen = false) { request ->
            asked += request.url.host
            if (request.url.host == "127.0.0.1") respond(hello, HttpStatusCode.OK, jsonHeaders) else respondError(HttpStatusCode.NotFound)
        }

        assertNull(macClient.findMac(listOf("100.95.82.94", "127.0.0.1"), 7337))
        assertEquals(MacSearch.NoAnswer, macClient.findLinkedMac(listOf("100.95.82.94", "127.0.0.1"), 7337, credential))
        assertFailsWith<MacException.Unreachable> { macClient.terminals("127.0.0.1", 7337, credential) }
        assertEquals(listOf("100.95.82.94", "100.95.82.94"), asked)
        assertEquals(listOf("100.95.82.94"), macClient.hostsToAsk(listOf("100.95.82.94", "127.0.0.1")))
    }

    @Test
    fun keyedSearchAsksLoopbackOnlyWhenNoOtherHostProves() = runTest {
        val credential = DeviceCredential(deviceId = "d1", key = "k1")
        val asked = mutableListOf<String>()
        val macClient = client(loopbackOpen = true) { request ->
            asked += request.url.host
            val nonce = request.url.parameters["nonce"].orEmpty()
            val proof = if (request.url.host == "127.0.0.1") MacProof.sign(MacProof.keyHash("k1"), nonce) else null
            respond(Json.encodeToString(Hello(app = "hey-buddy", protocol = 1, proof = proof)), HttpStatusCode.OK, jsonHeaders)
        }

        assertEquals(MacSearch.Proven("127.0.0.1"), macClient.findLinkedMac(listOf("127.0.0.1", "impostor"), 7337, credential))
        assertEquals(listOf("impostor", "127.0.0.1"), asked)
    }

    @Test
    fun noHostAnsweringGivesNull() = runTest {
        val macClient = client { respondError(HttpStatusCode.ServiceUnavailable) }

        assertNull(macClient.findMac(listOf("a", "b"), 7337))
    }

    @Test
    fun keyedCallsSendTheBearerHeader() = runTest {
        var header: String? = null
        val macClient = client { request ->
            header = request.headers[DeviceCredential.HEADER]
            respond("[]", HttpStatusCode.OK, jsonHeaders)
        }

        macClient.terminals("mac", 7337, DeviceCredential(deviceId = "d1", key = "k1"))

        assertEquals("Bearer d1.k1", header)
    }

    @Test
    fun wrongCodeAnswersBecomeTheirMessage() = runTest {
        val macClient = client {
            respond("""{"error":"wrong_code","attemptsLeft":4}""", HttpStatusCode.Unauthorized, jsonHeaders)
        }

        val failure = assertFailsWith<BusinessException> {
            macClient.pair("mac", 7337, PairRequest(code = "K7QM-2XAB-CD9F", deviceName = "Pixel", platform = DevicePlatform.Android))
        }
        assertEquals("That code is not right (4 tries left)", failure.message)
    }

    @Test
    fun aRemovedPhoneIsTold() = runTest {
        val macClient = client { respond("""{"error":"unknown_device"}""", HttpStatusCode.Unauthorized, jsonHeaders) }

        val failure = assertFailsWith<MacException> { macClient.ticket("mac", 7337, DeviceCredential("d1", "k1"), "heybuddy-app-1") }
        assertIs<MacException.PhoneRemoved>(failure)
    }

    @Test
    fun aDeadAddressIsUnreachable() = runTest {
        val macClient = client { error("connection refused") }

        assertFailsWith<MacException.Unreachable> { macClient.mac("mac", 7337, DeviceCredential("d1", "k1")) }
    }
}
