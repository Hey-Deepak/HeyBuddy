package com.heybuddy.phone.feature.terminalList.comp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heybuddy.base.ui.theme.HeyColors

private val CHIP_SHAPE = RoundedCornerShape(8.dp)

/** The one thing left to do, on the Mac. */
@Composable
fun EmptyTerminals(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = ">_",
            fontFamily = FontFamily.Monospace,
            fontSize = 28.sp,
            color = HeyColors.TextDim
        )
        Text(
            text = "No terminals yet",
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Type claude in any terminal on your Mac — VS Code, Android Studio, Terminal.",
            style = MaterialTheme.typography.bodyMedium,
            color = HeyColors.TextMid,
            textAlign = TextAlign.Center
        )

        // The word to type
        Row(
            modifier = Modifier
                .background(color = HeyColors.Input, shape = CHIP_SHAPE)
                .border(width = 1.dp, color = HeyColors.Border, shape = CHIP_SHAPE)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "$",
                fontFamily = FontFamily.Monospace,
                color = HeyColors.Teal
            )
            Text(
                text = "claude",
                fontFamily = FontFamily.Monospace,
                color = HeyColors.Text
            )
        }
        Text(
            text = "It shows up here by itself.",
            style = MaterialTheme.typography.bodySmall,
            color = HeyColors.TextDim
        )
    }
}
