package com.heybuddy.cli.data

import com.heybuddy.shared.HeyBuddy
import com.heybuddy.shared.api.ApiError
import com.heybuddy.shared.api.ApiRoutes
import com.heybuddy.shared.api.Hello
import com.heybuddy.shared.api.PairRequest
import com.heybuddy.shared.api.PairResponse
import com.heybuddy.shared.api.TerminalSession
import com.heybuddy.shared.api.TicketResponse
import com.heybuddy.shared.auth.DeviceCredential
import com.heybuddy.shared.auth.MacProof
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.WebSockets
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
import io.ktor.http.encodeURLParameter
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
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.Base64

/** What looking for a linked Mac found. Only [Proven] hosts ever see this machine's key. */
sealed class MacSearch {
    data class Proven(val host: String) : MacSearch()

    // Something answered as Hey Buddy but couldn't prove it knows this machine: the Mac removed it.
    data object Unproven : MacSearch()

    data object NoAnswer : MacSearch()
}

/** Plain HTTP to one Mac address; [findMac] and [findLinkedMac] pick the address. Loopback is never asked. */
class MacClient(private val httpClient: HttpClient = createHttpClient()) {

    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()

    /** For linking, when there is no key to check the Mac with: every host at once, first Hey Buddy answer wins. */
    suspend fun findMac(hosts: List<String>, port: Int): String? {
        return firstAnswer(LinkedMac.withoutLoopback(hosts)) { host ->
            host.takeIf { hello(host, port, query = null) != null }
        }
    }

    /** For keyed calls: a host counts only if it signs a fresh nonce with this machine's key hash. */
    suspend fun findLinkedMac(hosts: List<String>, port: Int, credential: DeviceCredential): MacSearch {
        val nonce = newNonce()
        val someoneAnswered = CompletableDeferred<Unit>()
        val proven = firstAnswer(LinkedMac.withoutLoopback(hosts)) { host ->
            hello(host, port, query = credential.deviceId to nonce)?.let { hello ->
                someoneAnswered.complete(Unit)
                host.takeIf { MacProof.verify(credential.key, nonce, hello.proof) }
            }
        }
        return when {
            proven != null -> MacSearch.Proven(proven)
            someoneAnswered.isCompleted -> MacSearch.Unproven
            else -> MacSearch.NoAnswer
        }
    }

    suspend fun pair(host: String, port: Int, request: PairRequest, macName: String): PairResponse {
        val response = call(host, port, credential = null, path = ApiRoutes.PAIR, macName = macName) {
            method = HttpMethod.Post
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(PairRequest.serializer(), request))
        }
        return response.decodeOrThrow(PairResponse.serializer(), macName)
    }

    suspend fun terminals(host: String, mac: LinkedMac): List<TerminalSession> {
        val response = call(host, mac.port, mac.credential, ApiRoutes.TERMINALS, mac.name) {
            method = HttpMethod.Get
        }
        return response.decodeOrThrow(ListSerializer(TerminalSession.serializer()), mac.name)
    }

    suspend fun ticket(host: String, mac: LinkedMac, terminalId: String): String {
        val response = call(host, mac.port, mac.credential, ApiRoutes.ticket(terminalId.encodeURLPathPart()), mac.name) {
            method = HttpMethod.Post
        }
        return response.decodeOrThrow(TicketResponse.serializer(), mac.name).ticket
    }

    suspend fun unpair(host: String, mac: LinkedMac) {
        val response = call(host, mac.port, mac.credential, ApiRoutes.UNPAIR, mac.name) {
            method = HttpMethod.Post
        }
        if (!response.status.isSuccess()) throw failureOf(response, mac.name)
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
        macName: String,
        block: HttpRequestBuilder.() -> Unit
    ): HttpResponse {
        if (LinkedMac.isLoopback(host)) throw UnreachableException(macName)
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
            throw UnreachableException(macName)
        }
    }

    private suspend fun <T> HttpResponse.decodeOrThrow(serializer: KSerializer<T>, macName: String): T {
        if (!status.isSuccess()) throw failureOf(this, macName)
        return json.decodeFromString(serializer, bodyAsText())
    }

    private suspend fun failureOf(response: HttpResponse, macName: String): CliException {
        val error = runCatching { json.decodeFromString<ApiError>(response.bodyAsText()) }.getOrNull()
        return MacErrors.fromResponse(response.status.value, error, macName)
    }

    private fun newNonce(): String {
        val bytes = ByteArray(NONCE_BYTES).also(random::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    companion object {
        private const val HELLO_TIMEOUT_MS = 1_500L
        private const val CONNECT_TIMEOUT_MS = 3_000L
        private const val REQUEST_TIMEOUT_MS = 10_000L
        private const val PING_MILLIS = 15_000L

        // The server's query names for the Mac proof (server ApiModule.kt).
        private const val HELLO_DEVICE = "device"
        private const val HELLO_NONCE = "nonce"

        // 18 random bytes = 24 base64url characters.
        private const val NONCE_BYTES = 18

        fun createHttpClient(): HttpClient {
            return HttpClient(CIO) {
                install(HttpTimeout)
                install(WebSockets) {
                    pingIntervalMillis = PING_MILLIS
                }
            }
        }

        fun baseUrl(host: String, port: Int): String {
            // IPv6 literals need brackets in a URL.
            val urlHost = if (host.contains(':')) "[$host]" else host
            return "http://$urlHost:$port"
        }

        /** `ws://host:port/terminal/{id}?ticket=&cols=&rows=` */
        fun terminalUrl(host: String, port: Int, terminalId: String, ticket: String, cols: Int, rows: Int): String {
            val path = ApiRoutes.terminal(terminalId.encodeURLPathPart())
            val query = "ticket=${ticket.encodeURLParameter()}&cols=$cols&rows=$rows"
            return "ws" + baseUrl(host, port).removePrefix("http") + path + "?" + query
        }
    }
}
