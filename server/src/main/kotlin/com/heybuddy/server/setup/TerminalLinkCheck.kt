package com.heybuddy.server.setup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TerminalLinkCheck(
    private val installer: TerminalLinkInstaller,
    private val claude: ClaudeLocator
) : SetupCheck {

    override val id = CheckId.TerminalLink
    override val title = "Terminal link"

    override suspend fun check(): CheckResult = withContext(Dispatchers.IO) {
        when (val inspection = installer.inspect(claude.locate())) {
            is TerminalLinkInstaller.Inspection.Installed -> CheckResult(
                state = CheckState.Ready,
                detail = "claude in any terminal shows on your phone. Reopen terminals that were open before."
            )
            is TerminalLinkInstaller.Inspection.NeedsInstall -> CheckResult(
                state = CheckState.Missing,
                detail = if (inspection.outdated) {
                    "Needs an update."
                } else {
                    "Not set up yet. Adds claude to ${installer.display(inspection.rc)}, with a backup first."
                },
                fix = SetupFix(label = if (inspection.outdated) "Update" else "Set up", automatic = true) {
                    installer.install(claude.locate())
                }
            )
            is TerminalLinkInstaller.Inspection.OwnClaude -> CheckResult(
                state = CheckState.Warning,
                detail = "${installer.display(inspection.rc)} has its own claude, so it was left as is. " +
                    "Terminals it starts won't show on your phone."
            )
            is TerminalLinkInstaller.Inspection.UnmatchedMarkers -> CheckResult(
                state = CheckState.Failed,
                detail = "${installer.display(inspection.rc)} has an unmatched '${TerminalLinkInstaller.START_MARKER}' " +
                    "or '${TerminalLinkInstaller.END_MARKER}' line. Fix or remove it, then check again."
            )
            is TerminalLinkInstaller.Inspection.UnsupportedShell -> CheckResult(
                state = CheckState.Failed,
                detail = "Your shell (${inspection.shellName}) isn't supported yet: Hey Buddy sets up zsh and bash."
            )
        }
    }
}
