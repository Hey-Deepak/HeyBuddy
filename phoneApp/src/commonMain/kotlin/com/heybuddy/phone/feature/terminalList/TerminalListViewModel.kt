package com.heybuddy.phone.feature.terminalList

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.heybuddy.base.BaseViewModel
import com.heybuddy.base.execute
import com.heybuddy.base.readableMessage
import com.heybuddy.phone.data.LinkedMacRepository
import com.heybuddy.phone.data.MacException
import com.heybuddy.phone.platform.Analytics
import com.heybuddy.phone.platform.UsageEvents
import com.heybuddy.shared.api.TerminalSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

class TerminalListViewModel(
    private val repository: LinkedMacRepository,
    private val analytics: Analytics
) : BaseViewModel() {

    var macName by mutableStateOf("")
        private set

    // Null until the first answer, so the list doesn't flash "No terminals yet".
    var terminals by mutableStateOf<List<TerminalSession>?>(null)
        private set

    // Why the list may be stale: the Mac is out of reach, or it answered with an error.
    var problem by mutableStateOf<String?>(null)
        private set

    var refreshing by mutableStateOf(false)
        private set

    var phoneRemoved by mutableStateOf(false)
        private set

    var forgotten by mutableStateOf(false)
        private set

    var nowEpochMs by mutableLongStateOf(0L)
        private set

    private var poller: Job? = null

    // The list refreshes every few seconds; each is reported once per visit, or once per outage.
    private var listReported = false
    private var unreachableReported = false

    fun start() {
        macName = repository.linkedMac()?.name.orEmpty()
    }

    fun startRefreshing() {
        listReported = false
        analytics.breadcrumb("terminals: shown")
        poller?.cancel()
        poller = viewModelScope.launch {
            while (isActive) {
                load()
                delay(REFRESH_MS)
            }
        }
    }

    fun stopRefreshing() {
        poller?.cancel()
    }

    fun refresh() {
        execute(showLoader = false) {
            refreshing = true
            load()
            refreshing = false
        }
    }

    fun forgetMac() {
        execute {
            // The Mac may be out of reach; this phone forgets it anyway and says so.
            val told = runCatching { repository.unpair() }.isSuccess
            repository.forget()
            analytics.event(UsageEvents.FORGET_MAC, mapOf("mac_told" to told.toString()))
            if (!told) showToast("Forgot $macName here. Remove this phone on the Mac too")
            forgotten = true
        }
    }

    private suspend fun load() {
        try {
            val loaded = repository.terminals().sortedByDescending { it.startedAtEpochMs }
            if (!listReported) {
                listReported = true
                analytics.event(UsageEvents.TERMINALS_LIST, mapOf("count" to UsageEvents.countBucket(loaded.size)))
            }
            terminals = loaded
            unreachableReported = false
            problem = null
        } catch (e: MacException.PhoneRemoved) {
            phoneRemoved = true
            stopRefreshing()
        } catch (e: MacException.Unreachable) {
            if (!unreachableReported) {
                unreachableReported = true
                analytics.event(UsageEvents.MAC_UNREACHABLE, mapOf("where" to "terminals"))
            }
            problem = "Can't reach $macName. Is Tailscale on, or the cable/hotspot connected?"
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (e !is MacException) analytics.recordError(e, where = "terminals_load")
            problem = readableMessage(e)
        }
        nowEpochMs = currentEpochMs()
    }

    @OptIn(ExperimentalTime::class)
    private fun currentEpochMs() = Clock.System.now().toEpochMilliseconds()

    companion object {
        private const val REFRESH_MS = 3_000L
    }
}
