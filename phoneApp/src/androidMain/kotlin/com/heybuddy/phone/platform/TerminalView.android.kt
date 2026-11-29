package com.heybuddy.phone.platform

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.heybuddy.base.ui.theme.HeyColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.io.ByteArrayInputStream

private const val BRIDGE_NAME = "HeyBuddyAndroid"
private const val LOG_TAG = "HeyBuddyTerminal"
private const val HTML_MIME = "text/html"
private const val HTML_ENCODING = "utf-8"
private const val BLOCKED_MIME = "text/plain"
private const val HTTP_FORBIDDEN = 403
private const val FORBIDDEN_REASON = "Forbidden"
private val TICKET_VALUE = Regex("ticket=[^&\\s'\"]+")
private val INLINE_SCHEMES = setOf("data", "about")

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun TerminalView(
    modifier: Modifier,
    page: String,
    pendingInput: Flow<String>,
    ctrlArmed: Boolean,
    onTicketRequest: suspend () -> TerminalTicket,
    onCtrlTyped: (String) -> Unit,
    onReconnecting: (Boolean) -> Unit,
    onEnded: (String) -> Unit
) {
    val currentOnTicketRequest by rememberUpdatedState(onTicketRequest)
    val currentOnCtrlTyped by rememberUpdatedState(onCtrlTyped)
    val currentOnReconnecting by rememberUpdatedState(onReconnecting)
    val currentOnEnded by rememberUpdatedState(onEnded)
    val scope = rememberCoroutineScope()
    val analytics = koinInject<AndroidAnalytics>()
    var webView by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(webView, pendingInput) {
        val view = webView ?: return@LaunchedEffect
        pendingInput.collect { text -> view.evaluateJavascript("window.heyTerm&&heyTerm.send(${jsString(text)})", null) }
    }

    LaunchedEffect(webView, ctrlArmed) {
        webView?.evaluateJavascript("window.heyTerm&&heyTerm.setCtrl($ctrlArmed)", null)
    }

    // The leaving screen pauses before the keyboard closes and resizes it, so no stray resize reaches the Mac.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(webView, lifecycle) {
        val view = webView
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    view?.evaluateJavascript("window.heyTerm&&heyTerm.pause()", null)
                    view?.hideKeyboard()
                }

                Lifecycle.Event.ON_RESUME -> {
                    view?.evaluateJavascript("window.heyTerm&&heyTerm.resume()", null)
                    view?.requestFocus()
                }

                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            val mainThread = Handler(Looper.getMainLooper())
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(HeyColors.TerminalBackground.toArgb())
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.setSupportZoom(false)
                isFocusable = true
                isFocusableInTouchMode = true
                webViewClient = InlinePageOnlyClient()
                if (debuggable) webChromeClient = ErrorsToLogcat()
                val view = this
                addJavascriptInterface(
                    TerminalBridge(
                        post = { action -> mainThread.post(action) },
                        debug = debuggable,
                        ended = { reason -> currentOnEnded(reason) },
                        ctrlTyped = { typed -> currentOnCtrlTyped(typed) },
                        reconnecting = { active -> currentOnReconnecting(active) },
                        requestTicket = { requestId ->
                            scope.launch {
                                val ticket = currentOnTicketRequest()
                                view.evaluateJavascript(ticket.toScript(requestId), null)
                            }
                        }
                    ),
                    BRIDGE_NAME
                )
                // Session replay never records the terminal.
                analytics.mask(this)
                loadWhenSized(page)
                webView = this
            }
        },
        // Destroying the view drops the page and with it the socket.
        onRelease = { view ->
            view.removeJavascriptInterface(BRIDGE_NAME)
            view.destroy()
        }
    )
}

/** The web view's keyboard would otherwise follow the user to the previous screen. */
private fun WebView.hideKeyboard() {
    val inputMethods = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    inputMethods?.hideSoftInputFromWindow(windowToken, 0)
    clearFocus()
}

/** A zero-sized view gives the page a zero-height viewport, so load on the first real layout; later layouts re-fit. */
private fun WebView.loadWhenSized(page: String) {
    var loaded = false
    addOnLayoutChangeListener { _: View, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
        val width = right - left
        val height = bottom - top
        if (width <= 0 || height <= 0) return@addOnLayoutChangeListener
        if (!loaded) {
            loaded = true
            // No base URL: the page is about:blank, so its socket sends Origin "null" and may use ws://.
            loadDataWithBaseURL(null, page, HTML_MIME, HTML_ENCODING, null)
            // Without view focus a hardware keyboard drives the Back button instead of the terminal.
            requestFocus()
        } else if (width != oldRight - oldLeft || height != oldBottom - oldTop) {
            evaluateJavascript("window.heyTerm&&heyTerm.refit()", null)
        }
    }
}

private class TerminalBridge(
    private val post: (() -> Unit) -> Unit,
    private val debug: Boolean,
    private val ended: (String) -> Unit,
    private val ctrlTyped: (String) -> Unit,
    private val reconnecting: (Boolean) -> Unit,
    private val requestTicket: (Int) -> Unit
) {
    // The web view calls these on its own thread; Compose state is touched on main only.
    @JavascriptInterface
    fun onEnded(reason: String) = post { ended(reason) }

    @JavascriptInterface
    fun onCtrlTyped(typed: String) = post { ctrlTyped(typed) }

    @JavascriptInterface
    fun onReconnecting(active: Boolean) = post { reconnecting(active) }

    @JavascriptInterface
    fun requestTicket(requestId: Int) = post { requestTicket.invoke(requestId) }

    @JavascriptInterface
    fun log(line: String) {
        if (debug) Log.d(LOG_TAG, TICKET_VALUE.replace(line, "ticket=***"))
    }
}

/** Debug builds only: uncaught page errors go to logcat. */
private class ErrorsToLogcat : WebChromeClient() {
    override fun onConsoleMessage(message: ConsoleMessage): Boolean {
        if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
            Log.e(LOG_TAG, TICKET_VALUE.replace("${message.message()} (line ${message.lineNumber()})", "ticket=***"))
        }
        return true
    }
}

/** Only the inline page itself (a data: URL with no base) may load; every other request is refused. The socket is not a request. */
private class InlinePageOnlyClient : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        if (request.isForMainFrame && request.url.scheme in INLINE_SCHEMES) return null
        return WebResourceResponse(BLOCKED_MIME, HTML_ENCODING, HTTP_FORBIDDEN, FORBIDDEN_REASON, emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
}
