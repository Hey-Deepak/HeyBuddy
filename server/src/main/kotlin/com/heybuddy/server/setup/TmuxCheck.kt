package com.heybuddy.server.setup

import com.heybuddy.server.process.Executables
import com.heybuddy.server.process.ProcessRunner
import com.heybuddy.server.tmux.TmuxRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TmuxCheck(
    private val tmux: TmuxRunner,
    private val processRunner: ProcessRunner
) : SetupCheck {

    override val id = CheckId.Tmux
    override val title = "tmux"

    override suspend fun check(): CheckResult = withContext(Dispatchers.IO) {
        val path = tmux.tmuxPath
        val brew = Executables.find(name = "brew", candidates = BREW_CANDIDATES)
        when {
            path != null -> CheckResult(state = CheckState.Ready, detail = version(path))
            brew != null -> CheckResult(
                state = CheckState.Missing,
                detail = "Not installed yet. Keeps each Claude terminal open for your phone.",
                fix = SetupFix(label = "Install", automatic = true) { progress -> install(brew, progress) }
            )
            else -> CheckResult(
                state = CheckState.Failed,
                detail = "Not installed. Install Homebrew from brew.sh, then run: brew install tmux"
            )
        }
    }

    private fun version(path: String): String {
        val result = processRunner.run(command = listOf(path, "-V"), timeoutMillis = VERSION_TIMEOUT_MILLIS)
        return result.output.trim().takeIf { result.ok && it.isNotEmpty() } ?: path
    }

    private fun install(brew: String, progress: (String) -> Unit) {
        progress("Installing with Homebrew…")
        val result = processRunner.run(
            command = listOf(brew, "install", "tmux"),
            timeoutMillis = INSTALL_TIMEOUT_MILLIS,
            environment = mapOf("NONINTERACTIVE" to "1", "HOMEBREW_NO_ENV_HINTS" to "1")
        )
        if (!result.ok || tmux.tmuxPath == null) {
            val reason = result.output.lines().lastOrNull { it.isNotBlank() }?.trim() ?: "it did not finish in time"
            throw SetupException("brew install tmux failed: $reason")
        }
    }

    companion object {
        private val BREW_CANDIDATES = listOf("/opt/homebrew/bin/brew", "/usr/local/bin/brew")
        private const val VERSION_TIMEOUT_MILLIS = 3_000L
        private const val INSTALL_TIMEOUT_MILLIS = 15 * 60 * 1000L
    }
}
