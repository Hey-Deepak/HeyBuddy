package com.heybuddy.server.terminal

import com.heybuddy.server.tmux.TmuxRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Turns scroll frames into mouse wheel events typed into the attached pane (the phone has no scrollback of its own).
 * With mouse on, tmux hands the wheel to a fullscreen mouse app (Claude Code's fullscreen TUI) and scrolls any other
 * pane in copy-mode. Requests are summed and applied by one worker; typed bytes first drop pending scrolls and leave copy-mode.
 */
class CopyModeScroller(
    private val tmux: TmuxRunner,
    private val session: String,
    private val writeToPane: (ByteArray) -> Unit
) {

    private val pending = AtomicInteger(0)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val paneLock = Mutex()

    // Lines short of a whole wheel step wait for the next request, so slow drags still scroll. Guarded by paneLock.
    private var leftoverLines = 0

    // "Maybe" is enough: tmux can leave copy-mode on its own, and cancelling a pane not in a mode is a no-op.
    @Volatile
    private var maybeInCopyMode = false

    fun request(lines: Long) {
        val clamped = lines.coerceIn(-MAX_SCROLL_LINES.toLong(), MAX_SCROLL_LINES.toLong()).toInt()
        if (clamped == 0) return
        pending.updateAndGet { (it + clamped).coerceIn(-MAX_SCROLL_LINES, MAX_SCROLL_LINES) }
        wake.trySend(Unit)
    }

    suspend fun run() {
        for (ignored in wake) {
            paneLock.withLock {
                val lines = leftoverLines + pending.getAndSet(0)
                val steps = lines / LINES_PER_WHEEL_STEP
                leftoverLines = lines % LINES_PER_WHEEL_STEP
                if (steps == 0) return@withLock
                val event = if (steps > 0) WHEEL_UP else WHEEL_DOWN
                withContext(Dispatchers.IO) { writeToPane(event.repeat(abs(steps)).toByteArray()) }
                if (steps > 0) maybeInCopyMode = true
            }
        }
    }

    suspend fun leaveCopyModeBeforeTyping() {
        paneLock.withLock {
            pending.set(0)
            leftoverLines = 0
            if (!maybeInCopyMode) return@withLock
            withContext(Dispatchers.IO) { tmux.cancelPaneMode(session) }
            maybeInCopyMode = false
        }
    }

    companion object {
        const val MAX_SCROLL_LINES = 200
        private const val LINES_PER_WHEEL_STEP = 3

        // SGR mouse reports at the pane's top-left cell: button 64 is wheel up, 65 wheel down.
        private const val WHEEL_UP = "\u001b[<64;1;1M"
        private const val WHEEL_DOWN = "\u001b[<65;1;1M"
    }
}
