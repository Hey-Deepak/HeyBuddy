package com.heybuddy.phone.platform

/** Bytes from the platform's cryptographic random source; kotlin.random is not one. */
expect fun secureRandomBytes(count: Int): ByteArray
