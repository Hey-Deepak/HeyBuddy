package com.heybuddy.phone.feature.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.heybuddy.base.BaseViewModel
import com.heybuddy.base.execute
import com.heybuddy.base.taskStateOf
import com.heybuddy.phone.data.LinkedMacRepository
import com.heybuddy.phone.data.MacException
import com.heybuddy.phone.platform.Analytics
import com.heybuddy.phone.platform.DeviceInfo
import com.heybuddy.phone.platform.TerminalTicket
import com.heybuddy.phone.platform.TicketStatus
import com.heybuddy.phone.platform.UsageEvents
import com.heybuddy.shared.api.TerminalCloseReasons
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

class TerminalViewModel(
    private val repository: LinkedMacRepository,
    private val deviceInfo: DeviceInfo,
    private val analytics: Analytics
) : BaseViewModel() {

    val page = taskStateOf<String>()

    // Typed into the session by the web view, in order; keys pressed during a rebuild wait instead of dropping.
    private val inputChannel = Channel<String>(Channel.BUFFERED)
    val input: Flow<String> = inputChannel.receiveAsFlow()

    var folder by mutableStateOf("")
        private set

    var ctrlArmed by mutableStateOf(false)
        private set

    var reconnecting by mutableStateOf(false)
        private set

    var endedReason by mutableStateOf<String?>(null)
        private set

    // A new attempt rebuilds the web view, which opens a fresh socket.
    var attempt by mutableIntStateOf(0)
        private set

    var phoneRemoved by mutableStateOf(false)
        private set

    private var terminalId = ""

    // One terminal_end per session on screen, and one mac_unreachable per screen.
    private var endReported = false
    private var unreachableReported = false

    fun start(id: String, folder: String) {
        if (terminalId == id) return
        terminalId = id
        this.folder = folder
        analytics.event(UsageEvents.TERMINAL_OPEN)
        loadPage()
    }

    fun loadPage() {
        execute(page) {
            TerminalPage.html(repository.socketUrl(terminalId), deviceInfo.isDebugBuild)
        }
    }

    /** The page asks before every connect; a 401 means this phone was removed, so the screen leaves. */
    suspend fun ticket(): TerminalTicket {
        return try {
            val ticket = repository.ticket(terminalId)
            TerminalTicket(status = TicketStatus.Ok, ticket = ticket, socketUrl = repository.socketUrl(terminalId))
        } catch (e: MacException.PhoneRemoved) {
            phoneRemoved = true
            TerminalTicket(status = TicketStatus.Forbidden)
        } catch (e: MacException.NotFound) {
            TerminalTicket(status = TicketStatus.NotFound)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (e is MacException.Unreachable) reportUnreachable() else analytics.recordError(e, where = "terminal_ticket")
            TerminalTicket(status = TicketStatus.Error)
        }
    }

    fun sendKey(key: TerminalKey) {
        inputChannel.trySend(key.bytes)
    }

    fun toggleCtrl() {
        ctrlArmed = !ctrlArmed
    }

    fun onCtrlTyped(typed: String) {
        ctrlArmed = false
        inputChannel.trySend(typed.singleOrNull()?.let(::ctrlChord) ?: typed)
    }

    fun onReconnecting(active: Boolean) {
        if (active && !reconnecting) analytics.event(UsageEvents.RECONNECT, mapOf("trigger" to "auto"))
        reconnecting = active
    }

    fun onEnded(reason: String) {
        reportEnd(endReasonKind(reason))
        reconnecting = false
        if (reason == TerminalCloseReasons.PHONE_REMOVED) phoneRemoved = true else endedReason = reason
    }

    fun reconnect() {
        analytics.event(UsageEvents.RECONNECT, mapOf("trigger" to "user"))
        endReported = false
        endedReason = null
        reconnecting = false
        ctrlArmed = false
        attempt++
    }

    override fun onCleared() {
        super.onCleared()
        reportEnd("left")
    }

    private fun reportEnd(kind: String) {
        if (endReported || terminalId.isEmpty()) return
        endReported = true
        analytics.event(UsageEvents.TERMINAL_END, mapOf("reason" to kind))
    }

    private fun reportUnreachable() {
        if (unreachableReported) return
        unreachableReported = true
        analytics.event(UsageEvents.MAC_UNREACHABLE, mapOf("where" to "terminal"))
    }

    // The page's close reasons are fixed words; anything else is reported as "lost".
    private fun endReasonKind(reason: String): String {
        return when (reason) {
            TerminalCloseReasons.TERMINAL_ENDED -> "terminal_ended"
            TerminalCloseReasons.UNKNOWN_TERMINAL -> "unknown_terminal"
            TerminalCloseReasons.FORBIDDEN -> "forbidden"
            TerminalCloseReasons.PHONE_REMOVED -> "phone_removed"
            else -> "lost"
        }
    }
}
