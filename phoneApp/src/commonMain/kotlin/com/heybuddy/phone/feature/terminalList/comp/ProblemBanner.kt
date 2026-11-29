package com.heybuddy.phone.feature.terminalList.comp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.heybuddy.base.ui.theme.HeyColors

private val BANNER_SHAPE = RoundedCornerShape(12.dp)

/** Amber: the list may be stale, and here is what to check. */
@Composable
fun ProblemBanner(
    modifier: Modifier = Modifier,
    message: String,
    onRetry: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color = HeyColors.AmberTint, shape = BANNER_SHAPE)
            .border(width = 1.dp, color = HeyColors.Amber, shape = BANNER_SHAPE)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            modifier = Modifier.weight(1f),
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = HeyColors.Text
        )
        TextButton(onClick = onRetry) {
            Text(
                text = "Retry",
                color = HeyColors.Amber,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}
