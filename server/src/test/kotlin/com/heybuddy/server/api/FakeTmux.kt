package com.heybuddy.server.api

import com.heybuddy.server.terminal.TerminalPipe
import com.heybuddy.server.tmux.TmuxRunner
import com.heybuddy.server.tmux.TmuxSession
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

class FakeTmux(var sessions: List<TmuxSession>) : TmuxRunner {

    val scrolls = mutableListOf<Int>()

    override val tmuxPath = "/fake/tmux"

    override fun baseCommand() = listOf("/fake/tmux")

    override fun listSessions() = sessions

    override fun scrollPane(session: String, lines: Int): Boolean {
        scrolls.add(lines)
        return true
    }

    override fun cancelPaneMode(session: String) = Unit
}

/** Echoes typed bytes back as output, like a terminal with echo on. */
class EchoPipe : TerminalPipe {

    private val chunks = Channel<ByteArray>(Channel.UNLIMITED)
    val resizes = mutableListOf<Pair<Int, Int>>()
    var closed = false

    override val output: Flow<ByteArray> = chunks.receiveAsFlow()

    override fun write(bytes: ByteArray) {
        chunks.trySend(bytes)
    }

    override fun resize(cols: Int, rows: Int) {
        resizes.add(cols to rows)
    }

    override fun close() {
        closed = true
        chunks.close()
    }
}
