package com.heybuddy.mac

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.heybuddy.mac.data.AppErrors
import com.heybuddy.mac.data.AppSettings
import com.heybuddy.mac.data.ServerUsage
import com.heybuddy.mac.di.initKoin
import com.heybuddy.mac.platform.Clipboard
import com.heybuddy.mac.platform.SingleInstance
import com.heybuddy.mac.platform.onDockIconClicked
import com.heybuddy.mac.ui.comp.HeyBuddyIcon
import com.heybuddy.mac.ui.main.App
import com.heybuddy.mac.ui.main.Screen
import com.heybuddy.server.HeyBuddyServer
import com.heybuddy.server.MacPaths
import com.heybuddy.server.PrivateFiles
import com.heybuddy.telemetry.Analytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.slf4j.LoggerFactory
import kotlin.concurrent.thread
import kotlin.system.exitProcess

private const val WINDOW_WIDTH_DP = 760
private const val WINDOW_HEIGHT_DP = 560
private const val APP_NAME = "Hey Buddy"

// Quitting waits this long at most for the last usage events.
private const val ANALYTICS_FLUSH_MILLIS = 1_500L

fun main() {
    val paths = MacPaths.default()
    PrivateFiles.ensureDir(paths.dataDir)
    // Read by logback.xml; set before the first logger exists.
    System.setProperty("heybuddy.logs", PrivateFiles.ensureDir(paths.logsDir).absolutePath)

    // A second launch just leaves: the first one already runs the server.
    val instance = SingleInstance.acquire(paths.lockFile) ?: exitProcess(0)

    val koin = initKoin(paths).koin
    val server = koin.get<HeyBuddyServer>()
    val startScreen = if (koin.get<AppSettings>().read().setupCompleted) Screen.Pair else Screen.Setup
    val analytics = koin.get<Analytics>()
    analytics.event("app_open")
    reportCrashes(analytics)
    koin.get<ServerUsage>().start(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    // Off the main thread, so the window shows at once; the screens follow the server's status.
    thread(name = "heybuddy-server", isDaemon = true) { server.start() }
    Runtime.getRuntime().addShutdownHook(Thread {
        server.stop()
        analytics.flush(ANALYTICS_FLUSH_MILLIS)
        instance.release()
    })

    val windowVisible = mutableStateOf(true)
    onDockIconClicked { windowVisible.value = true }

    application {
        val icon = remember { HeyBuddyIcon() }

        // Menu bar
        Tray(
            icon = icon,
            tooltip = APP_NAME,
            onAction = { windowVisible.value = true },
            menu = {
                Item(text = "Open $APP_NAME", onClick = { windowVisible.value = true })
                Separator()
                Item(text = "Quit $APP_NAME", onClick = ::exitApplication)
            }
        )

        // Closing only hides the window: the server keeps running for the phone.
        Window(
            onCloseRequest = { windowVisible.value = false },
            visible = windowVisible.value,
            title = APP_NAME,
            icon = icon,
            state = rememberWindowState(
                size = DpSize(WINDOW_WIDTH_DP.dp, WINDOW_HEIGHT_DP.dp),
                position = WindowPosition(Alignment.Center)
            )
        ) {
            LaunchedEffect(windowVisible.value) {
                if (windowVisible.value) window.toFront()
            }
            App(
                startScreen = startScreen,
                onCopy = Clipboard::copy
            )
        }
    }
}

/** An uncaught error is logged in full and reported by kind only; the default handling still runs after. */
private fun reportCrashes(analytics: Analytics) {
    val logger = LoggerFactory.getLogger("crash")
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        logger.error("Uncaught on ${thread.name}", error)
        AppErrors.report(analytics, error, where = "uncaught")
        analytics.flush(ANALYTICS_FLUSH_MILLIS)
        previous?.uncaughtException(thread, error)
    }
}
