package com.heybuddy.shared

object HeyBuddy {
    const val APP_ID = "hey-buddy"
    const val PROTOCOL_VERSION = 1

    const val DEFAULT_PORT = 7337

    // The pairing code has 2 bits for the port, so the Mac may use DEFAULT_PORT..DEFAULT_PORT + 3.
    const val PORT_CHOICES = 4

    const val LINK_SCHEME = "heybuddy"
    const val LINK_HOST_PAIR = "pair"

    // Only tmux sessions started by the claude wrapper carry this prefix, and only they can be opened.
    const val TERMINAL_PREFIX = "heybuddy-"
}
