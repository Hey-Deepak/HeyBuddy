package com.heybuddy.phone.data

import com.heybuddy.shared.pairing.PairingLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How a pairing link arrived; [wire] is the `pair_start` method. */
enum class PairMethod(val wire: String) {
    Scan("scan"),
    Code("code"),
    Link("link")
}

/** A pairing link waiting for the Connecting screen: scanned, typed, or a tapped `heybuddy://pair` link. */
class PairingInbox {

    data class Pending(
        val link: PairingLink,
        val method: PairMethod
    )

    private val pending = MutableStateFlow<Pending?>(null)
    val links: StateFlow<Pending?> = pending

    /** False when [text] is not a Hey Buddy link or code. */
    fun offer(text: String, method: PairMethod): Boolean {
        val link = PairingLink.parse(text) ?: return false
        pending.value = Pending(link, method)
        return true
    }

    fun take(): Pending? {
        val taken = pending.value
        pending.value = null
        return taken
    }
}
