package com.heybuddy.server.usb

import com.heybuddy.server.process.Executables
import com.heybuddy.server.process.ProcessRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** An Android phone on a USB cable (or an emulator) that can reach this Mac as 127.0.0.1. */
data class UsbPhone(
    val serial: String,
    val name: String
)

/** A line of `adb devices -l`. */
data class AdbDevice(
    val serial: String,
    val state: String,
    val model: String?,
    val onUsb: Boolean
) {
    val authorized get() = state == AUTHORIZED

    /** Only a cable or an emulator: never wireless debugging, which may be someone else's phone on the network. */
    val eligible get() = authorized && (onUsb || serial.startsWith(EMULATOR_PREFIX))

    companion object {
        const val AUTHORIZED = "device"
        const val EMULATOR_PREFIX = "emulator-"
    }
}

/**
 * Lets Android phones on a cable reach this Mac as 127.0.0.1: every few seconds it lists devices and runs
 * `adb reverse tcp:<port> tcp:<port>` once for each new one. Runs beside the server, never in its startup path.
 */
class UsbBridge(
    private val processRunner: ProcessRunner,
    private val adbPath: () -> String? = ::findAdb
) {

    private val state = MutableStateFlow<List<UsbPhone>>(emptyList())
    val phones: StateFlow<List<UsbPhone>> = state.asStateFlow()

    private val adbFound = MutableStateFlow(false)
    val available: StateFlow<Boolean> = adbFound.asStateFlow()

    private val reversed = mutableSetOf<String>()

    fun start(scope: CoroutineScope, port: Int): Job = scope.launch(Dispatchers.IO) {
        while (isActive) {
            poll(port)
            delay(POLL_MILLIS)
        }
    }

    fun poll(port: Int) {
        val adb = adbPath()
        adbFound.value = adb != null
        if (adb == null) {
            state.value = emptyList()
            return
        }
        val listing = processRunner.run(command = listOf(adb, "devices", "-l"), timeoutMillis = LIST_TIMEOUT_MILLIS)
        if (!listing.ok) return

        val eligible = parseDevices(listing.output).filter { it.eligible }
        reversed.retainAll(eligible.map { it.serial }.toSet())
        for (device in eligible) {
            if (device.serial in reversed) continue
            val forward = "tcp:$port"
            val result = processRunner.run(command = listOf(adb, "-s", device.serial, "reverse", forward, forward), timeoutMillis = REVERSE_TIMEOUT_MILLIS)
            if (result.ok) reversed.add(device.serial)
        }
        state.value = eligible
            .filter { it.serial in reversed }
            .map { UsbPhone(serial = it.serial, name = it.model?.replace('_', ' ') ?: it.serial) }
    }

    companion object {
        private const val POLL_MILLIS = 5_000L
        // The first call may start adb's own server, which takes a moment.
        private const val LIST_TIMEOUT_MILLIS = 10_000L
        private const val REVERSE_TIMEOUT_MILLIS = 5_000L
        private const val MODEL_PREFIX = "model:"
        private const val USB_PREFIX = "usb:"
        private const val HEADER = "List of devices attached"

        fun parseDevices(output: String): List<AdbDevice> {
            return output.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith(HEADER) && !it.startsWith("*") }
                .mapNotNull { line ->
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size < 2) return@mapNotNull null
                    AdbDevice(
                        serial = parts[0],
                        state = parts[1],
                        model = parts.firstOrNull { it.startsWith(MODEL_PREFIX) }?.removePrefix(MODEL_PREFIX),
                        onUsb = parts.any { it.startsWith(USB_PREFIX) }
                    )
                }
        }

        fun findAdb(): String? {
            val sdk = System.getenv("ANDROID_HOME")?.takeIf { it.isNotBlank() }
            val candidates = listOfNotNull(
                sdk?.let { "$it/platform-tools/adb" },
                "${System.getProperty("user.home")}/Library/Android/sdk/platform-tools/adb",
                "/opt/homebrew/bin/adb",
                "/usr/local/bin/adb"
            )
            return Executables.find(name = "adb", candidates = candidates)?.takeIf { File(it).canExecute() }
        }
    }
}
