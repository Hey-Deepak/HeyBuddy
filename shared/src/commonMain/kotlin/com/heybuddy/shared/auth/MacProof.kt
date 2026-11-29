package com.heybuddy.shared.auth

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Before sending its key to an address, the phone asks `/hello?device=&nonce=` and checks this proof:
 * HMAC-SHA256 keyed with SHA-256(key) (the hash the Mac stores) over the nonce, base64url without padding.
 */
@OptIn(ExperimentalEncodingApi::class)
object MacProof {

    private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    fun keyHash(deviceKey: String): ByteArray = Sha256.digest(deviceKey.encodeToByteArray())

    fun sign(keyHash: ByteArray, nonce: String): String {
        return base64Url.encode(Sha256.hmac(keyHash, nonce.encodeToByteArray()))
    }

    /** Constant-time, so a wrong proof leaks nothing about the right one. */
    fun verify(deviceKey: String, nonce: String, proof: String?): Boolean {
        if (proof == null) return false
        val expected = sign(keyHash(deviceKey), nonce).encodeToByteArray()
        val presented = proof.encodeToByteArray()
        if (expected.size != presented.size) return false
        var difference = 0
        for (index in expected.indices) {
            difference = difference or (expected[index].toInt() xor presented[index].toInt())
        }
        return difference == 0
    }
}
