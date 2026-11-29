package com.heybuddy.telemetry

import java.io.File

/**
 * Usage events for the Mac app and the CLI, plus a local trail of each step so a log can show the path.
 * [ga4] is null when analytics is off; the trail is written either way and never leaves the machine.
 */
class Analytics(
    private val ga4: Ga4Client?,
    private val trail: (String) -> Unit
) {

    /** [params] carry kinds and counts only: never codes, keys, addresses, names, folders or terminal text. */
    fun event(name: String, params: Map<String, Any> = emptyMap()) {
        trail(if (params.isEmpty()) name else "$name $params")
        ga4?.queue(name, params)
    }

    fun breadcrumb(line: String) {
        trail(line)
    }

    fun flush(timeoutMillis: Long) {
        ga4?.flush(timeoutMillis)
    }

    companion object {
        val Off = Analytics(ga4 = null) {}

        /** GA4 when this build has IDs and the user hasn't opted out; [dataDir] keeps the install's random id. */
        fun create(dataDir: File, appVersion: String, trail: (String) -> Unit): Analytics {
            val config = AnalyticsConfig.load() ?: return Analytics(ga4 = null, trail = trail)
            return Analytics(ga4 = Ga4Client(config, ClientId.load(dataDir), appVersion), trail = trail)
        }
    }
}
