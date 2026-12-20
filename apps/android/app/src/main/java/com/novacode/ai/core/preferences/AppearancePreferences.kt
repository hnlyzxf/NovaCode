package com.novacode.ai.core.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

internal enum class ThemeMode { System, Light, Dark }

internal object AppearancePreferences {
    private fun store(context: Context) = context.getSharedPreferences("novacode_appearance", Context.MODE_PRIVATE)
    fun mode(context: Context): ThemeMode = runCatching {
        ThemeMode.valueOf(store(context).getString("theme", ThemeMode.System.name)!!)
    }.getOrDefault(ThemeMode.System)
    fun setMode(context: Context, mode: ThemeMode) { store(context).edit().putString("theme", mode.name).apply() }

    @Composable
    fun observe(): ThemeMode {
        val context = LocalContext.current
        var mode by remember(context) { mutableStateOf(mode(context)) }
        DisposableEffect(context) {
            val preferences = store(context)
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == "theme") mode = mode(context)
            }
            preferences.registerOnSharedPreferenceChangeListener(listener)
            mode = mode(context)
            onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        return mode
    }
}
