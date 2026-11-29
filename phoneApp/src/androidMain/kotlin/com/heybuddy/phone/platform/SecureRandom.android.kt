package com.heybuddy.phone.platform

import java.security.SecureRandom

private val random = SecureRandom()

actual fun secureRandomBytes(count: Int): ByteArray = ByteArray(count).also(random::nextBytes)
