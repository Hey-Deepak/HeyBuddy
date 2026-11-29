package com.heybuddy.phone.platform

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings as AndroidSettings

/** Open only with USB debugging on and the phone on USB power: then a cable to the Mac's `adb reverse` is likely. */
class UsbLoopbackGate(
    private val adbEnabled: () -> Boolean,
    private val plugged: () -> Int
) : LoopbackGate {

    constructor(context: Context) : this(
        adbEnabled = { AndroidSettings.Global.getInt(context.contentResolver, AndroidSettings.Global.ADB_ENABLED, 0) == 1 },
        // The sticky battery broadcast answers at once, without registering a real receiver.
        plugged = {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                ?: 0
        }
    )

    override fun isOpen() = adbEnabled() && plugged() == BatteryManager.BATTERY_PLUGGED_USB
}
