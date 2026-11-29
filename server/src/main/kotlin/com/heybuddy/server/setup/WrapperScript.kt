package com.heybuddy.server.setup

import com.heybuddy.server.process.ShellQuote

/** `claude-heybuddy`: starts Claude in a `heybuddy-<folder>-<pid>` tmux session the phone can open. */
object WrapperScript {

    private const val TEMPLATE = "/heybuddy/claude-heybuddy.sh"
    private const val CLAUDE_PLACEHOLDER = "@CLAUDE_BIN@"
    private const val CLAUDE_ON_PATH = "claude"

    private val template: String by lazy {
        val stream = WrapperScript::class.java.getResourceAsStream(TEMPLATE) ?: error("Missing $TEMPLATE")
        stream.bufferedReader().use { it.readText() }
    }

    /** [claudePath] is baked in as the real binary; without one the script finds `claude` on PATH. */
    fun render(claudePath: String?): String {
        val claude = claudePath?.let(ShellQuote::quote) ?: CLAUDE_ON_PATH
        return template.replace(CLAUDE_PLACEHOLDER, claude)
    }
}
