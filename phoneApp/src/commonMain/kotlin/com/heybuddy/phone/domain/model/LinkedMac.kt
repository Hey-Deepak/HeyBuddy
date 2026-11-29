package com.heybuddy.phone.domain.model

import kotlinx.serialization.Serializable

/** The Mac this phone is linked to. The per-phone key is not here: it lives only in [com.heybuddy.phone.platform.SecureStore]. */
@Serializable
data class LinkedMac(
    val name: String,
    val hosts: List<String>,
    val port: Int,
    val deviceId: String,
    val lastGoodHost: String
) {

    /** Last good host first, then the others in link order, then the USB cable; no repeats. */
    fun hostsToTry(): List<String> {
        return withLoopback(listOf(lastGoodHost) + hosts)
    }

    companion object {
        // The USB cable (adb reverse) and the simulator reach the Mac here; the Mac's link never lists it.
        const val LOOPBACK = "127.0.0.1"

        private val HOST = Regex("^[A-Za-z0-9.:\\-]{1,253}$")

        /** A QR is outside input: keep only plain names and IP addresses, so a host can't smuggle a path or a script. */
        fun isValidHost(host: String) = HOST.matches(host)

        fun isLoopback(host: String) = host == LOOPBACK || host == "localhost" || host == "::1"

        fun withLoopback(hosts: List<String>): List<String> {
            return (hosts.filter { it.isNotBlank() } + LOOPBACK).distinct()
        }
    }
}
