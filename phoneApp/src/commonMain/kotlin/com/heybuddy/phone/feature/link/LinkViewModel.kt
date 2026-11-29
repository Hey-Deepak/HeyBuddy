package com.heybuddy.phone.feature.link

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.heybuddy.base.BaseViewModel
import com.heybuddy.phone.data.PairMethod
import com.heybuddy.phone.data.PairingInbox
import com.heybuddy.phone.platform.Analytics
import com.heybuddy.phone.platform.ScanResult
import com.heybuddy.shared.HeyBuddy
import com.heybuddy.shared.pairing.PairingCode
import com.heybuddy.shared.pairing.PairingLink

class LinkViewModel(
    private val pairingInbox: PairingInbox,
    private val analytics: Analytics
) : BaseViewModel() {

    var typing by mutableStateOf(false)
        private set

    var code by mutableStateOf(TextFieldValue(""))
        private set

    var codeError by mutableStateOf<String?>(null)
        private set

    // A pasted link carries more addresses than the code alone, so it is kept whole.
    private var pastedLink: PairingLink? = null

    val canConnect: Boolean
        get() = PairingCode.parse(code.text) != null

    fun showTyping() {
        changeTyping(true)
    }

    fun showScan() {
        changeTyping(false)
    }

    fun onCodeChange(value: TextFieldValue) {
        codeError = null
        val link = if (value.text.trim().startsWith(LINK_PREFIX, ignoreCase = true)) PairingLink.parse(value.text) else null
        pastedLink = link
        val text = link?.code?.toText() ?: CodeInput.format(value.text)
        code = TextFieldValue(text = text, selection = TextRange(text.length))
    }

    fun connect() {
        val text = pastedLink?.toUri() ?: code.text
        val method = if (pastedLink != null) PairMethod.Link else PairMethod.Code
        if (!pairingInbox.offer(text, method)) codeError = "That is not a code from Hey Buddy"
    }

    fun onScanResult(result: ScanResult) {
        when (result) {
            is ScanResult.Scanned -> {
                if (!pairingInbox.offer(result.text, PairMethod.Scan)) showToast("That QR is not from Hey Buddy on your Mac")
            }

            is ScanResult.Failed -> {
                // No camera, or the scanner couldn't start: typing the code always works.
                analytics.breadcrumb("link: scanner failed")
                changeTyping(true)
                showToast(result.message)
            }

            ScanResult.Cancelled -> analytics.breadcrumb("link: scan cancelled")
        }
    }

    // The code on screen is a secret: session replay pauses while the field shows.
    private fun changeTyping(value: Boolean) {
        typing = value
        analytics.pauseReplay(value)
        analytics.breadcrumb(if (value) "link: typing the code" else "link: scan screen")
    }

    companion object {
        private const val LINK_PREFIX = "${HeyBuddy.LINK_SCHEME}:"
    }
}
