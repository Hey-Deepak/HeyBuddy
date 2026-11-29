package com.heybuddy.cli.data

import com.heybuddy.shared.api.DevicePlatform
import com.heybuddy.shared.api.PairRequest
import com.heybuddy.shared.api.TerminalSession
import com.heybuddy.shared.pairing.PairingLink
import java.util.concurrent.ConcurrentHashMap

/** A terminal on one of the linked Macs. */
data class MacTerminal(
    val mac: LinkedMac,
    val session: TerminalSession
)

/** The linked Macs and calls to them. A call goes only to a host that proved itself during this run. */
class MacRepository(
    private val store: CredentialStore,
    private val client: MacClient
) {

    // deviceId → proven host; a saved address is only a hint until it proves itself again.
    private val provenHosts = ConcurrentHashMap<String, String>()

    fun macs() = store.macs()

    /** Pairs with the Mac behind [link] and saves its key. */
    suspend fun link(link: PairingLink, deviceName: String, platform: DevicePlatform): LinkedMac {
        val hosts = LinkedMac.withoutLoopback(link.allHosts().filter(LinkedMac::isValidHost))
        val displayName = link.macName.ifBlank { "the Mac" }
        val port = link.code.port
        val host = client.findMac(hosts, port) ?: throw UnreachableException(displayName)
        val request = PairRequest(code = link.code.toText(), deviceName = deviceName, platform = platform)
        val response = client.pair(host, port, request, displayName)
        val mac = LinkedMac(
            name = response.macName,
            hosts = hosts,
            port = port,
            deviceId = response.deviceId,
            key = response.deviceKey,
            lastGoodHost = host
        )
        store.save(mac)
        provenHosts[mac.deviceId] = host
        return mac
    }

    suspend fun terminals(mac: LinkedMac): List<MacTerminal> {
        return onMac(mac) { host -> client.terminals(host, mac) }.map { MacTerminal(mac = mac, session = it) }
    }

    /** The proven host and a one-time ticket for the terminal socket. */
    suspend fun ticket(terminal: MacTerminal): Pair<String, String> {
        val mac = terminal.mac
        return onMac(mac) { host -> host to client.ticket(host, mac, terminal.session.id) }
    }

    /** Tells the Mac to forget this machine, then forgets the Mac here. */
    suspend fun unlink(mac: LinkedMac) {
        try {
            onMac(mac) { host -> client.unpair(host, mac) }
        } finally {
            forget(mac)
        }
    }

    fun forget(mac: LinkedMac) {
        provenHosts.remove(mac.deviceId)
        store.remove(mac.deviceId)
    }

    private suspend fun <T> onMac(mac: LinkedMac, call: suspend (host: String) -> T): T {
        provenHosts[mac.deviceId]?.let { host ->
            try {
                return call(host)
            } catch (e: UnreachableException) {
                // The Mac may be on another address now; that one must prove itself.
                provenHosts.remove(mac.deviceId)
            }
        }
        return call(prove(mac))
    }

    private suspend fun prove(mac: LinkedMac): String {
        return when (val search = client.findLinkedMac(mac.hostsToTry(), mac.port, mac.credential)) {
            is MacSearch.Proven -> {
                provenHosts[mac.deviceId] = search.host
                if (search.host != mac.lastGoodHost) store.update(mac.copy(lastGoodHost = search.host))
                search.host
            }
            MacSearch.Unproven -> throw RemovedException(mac.name)
            MacSearch.NoAnswer -> throw UnreachableException(mac.name)
        }
    }
}
