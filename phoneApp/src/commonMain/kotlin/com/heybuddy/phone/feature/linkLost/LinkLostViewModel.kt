package com.heybuddy.phone.feature.linkLost

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.heybuddy.base.BaseViewModel
import com.heybuddy.phone.data.LinkedMacRepository
import com.heybuddy.phone.platform.Analytics
import com.heybuddy.phone.platform.UsageEvents

class LinkLostViewModel(
    private val repository: LinkedMacRepository,
    private val analytics: Analytics
) : BaseViewModel() {

    var macName by mutableStateOf("")
        private set

    var cleared by mutableStateOf(false)
        private set

    private var reported = false

    // Every way a removal is found (list, terminal, ticket) lands here, so it is counted once.
    fun start() {
        if (!reported) {
            reported = true
            analytics.event(UsageEvents.PHONE_REMOVED)
        }
        macName = repository.linkedMac()?.name.orEmpty().ifBlank { "your Mac" }
    }

    fun linkAgain() {
        repository.forget()
        cleared = true
    }
}
