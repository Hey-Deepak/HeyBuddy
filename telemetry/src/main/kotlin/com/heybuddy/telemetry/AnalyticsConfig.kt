package com.heybuddy.telemetry

import java.util.Properties

/** GA4 Measurement Protocol IDs, written into the jar at build time from the git-ignored local.properties. */
data class AnalyticsConfig(
    val measurementId: String,
    val apiSecret: String
) {

    companion object {
        const val OPT_OUT_ENV = "HEYBUDDY_NO_ANALYTICS"
        private const val OPT_OUT_VALUE = "1"
        private const val RESOURCE = "/heybuddy/analytics.properties"
        private const val KEY_MEASUREMENT_ID = "measurementId"
        private const val KEY_API_SECRET = "apiSecret"

        /** Null (analytics off) when the build had no IDs or the user set HEYBUDDY_NO_ANALYTICS=1. */
        fun load(env: Map<String, String> = System.getenv(), resource: String = RESOURCE): AnalyticsConfig? {
            if (env[OPT_OUT_ENV] == OPT_OUT_VALUE) return null
            val properties = Properties()
            AnalyticsConfig::class.java.getResourceAsStream(resource)?.use(properties::load) ?: return null
            val measurementId = properties.getProperty(KEY_MEASUREMENT_ID).orEmpty().trim()
            val apiSecret = properties.getProperty(KEY_API_SECRET).orEmpty().trim()
            if (measurementId.isEmpty() || apiSecret.isEmpty()) return null
            return AnalyticsConfig(measurementId, apiSecret)
        }
    }
}
