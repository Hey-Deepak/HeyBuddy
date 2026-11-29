package com.heybuddy.cli.data

import com.heybuddy.shared.api.ApiError
import com.heybuddy.shared.api.ApiErrors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MacErrorsTest {

    private fun map(status: Int, error: String?, attemptsLeft: Int? = null) =
        MacErrors.fromResponse(status, error?.let { ApiError(error = it, attemptsLeft = attemptsLeft) }, "deepaks-mac")

    @Test
    fun aWrongCodeSaysHowManyTriesAreLeft() {
        val wrong = map(401, ApiErrors.WRONG_CODE, attemptsLeft = 3)

        assertIs<WrongCodeException>(wrong)
        assertEquals("That code is not right. 3 tries left.", wrong.message)
        assertEquals("That code is not right. 1 try left.", map(401, ApiErrors.WRONG_CODE, attemptsLeft = 1).message)
    }

    @Test
    fun theFifthWrongTryOrABurnedCodeAsksForANewCode() {
        assertEquals(MacErrors.TOO_MANY_TRIES_TEXT, map(401, ApiErrors.WRONG_CODE, attemptsLeft = 0).message)
        assertEquals(MacErrors.TOO_MANY_TRIES_TEXT, map(410, ApiErrors.TOO_MANY_TRIES).message)
    }

    @Test
    fun anExpiredCode() {
        assertEquals(MacErrors.CODE_EXPIRED_TEXT, map(410, ApiErrors.CODE_EXPIRED).message)
    }

    @Test
    fun anUnknownKeyMeansThisMachineWasRemoved() {
        assertIs<RemovedException>(map(401, ApiErrors.UNKNOWN_DEVICE))
        assertIs<RemovedException>(map(401, null))
    }

    @Test
    fun aMissingTerminal() {
        assertIs<TerminalGoneException>(map(404, "unknown_terminal"))
    }

    @Test
    fun unreachableNamesTailscaleAndTheHotspot() {
        val message = UnreachableException("deepaks-mac").message.orEmpty()

        assertTrue(message.contains("Tailscale"))
        assertTrue(message.contains("hotspot"))
    }
}
