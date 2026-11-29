package com.heybuddy.server.setup

import com.heybuddy.server.process.ProcessRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Finds the real `claude` binary. The answer is kept briefly, since two checks ask for it in a row. */
class ClaudeLocator(
    private val processRunner: ProcessRunner,
    private val home: File,
    private val shell: String,
    private val clock: () -> Long = System::currentTimeMillis
) {

    private var cached: String? = null
    private var cachedAt = 0L

    @Synchronized
    fun locate(): String? {
        val now = clock()
        if (cachedAt != 0L && now - cachedAt < CACHE_MILLIS) return cached
        cached = search()
        cachedAt = now
        return cached
    }

    private fun search(): String? {
        // A login shell has the PATH the user's terminals get; apps opened from Finder do not.
        val fromLoginShell = loginShell("command -v claude")
        val fixed = listOf(
            "${home.absolutePath}/.claude/local/claude",
            "${home.absolutePath}/.local/bin/claude",
            "/opt/homebrew/bin/claude",
            "/usr/local/bin/claude"
        )
        return (listOfNotNull(fromLoginShell) + fixed).firstOrNull(::isExecutable)
            ?: loginShell("npm prefix -g")?.let { "$it/bin/claude" }?.takeIf(::isExecutable)
    }

    /** The last absolute path the command printed; a function or alias name doesn't count. */
    private fun loginShell(command: String): String? {
        val shellPath = if (File(shell).name in LOGIN_SHELLS) shell else DEFAULT_SHELL
        val result = processRunner.run(
            command = listOf(shellPath, "-lc", command),
            timeoutMillis = LOGIN_SHELL_TIMEOUT_MILLIS,
            environment = mapOf("HOME" to home.absolutePath)
        )
        if (!result.ok) return null
        return result.output.lines().map { it.trim() }.lastOrNull { it.startsWith("/") }
    }

    private fun isExecutable(path: String) = File(path).let { it.isFile && it.canExecute() }

    companion object {
        private const val CACHE_MILLIS = 10_000L
        private const val LOGIN_SHELL_TIMEOUT_MILLIS = 5_000L
        private const val DEFAULT_SHELL = "/bin/zsh"
        private val LOGIN_SHELLS = setOf("zsh", "bash")
    }
}

class ClaudeCheck(
    private val locator: ClaudeLocator,
    private val processRunner: ProcessRunner,
    private val home: File
) : SetupCheck {

    override val id = CheckId.ClaudeCode
    override val title = "Claude Code"

    override suspend fun check(): CheckResult = withContext(Dispatchers.IO) {
        val path = locator.locate()
        if (path != null) {
            CheckResult(state = CheckState.Ready, detail = shortPath(path))
        } else {
            // Never pipe a remote install script: send the user to the official page instead.
            CheckResult(
                state = CheckState.NeedsUser,
                detail = "Not found. Install Claude Code, then check again.",
                fix = SetupFix(label = "Install page", automatic = false) {
                    processRunner.launch(listOf(OPEN, INSTALL_PAGE))
                }
            )
        }
    }

    private fun shortPath(path: String): String {
        val homePath = home.absolutePath
        return if (path.startsWith("$homePath/")) "~/" + path.removePrefix("$homePath/") else path
    }

    companion object {
        const val INSTALL_PAGE = "https://code.claude.com/docs/en/setup"
        private const val OPEN = "/usr/bin/open"
    }
}
