package com.heybuddy.telemetry

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * GA4 Measurement Protocol, batched on one daemon thread. [queue] never blocks the caller;
 * a send that fails is dropped, since usage numbers are best effort.
 */
class Ga4Client(
    private val config: AnalyticsConfig,
    private val clientId: String,
    private val appVersion: String,
    private val collectUrl: String = COLLECT_URL
) {

    private val pending = ConcurrentLinkedQueue<JsonObject>()
    private val sessionId = System.currentTimeMillis() / MILLIS_PER_SECOND
    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, THREAD_NAME).apply { isDaemon = true }
    }

    init {
        worker.scheduleWithFixedDelay(::sendPending, SEND_EVERY_SECONDS, SEND_EVERY_SECONDS, TimeUnit.SECONDS)
    }

    fun queue(name: String, params: Map<String, Any>) {
        if (pending.size >= MAX_PENDING) return
        pending.add(eventJson(name, params))
    }

    /** Sends what is queued, waiting at most [timeoutMillis]: for an app or command about to exit. */
    fun flush(timeoutMillis: Long) {
        runCatching { worker.submit(::sendPending).get(timeoutMillis, TimeUnit.MILLISECONDS) }
    }

    /** Google's validation answer for one event; the debug endpoint records nothing. */
    fun validate(name: String, params: Map<String, Any>): String {
        return post(DEBUG_URL, body(listOf(eventJson(name, params)))).second
    }

    /** Sends one event now and returns the HTTP status (dev check only). */
    fun sendNow(name: String, params: Map<String, Any>): Int {
        return post(collectUrl, body(listOf(eventJson(name, params)))).first
    }

    private fun sendPending() {
        while (true) {
            val batch = generateSequence { pending.poll() }.take(MAX_BATCH).toList()
            if (batch.isEmpty()) return
            runCatching { post(collectUrl, body(batch)) }
        }
    }

    private fun eventJson(name: String, params: Map<String, Any>): JsonObject {
        return buildJsonObject {
            put("name", name)
            putJsonObject("params") {
                // Without these two GA4 counts no sessions or active users.
                put("session_id", sessionId)
                put("engagement_time_msec", ENGAGEMENT_MILLIS)
                put("app_version", appVersion)
                params.forEach { (key, value) ->
                    if (value is Number) put(key, value) else put(key, value.toString().take(MAX_VALUE_LENGTH))
                }
            }
        }
    }

    private fun body(events: List<JsonObject>): String {
        return buildJsonObject {
            put("client_id", clientId)
            putJsonArray("events") { events.forEach(::add) }
        }.toString()
    }

    private fun post(url: String, body: String): Pair<Int, String> {
        val query = "measurement_id=${encode(config.measurementId)}&api_secret=${encode(config.apiSecret)}"
        val connection = URI("$url?$query").toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toByteArray()) }
            val status = connection.responseCode
            val stream = if (status < HTTP_ERRORS) connection.inputStream else connection.errorStream
            return status to stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8)

    companion object {
        const val COLLECT_URL = "https://www.google-analytics.com/mp/collect"
        const val DEBUG_URL = "https://www.google-analytics.com/debug/mp/collect"

        private const val THREAD_NAME = "heybuddy-analytics"
        private const val SEND_EVERY_SECONDS = 10L
        private const val MILLIS_PER_SECOND = 1_000L
        private const val TIMEOUT_MILLIS = 5_000
        private const val HTTP_ERRORS = 400
        private const val ENGAGEMENT_MILLIS = 100

        // Measurement Protocol limits: 25 events a request, 100 characters a value.
        private const val MAX_BATCH = 25
        private const val MAX_VALUE_LENGTH = 100

        // Offline for a long time: old events are dropped instead of growing without end.
        private const val MAX_PENDING = 500
    }
}
