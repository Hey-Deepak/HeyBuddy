package com.heybuddy.cli.terminal

import com.heybuddy.shared.api.TerminalCloseReasons
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.atomic.AtomicBoolean

/** How an open terminal finished. */
enum class AttachEnd { Detached, Ended, Removed, Gone, Refused, Lost }

/** Pipes the terminal socket to the [console]: binary frames both ways, `{"resize":...}` on window changes. */
class TerminalRelay(
    private val httpClient: HttpClient,
    private val console: Console
) {

    suspend fun run(url: String): AttachEnd {
        var end = AttachEnd.Lost
        try {
            httpClient.webSocket(urlString = url) {
                end = relay(this)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Refused at connect or dropped mid-way: either way the connection is gone.
        }
        return end
    }

    private suspend fun relay(session: DefaultClientWebSocketSession): AttachEnd = coroutineScope {
        val detached = AtomicBoolean(false)
        console.onResize { size -> session.outgoing.trySend(Frame.Text(resizeFrame(size))) }

        val reading = launch {
            for (frame in session.incoming) {
                if (frame is Frame.Binary) console.write(frame.readBytes())
            }
        }
        val typing = launch(Dispatchers.IO) {
            val filter = DetachFilter()
            val buffer = ByteArray(READ_BUFFER_BYTES)
            while (isActive) {
                val count = console.read(buffer, POLL_MILLIS)
                if (count == 0) continue
                // End of input leaves the terminal running, like a detach.
                val step = if (count < 0) DetachFilter.Step(forward = ByteArray(0), detach = true) else filter.feed(buffer, count)
                if (step.forward.isNotEmpty()) session.outgoing.send(Frame.Binary(true, step.forward))
                if (step.detach) {
                    detached.set(true)
                    reading.cancel()
                    break
                }
            }
        }
        try {
            reading.join()
        } finally {
            typing.cancel()
            console.onResize(null)
        }

        if (detached.get()) {
            withTimeoutOrNull(CLOSE_WAIT_MILLIS) { session.close(CloseReason(CloseReason.Codes.NORMAL, DETACHED)) }
            return@coroutineScope AttachEnd.Detached
        }
        val reason = withTimeoutOrNull(CLOSE_WAIT_MILLIS) { runCatching { session.closeReason.await() }.getOrNull() }
        endOf(reason)
    }

    private fun endOf(reason: CloseReason?): AttachEnd {
        return when (reason?.message) {
            TerminalCloseReasons.TERMINAL_ENDED -> AttachEnd.Ended
            TerminalCloseReasons.PHONE_REMOVED -> AttachEnd.Removed
            TerminalCloseReasons.UNKNOWN_TERMINAL -> AttachEnd.Gone
            TerminalCloseReasons.FORBIDDEN -> AttachEnd.Refused
            else -> AttachEnd.Lost
        }
    }

    private fun resizeFrame(size: TerminalSize): String {
        return buildJsonObject {
            putJsonObject(RESIZE) {
                put(COLS, size.cols)
                put(ROWS, size.rows)
            }
        }.toString()
    }

    private companion object {
        const val READ_BUFFER_BYTES = 4096
        const val POLL_MILLIS = 100L
        const val CLOSE_WAIT_MILLIS = 2_000L
        const val DETACHED = "detached"
        const val RESIZE = "resize"
        const val COLS = "cols"
        const val ROWS = "rows"
    }
}
