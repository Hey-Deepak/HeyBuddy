package com.heybuddy.base.ui.comp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.heybuddy.base.BaseViewModel
import com.heybuddy.base.UiEvent
import com.heybuddy.base.ui.theme.HeyColors

/** Shows a view model's toasts (in [snackbarHostState]), message dialogs and loader. Put it once per screen. */
@Composable
fun UiEventHost(
    viewModel: BaseViewModel,
    snackbarHostState: SnackbarHostState
) {
    var dialog by remember { mutableStateOf<UiEvent.MessageDialog?>(null) }
    var loader by remember { mutableStateOf<UiEvent.ShowLoader?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.uiEvents.collect { event ->
            when (event) {
                is UiEvent.Toast -> snackbarHostState.showSnackbar(event.message)
                is UiEvent.MessageDialog -> dialog = event
                is UiEvent.ShowLoader -> loader = event
                UiEvent.HideLoader -> loader = null
            }
        }
    }

    dialog?.let { shown ->
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(text = shown.title) },
            text = { Text(text = shown.message) },
            confirmButton = {
                TextButton(onClick = { dialog = null }) {
                    Text(text = "OK")
                }
            }
        )
    }

    loader?.let { shown ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HeyColors.Background.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(color = HeyColors.Amber)
                if (shown.message.isNotEmpty()) {
                    Text(text = shown.message, color = HeyColors.TextMid)
                }
            }
        }
    }
}
