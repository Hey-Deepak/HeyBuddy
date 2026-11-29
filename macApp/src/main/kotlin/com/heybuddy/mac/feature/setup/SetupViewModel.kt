package com.heybuddy.mac.feature.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.heybuddy.base.BaseViewModel
import com.heybuddy.base.execute
import com.heybuddy.base.readableMessage
import com.heybuddy.base.ui.comp.Status
import com.heybuddy.mac.data.AppErrors
import com.heybuddy.mac.data.AppSettings
import com.heybuddy.mac.domain.model.CheckRow
import com.heybuddy.server.setup.CheckId
import com.heybuddy.server.setup.CheckResult
import com.heybuddy.server.setup.SetupCheck
import com.heybuddy.server.setup.SetupChecks
import com.heybuddy.server.setup.SetupFix
import com.heybuddy.telemetry.Analytics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SetupViewModel(
    private val checks: SetupChecks,
    private val settings: AppSettings,
    private val analytics: Analytics
) : BaseViewModel() {

    var rows by mutableStateOf(checks.all.associate { it.id to CheckRow.checking(it) })
    var withoutTailscale by mutableStateOf(settings.read().withoutTailscale)
    var settingUp by mutableStateOf(false)

    /** Every required check passes; the screen says so briefly, then [ready] moves on. */
    var allSet by mutableStateOf(false)
    var ready by mutableStateOf(false)

    private var started = false

    fun start() {
        if (started) return
        started = true
        if (withoutTailscale) setRow(skippedTailscale())
        execute(showLoader = false) {
            coroutineScope {
                checks.all.filterNot { skipped(it) }.forEach { check -> launch { recheck(check) } }
            }
            finishIfReady()
        }
    }

    /** Tailscale needs the user, so it goes first; the rest get ready beside it. */
    fun setUpThisMac() {
        if (settingUp) return
        settingUp = true
        execute(showLoader = false) {
            try {
                coroutineScope {
                    if (!withoutTailscale) launch { fixIfAutomatic(checks.tailscale) }
                    launch { checks.all.filterNot { it.id == CheckId.Tailscale }.forEach { fixIfAutomatic(it) } }
                }
            } finally {
                settingUp = false
            }
            finishIfReady()
        }
    }

    fun onRowAction(row: CheckRow) {
        if (row.id == CheckId.Tailscale && withoutTailscale) {
            useTailscale()
            return
        }
        val check = checks.all.first { it.id == row.id }
        val fix = row.fix
        execute(showLoader = false) {
            if (fix == null) recheck(check) else runFix(check, fix)
            finishIfReady()
        }
    }

    fun continueWithoutTailscale() {
        settings.update { it.copy(withoutTailscale = true) }
        withoutTailscale = true
        setRow(skippedTailscale())
        execute(showLoader = false) { finishIfReady() }
    }

    private fun useTailscale() {
        settings.update { it.copy(withoutTailscale = false) }
        withoutTailscale = false
        execute(showLoader = false) { recheck(checks.tailscale) }
    }

    private suspend fun fixIfAutomatic(check: SetupCheck) {
        val result = check.check()
        reportStep(check, result)
        setRow(CheckRow.from(check, result))
        val fix = result.fix
        if (!result.passes && fix != null && fix.automatic) runFix(check, fix)
    }

    private suspend fun runFix(check: SetupCheck, fix: SetupFix) {
        val working = CheckRow(id = check.id, title = check.title, status = Status.Working, detail = "Starting…", passes = false)
        setRow(working)
        try {
            fix.run { line -> setRow(working.copy(detail = line)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppErrors.report(analytics, e, where = "setup_fix_${check.id.name.lowercase()}")
            // The fix's own words, with a button to run it again.
            setRow(working.copy(status = Status.Failed, detail = readableMessage(e), fix = fix, actionLabel = CheckRow.TRY_AGAIN))
            return
        }
        recheck(check)
    }

    private suspend fun recheck(check: SetupCheck) {
        setRow(CheckRow.checking(check))
        val result = check.check()
        reportStep(check, result)
        setRow(CheckRow.from(check, result))
    }

    private fun reportStep(check: SetupCheck, result: CheckResult) {
        analytics.event("setup_step", mapOf("check" to check.id.name.lowercase(), "status" to result.state.name.lowercase()))
    }

    private suspend fun finishIfReady() {
        val passing = checks.all.all { skipped(it) || rows[it.id]?.passes == true }
        if (!passing || allSet) return
        settings.update { it.copy(setupCompleted = true) }
        analytics.event("setup_done", mapOf("without_tailscale" to withoutTailscale.toString()))
        allSet = true
        delay(SHOW_READY_MILLIS)
        ready = true
    }

    private fun skipped(check: SetupCheck) = check.id == CheckId.Tailscale && withoutTailscale

    private fun skippedTailscale() = CheckRow(
        id = CheckId.Tailscale,
        title = checks.tailscale.title,
        status = Status.NotYet,
        detail = "Skipped. Your phone connects over its hotspot or a USB cable.",
        passes = false,
        actionLabel = "Use Tailscale"
    )

    // Checks finish on several threads at once.
    @Synchronized
    private fun setRow(row: CheckRow) {
        rows = rows + (row.id to row)
    }

    private companion object {
        const val SHOW_READY_MILLIS = 1_500L
    }
}
