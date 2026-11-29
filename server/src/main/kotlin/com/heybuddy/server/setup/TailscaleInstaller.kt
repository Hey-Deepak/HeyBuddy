package com.heybuddy.server.setup

import com.heybuddy.server.process.ProcessResult
import com.heybuddy.server.process.ProcessRunner
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files

/**
 * Installs the Tailscale app: download Tailscale's own package, check it is signed by Tailscale,
 * install it behind the macOS password dialog, then open it so macOS shows its own Allow dialogs.
 */
class TailscaleInstaller(
    private val processRunner: ProcessRunner,
    private val downloader: (url: String, target: File, onPercent: (Int) -> Unit) -> Unit = ::download
) {

    fun install(progress: (String) -> Unit) {
        val folder = Files.createTempDirectory("heybuddy-tailscale").toFile()
        try {
            val pkg = File(folder, "Tailscale.pkg")
            progress("Downloading Tailscale… 0%")
            downloader(PKG_URL, pkg) { percent -> progress("Downloading Tailscale… $percent%") }

            progress("Checking Tailscale's signature")
            val assessment = processRunner.run(
                command = listOf(SPCTL, "--assess", "--type", "install", "-vv", pkg.absolutePath),
                timeoutMillis = SPCTL_TIMEOUT_MILLIS
            )
            if (!isTrustedSignature(assessment)) {
                throw SetupException("The downloaded package is not signed by Tailscale, so it was not installed.")
            }

            progress("Waiting for you: type your Mac password to install Tailscale (1 of 4)")
            val install = processRunner.run(
                command = listOf(OSASCRIPT, "-e", adminInstallScript(pkg.absolutePath)),
                timeoutMillis = INSTALL_TIMEOUT_MILLIS
            )
            if (!install.ok) {
                val cancelled = install.output.contains(USER_CANCELLED)
                throw SetupException(if (cancelled) "Install cancelled. Try again when ready." else "Tailscale's installer failed.")
            }
        } finally {
            folder.deleteRecursively()
        }
        processRunner.launch(listOf(OPEN, "-a", APP_NAME))
    }

    companion object {
        const val PKG_URL = "https://pkgs.tailscale.com/stable/Tailscale-latest-macos.pkg"

        // Tailscale's Developer ID, checked on 25 Nov 2026.
        const val EXPECTED_ORIGIN = "Developer ID Installer: Tailscale Inc. (W5364U7YZB)"

        private const val SPCTL = "/usr/sbin/spctl"
        private const val OSASCRIPT = "/usr/bin/osascript"
        private const val OPEN = "/usr/bin/open"
        private const val APP_NAME = "Tailscale"
        private const val USER_CANCELLED = "-128"
        private const val SPCTL_TIMEOUT_MILLIS = 30_000L
        private const val INSTALL_TIMEOUT_MILLIS = 10 * 60 * 1000L

        private const val CONNECT_TIMEOUT_MILLIS = 15_000
        private const val READ_TIMEOUT_MILLIS = 30_000
        private const val MAX_PACKAGE_BYTES = 500L * 1024 * 1024
        private const val BUFFER_BYTES = 64 * 1024
        private const val PERCENT = 100

        /** spctl accepted it, and the origin line names Tailscale's own installer certificate exactly. */
        fun isTrustedSignature(result: ProcessResult): Boolean {
            val lines = result.output.lines().map { it.trim() }
            return result.ok &&
                lines.any { it.endsWith(": accepted") } &&
                lines.any { it == "origin=$EXPECTED_ORIGIN" }
        }

        /** The path goes through AppleScript's `quoted form of`, so the shell never parses it. */
        fun adminInstallScript(pkgPath: String): String {
            val literal = pkgPath.replace("\\", "\\\\").replace("\"", "\\\"")
            return "do shell script \"/usr/sbin/installer -pkg \" & quoted form of \"$literal\" & \" -target /\" " +
                "with administrator privileges"
        }

        private fun download(url: String, target: File, onPercent: (Int) -> Unit) {
            val connection = URI(url).toURL().openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
            connection.readTimeout = READ_TIMEOUT_MILLIS
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw SetupException("Could not download Tailscale (HTTP ${connection.responseCode}).")
                }
                val total = connection.contentLengthLong
                var written = 0L
                var lastPercent = -1
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            written += read
                            if (written > MAX_PACKAGE_BYTES) throw SetupException("The Tailscale download was unexpectedly large.")
                            output.write(buffer, 0, read)
                            if (total > 0) {
                                val percent = (written * PERCENT / total).toInt()
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onPercent(percent)
                                }
                            }
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
    }
}
