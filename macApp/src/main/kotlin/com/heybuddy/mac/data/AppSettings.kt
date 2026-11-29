package com.heybuddy.mac.data

import com.heybuddy.server.PrivateFiles
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File

/** `settings.json` in the data dir. */
class AppSettings(private val file: File) {

    @Serializable
    data class Settings(
        val setupCompleted: Boolean = false,
        val withoutTailscale: Boolean = false
    )

    @Synchronized
    fun read(): Settings {
        if (!file.exists()) return Settings()
        return try {
            json.decodeFromString(Settings.serializer(), file.readText())
        } catch (_: SerializationException) {
            Settings()
        }
    }

    @Synchronized
    fun update(change: (Settings) -> Settings) {
        PrivateFiles.write(file, json.encodeToString(Settings.serializer(), change(read())))
    }

    private companion object {
        val json = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
        }
    }
}
