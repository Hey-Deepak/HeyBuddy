package com.heybuddy.server.terminal

import com.heybuddy.server.api.ApiDependencies
import com.heybuddy.server.api.UNKNOWN_TERMINAL
import com.heybuddy.server.api.device
import com.heybuddy.shared.api.ApiError
import com.heybuddy.shared.api.TerminalCloseReasons
import com.heybuddy.shared.api.TicketResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.slf4j.LoggerFactory

// The phone's page treats these reasons (and any 1008) as final, so it stops reconnecting.
const val REASON_FORBIDDEN = TerminalCloseReasons.FORBIDDEN
const val REASON_UNKNOWN_TERMINAL = TerminalCloseReasons.UNKNOWN_TERMINAL
const val REASON_TERMINAL_ENDED = TerminalCloseReasons.TERMINAL_ENDED
const val REASON_PHONE_REMOVED = TerminalCloseReasons.PHONE_REMOVED

private const val DEFAULT_COLS = 80
private const val DEFAULT_ROWS = 24
private const val TICKET_ROUTE = "/terminal/ticket/{id}"
private const val SOCKET_ROUTE = "/terminal/{id}"

private val logger = LoggerFactory.getLogger("TerminalRoutes")

/**
 * `POST /terminal/ticket/{id}` (keyed) hands out a one-time ticket; `WS /terminal/{id}?ticket=&cols=&rows=` spends it.
 * Binary frames carry terminal bytes both ways; text `{"resize":{"cols":N,"rows":N}}` resizes and `{"scroll":N}`
 * scrolls the pane's history (N > 0 = older).
 */
fun Route.terminalRoutes(api: ApiDependencies) {
    post(TICKET_ROUTE) {
        val id = call.parameters["id"].orEmpty()
        if (!isAttachableNow(api, id)) {
            call.respond(HttpStatusCode.NotFound, ApiError(error = UNKNOWN_TERMINAL))
            return@post
        }
        call.response.header(HttpHeaders.CacheControl, "no-store")
        call.respond(TicketResponse(ticket = api.tickets.issue(terminalId = id, deviceId = call.device.id)))
    }

    webSocket(SOCKET_ROUTE) {
        val id = call.parameters["id"].orEmpty()
        val ticket = call.request.queryParameters["ticket"]
        // Ktor has already sent 101 here, so a refusal is a close with a reason the page can read and stop retrying on.
        val deviceId = ticket?.let { api.tickets.consume(terminalId = id, ticket = it) }
        if (deviceId == null || !api.devices.contains(deviceId)) {
            logger.warn("Terminal socket refused: {}", if (ticket == null) "no ticket" else "ticket rejected")
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, REASON_FORBIDDEN))
            return@webSocket
        }
        if (!isAttachableNow(api, id)) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, REASON_UNKNOWN_TERMINAL))
            return@webSocket
        }
        attach(api, id, deviceId)
    }
}

// list-sessions spawns tmux, so keep it off the request dispatcher.
private suspend fun isAttachableNow(api: ApiDependencies, id: String): Boolean {
    if (!TerminalSessionPolicy.isListed(id)) return false
    return withContext(Dispatchers.IO) { TerminalSessionPolicy.isAttachable(id, api.tmux.listSessions()) }
}

private suspend fun DefaultWebSocketServerSession.attach(api: ApiDependencies, id: String, deviceId: String) {
    val cols = call.request.queryParameters["cols"]?.toIntOrNull() ?: DEFAULT_COLS
    val rows = call.request.queryParameters["rows"]?.toIntOrNull() ?: DEFAULT_ROWS

    val pipe = try {
        withContext(Dispatchers.IO) { api.pipeFactory(id, cols, rows) }
    } catch (e: Exception) {
        logger.warn("Terminal attach failed: {}", e.message)
        close(CloseReason(CloseReason.Codes.INTERNAL_ERROR, "attach failed"))
        return
    }
    api.liveTerminals.add(deviceId, this)
    try {
        // Removed while the terminal was opening: closeAll may have run before the add above.
        if (!api.devices.contains(deviceId)) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, REASON_PHONE_REMOVED))
            return
        }
        relay(pipe, CopyModeScroller(tmux = api.tmux, session = id, writeToPane = pipe::write))
    } finally {
        api.liveTerminals.remove(deviceId, this)
        pipe.close()
    }
}

private suspend fun DefaultWebSocketServerSession.relay(pipe: TerminalPipe, scroller: CopyModeScroller) = coroutineScope {
    val pump = launch {
        pipe.output.collect { send(Frame.Binary(true, it)) }
        close(CloseReason(CloseReason.Codes.NORMAL, REASON_TERMINAL_ENDED))
    }
    val scrolling = launch { scroller.run() }
    try {
        for (frame in incoming) {
            when (frame) {
                is Frame.Binary -> {
                    val bytes = frame.readBytes()
                    scroller.leaveCopyModeBeforeTyping()
                    withContext(Dispatchers.IO) { pipe.write(bytes) }
                }
                is Frame.Text -> applyTextFrame(pipe, scroller, frame.readText())
                else -> Unit
            }
        }
    } finally {
        pump.cancel()
        scrolling.cancel()
    }
}

private fun applyTextFrame(pipe: TerminalPipe, scroller: CopyModeScroller, text: String) {
    try {
        val frame = Json.parseToJsonElement(text) as? JsonObject ?: return
        frame["resize"]?.jsonObject?.let { resize ->
            val cols = resize["cols"]?.jsonPrimitive?.intOrNull ?: return
            val rows = resize["rows"]?.jsonPrimitive?.intOrNull ?: return
            pipe.resize(cols, rows)
        }
        frame["scroll"]?.jsonPrimitive?.longOrNull?.let { scroller.request(it) }
    } catch (_: IllegalArgumentException) {
        // Malformed frames are ignored, not fatal (SerializationException is one too).
    }
}
