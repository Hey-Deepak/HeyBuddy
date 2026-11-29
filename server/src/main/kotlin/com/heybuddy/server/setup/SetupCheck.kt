package com.heybuddy.server.setup

import com.heybuddy.server.MacPaths
import com.heybuddy.server.process.ProcessRunner
import com.heybuddy.server.tailscale.TailscaleCli
import com.heybuddy.server.tmux.TmuxCli
import java.io.File

enum class CheckId { Tailscale, ClaudeCode, Tmux, TerminalLink }

/**
 * Ready and Warning pass (Warning = works, with a caveat the user should read). Missing = the app can install it,
 * NeedsUser = only the user can do it (the fix opens the right place), Failed = it broke; the detail says how to fix it.
 */
enum class CheckState { Ready, Warning, Missing, NeedsUser, Failed }

/** What the app can do about a check. [automatic] fixes run from "Set up this Mac"; the rest only from their own button. */
class SetupFix(
    val label: String,
    val automatic: Boolean,
    val run: suspend (progress: (String) -> Unit) -> Unit
)

data class CheckResult(
    val state: CheckState,
    val detail: String,
    val fix: SetupFix? = null
) {
    val passes get() = state == CheckState.Ready || state == CheckState.Warning
}

interface SetupCheck {
    val id: CheckId
    val title: String

    suspend fun check(): CheckResult
}

/** A fix that could not finish; the message is shown to the user as is. */
class SetupException(message: String) : Exception(message)

class SetupChecks(
    val tailscale: TailscaleCheck,
    val claudeCode: ClaudeCheck,
    val tmux: TmuxCheck,
    val terminalLink: TerminalLinkCheck
) {
    /** In the order setup runs them. */
    val all: List<SetupCheck> get() = listOf(tailscale, claudeCode, tmux, terminalLink)

    companion object {
        private const val DEFAULT_SHELL = "/bin/zsh"
        private const val DSCL_TIMEOUT_MILLIS = 3_000L
        private const val USER_SHELL_KEY = "UserShell:"

        /** [cliJarsDir]: the `heybuddy` command's jars inside the app; null leaves the command out. */
        fun create(paths: MacPaths, processRunner: ProcessRunner = ProcessRunner(), cliJarsDir: File? = null): SetupChecks {
            val shell = userShell(processRunner)
            val claude = ClaudeLocator(processRunner = processRunner, home = paths.home, shell = shell)
            return SetupChecks(
                tailscale = TailscaleCheck(
                    cli = TailscaleCli(processRunner),
                    installer = TailscaleInstaller(processRunner),
                    processRunner = processRunner
                ),
                claudeCode = ClaudeCheck(locator = claude, processRunner = processRunner, home = paths.home),
                tmux = TmuxCheck(tmux = TmuxCli(processRunner), processRunner = processRunner),
                terminalLink = TerminalLinkCheck(
                    installer = TerminalLinkInstaller(
                        home = paths.home,
                        wrapperFile = paths.wrapperFile,
                        shell = shell,
                        cliLauncher = CliLauncher.bundled(binDir = paths.binDir, jarsDir = cliJarsDir)
                    ),
                    claude = claude
                )
            )
        }

        /** `$SHELL`, else the account's login shell from Directory Services. */
        private fun userShell(processRunner: ProcessRunner): String {
            System.getenv("SHELL")?.takeIf { it.isNotBlank() }?.let { return it }
            val user = System.getProperty("user.name")
            val result = processRunner.run(command = listOf("/usr/bin/dscl", ".", "-read", "/Users/$user", "UserShell"), timeoutMillis = DSCL_TIMEOUT_MILLIS)
            return result.output.lines()
                .firstOrNull { it.startsWith(USER_SHELL_KEY) }
                ?.removePrefix(USER_SHELL_KEY)
                ?.trim()
                ?.takeIf { result.ok && it.isNotEmpty() }
                ?: DEFAULT_SHELL
        }
    }
}
