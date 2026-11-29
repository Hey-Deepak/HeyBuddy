package com.heybuddy.phone.feature.link

import com.heybuddy.shared.HeyBuddy
import com.heybuddy.shared.pairing.PairingCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class CodeInputTest {

    @Test
    fun addsDashesAndCapitalsWhileTyping() {
        assertEquals("K7QM", CodeInput.format("k7qm"))
        assertEquals("K7QM-2", CodeInput.format("k7qm2"))
        assertEquals("K7QM-2XAB-CD9F", CodeInput.format("k7qm2xabcd9f"))
    }

    @Test
    fun forgivesSpacesDashesAndLookAlikes() {
        assertEquals("K7QM-2XAB-C091", CodeInput.format(" k7qm - 2xab  cO9l "))
        assertEquals("1100-0000-0000", CodeInput.format("iL00 0000 0000"))
    }

    @Test
    fun dropsLettersThatAreNotInTheCodeAndStopsAtTwelve() {
        assertEquals("K7QM-2XAB-CD9F", CodeInput.format("K7QM-2XAB-CD9F-EXTRA"))
        assertEquals("K7QM", CodeInput.format("K7QU!M"))
    }

    @Test
    fun aFormattedCodeParsesBack() {
        val code = PairingCode(macAddress = "100.95.82.94", port = HeyBuddy.DEFAULT_PORT, secret = 4242)
        val typed = code.toText().lowercase().replace("-", "")

        assertNotNull(PairingCode.parse(CodeInput.format(typed)))
        assertEquals(code, PairingCode.parse(CodeInput.format(typed)))
    }
}
