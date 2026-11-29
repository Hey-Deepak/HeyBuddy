package com.heybuddy.phone.platform

/** Whether 127.0.0.1 may be tried: an app on the phone could listen there and relay /hello to the real Mac. */
fun interface LoopbackGate {
    fun isOpen(): Boolean
}
