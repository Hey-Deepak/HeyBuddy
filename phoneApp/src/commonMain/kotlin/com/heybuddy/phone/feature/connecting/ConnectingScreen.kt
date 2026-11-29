package com.heybuddy.phone.feature.connecting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.heybuddy.base.ui.comp.StatusRow
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.phone.ui.comp.PrimaryButton
import com.heybuddy.phone.ui.comp.QuietButton
import com.heybuddy.phone.ui.main.Screen
import com.heybuddy.phone.ui.main.navigateClearing

@Composable
fun ConnectingScreen(
    navController: NavController,
    viewModel: ConnectingViewModel
) {
    LaunchedEffect(Unit) {
        viewModel.start()
    }

    LaunchedEffect(viewModel.linked) {
        if (viewModel.linked) navController.navigateClearing(Screen.Terminals)
    }

    val macName = viewModel.macName.ifBlank { "your Mac" }
    val failed = viewModel.fix != null

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = HeyColors.Background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(modifier = Modifier.weight(1f))

            // Spinner and headline
            if (!failed) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(36.dp)
                        .align(Alignment.CenterHorizontally),
                    color = HeyColors.Teal
                )
            }
            Text(
                modifier = Modifier.fillMaxWidth(),
                text = if (failed) "Couldn't connect to $macName" else "Connecting to $macName…",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )

            // Checklist
            Column(modifier = Modifier.padding(top = 12.dp)) {
                ConnectingViewModel.Stage.entries.forEach { stage ->
                    val state = viewModel.stages.getValue(stage)
                    StatusRow(
                        status = state.status,
                        title = viewModel.titleOf(stage),
                        detail = state.detail
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Fix
            when (viewModel.fix) {
                ConnectingViewModel.Fix.TryAgain -> {
                    PrimaryButton(
                        text = "Try again",
                        onClick = viewModel::connect
                    )
                    QuietButton(
                        text = "Use another code",
                        onClick = { navController.navigateClearing(Screen.Link) }
                    )
                }

                ConnectingViewModel.Fix.NewCode -> PrimaryButton(
                    text = "Use a new code",
                    onClick = { navController.navigateClearing(Screen.Link) }
                )

                null -> Unit
            }
        }
    }
}
