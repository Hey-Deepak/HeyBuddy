package com.heybuddy.shared.pairing

import com.heybuddy.shared.HeyBuddy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PairingCodeTest {

    @Test
    fun roundTripsAddressPortAndSecret() {
        val code = PairingCode(macAddress = "100.101.7.42", port = HeyBuddy.DEFAULT_PORT + 2, secret = 12_345_678)

        val text = code.toText()

        assertEquals(14, text.length)
        assertEquals(code, PairingCode.parse(text))
    }

    @Test
    fun coversTheExtremes() {
        val low = PairingCode(macAddress = "0.0.0.0", port = HeyBuddy.DEFAULT_PORT, secret = 0)
        val high = PairingCode(macAddress = "255.255.255.255", port = HeyBuddy.DEFAULT_PORT + 3, secret = PairingCode.MAX_SECRET)

        assertEquals(low, PairingCode.parse(low.toText()))
        assertEquals(high, PairingCode.parse(high.toText()))
    }

    @Test
    fun forgivesTypingMistakes() {
        val code = PairingCode(macAddress = "192.168.43.10", port = HeyBuddy.DEFAULT_PORT, secret = 4242)
        val typed = code.toText().lowercase().replace("-", " ").replace('0', 'o').replace('1', 'l')

        assertEquals(code, PairingCode.parse(typed))
    }

    @Test
    fun rejectsWrongLengthAndLetters() {
        assertNull(PairingCode.parse("ABCD-EFGH"))
        assertNull(PairingCode.parse("ABCD-EFGH-UUUU"))
        assertNull(PairingCode.parse(""))
    }

    @Test
    fun parsesOnlyRealIpv4() {
        assertNull(PairingCode.parseIpv4("100.1.2"))
        assertNull(PairingCode.parseIpv4("100.1.2.256"))
        assertEquals(0x64650000L, PairingCode.parseIpv4("100.101.0.0"))
    }
}
