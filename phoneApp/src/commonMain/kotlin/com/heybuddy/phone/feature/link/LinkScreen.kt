package com.heybuddy.phone.feature.link

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.heybuddy.base.ui.comp.UiEventHost
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.phone.feature.link.comp.CodeField
import com.heybuddy.phone.ui.comp.PrimaryButton
import com.heybuddy.phone.ui.comp.QuietButton

private const val PRIVACY_NOTE =
    "Hey Buddy sends anonymous usage and crash reports to improve the app. Your terminal and code never leave your devices."

@Composable
fun LinkScreen(
    navController: NavController,
    viewModel: LinkViewModel,
    onScan: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(viewModel.typing) {
        if (viewModel.typing) focusRequester.requestFocus()
    }

    Scaffold(
        containerColor = HeyColors.Background,
        // Above the keyboard, which is usually open on this screen.
        snackbarHost = {
            SnackbarHost(
                modifier = Modifier.imePadding(),
                hostState = snackbarHostState
            )
        }
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Title
            Text(
                modifier = Modifier.padding(top = 24.dp),
                text = "Link your Mac",
                style = MaterialTheme.typography.headlineSmall,
                color = HeyColors.Amber
            )
            Text(
                text = "Open Hey Buddy on your Mac. It shows a QR picture and a code.",
                style = MaterialTheme.typography.bodyLarge,
                color = HeyColors.TextMid
            )

            if (viewModel.typing) {
                TypeCode(
                    viewModel = viewModel,
                    focusRequester = focusRequester
                )
            } else {
                ScanCode(
                    onScan = onScan,
                    onType = viewModel::showTyping
                )
            }

            // Privacy
            Text(
                modifier = Modifier.fillMaxWidth(),
                text = PRIVACY_NOTE,
                style = MaterialTheme.typography.bodySmall,
                color = HeyColors.TextDim,
                textAlign = TextAlign.Center
            )
        }
    }

    UiEventHost(
        viewModel = viewModel,
        snackbarHostState = snackbarHostState
    )
}

@Composable
private fun ColumnScope.ScanCode(
    onScan: () -> Unit,
    onType: () -> Unit
) {
    // Picture of what to look for
    Spacer(modifier = Modifier.weight(1f))
    Icon(
        modifier = Modifier
            .size(140.dp)
            .align(Alignment.CenterHorizontally),
        imageVector = Icons.Filled.QrCode2,
        contentDescription = null,
        tint = HeyColors.Border
    )
    Text(
        modifier = Modifier.fillMaxWidth(),
        text = "Point the camera at the code on your Mac",
        style = MaterialTheme.typography.bodyMedium,
        color = HeyColors.TextDim,
        textAlign = TextAlign.Center
    )
    Spacer(modifier = Modifier.weight(1f))

    // Actions
    PrimaryButton(
        text = "Scan the code on your Mac",
        icon = Icons.Filled.QrCodeScanner,
        onClick = onScan
    )
    QuietButton(
        text = "No camera? Type the code",
        onClick = onType
    )
}

@Composable
private fun TypeCode(
    viewModel: LinkViewModel,
    focusRequester: FocusRequester
) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CodeField(
            modifier = Modifier.padding(top = 12.dp),
            value = viewModel.code,
            error = viewModel.codeError,
            focusRequester = focusRequester,
            onValueChange = viewModel::onCodeChange,
            onDone = viewModel::connect
        )
        PrimaryButton(
            text = "Connect",
            enabled = viewModel.canConnect,
            onClick = viewModel::connect
        )
        QuietButton(
            text = "Scan instead",
            onClick = viewModel::showScan
        )
    }
}
