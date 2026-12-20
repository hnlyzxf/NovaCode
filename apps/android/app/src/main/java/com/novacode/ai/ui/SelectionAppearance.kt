package com.novacode.ai.ui

import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.novacode.ai.core.design.AppColorScheme

internal fun nativeTextSelectionColors(colors: AppColorScheme): TextSelectionColors {
    val dark = colors.background.luminance() < 0.5f
    val backing = if (dark) {
        lerp(Color(0xFF1A2535), colors.primary, 0.16f)
    } else {
        lerp(Color(0xFFDDE7F7), colors.primary, 0.10f)
    }
    return TextSelectionColors(handleColor = colors.primary, backgroundColor = backing)
}
