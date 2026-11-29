package com.heybuddy.phone.ui.comp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.heybuddy.base.ui.theme.HeyColors

private val BUTTON_HEIGHT = 52.dp
private val BUTTON_SHAPE = RoundedCornerShape(12.dp)

/** The one main action of a screen: full width, filled amber, where the thumb is. */
@Composable
fun PrimaryButton(
    modifier: Modifier = Modifier,
    text: String,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    Button(
        modifier = modifier
            .fillMaxWidth()
            .height(BUTTON_HEIGHT),
        enabled = enabled,
        shape = BUTTON_SHAPE,
        colors = ButtonDefaults.buttonColors(
            containerColor = HeyColors.Amber,
            contentColor = HeyColors.OnAmber,
            disabledContainerColor = HeyColors.Border,
            disabledContentColor = HeyColors.TextDim
        ),
        onClick = onClick
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    modifier = Modifier.size(20.dp),
                    imageVector = icon,
                    contentDescription = null
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

/** A quiet way out that never competes with the main button: teal text, no fill. */
@Composable
fun QuietButton(
    modifier: Modifier = Modifier,
    text: String,
    onClick: () -> Unit
) {
    TextButton(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Text(
            text = text,
            color = HeyColors.Teal,
            style = MaterialTheme.typography.labelLarge
        )
    }
}
