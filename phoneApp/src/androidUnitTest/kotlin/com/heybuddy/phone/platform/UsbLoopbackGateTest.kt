package com.heybuddy.phone.platform

import android.os.BatteryManager
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UsbLoopbackGateTest {

    private fun gate(adbEnabled: Boolean, plugged: Int) = UsbLoopbackGate(adbEnabled = { adbEnabled }, plugged = { plugged })

    @Test
    fun opensOnlyWithUsbDebuggingOnUsbPower() {
        assertTrue(gate(adbEnabled = true, plugged = BatteryManager.BATTERY_PLUGGED_USB).isOpen())
    }

    @Test
    fun staysClosedWithoutUsbDebugging() {
        assertFalse(gate(adbEnabled = false, plugged = BatteryManager.BATTERY_PLUGGED_USB).isOpen())
    }

    @Test
    fun staysClosedOnChargerOrBattery() {
        assertFalse(gate(adbEnabled = true, plugged = BatteryManager.BATTERY_PLUGGED_AC).isOpen())
        assertFalse(gate(adbEnabled = true, plugged = BatteryManager.BATTERY_PLUGGED_WIRELESS).isOpen())
        assertFalse(gate(adbEnabled = true, plugged = 0).isOpen())
    }
}
