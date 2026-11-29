package com.heybuddy.mac.data

import com.heybuddy.server.HeyBuddyServer
import com.heybuddy.telemetry.Analytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Usage events from the server's own changes, for as long as the app runs (the window may be closed). */
class ServerUsage(
    private val server: HeyBuddyServer,
    private val analytics: Analytics
) {

    fun start(scope: CoroutineScope) {
        scope.launch {
            server.paired.collect { device ->
                analytics.event("device_paired", mapOf("platform" to device.platform.name.lowercase()))
            }
        }
        scope.launch {
            var attached = emptySet<String>()
            server.devicesInTerminal.collect { now ->
                (now - attached).forEach { id -> analytics.event("terminal_attached", mapOf("platform" to platformOf(id))) }
                attached = now
            }
        }
        scope.launch {
            server.status.collect { status ->
                // The failure text can hold paths; only its kind leaves the Mac.
                if (status is HeyBuddyServer.Status.Failed) AppErrors.report(analytics, type = "ServerStartFailed", where = "server")
            }
        }
    }

    private fun platformOf(deviceId: String): String {
        return server.devices.value.firstOrNull { it.id == deviceId }?.platform?.name?.lowercase() ?: "unknown"
    }
}

/** `app_error` with the error's kind and where it happened; never its message, which can name paths. */
object AppErrors {

    fun report(analytics: Analytics, type: String, where: String) {
        analytics.event("app_error", mapOf("error_type" to type, "where" to where))
    }

    fun report(analytics: Analytics, error: Throwable, where: String) {
        report(analytics, type = error::class.simpleName ?: "Unknown", where = where)
    }
}
