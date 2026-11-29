package com.heybuddy.server.terminal

import com.heybuddy.server.tmux.TmuxRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * Turns scroll frames into tmux copy-mode scrolling (tmux repaints in place, so the phone has no scrollback of its own).
 * Requests are summed and applied by one worker, so a flood of frames costs one tmux call;
 * typed bytes first drop pending scrolls and leave copy-mode.
 */
class CopyModeScroller(
    private val tmux: TmuxRunner,
    private val session: String
) {

    private val pending = AtomicInteger(0)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val tmuxLock = Mutex()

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
            tmuxLock.withLock {
                val lines = pending.getAndSet(0)
                if (lines == 0) return@withLock
                val scrolled = withContext(Dispatchers.IO) { tmux.scrollPane(session, lines) }
                if (scrolled && lines > 0) maybeInCopyMode = true
            }
        }
    }

    suspend fun leaveCopyModeBeforeTyping() {
        tmuxLock.withLock {
            pending.set(0)
            if (!maybeInCopyMode) return@withLock
            withContext(Dispatchers.IO) { tmux.cancelPaneMode(session) }
            maybeInCopyMode = false
        }
    }

    companion object {
        const val MAX_SCROLL_LINES = 200
    }
}
