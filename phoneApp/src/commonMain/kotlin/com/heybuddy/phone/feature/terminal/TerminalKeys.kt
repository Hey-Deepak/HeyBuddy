package com.heybuddy.phone.feature.terminal

/** Bytes the key rows type into the session. */
enum class TerminalKey(val bytes: String) {
    ESC("\u001b"),
    TAB("\t"),
    SHIFT_TAB("\u001b[Z"),
    ENTER("\r"),
    UP("\u001b[A"),
    DOWN("\u001b[B"),
    RIGHT("\u001b[C"),
    LEFT("\u001b[D"),
    CTRL_C("\u0003")
}

private const val CONTROL_BYTE_OFFSET = 'a'.code - 1

/** The control byte for [letter] (a..z, any case), or null for anything else. */
fun ctrlChord(letter: Char): String? {
    val lower = letter.lowercaseChar()
    if (lower !in 'a'..'z') return null
    return (lower.code - CONTROL_BYTE_OFFSET).toChar().toString()
}
