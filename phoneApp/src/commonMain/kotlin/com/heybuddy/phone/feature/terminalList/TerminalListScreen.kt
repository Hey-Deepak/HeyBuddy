package com.heybuddy.phone.feature.terminalList

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigation.NavController
import com.heybuddy.base.ui.comp.UiEventHost
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.phone.feature.terminalList.comp.EmptyTerminals
import com.heybuddy.phone.feature.terminalList.comp.ProblemBanner
import com.heybuddy.phone.feature.terminalList.comp.TerminalRow
import com.heybuddy.phone.platform.DeviceInfo
import com.heybuddy.phone.ui.main.Screen
import com.heybuddy.phone.ui.main.navigateClearing
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalListScreen(
    navController: NavController,
    viewModel: TerminalListViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val deviceInfo = koinInject<DeviceInfo>()
    var confirmForget by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.start()
    }

    // Refresh every few seconds only while the list is on screen.
    LifecycleStartEffect(Unit) {
        viewModel.startRefreshing()
        onStopOrDispose { viewModel.stopRefreshing() }
    }

    LaunchedEffect(viewModel.phoneRemoved) {
        if (viewModel.phoneRemoved) navController.navigateClearing(Screen.LinkLost)
    }

    LaunchedEffect(viewModel.forgotten) {
        if (viewModel.forgotten) navController.navigateClearing(Screen.unlinkedStart(deviceInfo.platform))
    }

    Scaffold(
        containerColor = HeyColors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopBar(
                macName = viewModel.macName,
                reachable = viewModel.problem == null,
                onForget = { confirmForget = true }
            )
        }
    ) { padding ->
        PullToRefreshBox(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            isRefreshing = viewModel.refreshing,
            onRefresh = viewModel::refresh
        ) {
            TerminalList(
                navController = navController,
                viewModel = viewModel
            )
        }
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(text = "Forget ${viewModel.macName}?") },
            text = { Text(text = "This phone stops seeing its terminals. To link again you need a new code from the Mac.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmForget = false
                        viewModel.forgetMac()
                    }
                ) {
                    Text(text = "Forget", color = HeyColors.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmForget = false }) {
                    Text(text = "Cancel", color = HeyColors.TextMid)
                }
            }
        )
    }

    UiEventHost(
        viewModel = viewModel,
        snackbarHostState = snackbarHostState
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBar(
    macName: String,
    reachable: Boolean,
    onForget: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Column {
                Text(
                    text = macName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(color = if (reachable) HeyColors.Teal else HeyColors.Red, shape = CircleShape)
                    )
                    Text(
                        text = if (reachable) "Terminals" else "Can't reach it",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (reachable) HeyColors.TextMid else HeyColors.Red
                    )
                }
            }
        },
        actions = {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More"
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false }
            ) {
                DropdownMenuItem(
                    text = { Text(text = "Forget this Mac") },
                    onClick = {
                        menuOpen = false
                        onForget()
                    }
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = HeyColors.Background,
            titleContentColor = HeyColors.Text,
            actionIconContentColor = HeyColors.Text
        )
    )
}

@Composable
private fun TerminalList(
    navController: NavController,
    viewModel: TerminalListViewModel
) {
    val terminals = viewModel.terminals
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Can't reach the Mac
        viewModel.problem?.let { problem ->
            item {
                ProblemBanner(
                    message = problem,
                    onRetry = viewModel::refresh
                )
            }
        }

        when {
            terminals == null -> item {
                Box(
                    modifier = Modifier
                        .fillParentMaxSize()
                        .padding(bottom = 64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (viewModel.problem == null) CircularProgressIndicator(color = HeyColors.Teal)
                }
            }

            terminals.isEmpty() -> item {
                Box(
                    modifier = Modifier
                        .fillParentMaxSize()
                        .padding(bottom = 64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyTerminals()
                }
            }

            else -> items(terminals, key = { it.id }) { terminal ->
                TerminalRow(
                    folder = terminal.folder,
                    command = terminal.command,
                    age = ageText(terminal.startedAtEpochMs, viewModel.nowEpochMs),
                    live = viewModel.problem == null,
                    onClick = { navController.navigate(Screen.Terminal.route(terminal.id, terminal.folder)) }
                )
            }
        }
    }
}
