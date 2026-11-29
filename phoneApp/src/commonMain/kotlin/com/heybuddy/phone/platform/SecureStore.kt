package com.heybuddy.phone.platform

/** Secrets that must not leave this device: Android Keystore-wrapped values, iOS Keychain items. */
expect class SecureStore {
    fun read(name: String): String?
    fun write(name: String, value: String)
    fun delete(name: String)
}
