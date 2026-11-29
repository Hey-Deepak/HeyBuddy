package com.heybuddy.phone.di

import com.heybuddy.phone.data.LinkedMacRepository
import com.heybuddy.phone.data.MacClient
import com.heybuddy.phone.data.PairingInbox
import com.heybuddy.phone.feature.connecting.ConnectingViewModel
import com.heybuddy.phone.feature.link.LinkViewModel
import com.heybuddy.phone.feature.linkLost.LinkLostViewModel
import com.heybuddy.phone.feature.tailscaleCheck.TailscaleCheckViewModel
import com.heybuddy.phone.feature.terminal.TerminalViewModel
import com.heybuddy.phone.feature.terminalList.TerminalListViewModel
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.mp.KoinPlatform

val appModule = module {
    single { createHttpClient() }
    single { MacClient(get(), get()) }
    single { LinkedMacRepository(get(), get(), get()) }
    single { PairingInbox() }

    viewModel { TailscaleCheckViewModel(get(), get()) }
    viewModel { LinkViewModel(get(), get()) }
    viewModel { ConnectingViewModel(get(), get(), get(), get(), get()) }
    viewModel { TerminalListViewModel(get(), get()) }
    viewModel { TerminalViewModel(get(), get(), get()) }
    viewModel { LinkLostViewModel(get(), get()) }
}

/** Safe to call more than once: iOS may hand over a link before the first screen is built. */
fun initKoin(platformModule: Module) {
    if (KoinPlatform.getKoinOrNull() != null) return
    startKoin {
        modules(platformModule, appModule)
    }
}

// The engine (OkHttp / Darwin) comes from the platform's dependencies.
private fun createHttpClient(): HttpClient {
    return HttpClient {
        expectSuccess = false
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
        install(HttpTimeout)
    }
}
