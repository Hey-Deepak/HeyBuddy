package com.heybuddy.server.terminal

import com.heybuddy.server.tmux.TmuxSession
import com.heybuddy.shared.HeyBuddy
import com.heybuddy.shared.api.TerminalSession

/** Which tmux sessions a phone may see and open: only the ones the claude wrapper started. */
object TerminalSessionPolicy {

    // The name reaches tmux's argv, so a leading dash or odd characters must never pass.
    private val SAFE_NAME = Regex("^[A-Za-z0-9_][A-Za-z0-9_-]*$")

    // Claude's binary is named after its version (…/versions/2.1.331), and tmux shows that name.
    private val VERSION_NAME = Regex("""^\d+\.\d+\.\d+$""")
    private const val CLAUDE = "claude"

    fun isListed(name: String) = SAFE_NAME.matches(name) && name.startsWith(HeyBuddy.TERMINAL_PREFIX)

    fun isAttachable(name: String, existing: Collection<TmuxSession>) = isListed(name) && existing.any { it.name == name }

    fun toTerminal(session: TmuxSession): TerminalSession {
        return TerminalSession(
            id = session.name,
            folder = session.folder,
            command = if (VERSION_NAME.matches(session.command)) CLAUDE else session.command,
            startedAtEpochMs = session.createdEpochSeconds * MILLIS_PER_SECOND,
            attachedClients = session.attachedClients
        )
    }

    private const val MILLIS_PER_SECOND = 1000L
}
