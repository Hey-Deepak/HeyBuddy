package com.heybuddy.cli.data

import com.heybuddy.shared.auth.DeviceCredential
import kotlinx.serialization.Serializable

/** One Mac this machine is linked to. The key goes only to a host that proved itself with [com.heybuddy.shared.auth.MacProof]. */
@Serializable
data class LinkedMac(
    val name: String,
    val hosts: List<String>,
    val port: Int,
    val deviceId: String,
    val key: String,
    val lastGoodHost: String
) {

    val credential get() = DeviceCredential(deviceId = deviceId, key = key)

    /** Last good host first, then the link's others; never loopback, since no cable joins two computers. */
    fun hostsToTry(): List<String> {
        return withoutLoopback(listOf(lastGoodHost) + hosts)
    }

    companion object {
        private val HOST = Regex("^[A-Za-z0-9.:\\-]{1,253}$")

        /** A link is outside input: keep only plain names and IP addresses. */
        fun isValidHost(host: String) = HOST.matches(host)

        fun isLoopback(host: String): Boolean {
            val lower = host.lowercase()
            return lower == "localhost" || lower == "::1" || lower.startsWith("127.")
        }

        fun withoutLoopback(hosts: List<String>): List<String> {
            return hosts.filter { it.isNotBlank() && !isLoopback(it) }.distinct()
        }
    }
}
