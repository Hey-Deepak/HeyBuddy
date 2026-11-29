package com.heybuddy.phone.feature.terminal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavController
import com.heybuddy.base.TaskState
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.phone.feature.terminal.comp.EndedBanner
import com.heybuddy.phone.feature.terminal.comp.KeyRows
import com.heybuddy.phone.feature.terminal.comp.canReconnect
import com.heybuddy.phone.feature.terminal.comp.endedMessage
import com.heybuddy.phone.platform.TerminalView
import com.heybuddy.phone.ui.main.Screen
import com.heybuddy.phone.ui.main.navigateClearing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    navController: NavController,
    viewModel: TerminalViewModel,
    terminalId: String,
    folder: String
) {
    LaunchedEffect(terminalId) {
        viewModel.start(terminalId, folder)
    }

    LaunchedEffect(viewModel.phoneRemoved) {
        if (viewModel.phoneRemoved) navController.navigateClearing(Screen.LinkLost)
    }

    Scaffold(
        containerColor = HeyColors.TerminalBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = viewModel.folder,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // In the top bar, so it never covers terminal rows.
                        if (viewModel.reconnecting) {
                            Text(
                                text = "Reconnecting…",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                color = HeyColors.Amber
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = HeyColors.Background,
                    titleContentColor = HeyColors.Text,
                    navigationIconContentColor = HeyColors.Text
                )
            )
        }
    ) { padding ->
        // The Scaffold already pads for the nav bar; consuming it stops imePadding from adding it twice.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            // Terminal
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (val page = viewModel.page.value) {
                    is TaskState.Data -> key(viewModel.attempt) {
                        TerminalView(
                            modifier = Modifier.fillMaxSize(),
                            page = page.data,
                            pendingInput = viewModel.input,
                            ctrlArmed = viewModel.ctrlArmed,
                            onTicketRequest = viewModel::ticket,
                            onCtrlTyped = viewModel::onCtrlTyped,
                            onReconnecting = viewModel::onReconnecting,
                            onEnded = viewModel::onEnded
                        )
                    }

                    is TaskState.Error -> EndedBanner(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        message = page.message,
                        actionText = "Try again",
                        onAction = viewModel::loadPage
                    )

                    else -> CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = HeyColors.Teal
                    )
                }

                viewModel.endedReason?.let { reason ->
                    val reconnect = canReconnect(reason)
                    EndedBanner(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        message = endedMessage(reason),
                        actionText = if (reconnect) "Reconnect" else "Back to terminals",
                        onAction = { if (reconnect) viewModel.reconnect() else navController.popBackStack() }
                    )
                }
            }

            // Keys
            KeyRows(
                ctrlArmed = viewModel.ctrlArmed,
                onKey = viewModel::sendKey,
                onCtrl = viewModel::toggleCtrl
            )
        }
    }
}
