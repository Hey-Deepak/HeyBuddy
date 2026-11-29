package com.heybuddy.telemetry

import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** A size-capped log file the user can send us; past [maxBytes] it moves to `name.1.log` (one old file kept). */
class RollingLog(
    private val file: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES
) {

    private val timeFormat = DateTimeFormatter.ofPattern(TIME_PATTERN)

    @Synchronized
    fun write(line: String) {
        // Logging must never break the command it describes.
        runCatching {
            file.parentFile?.mkdirs()
            if (file.length() > maxBytes) file.renameTo(File(file.parentFile, "${file.nameWithoutExtension}.1.${file.extension}"))
            file.appendText("${LocalDateTime.now().format(timeFormat)} $line\n")
        }
    }

    companion object {
        private const val DEFAULT_MAX_BYTES = 1_000_000L
        private const val TIME_PATTERN = "yyyy-MM-dd HH:mm:ss.SSS"
    }
}
