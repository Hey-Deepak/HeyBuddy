package com.heybuddy.phone.data

import com.heybuddy.phone.domain.model.LinkedMac
import com.heybuddy.phone.platform.LoopbackGate
import com.heybuddy.phone.platform.secureRandomBytes
import com.heybuddy.shared.HeyBuddy
import com.heybuddy.shared.api.ApiError
import com.heybuddy.shared.api.ApiRoutes
import com.heybuddy.shared.api.Hello
import com.heybuddy.shared.api.MacInfo
import com.heybuddy.shared.api.PairRequest
import com.heybuddy.shared.api.PairResponse
import com.heybuddy.shared.api.TerminalSession
import com.heybuddy.shared.api.TicketResponse
import com.heybuddy.shared.auth.DeviceCredential
import com.heybuddy.shared.auth.MacProof
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** What looking for the linked Mac found. Only [Proven] hosts ever see this phone's key. */
sealed class MacSearch {
    data class Proven(val host: String) : MacSearch()

    // Something answered as Hey Buddy but couldn't prove it knows this phone: the Mac forgot it (or it isn't our Mac).
    data object Unproven : MacSearch()

    data object NoAnswer : MacSearch()
}

/**
 * Plain HTTP to one Mac address. Picking the address is the caller's job ([findMac], [findLinkedMac]).
 * 127.0.0.1 is used only while [loopbackGate] is open, since the Mac proof is not bound to an address.
 */
