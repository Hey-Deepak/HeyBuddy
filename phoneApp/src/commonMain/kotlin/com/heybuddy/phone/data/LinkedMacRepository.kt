package com.heybuddy.phone.data

import com.heybuddy.phone.domain.model.LinkedMac
import com.heybuddy.phone.platform.SecureStore
import com.heybuddy.phone.platform.Settings
import com.heybuddy.shared.api.ApiRoutes
import com.heybuddy.shared.api.MacInfo
import com.heybuddy.shared.api.TerminalSession
import com.heybuddy.shared.auth.DeviceCredential
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile

/**
 * The linked Mac: where it is in [Settings], its key only in [SecureStore].
 * The key goes only to a host that proved itself this app run ([MacClient.findLinkedMac]).
 */
class LinkedMacRepository(
    private val settings: Settings,
    private val secureStore: SecureStore,
    private val macClient: MacClient
) {

    private val json = Json { ignoreUnknownKeys = true }

    // Proven this app run; a saved address is only a hint until it proves itself again.
    @Volatile
    private var provenHost: String? = null

    fun linkedMac(): LinkedMac? {
        val saved = settings.getString(KEY_LINKED_MAC) ?: return null
        return runCatching { json.decodeFromString<LinkedMac>(saved) }.getOrNull()
    }

    fun isLinked() = linkedMac() != null && secureStore.read(KEY_DEVICE_KEY) != null

    fun save(mac: LinkedMac, deviceKey: String) {
        provenHost = null
        secureStore.write(KEY_DEVICE_KEY, deviceKey)
        settings.putString(KEY_LINKED_MAC, json.encodeToString(mac))
    }

    fun forget() {
        provenHost = null
        secureStore.delete(KEY_DEVICE_KEY)
        settings.remove(KEY_LINKED_MAC)
    }

    suspend fun macInfo(): MacInfo {
        return onMac { host, port, credential -> macClient.mac(host, port, credential) }
    }

    suspend fun terminals(): List<TerminalSession> {
        return onMac { host, port, credential -> macClient.terminals(host, port, credential) }
    }

    suspend fun ticket(terminalId: String): String {
        return onMac { host, port, credential -> macClient.ticket(host, port, credential, terminalId) }
    }

    suspend fun unpair() {
        onMac { host, port, credential -> macClient.unpair(host, port, credential) }
    }

    /** `ws://host:port/terminal/{id}` on the proven address (else the last good one); the page adds ticket and size. */
    fun socketUrl(terminalId: String): String {
        val mac = linkedMac() ?: throw MacException.PhoneRemoved()
        val host = provenHost ?: mac.lastGoodHost
        val httpUrl = MacClient.baseUrl(host, mac.port) + ApiRoutes.terminal(terminalId.encodeURLPathPart())
        return WS_SCHEME + httpUrl.removePrefix(HTTP_SCHEME)
    }

    private suspend fun <T> onMac(call: suspend (host: String, port: Int, credential: DeviceCredential) -> T): T {
        val mac = linkedMac() ?: throw MacException.PhoneRemoved()
        // A lost key (restored backup, wiped Keychain) can't be recovered: the phone must link again.
        val key = secureStore.read(KEY_DEVICE_KEY) ?: throw MacException.PhoneRemoved()
        val credential = DeviceCredential(deviceId = mac.deviceId, key = key)

        provenHost?.let { host ->
            try {
                return call(host, mac.port, credential)
            } catch (e: MacException.Unreachable) {
                // The Mac may be on another address now (Tailscale off, hotspot on); that one must prove itself.
                provenHost = null
            }
        }
        return call(proveMac(mac, credential), mac.port, credential)
    }

    private suspend fun proveMac(mac: LinkedMac, credential: DeviceCredential): String {
        return when (val search = macClient.findLinkedMac(mac.hostsToTry(), mac.port, credential)) {
            is MacSearch.Proven -> {
                provenHost = search.host
                if (search.host != mac.lastGoodHost) {
                    settings.putString(KEY_LINKED_MAC, json.encodeToString(mac.copy(lastGoodHost = search.host)))
                }
                search.host
            }

            MacSearch.Unproven -> throw MacException.PhoneRemoved()
            MacSearch.NoAnswer -> throw MacException.Unreachable()
        }
    }

    companion object {
        private const val KEY_LINKED_MAC = "linked_mac"
        private const val KEY_DEVICE_KEY = "device_key"
        private const val HTTP_SCHEME = "http"
        private const val WS_SCHEME = "ws"
    }
}
