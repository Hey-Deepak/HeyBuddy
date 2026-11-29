package com.heybuddy.phone.platform

import com.heybuddy.shared.api.DevicePlatform
import platform.UIKit.UIDevice
import kotlin.experimental.ExperimentalNativeApi

actual class DeviceInfo {

    // iOS 16+ gives apps only the model ("iPhone") unless they hold a special entitlement.
    actual val name: String
        get() = UIDevice.currentDevice.name

    actual val platform = DevicePlatform.Ios

    @OptIn(ExperimentalNativeApi::class)
    actual val isDebugBuild = Platform.isDebugBinary
}
