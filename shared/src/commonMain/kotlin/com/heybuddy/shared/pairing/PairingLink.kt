package com.heybuddy.shared.pairing

import com.heybuddy.shared.HeyBuddy

/**
 * What the QR holds: `heybuddy://pair?code=K7QM-2XAB-CD9F&mac=Deepak%27s%20MacBook&hosts=100.101.1.2,deepaks-macbook`.
 * The code alone is enough; [hosts] are extra addresses to try (MagicDNS name, hotspot address).
 */
data class PairingLink(
    val code: PairingCode,
    val macName: String,
    val hosts: List<String>
) {

    fun toUri(): String {
        val query = listOf(
            "code" to code.toText(),
            "mac" to macName,
            "hosts" to hosts.joinToString(",")
        ).joinToString("&") { (key, value) -> "$key=${UrlCodec.encode(value)}" }
        return "$PREFIX?$query"
    }

    /** Every address worth trying, the code's own first, without repeats. */
    fun allHosts(): List<String> {
        return (listOf(code.macAddress) + hosts).filter { it.isNotBlank() }.distinct()
    }

    companion object {
        private const val PREFIX = "${HeyBuddy.LINK_SCHEME}://${HeyBuddy.LINK_HOST_PAIR}"

        /** Accepts a full link or just a typed code. */
        fun parse(text: String): PairingLink? {
            val trimmed = text.trim()
            if (!trimmed.startsWith(PREFIX, ignoreCase = true)) {
                val code = PairingCode.parse(trimmed) ?: return null
                return PairingLink(code = code, macName = "", hosts = emptyList())
            }

            val params = trimmed.substringAfter('?', "")
                .split('&')
                .filter { it.contains('=') }
                .associate { UrlCodec.decode(it.substringBefore('=')) to UrlCodec.decode(it.substringAfter('=')) }

            val code = PairingCode.parse(params["code"].orEmpty()) ?: return null
            return PairingLink(
                code = code,
                macName = params["mac"].orEmpty(),
                hosts = params["hosts"].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
            )
        }
    }
}
