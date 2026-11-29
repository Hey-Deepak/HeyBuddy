package com.heybuddy.phone.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSSelectorFromString
import platform.UIKit.UIColor
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior
import platform.UIKit.endEditing
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject
import kotlin.experimental.ExperimentalNativeApi

private const val HANDLER_NAME = "heyBuddy"
private const val BLANK_SCHEME = "about"
private const val TERMINAL_RED = 0x08 / 255.0
private const val TERMINAL_GREEN = 0x0A / 255.0
private const val TERMINAL_BLUE = 0x10 / 255.0

@OptIn(ExperimentalForeignApi::class)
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
    val analytics = koinInject<IosAnalytics>()

    val terminal = remember {
        TerminalWebView(
            scope = scope,
            debug = isDebugBuild(),
            ticket = { currentOnTicketRequest() },
            ctrlTyped = { typed -> currentOnCtrlTyped(typed) },
            reconnecting = { active -> currentOnReconnecting(active) },
            ended = { reason -> currentOnEnded(reason) }
        )
    }

    LaunchedEffect(terminal, pendingInput) {
        pendingInput.collect { text -> terminal.run("window.heyTerm&&heyTerm.send(${jsString(text)})") }
    }

    LaunchedEffect(terminal, ctrlArmed) {
        terminal.run("window.heyTerm&&heyTerm.setCtrl($ctrlArmed)")
    }

    // Backgrounded: no resize frame may reach the Mac, and the keyboard closes.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(terminal, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    terminal.run("window.heyTerm&&heyTerm.pause()")
                    terminal.webView.endEditing(true)
                }

                Lifecycle.Event.ON_RESUME -> terminal.run("window.heyTerm&&heyTerm.resume()")
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    UIKitView(
        factory = {
            // Session replay never records the terminal.
            analytics.maskView(terminal.webView)
            terminal.load(page)
            terminal.webView
        },
        modifier = modifier,
        // The page handles its own taps and drags; Compose must not delay or steal them.
        properties = UIKitInteropProperties(
            interactionMode = UIKitInteropInteractionMode.NonCooperative,
            isNativeAccessibilityEnabled = true
        ),
        onRelease = { terminal.release() }
    )
}

@OptIn(ExperimentalForeignApi::class)
private class TerminalWebView(
    private val scope: CoroutineScope,
    private val debug: Boolean,
    private val ticket: suspend () -> TerminalTicket,
    private val ctrlTyped: (String) -> Unit,
    private val reconnecting: (Boolean) -> Unit,
    private val ended: (String) -> Unit
) {
    private val bridge = PageBridge(::onMessage)
    private val navigationGuard = InlinePageOnly()

    val webView: WKWebView = WKWebView(
        frame = CGRectMake(0.0, 0.0, 0.0, 0.0),
        configuration = WKWebViewConfiguration().apply {
            userContentController.addScriptMessageHandler(bridge, HANDLER_NAME)
        }
    ).apply {
        val background = UIColor(red = TERMINAL_RED, green = TERMINAL_GREEN, blue = TERMINAL_BLUE, alpha = 1.0)
        opaque = false
        backgroundColor = background
        navigationDelegate = navigationGuard
        // The page is fixed to the viewport; letting the scroll view move would shift it under the keyboard.
        scrollView.backgroundColor = background
        scrollView.scrollEnabled = false
        scrollView.bounces = false
        scrollView.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
        if (debug && respondsToSelector(NSSelectorFromString("setInspectable:"))) inspectable = true
    }

    fun load(page: String) {
        // No base URL: the page is about:blank, so its socket sends Origin "null" and may use ws://.
        webView.loadHTMLString(page, baseURL = null)
    }

    fun run(script: String) {
        webView.evaluateJavaScript(script, completionHandler = null)
    }

    fun release() {
        // The content controller holds the bridge strongly; dropping it breaks the cycle and closes the socket.
        webView.configuration.userContentController.removeScriptMessageHandlerForName(HANDLER_NAME)
        webView.stopLoading()
        webView.loadHTMLString("", baseURL = null)
    }

    private fun onMessage(event: String, value: String) {
        when (event) {
            "ended" -> ended(value)
            "ctrlTyped" -> ctrlTyped(value)
            "reconnecting" -> reconnecting(value == "true")
            "ticket" -> {
                val requestId = value.toIntOrNull() ?: return
                scope.launch { run(ticket().toScript(requestId)) }
            }

            "log" -> if (debug) println("[term] " + value.replace(TICKET_VALUE, "ticket=***"))
        }
    }

    companion object {
        private val TICKET_VALUE = Regex("ticket=[^&\\s'\"]+")
    }
}

/** Receives `window.webkit.messageHandlers.heyBuddy.postMessage({event, value})` from the page. */
private class PageBridge(
    private val onMessage: (event: String, value: String) -> Unit
) : NSObject(), WKScriptMessageHandlerProtocol {

    override fun userContentController(
        userContentController: WKUserContentController,
        didReceiveScriptMessage: WKScriptMessage
    ) {
        val body = didReceiveScriptMessage.body as? Map<*, *> ?: return
        val event = body["event"] as? String ?: return
        onMessage(event, body["value"] as? String ?: "")
    }
}

/** The page is inline and needs nothing else: only the initial about:blank load is allowed. */
private class InlinePageOnly : NSObject(), WKNavigationDelegateProtocol {

    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationAction: WKNavigationAction,
        decisionHandler: (WKNavigationActionPolicy) -> Unit
    ) {
        val scheme = decidePolicyForNavigationAction.request.URL?.scheme
        val policy = if (scheme == BLANK_SCHEME) WKNavigationActionPolicy.WKNavigationActionPolicyAllow else WKNavigationActionPolicy.WKNavigationActionPolicyCancel
        decisionHandler(policy)
    }
}

@OptIn(ExperimentalNativeApi::class)
private fun isDebugBuild(): Boolean = Platform.isDebugBinary
