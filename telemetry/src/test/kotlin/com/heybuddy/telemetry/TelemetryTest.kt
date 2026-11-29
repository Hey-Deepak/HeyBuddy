package com.heybuddy.telemetry

import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TelemetryTest {

    private val received = CopyOnWriteArrayList<Pair<String, String>>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/mp/collect") { exchange ->
            received += exchange.requestURI.query to exchange.requestBody.readBytes().decodeToString()
            exchange.sendResponseHeaders(NO_CONTENT, -1)
            exchange.close()
        }
        start()
    }
    private val collectUrl = "http://127.0.0.1:${server.address.port}/mp/collect"

    @AfterTest
    fun stopServer() {
        server.stop(0)
    }

    @Test
    fun `queued events go out in one batch with session fields`() {
        val client = Ga4Client(AnalyticsConfig("G-TEST", "secret"), clientId = "install-1", appVersion = "1.2.3", collectUrl = collectUrl)
        client.queue("app_open", emptyMap())
        client.queue("device_paired", mapOf("platform" to "android", "count" to 2))
        client.flush(timeoutMillis = 5_000)

        assertEquals(1, received.size)
        val (query, body) = received.single()
        assertEquals("measurement_id=G-TEST&api_secret=secret", query)
        val json = Json.parseToJsonElement(body).jsonObject
        assertEquals("install-1", json.getValue("client_id").jsonPrimitive.content)
        val events = json.getValue("events").jsonArray.map { it.jsonObject }
        assertEquals(listOf("app_open", "device_paired"), events.map { it.getValue("name").jsonPrimitive.content })
        val params = events[1].getValue("params").jsonObject
        assertEquals("android", params.getValue("platform").jsonPrimitive.content)
        assertEquals("2", params.getValue("count").jsonPrimitive.content)
        assertEquals("1.2.3", params.getValue("app_version").jsonPrimitive.content)
        assertTrue("session_id" in params && "engagement_time_msec" in params)
    }

    @Test
    fun `an unreachable endpoint never throws`() {
        val client = Ga4Client(AnalyticsConfig("G-TEST", "secret"), clientId = "x", appVersion = "1", collectUrl = "http://127.0.0.1:1/mp/collect")
        client.queue("app_open", emptyMap())
        client.flush(timeoutMillis = 5_000)
    }

    @Test
    fun `opting out or a build without IDs turns analytics off`() {
        assertNull(AnalyticsConfig.load(env = mapOf(AnalyticsConfig.OPT_OUT_ENV to "1")))
        assertNull(AnalyticsConfig.load(env = emptyMap(), resource = "/no/such/file.properties"))
    }

    @Test
    fun `the trail is written even when analytics is off`() {
        val lines = mutableListOf<String>()
        val analytics = Analytics(ga4 = null) { lines += it }
        analytics.event("cli_attach", mapOf("macs" to 1))
        analytics.breadcrumb("attach: picked a terminal")
        assertEquals(listOf("cli_attach {macs=1}", "attach: picked a terminal"), lines)
    }

    @Test
    fun `the client id is made once and kept`() {
        val dir = Files.createTempDirectory("ga4").toFile()
        val first = ClientId.load(dir)
        assertEquals(first, ClientId.load(dir))
    }

    @Test
    fun `the log rolls over past its cap`() {
        val dir = Files.createTempDirectory("log").toFile()
        val log = RollingLog(File(dir, "heybuddy.log"), maxBytes = 50)
        repeat(5) { log.write("line $it with some padding") }
        assertTrue(File(dir, "heybuddy.1.log").exists())
        assertTrue(File(dir, "heybuddy.log").length() < 200)
    }

    private companion object {
        const val NO_CONTENT = 204
    }
}
