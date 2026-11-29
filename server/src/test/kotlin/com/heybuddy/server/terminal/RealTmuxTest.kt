package com.heybuddy.server.terminal

import com.heybuddy.server.process.ProcessRunner
import com.heybuddy.server.tmux.TmuxCli
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Against a real tmux on its own socket, so the user's own tmux server is never touched. Skipped without tmux. */
class RealTmuxTest {

    private val runner = ProcessRunner()
    private val tmux = TmuxCli(processRunner = runner, socketName = "heybuddy-test-${ProcessHandle.current().pid()}")
    private val folder = Files.createTempDirectory("heybuddy project").toFile()

    @AfterTest
    fun cleanUp() {
        tmux.baseCommand()?.let { runner.run(command = it + "kill-server", timeoutMillis = TMUX_TIMEOUT_MILLIS) }
        folder.deleteRecursively()
    }

    @Test
    fun listsAttachesTypesAndScrollsARealSession() {
        val base = tmux.baseCommand() ?: return
        val started = runner.run(
            command = base + listOf("new-session", "-d", "-s", SESSION, "-x", "80", "-y", "24", "-c", folder.absolutePath, "/bin/sh"),
            timeoutMillis = TMUX_TIMEOUT_MILLIS
        )
        assertTrue(started.ok, started.output)

        val session = tmux.listSessions().single()
        assertEquals(SESSION, session.name)
        assertEquals(folder.name, session.folder)
        // macOS's /bin/sh is bash in sh mode.
        assertTrue(session.command in setOf("sh", "bash"), session.command)

        val bridge = TerminalBridge(tmuxCommand = base, sessionName = SESSION, cols = 80, rows = 24)
        try {
            // The shell prints 42xyz; the typed text itself never contains it.
            bridge.write("echo \$((40+2))xyz\r".toByteArray())
            val seen = StringBuilder()
            runBlocking {
                withTimeout(OUTPUT_TIMEOUT_MILLIS) {
                    bridge.output.first { chunk -> seen.append(String(chunk)).contains("42xyz") }
                }
            }
            assertTrue(tmux.scrollPane(SESSION, 3))
            tmux.cancelPaneMode(SESSION)
        } finally {
            bridge.close()
        }

        // Detaching leaves the session running for the Mac.
        assertEquals(listOf(SESSION), tmux.listSessions().map { it.name })
    }

    private companion object {
        const val SESSION = "heybuddy-e2e-1"
        const val TMUX_TIMEOUT_MILLIS = 5_000L
        const val OUTPUT_TIMEOUT_MILLIS = 10_000L
    }
}
