package io.github.andreiculeva.phonoscope.core

import android.app.UiModeManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build

object Settings {
    private lateinit var p: SharedPreferences

    fun init(c: Context) {
        p = c.applicationContext.getSharedPreferences("settings", 0)
        Units.fahrenheit = fahrenheit
        Engine.interval = interval
    }

    var interval: Long
        get() = p.getLong("interval", 1000)
        set(v) { p.edit().putLong("interval", v).apply(); Engine.interval = v }
    var fahrenheit: Boolean
        get() = p.getBoolean("fahrenheit", false)
        set(v) { p.edit().putBoolean("fahrenheit", v).apply(); Units.fahrenheit = v }
    /** 0 follows the phone, 1 is light, 2 is dark. */
    var look: Int
        get() = p.getInt("look", 0)
        set(v) { p.edit().putInt("look", v).commit() }
    var awake: Boolean
        get() = p.getBoolean("awake", false)
        set(v) { p.edit().putBoolean("awake", v).apply() }

    /** Tells Android 12 and later, so that even the starting screen has the right colours. */
    fun applyLook(c: Context) {
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(UiModeManager::class.java).setApplicationNightMode(when (look) { 1 -> UiModeManager.MODE_NIGHT_NO; 2 -> UiModeManager.MODE_NIGHT_YES; else -> UiModeManager.MODE_NIGHT_AUTO })
    }
}
