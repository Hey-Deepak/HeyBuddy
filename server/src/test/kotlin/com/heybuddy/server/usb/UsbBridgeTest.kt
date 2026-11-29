package com.heybuddy.server.usb

import com.heybuddy.server.process.ProcessResult
import com.heybuddy.server.process.ProcessRunner
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UsbBridgeTest {

    private val listing = """
        * daemon started successfully
        List of devices attached
        R5CT1234ABC            device usb:1-1 product:o1s model:SM_G991B device:o1s transport_id:3
        emulator-5554          device product:sdk_gphone64_arm64 model:sdk_gphone64_arm64 device:emu64a transport_id:1
        192.168.1.5:41234      device product:x model:Pixel_8 device:shiba transport_id:7
        adb-5081a37b-tailnet._adb._tcp device product:y model:CPH2613 device:op transport_id:9
        ZY22ABCDEF             unauthorized usb:1-2 transport_id:4
        0123456789             offline transport_id:5

    """.trimIndent()

    @Test
    fun parsesSerialStateModelAndCable() {
        val devices = UsbBridge.parseDevices(listing)

        assertEquals(
            listOf("R5CT1234ABC", "emulator-5554", "192.168.1.5:41234", "adb-5081a37b-tailnet._adb._tcp", "ZY22ABCDEF", "0123456789"),
            devices.map { it.serial }
        )
        assertEquals(listOf(true, true, true, true, false, false), devices.map { it.authorized })
        assertEquals(listOf(true, false, false, false, true, false), devices.map { it.onUsb })
        assertEquals("SM_G991B", devices.first().model)
    }

    @Test
    fun reversesOnlyCablePhonesAndEmulatorsOnce() {
        val runner = FakeAdb(listing)
        val bridge = UsbBridge(processRunner = runner, adbPath = { "/fake/adb" })

        bridge.poll(port = 7337)
        bridge.poll(port = 7337)

        val reverses = runner.commands.filter { "reverse" in it }
        assertEquals(listOf("R5CT1234ABC", "emulator-5554"), reverses.map { it[2] })
        assertTrue(reverses.all { it.takeLast(2) == listOf("tcp:7337", "tcp:7337") })
        assertEquals(listOf("SM G991B", "sdk gphone64 arm64"), bridge.phones.value.map { it.name })
    }

    @Test
    fun hasNothingToDoWithoutAdb() {
        val bridge = UsbBridge(processRunner = FakeAdb(listing), adbPath = { null })

        bridge.poll(port = 7337)

        assertTrue(bridge.phones.value.isEmpty())
        assertEquals(false, bridge.available.value)
    }

    private class FakeAdb(private val listing: String) : ProcessRunner() {
        val commands = mutableListOf<List<String>>()

        override fun run(command: List<String>, timeoutMillis: Long, environment: Map<String, String>, workingDir: File?): ProcessResult {
            commands.add(command)
            return if ("devices" in command) ProcessResult(exitCode = 0, output = listing) else ProcessResult(exitCode = 0, output = "")
        }
    }
}
