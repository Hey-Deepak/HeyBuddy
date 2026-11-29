package com.heybuddy.cli.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions

/** `~/.heybuddy/credentials.json`: every Mac this machine is linked to, with its key. Dir 0700, file 0600. */
class CredentialStore(private val baseDir: File) {

    @Serializable
    private data class Credentials(
        val macs: List<LinkedMac> = emptyList()
    )

    private val file get() = File(baseDir, FILE_NAME)

    @Synchronized
    fun macs(): List<LinkedMac> {
        if (!file.exists()) return emptyList()
        return try {
            json.decodeFromString<Credentials>(file.readText()).macs
        } catch (e: SerializationException) {
            throw CliException("${file.path} is damaged. Delete it and run heybuddy link again.")
        } catch (e: IllegalArgumentException) {
            throw CliException("${file.path} is damaged. Delete it and run heybuddy link again.")
        }
    }

    /** Linking to the same Mac again replaces its old entry, whose key the Mac no longer knows. */
    @Synchronized
    fun save(mac: LinkedMac) {
        write(macs().filterNot { it.name == mac.name || it.deviceId == mac.deviceId } + mac)
    }

    @Synchronized
    fun update(mac: LinkedMac) {
        write(macs().map { if (it.deviceId == mac.deviceId) mac else it })
    }

    @Synchronized
    fun remove(deviceId: String) {
        write(macs().filterNot { it.deviceId == deviceId })
    }

    // Via a temp file and a rename, so a crash never leaves half a file.
    private fun write(macs: List<LinkedMac>) {
        ensurePrivateDir()
        val temp = Files.createTempFile(baseDir.toPath(), ".$FILE_NAME", ".tmp")
        try {
            ownerOnly(temp.toFile(), OWNER_ONLY_FILE)
            Files.writeString(temp, json.encodeToString(Credentials.serializer(), Credentials(macs)))
            Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private fun ensurePrivateDir() {
        Files.createDirectories(baseDir.toPath())
        ownerOnly(baseDir, OWNER_ONLY_DIR)
    }

    // Windows has no POSIX modes; the user's profile folder is private there already.
    private fun ownerOnly(target: File, mode: String) {
        val view = Files.getFileAttributeView(target.toPath(), PosixFileAttributeView::class.java)
        if (view != null) view.setPermissions(PosixFilePermissions.fromString(mode))
    }

    companion object {
        const val DIR_NAME = ".heybuddy"
        private const val FILE_NAME = "credentials.json"
        private const val OWNER_ONLY_DIR = "rwx------"
        private const val OWNER_ONLY_FILE = "rw-------"

        private val json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
        }

        fun inHome(home: File = userHome()) = CredentialStore(File(home, DIR_NAME))

        // The JVM's user.home ignores $HOME on a Mac; a shell user (or a test) expects $HOME to win.
        fun userHome(env: Map<String, String> = System.getenv()): File {
            val fromEnv = env[HOME_ENV]?.takeIf { it.isNotBlank() }
            return File(fromEnv ?: System.getProperty("user.home"))
        }

        private const val HOME_ENV = "HOME"
    }
}
