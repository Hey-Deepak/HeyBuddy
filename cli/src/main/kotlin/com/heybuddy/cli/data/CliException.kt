package com.heybuddy.cli.data

import com.heybuddy.shared.api.ApiError
import com.heybuddy.shared.api.ApiErrors

/** A problem the user can act on; [message] is printed as is. */
open class CliException(message: String) : Exception(message)

/** Nothing at the Mac's addresses answered as Hey Buddy. */
class UnreachableException(macName: String) : CliException(
    "Can't reach $macName. Both machines must be on the same Tailscale network, or this machine on the Mac's phone hotspot."
)

/** The Mac no longer knows this machine's key. */
class RemovedException(macName: String) : CliException(
    "This machine was removed from $macName. Run heybuddy link with a new code from the Mac."
)

class WrongCodeException(message: String) : CliException(message)

class TerminalGoneException : CliException("That terminal has ended. Run heybuddy ls to see the ones open now.")

object MacErrors {
    private const val HTTP_UNAUTHORIZED = 401
    private const val HTTP_NOT_FOUND = 404
    private const val HTTP_GONE = 410

    const val WRONG_CODE_TEXT = "That code is not right."
    const val TOO_MANY_TRIES_TEXT = "Too many wrong tries. Click New code on the Mac, then type the new code."
    const val CODE_EXPIRED_TEXT = "That code expired. Use the new one on the Mac."

    /** Turns a Mac's error answer into what the user reads. */
    fun fromResponse(status: Int, error: ApiError?, macName: String): CliException {
        return when {
            error?.error == ApiErrors.WRONG_CODE -> wrongCode(error.attemptsLeft)
            error?.error == ApiErrors.TOO_MANY_TRIES -> CliException(TOO_MANY_TRIES_TEXT)
            error?.error == ApiErrors.CODE_EXPIRED || status == HTTP_GONE -> CliException(CODE_EXPIRED_TEXT)
            error?.error == ApiErrors.UNKNOWN_DEVICE || status == HTTP_UNAUTHORIZED -> RemovedException(macName)
            status == HTTP_NOT_FOUND -> TerminalGoneException()
            else -> CliException("$macName answered with an error ($status).")
        }
    }

    private fun wrongCode(attemptsLeft: Int?): CliException {
        return when (attemptsLeft) {
            null -> WrongCodeException(WRONG_CODE_TEXT)
            // That was the fifth: the code is dead now.
            0 -> CliException(TOO_MANY_TRIES_TEXT)
            1 -> WrongCodeException("$WRONG_CODE_TEXT 1 try left.")
            else -> WrongCodeException("$WRONG_CODE_TEXT $attemptsLeft tries left.")
        }
    }
}
