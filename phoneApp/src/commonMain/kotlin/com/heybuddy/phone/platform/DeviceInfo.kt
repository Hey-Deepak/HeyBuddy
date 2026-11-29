package com.heybuddy.phone.platform

import com.heybuddy.shared.api.DevicePlatform

expect class DeviceInfo {
    /** What the Mac shows in its phone list, e.g. "Pixel 8" or "Deepak's iPhone". */
    val name: String
    val platform: DevicePlatform
    val isDebugBuild: Boolean
}
