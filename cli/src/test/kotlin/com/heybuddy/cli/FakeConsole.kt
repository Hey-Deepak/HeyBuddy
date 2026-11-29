package com.heybuddy.cli

import com.heybuddy.cli.terminal.Console
import com.heybuddy.cli.terminal.TerminalSize
import java.io.ByteArrayOutputStream

/** A scripted user: typed lines for prompts, then raw keystrokes, each sent once the screen shows what it waits for. */
class FakeConsole(
    lines: List<String> = emptyList(),
    private var size: TerminalSize = TerminalSize(cols = 100, rows = 30)
) : Console {

    sealed class Key {
        abstract val waitFor: String

        class Type(override val waitFor: String, val bytes: ByteArray) : Key()

        class Resize(override val waitFor: String, val size: TerminalSize) : Key()

        class EndOfInput(override val waitFor: String) : Key()
    }

    private val lines = ArrayDeque(lines)
    private val keys = ArrayDeque<Key>()
    private val screen = ByteArrayOutputStream()
    private var resizeListener: ((TerminalSize) -> Unit)? = null

    val printed = mutableListOf<String>()
    val errors = mutableListOf<String>()
    val prompts = mutableListOf<String>()
    var rawEntered = 0
    var rawLeft = 0

    val screenText: String @Synchronized get() = screen.toString(Charsets.UTF_8)

    fun type(waitFor: String, text: String) = keys.addLast(Key.Type(waitFor, text.toByteArray()))

    fun resize(waitFor: String, cols: Int, rows: Int) = keys.addLast(Key.Resize(waitFor, TerminalSize(cols, rows)))

    fun endInput(waitFor: String) = keys.addLast(Key.EndOfInput(waitFor))

    override fun println(text: String) {
        printed.add(text)
    }

    override fun error(text: String) {
        errors.add(text)
    }

    override fun readLine(prompt: String): String? {
        prompts.add(prompt)
        return lines.removeFirstOrNull()
    }

    override fun size() = size

    override fun onResize(listener: ((TerminalSize) -> Unit)?) {
        resizeListener = listener
    }

    override fun enterRaw(): AutoCloseable {
        rawEntered++
        return AutoCloseable { rawLeft++ }
    }

    override fun read(buffer: ByteArray, timeoutMillis: Long): Int {
        val key = synchronized(this) { keys.firstOrNull()?.takeIf { screenText.contains(it.waitFor) }?.also { keys.removeFirst() } }
        when (key) {
            null -> {
                Thread.sleep(POLL_MILLIS)
                return 0
            }
            is Key.Type -> {
                key.bytes.copyInto(buffer)
                return key.bytes.size
            }
            is Key.Resize -> {
                size = key.size
                resizeListener?.invoke(key.size)
                return 0
            }
            is Key.EndOfInput -> return -1
        }
    }

    @Synchronized
    override fun write(bytes: ByteArray) {
        screen.write(bytes)
    }

    private companion object {
        const val POLL_MILLIS = 10L
    }
}
