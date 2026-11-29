package com.heybuddy.phone.platform

import platform.Foundation.NSProcessInfo

/** Open only in the simulator, where 127.0.0.1 is the Mac; on an iPhone it is the phone itself. */
class SimulatorLoopbackGate : LoopbackGate {

    override fun isOpen() = NSProcessInfo.processInfo.environment[SIMULATOR_DEVICE_NAME] != null

    companion object {
        private const val SIMULATOR_DEVICE_NAME = "SIMULATOR_DEVICE_NAME"
    }
}
