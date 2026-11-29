package com.heybuddy.shared.auth

/**
 * The per-phone key a Mac hands out at pairing. Sent on every call as `Authorization: Bearer <deviceId>.<key>`.
 * The key is base64url, so it never contains the dot.
 */
data class DeviceCredential(
    val deviceId: String,
    val key: String
) {

    fun authorizationHeader() = "$BEARER$deviceId.$key"

    companion object {
        const val HEADER = "Authorization"
        private const val BEARER = "Bearer "

        fun fromAuthorizationHeader(header: String?): DeviceCredential? {
            if (header == null || !header.startsWith(BEARER)) return null
            val token = header.removePrefix(BEARER)
            val dot = token.indexOf('.')
            if (dot <= 0 || dot == token.lastIndex) return null
            return DeviceCredential(
                deviceId = token.substring(0, dot),
                key = token.substring(dot + 1)
            )
        }
    }
}
