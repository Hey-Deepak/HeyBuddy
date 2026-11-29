package com.heybuddy.server.tmux

import com.heybuddy.server.process.Executables
import com.heybuddy.server.process.ProcessRunner
import java.io.File

/** One tmux session, as `list-sessions` sees its active pane. */
data class TmuxSession(
    val name: String,
    val createdEpochSeconds: Long,
    val attachedClients: Int,
    val command: String,
    val path: String
) {
    val folder get() = File(path).name.ifEmpty { path }
}

interface TmuxRunner {
    val tmuxPath: String?

    /** Base arguments every tmux call starts with (binary, and the socket in tests). */
    fun baseCommand(): List<String>?

    fun listSessions(): List<TmuxSession>

    /** Positive [lines] = older output. Returns true when tmux took the scroll. */
    fun scrollPane(session: String, lines: Int): Boolean

    /** Leaves copy-mode if the pane is in it. */
    fun cancelPaneMode(session: String)
}

class TmuxCli(
    private val processRunner: ProcessRunner,
    // Tests run their own tmux server; the app uses the user's default one, where the wrapper starts sessions.
    private val socketName: String? = null
) : TmuxRunner {

    override val tmuxPath: String? get() = Executables.find(name = "tmux", candidates = CANDIDATES)

    override fun baseCommand(): List<String>? {
        val path = tmuxPath ?: return null
        return listOf(path) + (socketName?.let { listOf("-L", it) } ?: emptyList())
    }

    override fun listSessions(): List<TmuxSession> {
        val base = baseCommand() ?: return emptyList()
        val result = processRunner.run(command = base + listOf("list-sessions", "-F", LIST_FORMAT), timeoutMillis = TMUX_TIMEOUT_MILLIS)
        // "no server running" exits 1: no sessions.
        if (!result.ok) return emptyList()
        return parseSessions(result.output)
    }

    override fun scrollPane(session: String, lines: Int): Boolean {
        if (lines == 0) return false
        val target = paneTarget(session)
        if (lines > 0) {
            // -e: reaching the bottom leaves copy-mode by itself.
            if (!tmux("copy-mode", "-e", "-t", target)) return false
            return tmux("send-keys", "-t", target, "-X", "-N", lines.toString(), "scroll-up")
        }
        if (!isPaneInMode(session)) return false
        return tmux("send-keys", "-t", target, "-X", "-N", (-lines).toString(), "scroll-down")
    }

    override fun cancelPaneMode(session: String) {
        if (isPaneInMode(session)) tmux("send-keys", "-t", paneTarget(session), "-X", "cancel")
    }

    private fun isPaneInMode(session: String): Boolean {
        val base = baseCommand() ?: return false
        val result = processRunner.run(
            command = base + listOf("display-message", "-p", "-t", paneTarget(session), "#{pane_in_mode}"),
            timeoutMillis = TMUX_TIMEOUT_MILLIS
        )
        return result.ok && result.output.trim() == "1"
    }

    private fun tmux(vararg args: String): Boolean {
        val base = baseCommand() ?: return false
        return processRunner.run(command = base + args, timeoutMillis = TMUX_TIMEOUT_MILLIS).ok
    }

    // "=" forces an exact session name; the trailing ":" makes it a window target, so tmux picks the active pane.
    private fun paneTarget(session: String) = "=$session:"

    companion object {
        private val CANDIDATES = listOf("/opt/homebrew/bin/tmux", "/usr/local/bin/tmux", "/usr/bin/tmux")
        private const val TMUX_TIMEOUT_MILLIS = 3_000L
        private const val FIELD_SEPARATOR = '\t'
        private const val FIELD_COUNT = 5

        // The path goes last: split with a limit keeps a tab inside it.
        private const val LIST_FORMAT =
            "#{session_name}\t#{session_created}\t#{session_attached}\t#{pane_current_command}\t#{pane_current_path}"

        fun parseSessions(output: String): List<TmuxSession> {
            return output.lines().mapNotNull { line ->
                val parts = line.split(FIELD_SEPARATOR, limit = FIELD_COUNT)
                if (parts.size < FIELD_COUNT) return@mapNotNull null
                TmuxSession(
                    name = parts[0],
                    createdEpochSeconds = parts[1].toLongOrNull() ?: 0L,
                    attachedClients = parts[2].toIntOrNull() ?: 0,
                    command = parts[3],
                    path = parts[4]
                )
            }
        }
    }
}
