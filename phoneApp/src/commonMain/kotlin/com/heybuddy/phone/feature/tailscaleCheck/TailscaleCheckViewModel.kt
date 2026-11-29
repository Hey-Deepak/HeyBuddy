package com.heybuddy.phone.feature.tailscaleCheck

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.heybuddy.base.BaseViewModel
import com.heybuddy.phone.platform.Analytics
import com.heybuddy.phone.platform.TailscaleState
import com.heybuddy.phone.platform.TailscaleStatus
import com.heybuddy.phone.platform.UsageEvents

class TailscaleCheckViewModel(
    private val tailscaleStatus: TailscaleStatus,
    private val analytics: Analytics
) : BaseViewModel() {

    // Null until the first check, which shows "Getting this phone ready".
    var state by mutableStateOf<TailscaleState?>(null)
        private set

    var skipped by mutableStateOf(false)
        private set

    fun check() {
        val checked = tailscaleStatus.check()
        // Checked again on every return to the app; only a change is reported.
        if (checked != state) analytics.event(UsageEvents.TAILSCALE_CHECK, mapOf("result" to checked.name.lowercase()))
        state = checked
    }

    fun getTailscale() {
        if (state == TailscaleState.Missing) tailscaleStatus.openStore() else tailscaleStatus.openApp()
    }

    fun skip() {
        skipped = true
    }
}
