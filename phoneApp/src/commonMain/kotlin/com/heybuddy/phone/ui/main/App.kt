package com.heybuddy.phone.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.navigation.compose.rememberNavController
import com.heybuddy.base.ui.theme.HeyBuddyTheme
import com.heybuddy.phone.data.LinkedMacRepository
import com.heybuddy.phone.data.PairingInbox
import com.heybuddy.phone.platform.Analytics
import com.heybuddy.phone.platform.DeviceInfo
import com.heybuddy.phone.platform.QrScanner
import com.heybuddy.phone.platform.UsageEvents
import kotlinx.coroutines.flow.filterNotNull
import org.koin.compose.KoinContext
import org.koin.compose.koinInject

@Composable
fun App(qrScanner: QrScanner) {
    KoinContext {
        HeyBuddyTheme {
            val navController = rememberNavController()
            val repository = koinInject<LinkedMacRepository>()
            val deviceInfo = koinInject<DeviceInfo>()
            val pairingInbox = koinInject<PairingInbox>()
            val analytics = koinInject<Analytics>()
            val startRoute = remember {
                if (repository.isLinked()) Screen.Terminals.route else Screen.unlinkedStart(deviceInfo.platform).route
            }

            LaunchedEffect(Unit) {
                analytics.event(UsageEvents.APP_OPEN, mapOf("linked" to repository.isLinked().toString()))
            }

            LaunchedEffect(navController) {
                navController.currentBackStackEntryFlow.collect { entry ->
                    analytics.pauseReplay(entry.destination.route !in Screen.REPLAY_ROUTES)
                }
            }

            // A scanned, typed or tapped pairing link always lands on a fresh Connecting, even over an old one.
            LaunchedEffect(pairingInbox) {
                pairingInbox.links.filterNotNull().collect {
                    navController.navigate(Screen.Connecting.route) {
                        popUpTo(Screen.Connecting.route) {
                            inclusive = true
                        }
                    }
                }
            }

            NavHostGraph(
                navController = navController,
                startRoute = startRoute,
                qrScanner = qrScanner
            )
        }
    }
}
