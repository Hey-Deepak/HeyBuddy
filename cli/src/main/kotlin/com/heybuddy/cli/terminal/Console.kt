package com.heybuddy.cli.terminal

data class TerminalSize(
    val cols: Int,
    val rows: Int
)

/** The user's terminal: plain lines and prompts, then raw bytes while a Mac terminal is open. */
interface Console {

    fun println(text: String = "")

    fun error(text: String)

    /** Null at end of input (Ctrl-D, closed pipe). */
    fun readLine(prompt: String): String?

    fun size(): TerminalSize

    /** Called on every window resize until set back to null. */
    fun onResize(listener: ((TerminalSize) -> Unit)?)

    /** Raw mode on a clean screen; closing it always puts the terminal back as it was. */
    fun enterRaw(): AutoCloseable

    /** Raw input bytes: the count read, 0 if none came within [timeoutMillis], -1 at end of input. */
    fun read(buffer: ByteArray, timeoutMillis: Long): Int

    fun write(bytes: ByteArray)
}
