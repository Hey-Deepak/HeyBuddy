package com.heybuddy.phone.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri

actual class TailscaleStatus(private val context: Context) {

    actual fun check(): TailscaleState {
        if (!isInstalled()) return TailscaleState.Missing
        return if (isVpnUp()) TailscaleState.On else TailscaleState.Off
    }

    actual fun openStore() {
        try {
            open(Intent(Intent.ACTION_VIEW, Uri.parse(MARKET_URL)))
        } catch (e: ActivityNotFoundException) {
            // No Play Store (some emulators): the web page still installs it.
            open(Intent(Intent.ACTION_VIEW, Uri.parse(WEB_URL)))
        }
    }

    actual fun openApp() {
        val launch = context.packageManager.getLaunchIntentForPackage(PACKAGE) ?: return openStore()
        open(launch)
    }

    private fun open(intent: Intent) {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun isInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo(PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    // Any VPN counts: Android doesn't say which app owns it, and Tailscale is the one we asked for.
    @Suppress("DEPRECATION")
    private fun isVpnUp(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return connectivity.allNetworks.any { network ->
            connectivity.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }

    companion object {
        private const val PACKAGE = "com.tailscale.ipn"
        private const val MARKET_URL = "market://details?id=$PACKAGE"
        private const val WEB_URL = "https://play.google.com/store/apps/details?id=$PACKAGE"
    }
}
