package com.heybuddy.mac.di

import com.heybuddy.mac.data.AppSettings
import com.heybuddy.mac.data.ServerUsage
import com.heybuddy.mac.feature.pair.PairViewModel
import com.heybuddy.mac.feature.setup.SetupViewModel
import com.heybuddy.server.HeyBuddyServer
import com.heybuddy.server.MacPaths
import com.heybuddy.server.process.ProcessRunner
import com.heybuddy.server.setup.SetupChecks
import com.heybuddy.telemetry.Analytics
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.slf4j.LoggerFactory
import java.io.File

private const val RESOURCES_DIR_PROPERTY = "compose.application.resources.dir"
private const val CLI_JARS_FOLDER = "cli"

// Set by the packaged app's launcher; `./gradlew :macApp:run` has none.
private const val APP_VERSION_PROPERTY = "jpackage.app-version"
private const val DEV_VERSION = "dev"
private const val USAGE_LOGGER = "usage"

fun initKoin(paths: MacPaths): KoinApplication {
    return startKoin {
        modules(appModule(paths))
    }
}

private fun appModule(paths: MacPaths): Module = module {
    single { paths }
    single { ProcessRunner() }
    single { HeyBuddyServer(paths = get(), processRunner = get()) }
    single { SetupChecks.create(paths = get(), processRunner = get(), cliJarsDir = bundledCliJars()) }
    single { AppSettings(get<MacPaths>().settingsFile) }
    // The trail goes to logs/heybuddy.log (logback.xml), which the user can send us.
    single { Analytics.create(dataDir = paths.dataDir, appVersion = appVersion(), trail = LoggerFactory.getLogger(USAGE_LOGGER)::info) }
    single { ServerUsage(server = get(), analytics = get()) }

    viewModel { SetupViewModel(checks = get(), settings = get(), analytics = get()) }
    viewModel { PairViewModel(server = get(), checks = get(), settings = get(), analytics = get()) }
}

// The heybuddy command's jars, copied in by the cliJars task (build.gradle.kts); absent if the app was built without them.
private fun bundledCliJars(): File? {
    return System.getProperty(RESOURCES_DIR_PROPERTY)?.let { File(it, CLI_JARS_FOLDER) }
}

private fun appVersion() = System.getProperty(APP_VERSION_PROPERTY) ?: DEV_VERSION
