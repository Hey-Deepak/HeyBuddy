package com.heybuddy.server.devices

import com.heybuddy.server.PrivateFiles
import com.heybuddy.shared.api.DevicePlatform
import com.heybuddy.shared.auth.DeviceCredential
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.HexFormat

/** A paired phone. Only the SHA-256 of its key is kept; the key itself lives on the phone. */
@Serializable
data class PairedDevice(
    val id: String,
    val name: String,
    val platform: DevicePlatform,
    val keySha256: String,
    val pairedAtEpochMs: Long,
    val lastSeenEpochMs: Long
)

/** `devices.json` (0600). Thread safe; every change is written at once, except last-seen times (at most once a minute). */
class DeviceStore(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom()
) {

    private val logger = LoggerFactory.getLogger(DeviceStore::class.java)
    private val state = MutableStateFlow(load())
    val devices: StateFlow<List<PairedDevice>> = state.asStateFlow()

    private var savedAt = 0L

    /** Returns the new device and its key; the key is never stored and never shown again. */
    @Synchronized
    fun add(name: String, platform: DevicePlatform): Pair<PairedDevice, String> {
        val now = clock()
        val key = encoder.encodeToString(ByteArray(KEY_BYTES).also(random::nextBytes))
        val device = PairedDevice(
            id = HexFormat.of().formatHex(ByteArray(ID_BYTES).also(random::nextBytes)),
            name = cleanName(name),
            platform = platform,
            keySha256 = sha256Hex(key),
            pairedAtEpochMs = now,
            lastSeenEpochMs = now
        )
        state.value = state.value + device
        save()
        return device to key
    }

    /** The device the credential belongs to, or null. Marks it seen. */
    @Synchronized
    fun authenticate(credential: DeviceCredential): PairedDevice? {
        val device = state.value.firstOrNull { it.id == credential.deviceId } ?: return null
        val presented = HexFormat.of().parseHex(sha256Hex(credential.key))
        val expected = HexFormat.of().parseHex(device.keySha256)
        if (!MessageDigest.isEqual(expected, presented)) return null

        val now = clock()
        val seen = device.copy(lastSeenEpochMs = now)
        state.value = state.value.map { if (it.id == device.id) seen else it }
        if (now - savedAt >= LAST_SEEN_SAVE_MILLIS) save()
        return seen
    }

    @Synchronized
    fun remove(id: String): Boolean {
        val before = state.value
        state.value = before.filterNot { it.id == id }
        if (state.value.size == before.size) return false
        save()
        return true
    }

    fun contains(id: String) = state.value.any { it.id == id }

    /** The stored SHA-256 of a device's key, for the Mac proof; null for an unknown device. */
    fun keyHash(id: String): ByteArray? {
        return state.value.firstOrNull { it.id == id }?.let { HexFormat.of().parseHex(it.keySha256) }
    }

    private fun save() {
        PrivateFiles.write(file, json.encodeToString(listSerializer, state.value))
        savedAt = clock()
    }

    private fun load(): List<PairedDevice> {
        if (!file.exists()) return emptyList()
        return try {
            json.decodeFromString(listSerializer, file.readText())
        } catch (e: SerializationException) {
            // Keep the unreadable file for a look later; every phone must pair again.
            val aside = File(file.parentFile, "${file.name}.unreadable-${clock()}")
            file.renameTo(aside)
            logger.warn("devices.json was unreadable and was moved aside: {}", e.message)
            emptyList()
        }
    }

    private fun cleanName(name: String): String {
        return name.filterNot { it.isISOControl() }.trim().take(MAX_NAME_CHARS).ifEmpty { "Phone" }
    }

    companion object {
        private const val KEY_BYTES = 32
        private const val ID_BYTES = 8
        private const val MAX_NAME_CHARS = 64
        private const val LAST_SEEN_SAVE_MILLIS = 60_000L

        private val encoder = Base64.getUrlEncoder().withoutPadding()
        private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
        private val listSerializer = ListSerializer(PairedDevice.serializer())

        fun sha256Hex(key: String): String {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8)))
        }
    }
}
