package com.novacode.ai.core.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CircularProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.primary,
    strokeWidth: Dp = ProgressIndicatorDefaults.DefaultCircularProgressIndicatorStrokeWidth,
    size: Dp = ProgressIndicatorDefaults.DefaultCircularProgressIndicatorSize,
) {
    top.yukonga.miuix.kmp.basic.CircularProgressIndicator(
        modifier = modifier,
        strokeWidth = strokeWidth,
        size = size,
        colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = color),
    )
}

@Composable
internal fun LinearProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.primary,
) {
    top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
        modifier = modifier,
        colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = color),
    )
}

@Composable
internal fun LinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.primary,
    trackColor: Color = MiuixTheme.colorScheme.sliderBackground,
) {
    top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
        modifier = modifier,
        progress = progress(),
        colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = color, backgroundColor = trackColor),
    )
}
