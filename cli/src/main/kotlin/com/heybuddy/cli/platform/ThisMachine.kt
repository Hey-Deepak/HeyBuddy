package com.heybuddy.cli.platform

import com.heybuddy.shared.api.DevicePlatform
import java.util.concurrent.TimeUnit

/** What the Mac shows for this machine: "Mac: deepaks-air". */
object ThisMachine {

    private const val HOSTNAME_TIMEOUT_SECONDS = 2L
    private const val LOCAL_SUFFIX = ".local"
    private const val FALLBACK_NAME = "Computer"

    fun platform(osName: String = System.getProperty("os.name").orEmpty()): DevicePlatform {
        val lower = osName.lowercase()
        return when {
            lower.startsWith("mac") || lower.contains("darwin") -> DevicePlatform.Mac
            lower.startsWith("windows") -> DevicePlatform.Windows
            else -> DevicePlatform.Linux
        }
    }

    /** The `hostname` command (no DNS lookup, which can stall for seconds on a Mac), without `.local`. */
    fun name(): String {
        val fromCommand = runCatching {
            val process = ProcessBuilder("hostname").redirectErrorStream(true).start()
            process.outputStream.close()
            if (!process.waitFor(HOSTNAME_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                null
            } else {
                process.inputStream.bufferedReader().readText().trim().takeIf { process.exitValue() == 0 }
            }
        }.getOrNull()
        val name = fromCommand?.takeIf { it.isNotEmpty() }
            ?: System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() }
            ?: System.getenv("HOSTNAME")?.takeIf { it.isNotBlank() }
            ?: FALLBACK_NAME
        return name.removeSuffix(LOCAL_SUFFIX)
    }
}
