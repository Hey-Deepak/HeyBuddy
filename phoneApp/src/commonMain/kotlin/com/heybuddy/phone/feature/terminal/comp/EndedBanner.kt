package com.heybuddy.phone.feature.terminal.comp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.phone.ui.comp.PrimaryButton
import com.heybuddy.shared.api.TerminalCloseReasons

/** The page's close reason in words. */
fun endedMessage(reason: String): String {
    return when (reason.lowercase()) {
        TerminalCloseReasons.TERMINAL_ENDED -> "Session ended"
        TerminalCloseReasons.UNKNOWN_TERMINAL -> "This terminal is closed on your Mac"
        TerminalCloseReasons.FORBIDDEN -> "Your Mac refused this terminal"
        else -> "Connection lost"
    }
}

/** A terminal that is gone on the Mac can't come back; only a lost or refused connection is worth retrying. */
fun canReconnect(reason: String): Boolean {
    return reason.lowercase() != TerminalCloseReasons.TERMINAL_ENDED && reason.lowercase() != TerminalCloseReasons.UNKNOWN_TERMINAL
}

@Composable
fun EndedBanner(
    modifier: Modifier = Modifier,
    message: String,
    actionText: String,
    onAction: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(HeyColors.Card)
            .border(width = 1.dp, color = HeyColors.Border)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = HeyColors.Red
        )
        PrimaryButton(
            text = actionText,
            onClick = onAction
        )
    }
}