class MacClient(
    private val httpClient: HttpClient,
    private val loopbackGate: LoopbackGate
) {

    private val json = Json { ignoreUnknownKeys = true }

    /** The hosts worth asking right now: loopback goes, unless the gate is open. */
    fun hostsToAsk(hosts: List<String>): List<String> {
        return if (loopbackGate.isOpen()) hosts else hosts.filterNot { LinkedMac.isLoopback(it) }
    }

    /**
     * For pairing, when there is no key to check the Mac with: asks every host at once, first Hey Buddy answer wins.
     * Loopback is asked only when nothing else answers, since any app on the phone may listen there.
     */
    suspend fun findMac(hosts: List<String>, port: Int): String? {
        val (loopback, others) = hostsToAsk(hosts).partition { LinkedMac.isLoopback(it) }
        val heyBuddy: suspend (String) -> String? = { host -> host.takeIf { hello(host, port, query = null) != null } }
        return firstAnswer(others, heyBuddy) ?: firstAnswer(loopback, heyBuddy)
    }

    /**
     * For keyed calls: a host counts only if it signs a fresh nonce with this phone's key hash ([MacProof]).
     * Loopback is asked only when no other host proves itself.
     */
    suspend fun findLinkedMac(hosts: List<String>, port: Int, credential: DeviceCredential): MacSearch {
        val nonce = newNonce()
        val someoneAnswered = CompletableDeferred<Unit>()
        val (loopback, others) = hostsToAsk(hosts).partition { LinkedMac.isLoopback(it) }
        val proves: suspend (String) -> String? = { host ->
            hello(host, port, query = credential.deviceId to nonce)?.let { hello ->
                someoneAnswered.complete(Unit)
                host.takeIf { MacProof.verify(credential.key, nonce, hello.proof) }
            }
        }
        val proven = firstAnswer(others, proves) ?: firstAnswer(loopback, proves)
        return when {
            proven != null -> MacSearch.Proven(proven)
            someoneAnswered.isCompleted -> MacSearch.Unproven
            else -> MacSearch.NoAnswer
        }
    }

    suspend fun pair(host: String, port: Int, request: PairRequest): PairResponse {
        return call(host, port, credential = null, path = ApiRoutes.PAIR) {
            method = HttpMethod.Post
            contentType(ContentType.Application.Json)
            setBody(request)
        }.bodyOrThrow()
    }

    suspend fun mac(host: String, port: Int, credential: DeviceCredential): MacInfo {
        return call(host, port, credential, ApiRoutes.MAC) {
            method = HttpMethod.Get
        }.bodyOrThrow()
    }

    suspend fun terminals(host: String, port: Int, credential: DeviceCredential): List<TerminalSession> {
        return call(host, port, credential, ApiRoutes.TERMINALS) {
            method = HttpMethod.Get
        }.bodyOrThrow()
    }

    suspend fun ticket(host: String, port: Int, credential: DeviceCredential, terminalId: String): String {
        return call(host, port, credential, ApiRoutes.ticket(terminalId.encodeURLPathPart())) {
            method = HttpMethod.Post
        }.bodyOrThrow<TicketResponse>().ticket
    }

    suspend fun unpair(host: String, port: Int, credential: DeviceCredential) {
        val response = call(host, port, credential, ApiRoutes.UNPAIR) {
            method = HttpMethod.Post
        }
        if (!response.status.isSuccess()) throw failureOf(response)
    }

    /** Asks all [hosts] at once; the first non-null answer wins and the rest are cancelled. */
    private suspend fun <T : Any> firstAnswer(hosts: List<String>, ask: suspend (String) -> T?): T? {
        if (hosts.isEmpty()) return null
        return coroutineScope {
            val found = CompletableDeferred<T?>()
            val askers = hosts.map { host ->
                launch {
                    ask(host)?.let { found.complete(it) }
                }
            }
            launch {
                askers.joinAll()
                found.complete(null)
            }
            val answer = found.await()
            coroutineContext.cancelChildren()
            answer
        }
    }

    /** The host's Hey Buddy hello, or null when it is not Hey Buddy or doesn't answer in time. */
    private suspend fun hello(host: String, port: Int, query: Pair<String, String>?): Hello? {
        return try {
            val response = httpClient.get(baseUrl(host, port) + ApiRoutes.HELLO) {
                query?.let { (deviceId, nonce) ->
                    parameter(HELLO_DEVICE, deviceId)
                    parameter(HELLO_NONCE, nonce)
                }
                timeout {
                    connectTimeoutMillis = HELLO_TIMEOUT_MS
                    requestTimeoutMillis = HELLO_TIMEOUT_MS
                }
            }
            if (!response.status.isSuccess()) return null
            json.decodeFromString<Hello>(response.bodyAsText()).takeIf { it.app == HeyBuddy.APP_ID }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun call(
        host: String,
        port: Int,
        credential: DeviceCredential?,
        path: String,
        block: HttpRequestBuilder.() -> Unit
    ): HttpResponse {
        // A loopback host proven while the cable was in must not get the key once it's out.
        if (hostsToAsk(listOf(host)).isEmpty()) throw MacException.Unreachable()
        return try {
            httpClient.request(baseUrl(host, port) + path) {
                credential?.let { header(DeviceCredential.HEADER, it.authorizationHeader()) }
                timeout {
                    connectTimeoutMillis = CONNECT_TIMEOUT_MS
                    requestTimeoutMillis = REQUEST_TIMEOUT_MS
                }
                block()
            }
        } catch (e: Exception) {
            // Our own cancellation stays a cancellation; anything else on the wire means the address didn't work.
            currentCoroutineContext().ensureActive()
            throw MacException.Unreachable()
        }
    }

    private suspend inline fun <reified T> HttpResponse.bodyOrThrow(): T {
        if (!status.isSuccess()) throw failureOf(this)
        return body()
    }

    private suspend fun failureOf(response: HttpResponse): Exception {
        val error = runCatching { json.decodeFromString<ApiError>(response.bodyAsText()) }.getOrNull()
        return MacException.fromResponse(response.status.value, error)
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun newNonce(): String {
        return Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(secureRandomBytes(NONCE_BYTES))
    }

    companion object {
        private const val HELLO_TIMEOUT_MS = 1_500L
        private const val CONNECT_TIMEOUT_MS = 3_000L
        private const val REQUEST_TIMEOUT_MS = 10_000L

        // The server's query names for the Mac proof (server ApiModule.kt).
        private const val HELLO_DEVICE = "device"
        private const val HELLO_NONCE = "nonce"

        // 18 random bytes = 24 base64url characters.
        private const val NONCE_BYTES = 18

        fun baseUrl(host: String, port: Int): String {
            // IPv6 literals need brackets in a URL.
            val urlHost = if (host.contains(':')) "[$host]" else host
            return "http://$urlHost:$port"
        }
    }
}
