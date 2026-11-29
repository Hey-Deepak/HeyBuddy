package com.heybuddy.telemetry

import java.util.UUID

private const val SEND_ONE_REAL_EVENT = "app_open"

/** `./gradlew :telemetry:checkAnalytics`: every Mac and CLI event through GA4's validator, then one real event. */
fun main() {
    val config = AnalyticsConfig.load()
    if (config == null) {
        println("Analytics is off: no GA4 IDs in local.properties, or HEYBUDDY_NO_ANALYTICS=1.")
        return
    }
    val client = Ga4Client(config, clientId = "check-${UUID.randomUUID()}", appVersion = "check")
    val samples = listOf<Pair<String, Map<String, Any>>>(
        "app_open" to emptyMap(),
        "setup_step" to mapOf("check" to "tailscale", "status" to "ready"),
        "setup_done" to mapOf("without_tailscale" to "false"),
        "pair_screen" to emptyMap(),
        "device_paired" to mapOf("platform" to "android"),
        "device_removed" to mapOf("platform" to "ios"),
        "terminal_attached" to mapOf("platform" to "mac"),
        "app_error" to mapOf("error_type" to "IOException", "where" to "setup_fix"),
        "cli_link" to emptyMap(),
        "cli_attach" to mapOf("macs" to 1),
        "cli_detach" to mapOf("end" to "detached"),
        "cli_error" to mapOf("error_type" to "UnreachableException", "command" to "attach")
    )
    samples.forEach { (name, params) ->
        println("$name -> ${client.validate(name, params).replace(Regex("\\s+"), " ")}")
    }
    println("real $SEND_ONE_REAL_EVENT -> HTTP ${client.sendNow(SEND_ONE_REAL_EVENT, mapOf("source" to "check"))}")
}
