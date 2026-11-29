package com.heybuddy.server.terminal

import com.heybuddy.server.process.ProcessResult
import com.heybuddy.server.process.ProcessRunner
import com.heybuddy.server.tmux.TmuxCli
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Against a real tmux on its own socket, so the user's own tmux server is never touched. Skipped without tmux. */
class RealTmuxTest {

    private val socketName = "heybuddy-test-${ProcessHandle.current().pid()}"
    private val runner = ProcessRunner()
    private val tmux = TmuxCli(processRunner = runner, socketName = socketName)
    private val folder = Files.createTempDirectory("heybuddy project").toFile()

    /** Runs every command with no LANG or LC_*, like an app opened from Finder. */
    private class BareEnvironmentRunner : ProcessRunner() {
        override fun run(command: List<String>, timeoutMillis: Long, environment: Map<String, String>, workingDir: File?): ProcessResult {
            val bare = listOf("/usr/bin/env", "-i", "HOME=${System.getProperty("user.home")}")
            return super.run(command = bare + command, timeoutMillis = timeoutMillis, environment = environment, workingDir = workingDir)
        }
    }

    @AfterTest
    fun cleanUp() {
        tmux.baseCommand()?.let { runner.run(command = it + "kill-server", timeoutMillis = TMUX_TIMEOUT_MILLIS) }
        folder.deleteRecursively()
    }

    @Test
    fun listsAttachesAndTypesIntoARealSession() {
        val base = tmux.baseCommand() ?: return
        startSession(base, "/bin/sh")

        val session = tmux.listSessions().single()
        assertEquals(SESSION, session.name)
        assertEquals(folder.name, session.folder)
        // macOS's /bin/sh is bash in sh mode.
        assertTrue(session.command in setOf("sh", "bash"), session.command)

        val bridge = TerminalBridge(tmuxCommand = base, sessionName = SESSION, cols = 80, rows = 24)
        try {
            typeAndWait(bridge, "echo \$((40+2))xyz\r", "42xyz")
        } finally {
            bridge.close()
        }

        // Detaching leaves the session running for the Mac.
        assertEquals(listOf(SESSION), tmux.listSessions().map { it.name })
    }

    @Test
    fun listsSessionsWithoutALocale() {
        val base = tmux.baseCommand() ?: return
        startSession(base, "/bin/sh")

        // Without -u, tmux turns the tab separators into "_" and every line is dropped.
        val bare = TmuxCli(processRunner = BareEnvironmentRunner(), socketName = socketName)

        assertEquals(listOf(SESSION), bare.listSessions().map { it.name })
    }

    @Test
    fun scrollingAMainScreenPaneEntersCopyModeAndTypingLeavesIt() {
        val base = tmux.baseCommand() ?: return
        startSession(base, "/bin/sh")

        val bridge = TerminalBridge(tmuxCommand = base, sessionName = SESSION, cols = 80, rows = 24)
        try {
            typeAndWait(bridge, "seq 1 200; echo \$((40+2))xyz\r", "42xyz")
            val scroller = CopyModeScroller(tmux = tmux, session = SESSION, writeToPane = bridge::write)
            runBlocking {
                val worker = launch { scroller.run() }
                scroller.request(30)
                waitUntil { pane("#{pane_in_mode}") == "1" && (pane("#{scroll_position}").toIntOrNull() ?: 0) > 0 }
                scroller.leaveCopyModeBeforeTyping()
                waitUntil { pane("#{pane_in_mode}") == "0" }
                worker.cancel()
            }
        } finally {
            bridge.close()
        }
    }

    @Test
    fun scrollingAFullscreenMouseAppSendsItTheWheel() {
        val base = tmux.baseCommand() ?: return
        // Like Claude Code fullscreen: alternate screen with SGR mouse reporting, so tmux has no history to scroll.
        val received = folder.resolve("received")
        val app = folder.resolve("app.sh").apply {
            writeText("printf '\\033[?1049h\\033[?1000h\\033[?1006h'\nstty raw -echo\nexec cat > \"\$1\"\n")
        }
        startSession(base, "/bin/sh", app.absolutePath, received.absolutePath)
        waitUntil { pane("#{alternate_on}#{mouse_sgr_flag}") == "11" }

        val bridge = TerminalBridge(tmuxCommand = base, sessionName = SESSION, cols = 80, rows = 24)
        try {
            val scroller = CopyModeScroller(tmux = tmux, session = SESSION, writeToPane = bridge::write)
            runBlocking {
                val worker = launch { scroller.run() }
                scroller.request(6)
                waitUntil { received.readTextOrEmpty().contains(WHEEL_UP) }
                scroller.request(-6)
                waitUntil { received.readTextOrEmpty().contains(WHEEL_DOWN) }
                worker.cancel()
            }
            assertEquals("0", pane("#{pane_in_mode}"))
        } finally {
            bridge.close()
        }
    }

    private fun startSession(base: List<String>, vararg command: String) {
        val started = runner.run(
            command = base + listOf("new-session", "-d", "-s", SESSION, "-x", "80", "-y", "24", "-c", folder.absolutePath) + command +
                listOf(";", "set-option", "mouse", "on"),
            timeoutMillis = TMUX_TIMEOUT_MILLIS
        )
        assertTrue(started.ok, started.output)
    }

    // The shell prints the expected text; the typed text itself never contains it.
    private fun typeAndWait(bridge: TerminalBridge, typed: String, expected: String) {
        bridge.write(typed.toByteArray())
        val seen = StringBuilder()
        runBlocking {
            withTimeout(OUTPUT_TIMEOUT_MILLIS) {
                bridge.output.first { chunk -> seen.append(String(chunk)).contains(expected) }
            }
        }
    }

    private fun pane(format: String): String {
        val base = tmux.baseCommand() ?: return ""
        return runner.run(command = base + listOf("display-message", "-p", "-t", "=$SESSION:", format), timeoutMillis = TMUX_TIMEOUT_MILLIS)
            .output
            .trim()
    }

    private fun waitUntil(condition: () -> Boolean) {
        runBlocking {
            withTimeout(OUTPUT_TIMEOUT_MILLIS) {
                while (!condition()) delay(POLL_MILLIS)
            }
        }
    }

    private fun File.readTextOrEmpty() = if (exists()) readText() else ""

    private companion object {
        const val SESSION = "heybuddy-e2e-1"
        const val TMUX_TIMEOUT_MILLIS = 5_000L
        const val OUTPUT_TIMEOUT_MILLIS = 10_000L
        const val POLL_MILLIS = 50L
        const val WHEEL_UP = "\u001b[<64;"
        const val WHEEL_DOWN = "\u001b[<65;"
    }
}
