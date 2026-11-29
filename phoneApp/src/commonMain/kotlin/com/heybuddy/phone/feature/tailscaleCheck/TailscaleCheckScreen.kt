package com.heybuddy.phone.feature.tailscaleCheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavController
import com.heybuddy.base.ui.comp.Status
import com.heybuddy.base.ui.comp.StatusRow
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.phone.platform.TailscaleState
import com.heybuddy.phone.ui.comp.PrimaryButton
import com.heybuddy.phone.ui.comp.QuietButton
import com.heybuddy.phone.ui.main.Screen
import com.heybuddy.phone.ui.main.navigateClearing

@Composable
fun TailscaleCheckScreen(
    navController: NavController,
    viewModel: TailscaleCheckViewModel
) {
    // Back from the Play Store or Tailscale's own app lands here, so check again every time.
    LifecycleResumeEffect(Unit) {
        viewModel.check()
        onPauseOrDispose { }
    }

    LaunchedEffect(viewModel.state, viewModel.skipped) {
        if (viewModel.state == TailscaleState.On || viewModel.state == TailscaleState.Unknown || viewModel.skipped) {
            navController.navigateClearing(Screen.Link)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = HeyColors.Background
    ) {
        when (val state = viewModel.state) {
            TailscaleState.Missing, TailscaleState.Off -> NeedsTailscale(
                state = state,
                onGetTailscale = viewModel::getTailscale,
                onSkip = viewModel::skip
            )

            else -> Checking()
        }
    }
}

@Composable
private fun Checking() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(color = HeyColors.Teal)
            Text(
                text = "Getting this phone ready",
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@Composable
private fun NeedsTailscale(
    state: TailscaleState,
    onGetTailscale: () -> Unit,
    onSkip: () -> Unit
) {
    val installed = state == TailscaleState.Off
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Title
        Text(
            modifier = Modifier.padding(top = 24.dp),
            text = "One thing first",
            style = MaterialTheme.typography.headlineSmall,
            color = HeyColors.Amber
        )
        Text(
            text = "Your phone reaches your Mac through Tailscale. It takes a minute.",
            style = MaterialTheme.typography.bodyLarge,
            color = HeyColors.TextMid
        )

        // Steps
        Column {
            StatusRow(
                status = if (installed) Status.Done else Status.NeedsUser,
                title = "Install Tailscale",
                detail = if (installed) "Installed" else "From the Play Store"
            )
            StatusRow(
                status = if (installed) Status.NeedsUser else Status.NotYet,
                title = "Sign in",
                detail = "Same account as your Mac"
            )
            StatusRow(
                status = if (installed) Status.NeedsUser else Status.NotYet,
                title = "Turn it on",
                detail = "Android asks to allow a VPN"
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // Actions
        PrimaryButton(
            text = if (installed) "Open Tailscale" else "Get Tailscale",
            onClick = onGetTailscale
        )
        QuietButton(
            text = "I'll use USB or my phone's hotspot",
            onClick = onSkip
        )
    }
}
