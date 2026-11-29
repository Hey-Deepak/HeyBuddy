package com.heybuddy.cli.terminal

import org.jline.terminal.Attributes
import org.jline.terminal.Attributes.ControlChar
import org.jline.terminal.Attributes.InputFlag
import org.jline.terminal.Attributes.LocalFlag
import org.jline.terminal.Attributes.OutputFlag
import org.jline.terminal.Terminal
import org.jline.terminal.TerminalBuilder
import org.jline.utils.NonBlockingInputStream
import java.util.EnumSet
import java.util.concurrent.atomic.AtomicBoolean

/** [Console] on the real terminal through JLine (Mac, Linux, Windows). */
class JLineConsole : Console {

    private val terminal: Terminal by lazy {
        TerminalBuilder.builder()
            .system(true)
            .dumb(true)
            .build()
    }

    override fun println(text: String) {
        val writer = terminal.writer()
        writer.print(text)
        writer.print(NEWLINE)
        writer.flush()
    }

    override fun error(text: String) {
        System.err.println(text)
        System.err.flush()
    }

    override fun readLine(prompt: String): String? {
        val writer = terminal.writer()
        writer.print(prompt)
        writer.flush()
        val reader = terminal.reader()
        val line = StringBuilder()
        while (true) {
            val char = reader.read()
            when {
                char < 0 -> return line.takeIf { it.isNotEmpty() }?.toString()
                char == '\n'.code -> return line.toString().trimEnd('\r')
                else -> line.append(char.toChar())
            }
        }
    }

    override fun size(): TerminalSize {
        val size = terminal.size
        return TerminalSize(
            cols = size.columns.takeIf { it > 0 } ?: DEFAULT_COLS,
            rows = size.rows.takeIf { it > 0 } ?: DEFAULT_ROWS
        )
    }

    override fun onResize(listener: ((TerminalSize) -> Unit)?) {
        if (listener == null) {
            terminal.handle(Terminal.Signal.WINCH, Terminal.SignalHandler.SIG_DFL)
        } else {
            terminal.handle(Terminal.Signal.WINCH) { listener(size()) }
        }
    }

    override fun enterRaw(): AutoCloseable {
        val saved = terminal.attributes
        terminal.attributes = rawAttributes(saved)
        write(ENTER_SCREEN.toByteArray())

        val restored = AtomicBoolean(false)
        val restore = {
            if (restored.compareAndSet(false, true)) {
                runCatching {
                    write(LEAVE_SCREEN.toByteArray())
                    terminal.attributes = saved
                }
            }
        }
        // A kill (SIGTERM, a closed window) must not leave the user's terminal raw.
        val hook = Thread { restore() }
        Runtime.getRuntime().addShutdownHook(hook)
        return AutoCloseable {
            restore()
            runCatching { Runtime.getRuntime().removeShutdownHook(hook) }
        }
    }

    override fun read(buffer: ByteArray, timeoutMillis: Long): Int {
        val input = terminal.input()
        if (input !is NonBlockingInputStream) return input.read(buffer)
        val count = input.readBuffered(buffer, 0, buffer.size, timeoutMillis)
        return if (count == NonBlockingInputStream.READ_EXPIRED) 0 else count
    }

    override fun write(bytes: ByteArray) {
        val output = terminal.output()
        output.write(bytes)
        output.flush()
    }

    /** Like cfmakeraw: Ctrl-C, Ctrl-Z and Enter go to the Mac as bytes, and output is passed through untouched. */
    private fun rawAttributes(saved: Attributes): Attributes {
        return Attributes(saved).apply {
            setLocalFlags(EnumSet.of(LocalFlag.ICANON, LocalFlag.ECHO, LocalFlag.IEXTEN, LocalFlag.ISIG), false)
            setInputFlags(
                EnumSet.of(
                    InputFlag.IXON,
                    InputFlag.ICRNL,
                    InputFlag.INLCR,
                    InputFlag.IGNCR,
                    InputFlag.ISTRIP,
                    InputFlag.BRKINT,
                    InputFlag.PARMRK,
                    InputFlag.INPCK
                ),
                false
            )
            setOutputFlag(OutputFlag.OPOST, false)
            setControlChar(ControlChar.VMIN, 1)
            setControlChar(ControlChar.VTIME, 0)
        }
    }

    private companion object {
        const val NEWLINE = "\n"
        const val DEFAULT_COLS = 80
        const val DEFAULT_ROWS = 24

        // Alternate screen, so leaving puts back what was on screen before.
        const val ENTER_SCREEN = "\u001b[?1049h"

        // Undo what Claude or tmux may have left on: mouse, bracketed paste, focus events, app keypad,
        // hidden cursor, colours; then the main screen.
        const val LEAVE_SCREEN = "\u001b[?1000l\u001b[?1002l\u001b[?1003l\u001b[?1006l\u001b[?2004l\u001b[?1004l" +
            "\u001b[?1l\u001b>\u001b[?25h\u001b[0m\u001b[?1049l"
    }
}
