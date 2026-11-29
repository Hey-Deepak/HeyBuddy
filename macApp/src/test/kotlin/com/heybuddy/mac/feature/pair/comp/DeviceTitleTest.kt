package com.heybuddy.mac.feature.pair.comp

import com.heybuddy.server.devices.PairedDevice
import com.heybuddy.shared.api.DevicePlatform
import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceTitleTest {

    private fun device(name: String, platform: DevicePlatform) = PairedDevice(
        id = "a1",
        name = name,
        platform = platform,
        keySha256 = "00",
        pairedAtEpochMs = 0,
        lastSeenEpochMs = 0
    )

    @Test
    fun phonesAndComputersReadDifferently() {
        assertEquals("Phone: Pixel 8", deviceTitle(device("Pixel 8", DevicePlatform.Android)))
        assertEquals("Phone: Deepak's iPhone", deviceTitle(device("Deepak's iPhone", DevicePlatform.Ios)))
        assertEquals("Mac: deepaks-air", deviceTitle(device("deepaks-air", DevicePlatform.Mac)))
        assertEquals("Linux: build-box", deviceTitle(device("build-box", DevicePlatform.Linux)))
        assertEquals("Windows: DESKTOP-7", deviceTitle(device("DESKTOP-7", DevicePlatform.Windows)))
    }
}
