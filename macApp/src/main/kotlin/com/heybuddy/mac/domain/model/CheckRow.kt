package com.heybuddy.mac.domain.model

import com.heybuddy.base.ui.comp.Status
import com.heybuddy.server.setup.CheckId
import com.heybuddy.server.setup.CheckResult
import com.heybuddy.server.setup.CheckState
import com.heybuddy.server.setup.SetupCheck
import com.heybuddy.server.setup.SetupFix

/** One setup check as a screen shows it. [fix] backs the row's button, when it has one. */
data class CheckRow(
    val id: CheckId,
    val title: String,
    val status: Status,
    val detail: String,
    val passes: Boolean,
    val fix: SetupFix? = null,
    val actionLabel: String? = null
) {

    companion object {
        const val TRY_AGAIN = "Try again"
        const val CHECK_AGAIN = "Check again"

        fun checking(check: SetupCheck) = CheckRow(
            id = check.id,
            title = check.title,
            status = Status.Working,
            detail = "checking…",
            passes = false
        )

        fun from(check: SetupCheck, result: CheckResult) = CheckRow(
            id = check.id,
            title = check.title,
            status = result.state.toStatus(),
            detail = result.detail,
            passes = result.passes,
            fix = result.fix,
            actionLabel = result.fix?.label ?: CHECK_AGAIN.takeIf { result.state == CheckState.Failed || result.state == CheckState.NeedsUser }
        )

        private fun CheckState.toStatus(): Status {
            return when (this) {
                CheckState.Ready -> Status.Done
                CheckState.Warning, CheckState.NeedsUser -> Status.NeedsUser
                CheckState.Missing -> Status.NotYet
                CheckState.Failed -> Status.Failed
            }
        }
    }
}
