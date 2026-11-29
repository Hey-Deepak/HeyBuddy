package com.heybuddy.mac.ui.main

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.heybuddy.mac.feature.pair.PairScreen
import com.heybuddy.mac.feature.setup.SetupScreen
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun NavHostGraph(
    navController: NavHostController,
    startScreen: Screen,
    onCopy: (String) -> Unit
) {
    NavHost(
        navController = navController,
        startDestination = startScreen.route
    ) {
        composable(route = Screen.Setup.route) {
            SetupScreen(
                navController = navController,
                viewModel = koinViewModel()
            )
        }
        composable(route = Screen.Pair.route) {
            PairScreen(
                navController = navController,
                viewModel = koinViewModel(),
                onCopy = onCopy
            )
        }
    }
}
