package com.heybuddy.server.pairing

import com.heybuddy.server.net.MacReachability
import com.heybuddy.shared.pairing.PairingCode
import com.heybuddy.shared.pairing.PairingLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom

/** The one pairing code the Mac shows at a time. */
data class ActiveCode(
    val link: PairingLink,
    val expiresAtEpochMs: Long,
    val wrongTries: Int
) {
    val text get() = link.code.toText()
    val burned get() = wrongTries >= PairingManager.MAX_WRONG_TRIES
    val attemptsLeft get() = (PairingManager.MAX_WRONG_TRIES - wrongTries).coerceAtLeast(0)
}

/**
 * Issues codes and checks typed ones. A code lives [CODE_LIFETIME_MILLIS], is replaced after each pairing,
 * and is burned after [MAX_WRONG_TRIES] wrong tries; a burned code stays dead until it expires or the user asks for a new one,
 * so guessing gets 5 tries per 10 minutes.
 */
class PairingManager(
    private val macName: () -> String,
    private val reachability: () -> MacReachability,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom()
) {

    sealed class Attempt {
        data object Accepted : Attempt()
        data class Wrong(val attemptsLeft: Int) : Attempt()
        data object Expired : Attempt()

        /** 5 wrong tries: dead until it expires or the user asks for a new code. */
        data object Burned : Attempt()
    }

    private val state = MutableStateFlow<ActiveCode?>(null)
    val code: StateFlow<ActiveCode?> = state.asStateFlow()

    private var port = 0

    @Synchronized
    fun start(port: Int) {
        this.port = port
        rotate()
    }

    @Synchronized
    fun rotate() {
        check(port != 0) { "start() first" }
        val where = reachability()
        val code = PairingCode(macAddress = where.codeAddress, port = port, secret = random.nextInt(PairingCode.MAX_SECRET + 1))
        state.value = ActiveCode(
            link = PairingLink(code = code, macName = macName(), hosts = where.hosts),
            expiresAtEpochMs = clock() + CODE_LIFETIME_MILLIS,
            wrongTries = 0
        )
    }

    @Synchronized
    fun rotateIfExpired() {
        val current = state.value ?: return
        if (clock() >= current.expiresAtEpochMs) rotate()
    }

    /** New code when the Mac's best address moved (Tailscale came up, hotspot joined); fresh fallback hosts otherwise. */
    @Synchronized
    fun refreshAddresses() {
        val current = state.value ?: return
        val where = reachability()
        if (where.codeAddress != current.link.code.macAddress) {
            rotate()
        } else if (where.hosts != current.link.hosts) {
            state.value = current.copy(link = current.link.copy(hosts = where.hosts))
        }
    }

    /** A match replaces the code at once, so it can never be used twice. */
    @Synchronized
    fun attempt(typed: String): Attempt {
        val current = state.value ?: return Attempt.Expired
        if (clock() >= current.expiresAtEpochMs) return Attempt.Expired
        if (current.burned) return Attempt.Burned

        val expected = PairingCode.normalize(current.text).toByteArray(Charsets.UTF_8)
        val presented = PairingCode.normalize(typed).toByteArray(Charsets.UTF_8)
        if (MessageDigest.isEqual(expected, presented)) {
            rotate()
            return Attempt.Accepted
        }
        val updated = current.copy(wrongTries = current.wrongTries + 1)
        state.value = updated
        return Attempt.Wrong(attemptsLeft = updated.attemptsLeft)
    }

    companion object {
        const val CODE_LIFETIME_MILLIS = 10 * 60 * 1000L
        const val MAX_WRONG_TRIES = 5
    }
}
