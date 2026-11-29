package com.heybuddy.phone.data

import com.heybuddy.base.BusinessException
import com.heybuddy.shared.api.ApiError
import com.heybuddy.shared.api.ApiErrors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class MacExceptionTest {

    @Test
    fun wrongCodeSaysHowManyTriesAreLeft() {
        val failure = MacException.fromResponse(401, ApiError(error = ApiErrors.WRONG_CODE, attemptsLeft = 3))

        assertIs<BusinessException>(failure)
        assertEquals("That code is not right (3 tries left)", failure.message)
    }

    @Test
    fun wrongCodeCountsDownToTheLastTry() {
        assertEquals("That code is not right (1 try left)", MacException.fromResponse(401, ApiError(ApiErrors.WRONG_CODE, 1)).message)
        assertEquals(MacException.TOO_MANY_TRIES_TEXT, MacException.fromResponse(401, ApiError(ApiErrors.WRONG_CODE, 0)).message)
    }

    @Test
    fun aBurnedCodeSaysToMakeANewOne() {
        val failure = MacException.fromResponse(410, ApiError(error = ApiErrors.TOO_MANY_TRIES))

        assertIs<BusinessException>(failure)
        assertEquals("Too many wrong tries. Click New code on your Mac, then type the new code.", failure.message)
    }

    @Test
    fun expiredCodePointsToTheNewOne() {
        val failure = MacException.fromResponse(410, ApiError(error = ApiErrors.CODE_EXPIRED))

        assertIs<BusinessException>(failure)
        assertEquals("That code expired. Use the new one on your Mac", failure.message)
    }

    @Test
    fun unknownDeviceMeansThisPhoneWasRemoved() {
        val failure = MacException.fromResponse(401, ApiError(error = ApiErrors.UNKNOWN_DEVICE))

        assertIs<MacException.PhoneRemoved>(failure)
        assertEquals("This phone was removed from the Mac", failure.message)
    }

    @Test
    fun aBare401IsAlsoARemovedPhone() {
        assertIs<MacException.PhoneRemoved>(MacException.fromResponse(401, null))
    }

    @Test
    fun otherAnswersKeepTheirStatus() {
        assertIs<MacException.NotFound>(MacException.fromResponse(404, null))
        assertEquals("Your Mac answered with an error (500)", MacException.fromResponse(500, null).message)
    }
}
