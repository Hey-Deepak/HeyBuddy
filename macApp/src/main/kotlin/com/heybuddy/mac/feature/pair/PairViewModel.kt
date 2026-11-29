package com.heybuddy.mac.feature.pair

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.heybuddy.base.BaseViewModel
import com.heybuddy.base.execute
import com.heybuddy.base.readableMessage
import com.heybuddy.base.ui.comp.Status
import com.heybuddy.mac.data.AppErrors
import com.heybuddy.mac.data.AppSettings
import com.heybuddy.mac.domain.model.CheckRow
import com.heybuddy.server.HeyBuddyServer
import com.heybuddy.server.devices.PairedDevice
import com.heybuddy.server.setup.CheckId
import com.heybuddy.server.setup.SetupCheck
import com.heybuddy.server.setup.SetupChecks
import com.heybuddy.server.usb.UsbPhone
import com.heybuddy.telemetry.Analytics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PairViewModel(
    private val server: HeyBuddyServer,
    private val checks: SetupChecks,
    private val settings: AppSettings,
    private val analytics: Analytics,
    private val clock: () -> Long = System::currentTimeMillis
) : BaseViewModel() {

    var serverStatus by mutableStateOf<HeyBuddyServer.Status>(HeyBuddyServer.Status.Starting)
    var code by mutableStateOf("")
    var link by mutableStateOf("")
    var expiresAt by mutableStateOf(0L)
    var burned by mutableStateOf(false)
    var now by mutableStateOf(clock())
    var copied by mutableStateOf(false)

    var phones by mutableStateOf(listOf<PairedDevice>())
    var phonesInTerminal by mutableStateOf(setOf<String>())
    var usbPhones by mutableStateOf(listOf<UsbPhone>())
    var usbAvailable by mutableStateOf(false)
    var phoneToRemove by mutableStateOf<PairedDevice?>(null)

    var withoutTailscale by mutableStateOf(settings.read().withoutTailscale)
    var tailscale by mutableStateOf<CheckRow?>(null)

    /** Checks that broke since setup; each shows once, with its fix, above everything else. */
    var broken by mutableStateOf(listOf<CheckRow>())
    var fixing by mutableStateOf<CheckId?>(null)

    private var started = false
    private var copiedReset: Job? = null

    val secondsLeft get() = ((expiresAt - now) / MILLIS_PER_SECOND).coerceAtLeast(0)

    /** A terminal open, or a keyed call in the last minute (the phone's list refreshes every few seconds). */
    fun isConnected(device: PairedDevice): Boolean {
        return device.id in phonesInTerminal || now - device.lastSeenEpochMs < CONNECTED_WINDOW_MILLIS
    }

    fun start() {
        if (started) return
        started = true
        analytics.event("pair_screen")
        viewModelScope.launch { server.status.collect { serverStatus = it } }
        viewModelScope.launch {
            server.pairing.collect { active ->
                code = active?.text.orEmpty()
                link = active?.link?.toUri().orEmpty()
                expiresAt = active?.expiresAtEpochMs ?: 0L
                burned = active?.burned == true
            }
        }
        viewModelScope.launch { server.devices.collect { phones = it.sortedByDescending(PairedDevice::pairedAtEpochMs) } }
        viewModelScope.launch { server.devicesInTerminal.collect { phonesInTerminal = it } }
        viewModelScope.launch { server.usbPhones.collect { usbPhones = it } }
        viewModelScope.launch { server.usbAvailable.collect { usbAvailable = it } }
        viewModelScope.launch { server.paired.collect { showToast("${it.name} is linked to this Mac") } }
        viewModelScope.launch {
            while (isActive) {
                now = clock()
                delay(MILLIS_PER_SECOND)
            }
        }
        // Quietly re-check every 30 s; only what broke shows up.
        execute(showLoader = false) {
            while (isActive) {
                if (fixing == null) recheckAll()
                delay(RECHECK_MILLIS)
            }
        }
    }

    fun copyCode(onCopy: (String) -> Unit) {
        if (code.isEmpty()) return
        onCopy(code)
        copied = true
        copiedReset?.cancel()
        copiedReset = viewModelScope.launch {
            delay(COPIED_MILLIS)
            copied = false
        }
    }

    fun newCode() {
        server.newCode()
    }

    fun askToRemove(device: PairedDevice) {
        phoneToRemove = device
    }

    fun cancelRemove() {
        phoneToRemove = null
    }

    fun confirmRemove() {
        val device = phoneToRemove ?: return
        phoneToRemove = null
        server.removeDevice(device.id)
        analytics.event("device_removed", mapOf("platform" to device.platform.name.lowercase()))
        showToast("${device.name} was removed. It needs a new code to connect again.")
    }

    fun useTailscale() {
        settings.update { it.copy(withoutTailscale = false) }
        withoutTailscale = false
        val check = checks.tailscale
        tailscale = CheckRow.checking(check)
        execute(showLoader = false) { show(CheckRow.from(check, check.check())) }
    }

    fun onRowAction(row: CheckRow) {
        val check = checks.all.first { it.id == row.id }
        val fix = row.fix
        fixing = row.id
        execute(showLoader = false) {
            try {
                if (fix != null) {
                    val working = row.copy(status = Status.Working, detail = "Starting…", actionLabel = null)
                    show(working)
                    fix.run { line -> show(working.copy(detail = line)) }
                }
                show(CheckRow.from(check, check.check()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppErrors.report(analytics, e, where = "pair_fix_${row.id.name.lowercase()}")
                show(row.copy(status = Status.Failed, detail = readableMessage(e), actionLabel = CheckRow.TRY_AGAIN))
            } finally {
                fixing = null
            }
        }
    }

    private suspend fun recheckAll() {
        checks.all.forEach { check: SetupCheck ->
            if (check.id == CheckId.Tailscale && withoutTailscale) {
                tailscale = null
            } else {
                show(CheckRow.from(check, check.check()))
            }
        }
    }

    // Tailscale has its own row; anything else shows only while it fails.
    @Synchronized
    private fun show(row: CheckRow) {
        if (row.id == CheckId.Tailscale) {
            tailscale = row
            return
        }
        val others = broken.filterNot { it.id == row.id }
        // After setup, anything missing is something that broke: amber, not "not yet".
        val shown = if (row.status == Status.NotYet) row.copy(status = Status.NeedsUser) else row
        broken = if (row.passes) others else (others + shown).sortedBy { it.id.ordinal }
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1_000L
        const val RECHECK_MILLIS = 30_000L
        const val COPIED_MILLIS = 2_000L
        const val CONNECTED_WINDOW_MILLIS = 60_000L
    }
}
