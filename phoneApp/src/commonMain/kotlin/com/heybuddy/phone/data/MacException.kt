package com.heybuddy.phone.data

import com.heybuddy.base.BusinessException
import com.heybuddy.shared.api.ApiError
import com.heybuddy.shared.api.ApiErrors

/** What can go wrong talking to the Mac, beyond a message to show: screens react to each kind differently. */
sealed class MacException(message: String) : Exception(message) {
    class Unreachable : MacException("Can't reach your Mac")
    class PhoneRemoved : MacException("This phone was removed from the Mac")
    class NotFound : MacException("That terminal is gone")

    companion object {
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_GONE = 410

        const val CODE_EXPIRED_TEXT = "That code expired. Use the new one on your Mac"
        const val TOO_MANY_TRIES_TEXT = "Too many wrong tries. Click New code on your Mac, then type the new code."
        const val WRONG_CODE_TEXT = "That code is not right"
        private const val MAC_ERROR_TEXT = "Your Mac answered with an error"

        /** A short, data-free name for [error], for analytics. */
        fun kindOf(error: Throwable): String {
            val message = error.message.orEmpty()
            return when {
                error is Unreachable -> "unreachable"
                error is PhoneRemoved -> "phone_removed"
                error is NotFound -> "not_found"
                error !is BusinessException -> "unexpected"
                message.startsWith(WRONG_CODE_TEXT) -> "wrong_code"
                message == TOO_MANY_TRIES_TEXT -> "too_many_tries"
                message == CODE_EXPIRED_TEXT -> "code_expired"
                message.startsWith(MAC_ERROR_TEXT) -> "mac_error"
                else -> "other"
            }
        }

        /** Turns a Mac's error answer into the exception a screen shows or reacts to. */
        fun fromResponse(status: Int, error: ApiError?): Exception {
            return when {
                error?.error == ApiErrors.WRONG_CODE -> BusinessException(wrongCodeText(error.attemptsLeft))
                error?.error == ApiErrors.TOO_MANY_TRIES -> BusinessException(TOO_MANY_TRIES_TEXT)
                error?.error == ApiErrors.CODE_EXPIRED || status == HTTP_GONE -> BusinessException(CODE_EXPIRED_TEXT)
                error?.error == ApiErrors.UNKNOWN_DEVICE || status == HTTP_UNAUTHORIZED -> PhoneRemoved()
                status == HTTP_NOT_FOUND -> NotFound()
                else -> BusinessException("$MAC_ERROR_TEXT ($status)")
            }
        }

        private fun wrongCodeText(attemptsLeft: Int?): String {
            return when (attemptsLeft) {
                null -> WRONG_CODE_TEXT
                // That was the fifth: the code is dead now.
                0 -> TOO_MANY_TRIES_TEXT
                1 -> "$WRONG_CODE_TEXT (1 try left)"
                else -> "$WRONG_CODE_TEXT ($attemptsLeft tries left)"
            }
        }
    }
}
