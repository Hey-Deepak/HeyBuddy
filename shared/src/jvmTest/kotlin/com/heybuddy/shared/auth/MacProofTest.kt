package com.heybuddy.shared.auth

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MacProofTest {

    @Test
    fun sha256MatchesTheJdkForEveryPaddingCase() {
        val jdk = MessageDigest.getInstance("SHA-256")
        for (size in listOf(0, 1, 55, 56, 63, 64, 65, 119, 120, 1000)) {
            val message = Random(size).nextBytes(size)
            assertContentEquals(jdk.digest(message), Sha256.digest(message), "size $size")
        }
    }

    @Test
    fun sha256KnownVector() {
        val hex = Sha256.digest("abc".encodeToByteArray()).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex)
    }

    @Test
    fun hmacMatchesTheJdkForShortAndLongKeys() {
        for (keySize in listOf(1, 32, 64, 100)) {
            val key = Random(keySize).nextBytes(keySize)
            val message = "nonce-$keySize".encodeToByteArray()
            val jdk = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
            assertContentEquals(jdk.doFinal(message), Sha256.hmac(key, message), "key $keySize")
        }
    }

    @Test
    fun proofIsWhatTheServerComputesFromItsStoredHash() {
        val deviceKey = "k3y_from-pairing"
        val storedHash = MessageDigest.getInstance("SHA-256").digest(deviceKey.toByteArray(Charsets.UTF_8))
        val serverProof = Base64.getUrlEncoder().withoutPadding().encodeToString(
            Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(storedHash, "HmacSHA256")) }
                .doFinal("n0nce".toByteArray(Charsets.UTF_8))
        )

        assertEquals(serverProof, MacProof.sign(storedHash, "n0nce"))
        assertTrue(MacProof.verify(deviceKey, "n0nce", serverProof))
        assertFalse(MacProof.verify(deviceKey, "other", serverProof))
        assertFalse(MacProof.verify(deviceKey, "n0nce", null))
    }
}
