package com.novacode.ai

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.novacode.ai.ui.actionActivityWindow
import com.novacode.ai.core.design.AppTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

@Composable
internal fun NovaCodeTheme(
    darkTheme: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val view = LocalView.current
    val inspection = LocalInspectionMode.current
    if (!inspection) {
        com.novacode.ai.i18n.NovaCodeI18n.onConfigurationChanged(configuration)
    }
    val mode = com.novacode.ai.core.preferences.AppearancePreferences.observe()
    val dark = darkTheme ?: when (mode) {
        com.novacode.ai.core.preferences.ThemeMode.System -> isSystemInDarkTheme()
        com.novacode.ai.core.preferences.ThemeMode.Light -> false
        com.novacode.ai.core.preferences.ThemeMode.Dark -> true
    }
    val colors = remember(dark) { if (dark) darkColorScheme() else lightColorScheme() }
    if (!inspection && !view.isInEditMode) {
        SideEffect {
            val window = context.actionActivityWindow() ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    com.novacode.ai.ui.GuiScale {
        MiuixTheme(colors = colors) {
            AppTheme {
                com.novacode.ai.ui.TextSelectionHost { com.novacode.ai.ui.SessionTypography(content = content) }
            }
        }
    }
}
