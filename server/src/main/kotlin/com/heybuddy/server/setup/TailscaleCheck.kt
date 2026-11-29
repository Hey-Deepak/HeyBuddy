package com.heybuddy.server.setup

import com.heybuddy.server.process.ProcessRunner
import com.heybuddy.server.tailscale.TailscaleCli
import com.heybuddy.server.tailscale.TailscaleStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

class TailscaleCheck(
    private val cli: TailscaleCli,
    private val installer: TailscaleInstaller,
    private val processRunner: ProcessRunner,
    private val clock: () -> Long = System::currentTimeMillis
) : SetupCheck {

    override val id = CheckId.Tailscale
    override val title = "Tailscale"

    override suspend fun check(): CheckResult = withContext(Dispatchers.IO) {
        val path = cli.path()
        val status = path?.let { cli.status() }
        when {
            path == null -> CheckResult(
                state = CheckState.Missing,
                detail = "Lets your phone reach this Mac from anywhere. Not installed yet.",
                fix = SetupFix(label = "Install", automatic = true) { progress ->
                    installer.install(progress)
                    waitUntilRunning(progress)
                }
            )
            status == null && cli.isAppBundle(path) -> CheckResult(
                state = CheckState.NeedsUser,
                detail = "Installed, but not open.",
                fix = SetupFix(label = "Open Tailscale", automatic = true) { progress ->
                    processRunner.launch(listOf(OPEN, "-a", APP_NAME))
                    waitUntilRunning(progress)
                }
            )
            status == null -> CheckResult(
                state = CheckState.Failed,
                detail = "Tailscale's service isn't running. Start it (Homebrew: sudo brew services start tailscale), then check again."
            )
            status.isRunning -> CheckResult(
                state = CheckState.Ready,
                detail = listOfNotNull(status.machineName, status.ipv4).joinToString(" · ")
            )
            status.isStopped -> CheckResult(
                state = CheckState.NeedsUser,
                detail = "Off. Your phone can't reach this Mac from outside.",
                fix = SetupFix(label = "Turn on", automatic = true) { progress -> signIn(UP, progress) }
            )
            else -> CheckResult(
                state = CheckState.NeedsUser,
                detail = "Signed out.",
                fix = SetupFix(label = "Sign in", automatic = true) { progress -> signIn(LOGIN, progress) }
            )
        }
    }

    /** After an install or open: macOS's own dialogs first, then the browser sign-in. */
    private suspend fun waitUntilRunning(progress: (String) -> Unit) {
        val deadline = clock() + SETUP_TIMEOUT_MILLIS
        while (clock() < deadline) {
            val status = cli.status()
            when {
                status?.isRunning == true -> return
                status != null && (status.needsLogin || status.isStopped) && status.backendState != TailscaleStatus.NO_STATE -> {
                    signIn(if (status.isStopped) UP else LOGIN, progress)
                    return
                }
                else -> progress("Waiting for you: allow Tailscale in the macOS dialogs, then its VPN (2–3 of 4)")
            }
            delay(POLL_MILLIS)
        }
        throw SetupException("Tailscale isn't on yet. Finish its steps, then try again.")
    }

    /** Runs `tailscale login` (or `up`), opens the sign-in page it prints, and waits until Tailscale is on. */
    private suspend fun signIn(command: String, progress: (String) -> Unit) {
        val cliPath = cli.path() ?: throw SetupException("Tailscale is not installed.")
        val openedUrl = AtomicReference<String?>(null)
        val lastLine = AtomicReference("")
        val process = processRunner.stream(listOf(cliPath, command)) { line ->
            if (line.isNotBlank()) lastLine.set(line.trim())
            LOGIN_URL.find(line)?.value?.let { openOnce(openedUrl, it) }
        } ?: throw SetupException("Could not start Tailscale's sign-in.")

        try {
            val deadline = clock() + SETUP_TIMEOUT_MILLIS
            while (clock() < deadline) {
                val status = cli.status()
                if (status?.isRunning == true) return
                status?.authUrl?.takeIf { LOGIN_URL.matches(it) }?.let { openOnce(openedUrl, it) }
                if (!process.isAlive && process.exitValue() != 0) {
                    throw SetupException("Tailscale sign-in failed: ${lastLine.get().ifEmpty { "no reason given" }}")
                }
                progress(
                    if (openedUrl.get() != null) "Sign in in your browser. Use the account your team uses (4 of 4)" else "Starting sign-in…"
                )
                delay(POLL_MILLIS)
            }
            throw SetupException("Sign-in did not finish. Try again when ready.")
        } finally {
            process.destroy()
        }
    }

    private fun openOnce(openedUrl: AtomicReference<String?>, url: String) {
        if (openedUrl.compareAndSet(null, url)) processRunner.launch(listOf(OPEN, url))
    }

    companion object {
        private const val OPEN = "/usr/bin/open"
        private const val APP_NAME = "Tailscale"
        private const val LOGIN = "login"
        private const val UP = "up"
        private const val POLL_MILLIS = 2_000L
        private const val SETUP_TIMEOUT_MILLIS = 15 * 60 * 1000L
        private val LOGIN_URL = Regex("""https://login\.tailscale\.com/\S+""")
    }
}
