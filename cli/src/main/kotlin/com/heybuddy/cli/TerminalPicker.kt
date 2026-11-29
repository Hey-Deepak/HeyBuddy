package com.heybuddy.cli

import com.heybuddy.cli.data.LinkedMac
import com.heybuddy.cli.data.MacTerminal

/** Picking terminals and Macs by what the user typed, and the numbered list they pick from. */
object TerminalPicker {

    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val DAY_MS = 24 * HOUR_MS
    private const val GAP = "  "

    /** An exact folder or id wins; otherwise every terminal whose folder or id contains [query], any case. */
    fun matching(terminals: List<MacTerminal>, query: String): List<MacTerminal> {
        val wanted = query.lowercase()
        val exact = terminals.filter { it.session.folder.lowercase() == wanted || it.session.id.lowercase() == wanted }
        if (exact.size == 1) return exact
        return terminals.filter { wanted in it.session.folder.lowercase() || wanted in it.session.id.lowercase() }
    }

    /** Same rule for Mac names. */
    fun matchingMacs(macs: List<LinkedMac>, query: String): List<LinkedMac> {
        val wanted = query.lowercase()
        val exact = macs.filter { it.name.lowercase() == wanted }
        if (exact.size == 1) return exact
        return macs.filter { wanted in it.name.lowercase() }
    }

    /** `  1  deepaks-mac  my-project  claude · 4m` */
    fun table(terminals: List<MacTerminal>, nowEpochMs: Long): List<String> {
        val numberWidth = terminals.size.toString().length
        val macWidth = terminals.maxOf { it.mac.name.length }
        val folderWidth = terminals.maxOf { it.session.folder.length }
        return terminals.mapIndexed { index, terminal ->
            val number = (index + 1).toString().padStart(numberWidth)
            val age = ageText(terminal.session.startedAtEpochMs, nowEpochMs)
            GAP + number + GAP + terminal.mac.name.padEnd(macWidth) + GAP +
                terminal.session.folder.padEnd(folderWidth) + GAP + "${terminal.session.command} · $age"
        }
    }

    /** "just now", "5m", "2h", "3d": how long ago a terminal started. */
    fun ageText(startedAtEpochMs: Long, nowEpochMs: Long): String {
        val age = (nowEpochMs - startedAtEpochMs).coerceAtLeast(0)
        return when {
            age < MINUTE_MS -> "just now"
            age < HOUR_MS -> "${age / MINUTE_MS}m"
            age < DAY_MS -> "${age / HOUR_MS}h"
            else -> "${age / DAY_MS}d"
        }
    }
}
