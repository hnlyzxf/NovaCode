package com.novacode.ai.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novacode.ai.core.design.AppTheme
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Surface

internal val FloatingChromeSize = 44.dp
internal val FloatingChromeRadius = 22.dp
internal val FloatingChromeHorizontalPadding = 12.dp
internal val FloatingChromeVerticalPadding = 6.dp
private val FloatingChromeTopReadingInset = 10.dp
internal val FloatingChromeTopContentGap = FloatingChromeVerticalPadding + FloatingChromeTopReadingInset
internal val FloatingOverlayBottomGap = 8.dp

@Composable
internal fun Modifier.appClickable(
    enabled: Boolean = true,
    stretch: Boolean = true,
    blockDrawerSwipe: Boolean = true,
    press: ElasticPressState = rememberElasticPress(),
    onClick: () -> Unit,
): Modifier {
    val haptic = LocalHapticFeedback.current
    return blockHorizontalPageSwipe(enabled && blockDrawerSwipe).clickable(enabled = enabled) {
        haptic.tick()
        onClick()
    }
}

@Composable
internal fun AppScaffold(
    topBar: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
    wrapTop: Boolean = true,
    wrapBottom: Boolean = true,
    floatingBottomClearance: Dp = 0.dp,
    edgeToEdgeContent: Boolean = true,
    overlay: @Composable BoxScope.(PaddingValues) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val colors = AppTheme.colorScheme
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.background,
        contentWindowInsets = if (edgeToEdgeContent) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = colors.background, modifier = Modifier.fillMaxWidth()
                .then(if (edgeToEdgeContent) Modifier.statusBarsPadding() else Modifier)) {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) { topBar() }
            }
        },
        bottomBar = {
            Surface(color = colors.background, modifier = Modifier.fillMaxWidth()
                .then(if (edgeToEdgeContent) Modifier.navigationBarsPadding().imePadding() else Modifier)) {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { bottomBar() }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            content(PaddingValues(start = padding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                end = padding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 12.dp + floatingBottomClearance))
            overlay(padding)
        }
    }
}

@Composable
internal fun AppPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    tonalTint: Color? = null,
    elevated: Boolean = false,
    alphaProvider: (() -> Float)? = null,
    press: ElasticPressState? = null,
    content: @Composable () -> Unit,
) {
    Surface(modifier = if (alphaProvider != null) modifier.graphicsLayer { alpha = alphaProvider().coerceIn(0f, 1f) } else modifier,
        shape = RoundedCornerShape(cornerRadius), color = tonalTint ?: AppTheme.colorScheme.surfaceContainer) { content() }
}

@Composable
internal fun ComposerPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AppPanel(modifier.blockHorizontalPageSwipe(allowVerticalScroll = true, allowChildScroll = true), content = content)
}

@Composable
internal fun AppSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    tonalTint: Color? = null,
    shape: Shape = RoundedCornerShape(cornerRadius),
    content: @Composable () -> Unit,
) {
    Surface(modifier = modifier, shape = shape, color = tonalTint ?: AppTheme.colorScheme.surfaceContainer) { content() }
}

internal fun conversationReadingGap(imeVisible: Boolean, lineHeight: Dp): Dp =
    if (imeVisible) lineHeight * 3 else 12.dp

internal fun floatingConversationClearance(visible: Boolean): Dp =
    if (visible) FloatingChromeSize + FloatingOverlayBottomGap * 2 else 0.dp

internal fun steadyConversationBottomPaddingDp(
    floatingClearance: Dp,
    safeBottomInset: Dp,
): Dp {
    val steadyBottomDp = 48.dp + FloatingChromeVerticalPadding * 2
    val steadyChromeDp = 48.dp + FloatingChromeVerticalPadding
    val steadyGapDp = conversationReadingGap(false, 0.dp)
    return maxOf(steadyBottomDp + steadyGapDp, steadyChromeDp + floatingClearance) + safeBottomInset
}
