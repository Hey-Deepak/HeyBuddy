package com.heybuddy.phone.feature.terminal.comp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.phone.feature.terminal.TerminalKey

private val KEY_SHAPE = RoundedCornerShape(8.dp)
private val KEY_HEIGHT = 48.dp
private val KEY_ICON_SIZE = 26.dp
private val KEY_SPACING = 3.dp
private val ROW_PADDING = 4.dp

private class KeyFace(
    val label: String,
    val description: String = label,
    val icon: ImageVector? = null
)

private class RowKey(
    val face: KeyFace,
    val key: TerminalKey
)

private val TOP_BEFORE_CTRL = listOf(
    RowKey(KeyFace("Esc"), TerminalKey.ESC),
    RowKey(KeyFace("Tab"), TerminalKey.TAB),
    RowKey(KeyFace("⇧Tab", "Shift Tab, switch mode"), TerminalKey.SHIFT_TAB)
)

// Ctrl sends nothing itself: it arms the next typed key.
private val CTRL_FACE = KeyFace("Ctrl")
private val CTRL_C = RowKey(KeyFace("^C", "Control C"), TerminalKey.CTRL_C)

private val BOTTOM = listOf(
    RowKey(KeyFace("←", "Left"), TerminalKey.LEFT),
    RowKey(KeyFace("↓", "Down"), TerminalKey.DOWN),
    RowKey(KeyFace("↑", "Up"), TerminalKey.UP),
    RowKey(KeyFace("→", "Right"), TerminalKey.RIGHT),
    RowKey(KeyFace("⏎", "Enter", Icons.AutoMirrored.Filled.KeyboardReturn), TerminalKey.ENTER)
)

/** Two rows of five keys a phone keyboard lacks, sharing the width so none needs scrolling. */
@Composable
fun KeyRows(
    modifier: Modifier = Modifier,
    ctrlArmed: Boolean,
    onKey: (TerminalKey) -> Unit,
    onCtrl: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(HeyColors.Card)
            .padding(ROW_PADDING),
        verticalArrangement = Arrangement.spacedBy(KEY_SPACING)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(KEY_SPACING)
        ) {
            TOP_BEFORE_CTRL.forEach { key ->
                KeyButton(face = key.face, active = false, onClick = { onKey(key.key) })
            }
            KeyButton(face = CTRL_FACE, active = ctrlArmed, onClick = onCtrl)
            KeyButton(face = CTRL_C.face, active = false, onClick = { onKey(CTRL_C.key) })
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(KEY_SPACING)
        ) {
            BOTTOM.forEach { key ->
                KeyButton(face = key.face, active = false, onClick = { onKey(key.key) })
            }
        }
    }
}

@Composable
private fun RowScope.KeyButton(
    face: KeyFace,
    active: Boolean,
    onClick: () -> Unit
) {
    val contentColor = if (active) HeyColors.Amber else HeyColors.Text
    Box(
        modifier = Modifier
            .weight(1f)
            .height(KEY_HEIGHT)
            .clip(KEY_SHAPE)
            .background(if (active) HeyColors.AmberTint else HeyColors.Input)
            .border(width = 1.dp, color = if (active) HeyColors.Amber else HeyColors.Border, shape = KEY_SHAPE)
            .clickable(onClick = onClick)
            .semantics { contentDescription = face.description },
        contentAlignment = Alignment.Center
    ) {
        if (face.icon != null) {
            Icon(
                modifier = Modifier.size(KEY_ICON_SIZE),
                imageVector = face.icon,
                contentDescription = null,
                tint = contentColor
            )
        } else {
            Text(
                text = face.label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                softWrap = false,
                color = contentColor
            )
        }
    }
}
