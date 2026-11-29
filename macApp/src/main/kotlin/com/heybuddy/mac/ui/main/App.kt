package com.heybuddy.mac.ui.main

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import com.heybuddy.base.ui.theme.HeyBuddyTheme
import com.heybuddy.base.ui.theme.HeyColors

@Composable
fun App(
    startScreen: Screen,
    onCopy: (String) -> Unit
) {
    HeyBuddyTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = HeyColors.Background
        ) {
            NavHostGraph(
                navController = rememberNavController(),
                startScreen = startScreen,
                onCopy = onCopy
            )
        }
    }
}
