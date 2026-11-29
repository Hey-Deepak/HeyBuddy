package com.heybuddy.phone.ui.main

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.savedstate.read
import com.heybuddy.phone.di.injectViewModel
import com.heybuddy.phone.feature.connecting.ConnectingScreen
import com.heybuddy.phone.feature.connecting.ConnectingViewModel
import com.heybuddy.phone.feature.link.LinkScreen
import com.heybuddy.phone.feature.link.LinkViewModel
import com.heybuddy.phone.feature.linkLost.LinkLostScreen
import com.heybuddy.phone.feature.linkLost.LinkLostViewModel
import com.heybuddy.phone.feature.tailscaleCheck.TailscaleCheckScreen
import com.heybuddy.phone.feature.tailscaleCheck.TailscaleCheckViewModel
import com.heybuddy.phone.feature.terminal.TerminalScreen
import com.heybuddy.phone.feature.terminal.TerminalViewModel
import com.heybuddy.phone.feature.terminalList.TerminalListScreen
import com.heybuddy.phone.feature.terminalList.TerminalListViewModel
import com.heybuddy.phone.platform.QrScanner

@Composable
fun NavHostGraph(
    navController: NavHostController,
    startRoute: String,
    qrScanner: QrScanner
) {
    NavHost(
        navController = navController,
        startDestination = startRoute
    ) {
        composable(Screen.TailscaleCheck.route) {
            TailscaleCheckScreen(
                navController = navController,
                viewModel = injectViewModel<TailscaleCheckViewModel>()
            )
        }

        composable(Screen.Link.route) {
            val viewModel = injectViewModel<LinkViewModel>()
            LinkScreen(
                navController = navController,
                viewModel = viewModel,
                onScan = { qrScanner.scan(viewModel::onScanResult) }
            )
        }

        composable(Screen.Connecting.route) {
            ConnectingScreen(
                navController = navController,
                viewModel = injectViewModel<ConnectingViewModel>()
            )
        }

        composable(Screen.Terminals.route) {
            TerminalListScreen(
                navController = navController,
                viewModel = injectViewModel<TerminalListViewModel>()
            )
        }

        composable(
            route = Screen.Terminal.route,
            arguments = listOf(
                navArgument(Screen.ARG_ID) { type = NavType.StringType },
                navArgument(Screen.ARG_FOLDER) {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { entry ->
            val id = entry.arguments?.read { getStringOrNull(Screen.ARG_ID) }.orEmpty()
            val folder = entry.arguments?.read { getStringOrNull(Screen.ARG_FOLDER) }.orEmpty()
            TerminalScreen(
                navController = navController,
                viewModel = injectViewModel<TerminalViewModel>(),
                terminalId = id,
                folder = folder
            )
        }

        composable(Screen.LinkLost.route) {
            LinkLostScreen(
                navController = navController,
                viewModel = injectViewModel<LinkLostViewModel>()
            )
        }
    }
}
