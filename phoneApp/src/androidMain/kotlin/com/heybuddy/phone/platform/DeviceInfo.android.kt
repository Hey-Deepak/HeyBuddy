package com.heybuddy.phone.platform

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import com.heybuddy.shared.api.DevicePlatform
import android.provider.Settings as AndroidSettings

actual class DeviceInfo(private val context: Context) {

    // The name the owner gave the phone, else its model ("Pixel 8").
    actual val name: String
        get() = AndroidSettings.Global.getString(context.contentResolver, AndroidSettings.Global.DEVICE_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: Build.MODEL

    actual val platform = DevicePlatform.Android

    actual val isDebugBuild = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
}
