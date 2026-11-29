package com.heybuddy.phone.platform

/** Plain app settings (SharedPreferences / NSUserDefaults). Never put a key here: that is [SecureStore]'s job. */
expect class Settings {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}
