package com.heybuddy.mac.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.heybuddy.base.ui.comp.UiEventHost
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.mac.ui.comp.CheckRowView
import com.heybuddy.mac.ui.comp.Panel
import com.heybuddy.mac.ui.comp.PanelDivider
import com.heybuddy.mac.ui.comp.SectionLabel
import com.heybuddy.mac.ui.main.Screen
import com.heybuddy.server.setup.CheckId

private const val PRIVACY_NOTE =
    "Hey Buddy sends anonymous usage and crash reports to improve the app. Your terminal and code never leave your devices."

@Composable
fun SetupScreen(
    navController: NavController,
    viewModel: SetupViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.start()
    }
    LaunchedEffect(viewModel.ready) {
        if (viewModel.ready) {
            navController.navigate(Screen.Pair.route) {
                popUpTo(Screen.Setup.route) { inclusive = true }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Header
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (viewModel.allSet) "This Mac is ready" else "Setting up this Mac",
                        style = MaterialTheme.typography.headlineSmall,
                        color = HeyColors.Text
                    )
                    Text(
                        text = if (viewModel.allSet) "Opening your code…" else "Tailscale first. The rest gets ready behind it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = HeyColors.TextMid
                    )
                }

                // Tailscale
                viewModel.rows[CheckId.Tailscale]?.let { row ->
                    Panel {
                        CheckRowView(
                            row = row,
                            enabled = !viewModel.settingUp,
                            onAction = viewModel::onRowAction
                        )
                    }
                }

                // Also getting ready
                SectionLabel(
                    modifier = Modifier.padding(top = 4.dp),
                    text = "Also getting ready"
                )
                Panel {
                    val others = listOf(CheckId.ClaudeCode, CheckId.Tmux, CheckId.TerminalLink).mapNotNull { viewModel.rows[it] }
                    others.forEachIndexed { index, row ->
                        if (index > 0) PanelDivider()
                        CheckRowView(
                            row = row,
                            enabled = !viewModel.settingUp,
                            onAction = viewModel::onRowAction
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Actions
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = viewModel::setUpThisMac,
                        enabled = !viewModel.settingUp && !viewModel.allSet
                    ) {
                        Text(text = if (viewModel.settingUp) "Setting up…" else "Set up this Mac")
                    }
                    val tailscalePasses = viewModel.rows[CheckId.Tailscale]?.passes == true
                    if (!viewModel.withoutTailscale && !tailscalePasses && !viewModel.allSet) {
                        TextButton(onClick = viewModel::continueWithoutTailscale) {
                            Text(
                                text = "Continue without Tailscale",
                                color = HeyColors.Teal
                            )
                        }
                    }
                }

                // Privacy
                Text(
                    text = PRIVACY_NOTE,
                    style = MaterialTheme.typography.bodySmall,
                    color = HeyColors.TextDim
                )
            }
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
