package com.heybuddy.server

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/** Where Hey Buddy keeps its files. [home] is whose shell files setup edits; tests pass temp folders for both. */
data class MacPaths(
    val home: File,
    val dataDir: File
) {

    val devicesFile get() = File(dataDir, "devices.json")
    val settingsFile get() = File(dataDir, "settings.json")
    val binDir get() = File(dataDir, "bin")
    val wrapperFile get() = File(binDir, WRAPPER_NAME)
    val logsDir get() = File(dataDir, "logs")
    val lockFile get() = File(dataDir, "app.lock")

    companion object {
        const val WRAPPER_NAME = "claude-heybuddy"

        // Dev and test runs point these elsewhere, so they never touch the real app's files or shell setup.
        const val DATA_DIR_ENV = "HEYBUDDY_DATA_DIR"
        const val HOME_ENV = "HEYBUDDY_HOME"

        private const val APP_FOLDER = "Library/Application Support/HeyBuddy"

        fun default(): MacPaths {
            val home = File(System.getenv(HOME_ENV)?.takeIf { it.isNotBlank() } ?: System.getProperty("user.home"))
            val dataDir = System.getenv(DATA_DIR_ENV)?.takeIf { it.isNotBlank() }?.let(::File) ?: File(home, APP_FOLDER)
            return MacPaths(home = home, dataDir = dataDir)
        }
    }
}

object PrivateFiles {

    private val OWNER_ONLY_DIR = PosixFilePermissions.fromString("rwx------")
    private val OWNER_ONLY_FILE = PosixFilePermissions.fromString("rw-------")
    private val OWNER_ONLY_EXECUTABLE = PosixFilePermissions.fromString("rwx------")

    fun ensureDir(dir: File): File {
        Files.createDirectories(dir.toPath())
        Files.setPosixFilePermissions(dir.toPath(), OWNER_ONLY_DIR)
        return dir
    }

    /** Via a temp file and a rename, so a crash never leaves half a file. */
    fun write(file: File, text: String, executable: Boolean = false) {
        val dir = ensureDir(file.absoluteFile.parentFile).toPath()
        val temp = Files.createTempFile(dir, ".${file.name}", ".tmp")
        try {
            Files.setPosixFilePermissions(temp, if (executable) OWNER_ONLY_EXECUTABLE else OWNER_ONLY_FILE)
            Files.writeString(temp, text)
            Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
