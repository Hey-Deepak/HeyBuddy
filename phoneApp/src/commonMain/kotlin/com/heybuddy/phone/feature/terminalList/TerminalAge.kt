package com.heybuddy.phone.feature.terminalList

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS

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
