package com.heybuddy.telemetry

import java.io.File
import java.util.UUID

/** A random id kept in `analytics-id`: it tells installs apart and says nothing about the person. */
object ClientId {

    private const val FILE_NAME = "analytics-id"

    fun load(dir: File): String {
        val file = File(dir, FILE_NAME)
        val saved = runCatching { file.readText().trim() }.getOrNull()
        if (!saved.isNullOrEmpty()) return saved
        val id = UUID.randomUUID().toString()
        runCatching {
            dir.mkdirs()
            file.writeText(id)
        }
        return id
    }
}
