package com.heybuddy.cli.data

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CredentialStoreTest {

    private val home = Files.createTempDirectory("heybuddy-cli-home").toFile()
    private val dir = File(home, CredentialStore.DIR_NAME)
    private val store = CredentialStore.inHome(home)

    private fun mac(name: String, deviceId: String) = LinkedMac(
        name = name,
        hosts = listOf("100.64.0.9"),
        port = 7337,
        deviceId = deviceId,
        key = "key-$deviceId",
        lastGoodHost = "100.64.0.9"
    )

    private fun mode(file: File) = PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath()))

    @AfterTest
    fun cleanUp() {
        home.deleteRecursively()
    }

    @Test
    fun isEmptyBeforeAnyLink() {
        assertEquals(emptyList(), store.macs())
    }

    @Test
    fun keepsTheFolderAndFileOwnerOnly() {
        store.save(mac("Deepak's Mac", "a1"))

        assertEquals("rwx------", mode(dir))
        assertEquals("rw-------", mode(File(dir, "credentials.json")))
    }

    @Test
    fun keepsSeveralMacs() {
        store.save(mac("Deepak's Mac", "a1"))
        store.save(mac("Office Mac", "b2"))

        assertEquals(listOf("Deepak's Mac", "Office Mac"), CredentialStore.inHome(home).macs().map { it.name })
    }

    @Test
    fun linkingTheSameMacAgainReplacesItsOldKey() {
        store.save(mac("Deepak's Mac", "a1"))
        store.save(mac("Deepak's Mac", "c3"))

        assertEquals(listOf("c3"), store.macs().map { it.deviceId })
    }

    @Test
    fun updatesAndRemovesOneMac() {
        store.save(mac("Deepak's Mac", "a1"))
        store.save(mac("Office Mac", "b2"))

        store.update(mac("Office Mac", "b2").copy(lastGoodHost = "192.168.43.1"))
        store.remove("a1")

        assertEquals(listOf("192.168.43.1"), store.macs().map { it.lastGoodHost })
    }

    @Test
    fun saysWhatToDoWithADamagedFile() {
        dir.mkdirs()
        File(dir, "credentials.json").writeText("{not json")

        assertFailsWith<CliException> { store.macs() }
    }

    @Test
    fun homeComesFromTheHomeVariableFirst() {
        assertEquals(File("/tmp/other-home"), CredentialStore.userHome(mapOf("HOME" to "/tmp/other-home")))
        assertEquals(File(System.getProperty("user.home")), CredentialStore.userHome(emptyMap()))
    }

    @Test
    fun neverTriesLoopback() {
        val linked = mac("Deepak's Mac", "a1").copy(hosts = listOf("127.0.0.1", "localhost", "deepaks-mac", "::1"), lastGoodHost = "127.0.0.1")

        assertEquals(listOf("deepaks-mac"), linked.hostsToTry())
    }
}
