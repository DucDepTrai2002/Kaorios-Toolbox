package com.kousei.kaorios.payload.utils

import android.content.Context
import com.kousei.kaorios.payload.PayloadDumperContext

class PreferencesUtil(private val context: Context = PayloadDumperContext.requireContext()) {
    private val sharedPreferences =
        context.getSharedPreferences("PayloadDumper", Context.MODE_PRIVATE)

    fun perfSet(key: String, value: String) {
        sharedPreferences.edit().putString(key, value).apply()
    }

    fun perfGet(key: String): String? = sharedPreferences.getString(key, null)

    fun perfSet(key: String, value: Boolean) {
        sharedPreferences.edit().putBoolean(key, value).apply()
    }

    fun perfGetBoolean(key: String, default: Boolean = false): Boolean =
        sharedPreferences.getBoolean(key, default)

    fun perfRemove(key: String) {
        sharedPreferences.edit().remove(key).apply()
    }
}
