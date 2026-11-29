package com.heybuddy.phone.platform

/** Usage events, a breadcrumb trail and handled errors (Firebase), plus the session-replay switch (Clarity). */
interface Analytics {

    /** [params] carry kinds and counts only: never codes, keys, addresses, Mac names, folders or terminal text. */
    fun event(name: String, params: Map<String, String> = emptyMap())

    /** One line of the path a crash report shows. */
    fun breadcrumb(message: String)

    /** Sent as the error's kind and [where] only, since a message can hold an address. */
    fun recordError(error: Throwable, where: String)

    /** While a secret is on screen (the typed code), session replay records nothing. */
    fun pauseReplay(paused: Boolean)
}

/** Analytics off: a build without Firebase/Clarity config, and tests. */
object NoAnalytics : Analytics {
    override fun event(name: String, params: Map<String, String>) = Unit
    override fun breadcrumb(message: String) = Unit
    override fun recordError(error: Throwable, where: String) = Unit
    override fun pauseReplay(paused: Boolean) = Unit
}

object UsageEvents {
    const val APP_OPEN = "app_open"
    const val TAILSCALE_CHECK = "tailscale_check"
    const val PAIR_START = "pair_start"
    const val PAIR_SUCCESS = "pair_success"
    const val PAIR_ERROR = "pair_error"
    const val MAC_UNREACHABLE = "mac_unreachable"
    const val TERMINALS_LIST = "terminals_list"
    const val TERMINAL_OPEN = "terminal_open"
    const val TERMINAL_END = "terminal_end"
    const val RECONNECT = "reconnect"
    const val PHONE_REMOVED = "phone_removed"
    const val FORGET_MAC = "forget_mac"

    /** A count as a coarse bucket, so the numbers stay anonymous. */
    fun countBucket(count: Int): String {
        return when {
            count <= 1 -> count.toString()
            count <= SMALL_COUNT -> "2-$SMALL_COUNT"
            count <= MEDIUM_COUNT -> "${SMALL_COUNT + 1}-$MEDIUM_COUNT"
            else -> "${MEDIUM_COUNT + 1}+"
        }
    }

    private const val SMALL_COUNT = 3
    private const val MEDIUM_COUNT = 9
}
