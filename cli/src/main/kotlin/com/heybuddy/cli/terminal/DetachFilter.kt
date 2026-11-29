package com.heybuddy.cli.terminal

import java.io.ByteArrayOutputStream

/**
 * ssh's escape rule: `~` right after Enter (or first thing) starts an escape; `~.` detaches, `~~` sends one `~`,
 * and `~` before anything else is sent as typed.
 */
class DetachFilter {

    class Step(
        val forward: ByteArray,
        val detach: Boolean
    )

    private var atLineStart = true
    private var pendingTilde = false

    fun feed(bytes: ByteArray, count: Int = bytes.size): Step {
        val forward = ByteArrayOutputStream(count + 1)
        for (index in 0 until count) {
            val byte = bytes[index]
            if (pendingTilde) {
                pendingTilde = false
                when (byte) {
                    DOT -> return Step(forward = forward.toByteArray(), detach = true)
                    TILDE -> forward.write(TILDE.toInt())
                    else -> {
                        forward.write(TILDE.toInt())
                        forward.write(byte.toInt())
                    }
                }
                atLineStart = isNewline(byte)
            } else if (atLineStart && byte == TILDE) {
                pendingTilde = true
            } else {
                forward.write(byte.toInt())
                atLineStart = isNewline(byte)
            }
        }
        return Step(forward = forward.toByteArray(), detach = false)
    }

    private fun isNewline(byte: Byte) = byte == CR || byte == LF

    private companion object {
        const val TILDE = '~'.code.toByte()
        const val DOT = '.'.code.toByte()
        const val CR = '\r'.code.toByte()
        const val LF = '\n'.code.toByte()
    }
}
