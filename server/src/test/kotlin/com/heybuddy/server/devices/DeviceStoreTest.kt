package com.heybuddy.server.devices

import com.heybuddy.shared.api.DevicePlatform
import com.heybuddy.shared.auth.DeviceCredential
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceStoreTest {

    private val dir = Files.createTempDirectory("heybuddy-devices").toFile()
    private val file = File(dir, "devices.json")
    private var now = 5_000L

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun storesOnlyTheKeysHashInAnOwnerOnlyFile() {
        val store = DeviceStore(file = file, clock = { now })

        val (device, key) = store.add(name = "OnePlus", platform = DevicePlatform.Android)

        val text = file.readText()
        assertFalse(text.contains(key))
        assertTrue(text.contains(DeviceStore.sha256Hex(key)))
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
        assertEquals(16, device.id.length)
        assertTrue(key.matches(Regex("^[A-Za-z0-9_-]{43}$")))
    }

    @Test
    fun authenticatesOnlyTheRightKeyForTheRightDevice() {
        val store = DeviceStore(file = file, clock = { now })
        val (device, key) = store.add(name = "OnePlus", platform = DevicePlatform.Android)
        val (other, otherKey) = store.add(name = "iPhone", platform = DevicePlatform.Ios)

        now += 1_000
        assertEquals(now, store.authenticate(DeviceCredential(device.id, key))?.lastSeenEpochMs)
        assertNull(store.authenticate(DeviceCredential(device.id, otherKey)))
        assertNull(store.authenticate(DeviceCredential("0000000000000000", key)))
        assertNotNull(store.authenticate(DeviceCredential(other.id, otherKey)))
    }

    @Test
    fun survivesARestartAndForgetsRemovedPhones() {
        val (device, key) = DeviceStore(file = file, clock = { now }).add(name = "OnePlus", platform = DevicePlatform.Android)

        val reopened = DeviceStore(file = file, clock = { now })
        assertNotNull(reopened.authenticate(DeviceCredential(device.id, key)))

        assertTrue(reopened.remove(device.id))
        assertFalse(reopened.remove(device.id))
        assertNull(reopened.authenticate(DeviceCredential(device.id, key)))
        assertTrue(DeviceStore(file = file, clock = { now }).devices.value.isEmpty())
    }

    @Test
    fun cleansTheNameThePhoneSends() {
        val store = DeviceStore(file = file, clock = { now })

        val (device, _) = store.add(name = "  Pixel\u0007 9 ${"x".repeat(100)}", platform = DevicePlatform.Android)

        assertEquals(64, device.name.length)
        assertTrue(device.name.startsWith("Pixel 9 "))
    }

    @Test
    fun movesAnUnreadableFileAsideInsteadOfFailing() {
        file.writeText("{ not json")

        val store = DeviceStore(file = file, clock = { now })

        assertTrue(store.devices.value.isEmpty())
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("devices.json.unreadable-") })
    }
}
