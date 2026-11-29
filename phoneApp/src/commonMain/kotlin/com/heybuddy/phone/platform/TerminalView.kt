package com.heybuddy.phone.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonPrimitive

/** The page's ticket answer; [wire] is what `terminal.html` compares against. */
enum class TicketStatus(val wire: String) {
    Ok("ok"),
    NotFound("notfound"),
    Forbidden("forbidden"),
    Error("error")
}

/** A one-time ticket plus the socket address to use it on, which follows the Mac's current good address. */
data class TerminalTicket(
    val status: TicketStatus,
    val ticket: String = "",
    val socketUrl: String = ""
) {

    /** The `heyTerm.ticketResult(...)` call that hands this answer to the page. */
    fun toScript(requestId: Int): String {
        val arguments = listOf(status.wire, ticket, socketUrl).joinToString(",") { jsString(it) }
        return "window.heyTerm&&heyTerm.ticketResult($requestId,$arguments)"
    }
}

/** A JS string literal; `<` is escaped so the text can never close a script tag. */
fun jsString(text: String): String = JsonPrimitive(text).toString().replace("<", "\\u003c")

/** The live xterm [page]: types [pendingInput], asks [onTicketRequest] before each connect, and while [ctrlArmed]
 *  hands the next key to [onCtrlTyped]. [onEnded] is for final closes only; other drops reconnect by themselves. */
@Composable
expect fun TerminalView(
    modifier: Modifier = Modifier,
    page: String,
    pendingInput: Flow<String>,
    ctrlArmed: Boolean,
    onTicketRequest: suspend () -> TerminalTicket,
    onCtrlTyped: (String) -> Unit,
    onReconnecting: (Boolean) -> Unit,
    onEnded: (String) -> Unit
)
