package com.heybuddy.phone.platform

import platform.Foundation.NSURL
import platform.UIKit.UIApplication

/** iOS apps can't see other apps or VPN state, so the check is skipped and a failed connect explains instead. */
actual class TailscaleStatus {

    actual fun check() = TailscaleState.Unknown

    actual fun openStore() {
        val url = NSURL.URLWithString(APP_STORE_URL) ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
    }

    actual fun openApp() = openStore()

    companion object {
        private const val APP_STORE_URL = "https://apps.apple.com/app/tailscale/id1470499037"
    }
}
