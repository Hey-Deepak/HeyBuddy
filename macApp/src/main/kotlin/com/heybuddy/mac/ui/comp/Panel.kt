package com.heybuddy.mac.ui.comp

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heybuddy.base.ui.comp.StatusRow
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.mac.domain.model.CheckRow

private val PanelShape = RoundedCornerShape(10.dp)

/** A bordered card holding rows. [tint] and [edge] make the amber "something broke" panel. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    tint: Color = HeyColors.Card,
    edge: Color = HeyColors.Border,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(color = tint, shape = PanelShape)
            .border(width = 1.dp, color = edge, shape = PanelShape)
            .padding(horizontal = 14.dp),
        content = content
    )
}

@Composable
fun PanelDivider() {
    HorizontalDivider(color = HeyColors.Border)
}

@Composable
fun SectionLabel(
    modifier: Modifier = Modifier,
    text: String
) {
    Text(
        modifier = modifier,
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.merge(TextStyle(letterSpacing = 1.5.sp)),
        color = HeyColors.TextDim
    )
}

/** The small button on the right of a row. */
@Composable
fun RowAction(
    modifier: Modifier = Modifier,
    label: String,
    enabled: Boolean = true,
    color: Color = HeyColors.Teal,
    onClick: () -> Unit
) {
    OutlinedButton(
        modifier = modifier.height(32.dp),
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        border = BorderStroke(width = 1.dp, color = if (enabled) color.copy(alpha = 0.6f) else HeyColors.Border)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) color else HeyColors.TextDim
        )
    }
}

@Composable
fun CheckRowView(
    modifier: Modifier = Modifier,
    row: CheckRow,
    enabled: Boolean,
    onAction: (CheckRow) -> Unit
) {
    val label = row.actionLabel
    StatusRow(
        modifier = modifier,
        status = row.status,
        title = row.title,
        detail = row.detail,
        action = label?.let {
            {
                RowAction(
                    label = label,
                    enabled = enabled,
                    color = if (row.passes) HeyColors.Teal else HeyColors.Amber,
                    onClick = { onAction(row) }
                )
            }
        }
    )
}
