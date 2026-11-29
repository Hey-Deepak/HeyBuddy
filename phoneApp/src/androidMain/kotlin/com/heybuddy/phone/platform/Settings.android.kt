package com.heybuddy.phone.platform

import android.content.Context
import androidx.core.content.edit

actual class Settings(context: Context) {

    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    actual fun getString(key: String): String? = preferences.getString(key, null)

    actual fun putString(key: String, value: String) {
        preferences.edit { putString(key, value) }
    }

    actual fun remove(key: String) {
        preferences.edit { remove(key) }
    }

    companion object {
        private const val FILE = "heybuddy_settings"
    }
}
