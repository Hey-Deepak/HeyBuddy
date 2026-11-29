package com.heybuddy.mac.feature.pair.comp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.heybuddy.base.ui.comp.Status
import com.heybuddy.base.ui.comp.StatusRow
import com.heybuddy.base.ui.theme.CodeTextStyle
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.mac.ui.comp.RowAction
import com.heybuddy.server.devices.PairedDevice
import com.heybuddy.server.usb.UsbPhone
import com.heybuddy.shared.api.DevicePlatform

// The countdown turns amber this close to a new code, so a slow typist knows to hurry.
private const val LAST_SECONDS_WARNING = 30L
private const val MILLIS_PER_MINUTE = 60_000L
private const val MINUTES_PER_HOUR = 60L
private const val HOURS_PER_DAY = 24L
private const val SECONDS_PER_MINUTE = 60L

/** The typed code in big mono, with Copy. */
@Composable
fun CodeField(
    modifier: Modifier = Modifier,
    code: String,
    copied: Boolean,
    onCopy: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color = HeyColors.Input, shape = shape)
            .border(width = 1.dp, color = HeyColors.Border, shape = shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = code.ifEmpty { "····-····-····" },
            style = CodeTextStyle,
            color = HeyColors.Text
        )
        RowAction(
            label = if (copied) "Copied" else "Copy",
            enabled = code.isNotEmpty(),
            onClick = onCopy
        )
    }
}

/** "New code in 9:12", amber in the last 30 s; after 5 wrong tries, a red line and a New code button. */
@Composable
fun CodeTimer(
    modifier: Modifier = Modifier,
    secondsLeft: Long,
    burned: Boolean,
    onNewCode: () -> Unit
) {
    if (burned) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Too many wrong tries",
                style = MaterialTheme.typography.bodySmall,
                color = HeyColors.Red
            )
            TextButton(onClick = onNewCode) {
                Text(text = "New code", color = HeyColors.Teal)
            }
        }
        return
    }
    val minutes = secondsLeft / SECONDS_PER_MINUTE
    val seconds = (secondsLeft % SECONDS_PER_MINUTE).toString().padStart(2, '0')
    Text(
        modifier = modifier,
        text = "New code in $minutes:$seconds",
        style = MaterialTheme.typography.bodySmall,
        color = if (secondsLeft < LAST_SECONDS_WARNING) HeyColors.Amber else HeyColors.TextDim
    )
}

/** Teal while the phone (or linked computer) is connected; grey with "seen 3 h ago" otherwise. */
@Composable
fun PhoneRow(
    modifier: Modifier = Modifier,
    device: PairedDevice,
    connected: Boolean,
    now: Long,
    onRemove: (PairedDevice) -> Unit
) {
    val seen = if (connected) "connected" else lastSeen(device.lastSeenEpochMs, now)
    StatusRow(
        modifier = modifier,
        status = if (connected) Status.Done else Status.NotYet,
        title = deviceTitle(device),
        detail = if (isPhone(device.platform)) "${platformName(device.platform)} · $seen" else "heybuddy command · $seen",
        action = {
            RowAction(
                label = "Remove",
                color = HeyColors.TextMid,
                onClick = { onRemove(device) }
            )
        }
    )
}

@Composable
fun UsbRow(
    modifier: Modifier = Modifier,
    phones: List<UsbPhone>
) {
    StatusRow(
        modifier = modifier,
        status = if (phones.isEmpty()) Status.NotYet else Status.Done,
        title = "USB",
        detail = if (phones.isEmpty()) {
            "No Android phone on a cable. Plug one in with USB debugging on."
        } else {
            phones.joinToString { it.name } + " · reaches this Mac over the cable"
        }
    )
}

@Composable
fun RemovePhoneDialog(
    device: PairedDevice,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Remove ${device.name}?") },
        text = { Text(text = "Its key is deleted, so it can't connect again until it links with a new code.") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = "Remove", color = HeyColors.Red)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel", color = HeyColors.TextMid)
            }
        },
        containerColor = HeyColors.Card
    )
}

/** "Phone: Pixel 8" for phones; "Mac: deepaks-air", "Linux: …", "Windows: …" for computers using heybuddy. */
fun deviceTitle(device: PairedDevice): String {
    val kind = if (isPhone(device.platform)) "Phone" else platformName(device.platform)
    return "$kind: ${device.name}"
}

private fun isPhone(platform: DevicePlatform) = platform == DevicePlatform.Android || platform == DevicePlatform.Ios

private fun platformName(platform: DevicePlatform): String {
    return when (platform) {
        DevicePlatform.Android -> "Android"
        DevicePlatform.Ios -> "iPhone"
        DevicePlatform.Mac -> "Mac"
        DevicePlatform.Linux -> "Linux"
        DevicePlatform.Windows -> "Windows"
    }
}

private fun lastSeen(lastSeenEpochMs: Long, now: Long): String {
    val minutes = (now - lastSeenEpochMs).coerceAtLeast(0) / MILLIS_PER_MINUTE
    return when {
        minutes < 1 -> "seen just now"
        minutes < MINUTES_PER_HOUR -> "seen $minutes min ago"
        minutes < MINUTES_PER_HOUR * HOURS_PER_DAY -> "seen ${minutes / MINUTES_PER_HOUR} h ago"
        else -> "seen ${minutes / (MINUTES_PER_HOUR * HOURS_PER_DAY)} d ago"
    }
}
