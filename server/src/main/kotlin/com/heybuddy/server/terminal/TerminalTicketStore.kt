package com.heybuddy.server.terminal

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * One-time passes for `/terminal/{id}`. The phone's web view sends `Origin: null`, which a web page can send too,
 * so the socket needs a ticket that only a keyed native call can get: 32 random bytes, single use, 30 s, one terminal.
 */
class TerminalTicketStore(private val clock: () -> Long = System::currentTimeMillis) {

    private class Ticket(
        val value: ByteArray,
        val terminalId: String,
        val deviceId: String,
        val expiresAt: Long
    )

    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    // Insertion order = issue order, so the oldest is first.
    private val outstanding = ArrayDeque<Ticket>()

    @get:Synchronized
    val size: Int get() = outstanding.size

    @Synchronized
    fun issue(terminalId: String, deviceId: String): String {
        val now = clock()
        outstanding.removeAll { it.expiresAt <= now }
        while (outstanding.size >= MAX_OUTSTANDING) outstanding.removeFirst()
        val bytes = ByteArray(TICKET_BYTES).also(random::nextBytes)
        outstanding.addLast(Ticket(value = bytes, terminalId = terminalId, deviceId = deviceId, expiresAt = now + TICKET_TTL_MILLIS))
        return encoder.encodeToString(bytes)
    }

    /** The device the ticket was issued to, once, and only for its own terminal. A presented ticket is spent either way. */
    @Synchronized
    fun consume(terminalId: String, ticket: String): String? {
        val presented = ticket.toByteArray(Charsets.UTF_8)
        val now = clock()
        var match: Ticket? = null
        // Visits every entry and compares in constant time, so timing says nothing about which ticket was close.
        for (candidate in outstanding) {
            val encoded = encoder.encodeToString(candidate.value).toByteArray(Charsets.UTF_8)
            if (MessageDigest.isEqual(encoded, presented)) match = candidate
        }
        val found = match ?: return null
        outstanding.remove(found)
        return found.deviceId.takeIf { found.terminalId == terminalId && found.expiresAt > now }
    }

    companion object {
        const val TICKET_TTL_MILLIS = 30_000L
        const val MAX_OUTSTANDING = 64
        private const val TICKET_BYTES = 32
    }
}
