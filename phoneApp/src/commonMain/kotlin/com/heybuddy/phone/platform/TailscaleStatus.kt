package com.heybuddy.phone.platform

enum class TailscaleState { Missing, Off, On, Unknown }

/** Android can see whether Tailscale is installed and its VPN is up; iOS can't see other apps, so it says [TailscaleState.Unknown]. */
expect class TailscaleStatus {
    fun check(): TailscaleState
    fun openStore()
    fun openApp()
}
