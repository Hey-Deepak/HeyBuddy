package com.heybuddy.shared.pairing

// Common code has no URLEncoder; this is percent-encoding of UTF-8 bytes, enough for link query values.
internal object UrlCodec {

    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
    private const val HEX = "0123456789ABCDEF"

    fun encode(text: String): String {
        val builder = StringBuilder()
        for (byte in text.encodeToByteArray()) {
            val char = (byte.toInt() and 0xFF).toChar()
            if (char in UNRESERVED) {
                builder.append(char)
            } else {
                val value = byte.toInt() and 0xFF
                builder.append('%').append(HEX[value shr 4]).append(HEX[value and 0xF])
            }
        }
        return builder.toString()
    }

    fun decode(text: String): String {
        val bytes = ArrayList<Byte>()
        var index = 0
        while (index < text.length) {
            val char = text[index]
            val hex = if (char == '%' && index + 2 <= text.lastIndex) {
                text.substring(index + 1, index + 3).toIntOrNull(16)
            } else {
                null
            }
            when {
                hex != null -> {
                    bytes.add(hex.toByte())
                    index += 3
                }
                char == '+' -> {
                    bytes.add(' '.code.toByte())
                    index++
                }
                else -> {
                    char.toString().encodeToByteArray().forEach { bytes.add(it) }
                    index++
                }
            }
        }
        return bytes.toByteArray().decodeToString()
    }
}
