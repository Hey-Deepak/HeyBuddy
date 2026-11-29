package com.heybuddy.mac.feature.pair

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.heybuddy.base.ui.comp.Status
import com.heybuddy.base.ui.comp.StatusRow
import com.heybuddy.base.ui.comp.UiEventHost
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.mac.feature.pair.comp.CodeField
import com.heybuddy.mac.feature.pair.comp.CodeTimer
import com.heybuddy.mac.feature.pair.comp.PhoneRow
import com.heybuddy.mac.feature.pair.comp.QrCode
import com.heybuddy.mac.feature.pair.comp.RemovePhoneDialog
import com.heybuddy.mac.feature.pair.comp.UsbRow
import com.heybuddy.mac.ui.comp.CheckRowView
import com.heybuddy.mac.ui.comp.Panel
import com.heybuddy.mac.ui.comp.PanelDivider
import com.heybuddy.mac.ui.comp.RowAction
import com.heybuddy.server.HeyBuddyServer

private val QR_SIZE = 200.dp

@Composable
fun PairScreen(
    navController: NavController,
    viewModel: PairViewModel,
    onCopy: (String) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.start()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Connect your phone",
                    style = MaterialTheme.typography.headlineSmall,
                    color = HeyColors.Text
                )
                Text(
                    text = "Scan the code with the Hey Buddy app on your phone, or type it in.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = HeyColors.TextMid
                )
            }

            // What broke, with its fix
            val status = viewModel.serverStatus
            if (status is HeyBuddyServer.Status.Failed) {
                Panel(
                    tint = HeyColors.RedTint,
                    edge = HeyColors.Red
                ) {
                    StatusRow(
                        status = Status.Failed,
                        title = "Phones can't connect",
                        detail = status.message
                    )
                }
            }
            if (viewModel.broken.isNotEmpty()) {
                Panel(
                    tint = HeyColors.AmberTint,
                    edge = HeyColors.Amber
                ) {
                    viewModel.broken.forEachIndexed { index, row ->
                        if (index > 0) PanelDivider()
                        CheckRowView(
                            row = row,
                            enabled = viewModel.fixing == null,
                            onAction = viewModel::onRowAction
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                // Picture code
                Column(
                    modifier = Modifier.width(QR_SIZE),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QrCode(
                        modifier = Modifier
                            .size(QR_SIZE)
                            .clip(RoundedCornerShape(8.dp)),
                        text = viewModel.link
                    )
                    CodeTimer(
                        secondsLeft = viewModel.secondsLeft,
                        burned = viewModel.burned,
                        onNewCode = viewModel::newCode
                    )
                }

                // Typed code and status
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CodeField(
                        code = viewModel.code,
                        copied = viewModel.copied,
                        onCopy = { viewModel.copyCode(onCopy) }
                    )
                    Panel {
                        TailscaleRow(viewModel = viewModel)
                        PanelDivider()
                        if (viewModel.phones.isEmpty()) {
                            StatusRow(
                                status = Status.NeedsUser,
                                title = "Phone",
                                detail = "None yet · waiting for your phone"
                            )
                        }
                        viewModel.phones.forEachIndexed { index, device ->
                            if (index > 0) PanelDivider()
                            PhoneRow(
                                device = device,
                                connected = viewModel.isConnected(device),
                                now = viewModel.now,
                                onRemove = viewModel::askToRemove
                            )
                        }
                        if (viewModel.usbAvailable) {
                            PanelDivider()
                            UsbRow(phones = viewModel.usbPhones)
                        }
                    }
                }
            }
        }

        viewModel.phoneToRemove?.let { device ->
            RemovePhoneDialog(
                device = device,
                onConfirm = viewModel::confirmRemove,
                onDismiss = viewModel::cancelRemove
            )
        }
        SnackbarHost(
            modifier = Modifier.align(Alignment.BottomCenter),
            hostState = snackbarHostState
        )
        UiEventHost(
            viewModel = viewModel,
            snackbarHostState = snackbarHostState
        )
    }
}

@Composable
private fun TailscaleRow(viewModel: PairViewModel) {
    val row = viewModel.tailscale
    when {
        viewModel.withoutTailscale -> StatusRow(
            status = Status.NotYet,
            title = "Tailscale",
            detail = "Off. Phones connect over the hotspot or a USB cable.",
            action = {
                RowAction(
                    label = "Use Tailscale",
                    onClick = viewModel::useTailscale
                )
            }
        )
        row == null -> StatusRow(
            status = Status.Working,
            title = "Tailscale",
            detail = "checking…"
        )
        else -> CheckRowView(
            row = row,
            enabled = viewModel.fixing == null,
            onAction = viewModel::onRowAction
        )
    }
}
