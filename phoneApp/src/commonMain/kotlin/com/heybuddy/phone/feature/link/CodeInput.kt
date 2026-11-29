package com.heybuddy.phone.feature.link

import com.heybuddy.shared.pairing.PairingCode

/** What the code field shows while typing: `K7QM-2XAB-CD9F`, whatever the case, spaces or look-alikes typed. */
object CodeInput {

    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private const val GROUP = 4
    private const val SEPARATOR = "-"

    fun format(typed: String): String {
        return PairingCode.normalize(typed)
            .filter { it in ALPHABET }
            .take(PairingCode.LENGTH)
            .chunked(GROUP)
            .joinToString(SEPARATOR)
    }
}
