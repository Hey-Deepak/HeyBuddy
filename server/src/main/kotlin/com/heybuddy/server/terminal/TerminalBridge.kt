package com.heybuddy.server.terminal

import com.pty4j.PtyProcess
import com.pty4j.PtyProcessBuilder
import com.pty4j.WinSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** A live terminal: raw bytes out, typed bytes in. */
interface TerminalPipe : AutoCloseable {
    /** Completes when the terminal ends. Never decode per chunk: UTF-8 can split across them. */
    val output: Flow<ByteArray>

    fun write(bytes: ByteArray)

    fun resize(cols: Int, rows: Int)
}

typealias TerminalPipeFactory = (terminalId: String, cols: Int, rows: Int) -> TerminalPipe

/** Attaches to a tmux session in a pseudo-terminal. [close] detaches; the session keeps running. */
class TerminalBridge(
    tmuxCommand: List<String>,
    sessionName: String,
    cols: Int,
    rows: Int
) : TerminalPipe {

    private val process: PtyProcess
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val chunks = Channel<ByteArray>(OUTPUT_BUFFER_CHUNKS)
    private val closed = AtomicBoolean(false)

    override val output: Flow<ByteArray> = chunks.receiveAsFlow()

    init {
        // -u: the app may run without a UTF-8 locale, and tmux would then mangle non-ASCII. "=" forces an exact name match.
        val env = System.getenv().toMutableMap().apply {
            put("TERM", "xterm-256color")
            remove("TMUX")
        }
        process = PtyProcessBuilder((tmuxCommand + listOf("-u", "attach-session", "-t", "=$sessionName")).toTypedArray())
            .setEnvironment(env)
            .setInitialColumns(cols.coerceIn(MIN_COLS, MAX_COLS))
            .setInitialRows(rows.coerceIn(MIN_ROWS, MAX_ROWS))
            .start()
        scope.launch { pump() }
    }

    private suspend fun pump() {
        val buffer = ByteArray(READ_BUFFER_BYTES)
        try {
            val input = process.inputStream
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                chunks.send(buffer.copyOf(read))
            }
        } catch (_: IOException) {
            // The pty reports EIO once the child exits: end of output.
        } finally {
            chunks.close()
        }
    }

    @Synchronized
    override fun write(bytes: ByteArray) {
        if (closed.get()) return
        try {
            process.outputStream.apply {
                write(bytes)
                flush()
            }
        } catch (_: IOException) {
            // Already gone; the end of output tells the caller.
        }
    }

    override fun resize(cols: Int, rows: Int) {
        if (closed.get()) return
        process.winSize = WinSize(cols.coerceIn(MIN_COLS, MAX_COLS), rows.coerceIn(MIN_ROWS, MAX_ROWS))
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        process.destroy()
        // destroy() leaves the streams open; closing the input also unblocks the pump's read.
        runCatching { process.inputStream.close() }
        runCatching { process.outputStream.close() }
        chunks.close()
        scope.cancel()
    }

    companion object {
        const val MIN_COLS = 20
        const val MAX_COLS = 300
        const val MIN_ROWS = 5
        const val MAX_ROWS = 120
        private const val READ_BUFFER_BYTES = 8 * 1024
        private const val OUTPUT_BUFFER_CHUNKS = 64
    }
}
