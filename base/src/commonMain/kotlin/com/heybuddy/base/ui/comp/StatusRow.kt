package com.heybuddy.base.ui.comp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.heybuddy.base.ui.theme.HeyColors

enum class Status { Done, Working, NeedsUser, Failed, NotYet }

fun Status.color(): Color {
    return when (this) {
        Status.Done -> HeyColors.Teal
        Status.Working, Status.NeedsUser -> HeyColors.Amber
        Status.Failed -> HeyColors.Red
        Status.NotYet -> HeyColors.TextDim
    }
}

/** One line of a checklist: dot (or spinner while working), title, detail, and an optional action on the right. */
@Composable
fun StatusRow(
    modifier: Modifier = Modifier,
    status: Status,
    title: String,
    detail: String = "",
    action: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier.padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Status mark
        Box(
            modifier = Modifier.size(18.dp),
            contentAlignment = Alignment.Center
        ) {
            if (status == Status.Working) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = status.color(),
                    strokeWidth = 2.dp
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(color = status.color(), shape = CircleShape)
                )
            }
        }

        // Title and detail
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (status == Status.NotYet) HeyColors.TextDim else HeyColors.Text
            )
            if (detail.isNotEmpty()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status == Status.Failed) HeyColors.Red else HeyColors.TextMid
                )
            }
        }

        action?.invoke()
    }
}
