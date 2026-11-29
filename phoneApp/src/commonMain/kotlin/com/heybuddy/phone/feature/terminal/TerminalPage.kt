package com.heybuddy.phone.feature.terminal

import com.heybuddy.phone.platform.jsString
import com.heybuddy.phone.resources.Res
import org.jetbrains.compose.resources.ExperimentalResourceApi

/**
 * Builds the xterm page as one self-contained HTML string, the same on Android and iOS.
 * Loaded without an https base, so the page may open `ws://` and sends `Origin: null`.
 */
object TerminalPage {

    private const val DIR = "files/terminal/"
    private const val CONFIG_MARK = "/*CONFIG*/"
    private const val CSS_MARK = "/*XTERM_CSS*/"
    private const val XTERM_MARK = "/*XTERM_JS*/"
    private const val FIT_MARK = "/*FIT_JS*/"

    suspend fun html(socketUrl: String, debug: Boolean): String {
        val config = "window.HEY_TERM={socket:${jsString(socketUrl)},debug:$debug};"
        return read("terminal.html")
            .replace(CONFIG_MARK, config)
            .replace(CSS_MARK, read("xterm.css"))
            .replace(XTERM_MARK, read("xterm.js"))
            .replace(FIT_MARK, read("addon-fit.js"))
    }

    @OptIn(ExperimentalResourceApi::class)
    private suspend fun read(name: String) = Res.readBytes(DIR + name).decodeToString()
}
