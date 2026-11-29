package com.heybuddy.phone.di

import com.heybuddy.phone.platform.Analytics
import com.heybuddy.phone.platform.DeviceInfo
import com.heybuddy.phone.platform.IosAnalytics
import com.heybuddy.phone.platform.LoopbackGate
import com.heybuddy.phone.platform.SecureStore
import com.heybuddy.phone.platform.Settings
import com.heybuddy.phone.platform.SimulatorLoopbackGate
import com.heybuddy.phone.platform.SwiftAnalytics
import com.heybuddy.phone.platform.TailscaleStatus
import org.koin.dsl.module

fun iosModule(analytics: IosAnalytics) = module {
    single { analytics }
    single<Analytics> { SwiftAnalytics(analytics) }
    single { Settings() }
    single { SecureStore() }
    single { DeviceInfo() }
    single { TailscaleStatus() }
    single<LoopbackGate> { SimulatorLoopbackGate() }
}
