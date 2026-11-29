package com.heybuddy.shared.pairing

import com.heybuddy.shared.HeyBuddy

/**
 * `K7QM-2XAB-CD9F`: 12 Crockford base32 chars = Mac IPv4 (32 bits) + port choice (2) + one-time secret (26),
 * so a typed code is enough to find the Mac with no server. 26 bits suffice because 5 wrong tries burn it.
 */
data class PairingCode(
    val macAddress: String,
    val port: Int,
    val secret: Int
) {

    init {
        require(parseIpv4(macAddress) != null) { "Not an IPv4 address: $macAddress" }
        require(port in HeyBuddy.DEFAULT_PORT until HeyBuddy.DEFAULT_PORT + HeyBuddy.PORT_CHOICES) { "Port out of range: $port" }
        require(secret in 0..MAX_SECRET) { "Secret out of range" }
    }

    /** `XXXX-XXXX-XXXX` */
    fun toText(): String {
        val address = parseIpv4(macAddress)!!
        val portIndex = (port - HeyBuddy.DEFAULT_PORT).toLong()
        var bits = (address shl (PORT_BITS + SECRET_BITS)) or (portIndex shl SECRET_BITS) or secret.toLong()

        val chars = CharArray(LENGTH)
        for (index in LENGTH - 1 downTo 0) {
            chars[index] = ALPHABET[(bits and CHAR_MASK).toInt()]
            bits = bits shr BITS_PER_CHAR
        }
        return chars.concatToString().chunked(GROUP).joinToString(SEPARATOR)
    }

    companion object {
        const val LENGTH = 12
        const val MAX_SECRET = (1 shl 26) - 1

        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        private const val BITS_PER_CHAR = 5
        private const val CHAR_MASK = 0x1FL
        private const val PORT_BITS = 2
        private const val SECRET_BITS = 26
        private const val GROUP = 4
        private const val SEPARATOR = "-"

        /** Forgiving: any case, spaces or dashes, and the look-alikes O, I and L. Null if it is not a code. */
        fun parse(text: String): PairingCode? {
            val clean = normalize(text)
            if (clean.length != LENGTH) return null

            var bits = 0L
            for (char in clean) {
                val value = ALPHABET.indexOf(char)
                if (value < 0) return null
                bits = (bits shl BITS_PER_CHAR) or value.toLong()
            }

            val secret = (bits and MAX_SECRET.toLong()).toInt()
            val portIndex = ((bits shr SECRET_BITS) and 0b11).toInt()
            val address = bits shr (PORT_BITS + SECRET_BITS)
            return PairingCode(
                macAddress = formatIpv4(address),
                port = HeyBuddy.DEFAULT_PORT + portIndex,
                secret = secret
            )
        }

        /** The same code always normalizes to the same text, so the Mac can compare typed and scanned codes. */
        fun normalize(text: String): String {
            return text.uppercase()
                .filterNot { it == '-' || it.isWhitespace() }
                .map { char ->
                    when (char) {
                        'O' -> '0'
                        'I', 'L' -> '1'
                        else -> char
                    }
                }
                .joinToString("")
        }

        fun parseIpv4(text: String): Long? {
            val parts = text.split('.')
            if (parts.size != 4) return null
            var value = 0L
            for (part in parts) {
                val octet = part.toIntOrNull() ?: return null
                if (octet !in 0..255 || part.length > 3) return null
                value = (value shl 8) or octet.toLong()
            }
            return value
        }

        private fun formatIpv4(value: Long): String {
            return (3 downTo 0).joinToString(".") { shift -> ((value shr (shift * 8)) and 0xFF).toString() }
        }
    }
}
