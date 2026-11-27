package com.kousei.kaorios.ui.theme

import android.content.SharedPreferences

/** Normalizes only appearance; every other preference remains untouched. */
internal object AppearancePreferences {
    const val KEY = "ui_style"

    fun read(prefs: SharedPreferences): String {
        val stored = prefs.getString(KEY, null)
        val style = UiStyle.resolve(stored)
        if (stored != style) prefs.edit().putString(KEY, style).apply()
        return style
    }

    fun write(prefs: SharedPreferences, value: String): String {
        val style = UiStyle.resolve(value)
        prefs.edit().putString(KEY, style).apply()
        return style
    }
}
