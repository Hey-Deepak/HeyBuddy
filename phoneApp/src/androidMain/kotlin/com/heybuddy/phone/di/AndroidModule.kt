package com.heybuddy.phone.di

import android.content.Context
import com.heybuddy.phone.platform.Analytics
import com.heybuddy.phone.platform.AndroidAnalytics
import com.heybuddy.phone.platform.DeviceInfo
import com.heybuddy.phone.platform.LoopbackGate
import com.heybuddy.phone.platform.SecureStore
import com.heybuddy.phone.platform.Settings
import com.heybuddy.phone.platform.TailscaleStatus
import com.heybuddy.phone.platform.UsbLoopbackGate
import org.koin.dsl.module

fun androidModule(context: Context, analytics: AndroidAnalytics) = module {
    single { analytics }
    single<Analytics> { analytics }
    single { Settings(context) }
    single { SecureStore(context) }
    single { DeviceInfo(context) }
    single { TailscaleStatus(context) }
    single<LoopbackGate> { UsbLoopbackGate(context) }
}
