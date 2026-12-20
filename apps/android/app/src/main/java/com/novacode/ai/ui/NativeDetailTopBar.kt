package com.novacode.ai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import com.novacode.ai.core.design.AppColorScheme
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import com.novacode.ai.core.design.AppTheme
import top.yukonga.miuix.kmp.basic.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.novacode.ai.i18n.tr
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTopAppBar

internal val NativeDetailTopBarHeight = 52.dp
internal val NativeDetailTopBarButtonSize = 44.dp

@Composable
internal fun nativeDetailTopBarSurfaceColor(
    colors: AppColorScheme = AppTheme.colorScheme,
): Color = colors.surface

@Composable
internal fun nativeDetailTopBarBorderColor(
    colors: AppColorScheme = AppTheme.colorScheme,
): Color = if (colors.surface.luminance() < 0.5f) {
    Color.White.copy(alpha = 0.10f)
} else {
    Color(0xFF0B0B0B).copy(alpha = 0.10f)
}

@Composable
internal fun nativeDetailTopBarSubtitleColor(
    colors: AppColorScheme = AppTheme.colorScheme,
): Color = if (colors.surface.luminance() < 0.5f) {
    Color(0xFFC3C2B7)
} else {
    Color(0xFF52514E)
}

@Composable
internal fun NativeTopBarIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    IconButton(
        modifier = modifier
            .size(NativeDetailTopBarButtonSize)
            .semantics {
                this.contentDescription = contentDescription
            },
        enabled = enabled,
        onClick = { haptic.tick(); onClick() },
    ) { Box(contentAlignment = Alignment.Center, content = content) }
}

@Composable
internal fun NativeDetailTopBar(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "",
    subtitle: String = "",
    backContentDescription: String = tr("返回", "Back"),
    backTestTag: String? = null,
    showDivider: Boolean = true,
    containerColor: Color = nativeDetailTopBarSurfaceColor(),
    centerContent: (@Composable BoxScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = AppTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        contentColor = colors.onSurface,
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (centerContent == null) {
                SmallTopAppBar(title = title, subtitle = subtitle, color = containerColor,
                    titleColor = colors.onSurface,
                    navigationIcon = {
                        NativeTopBarIconButton(onClick = onBack, contentDescription = backContentDescription,
                            modifier = if (backTestTag != null) Modifier.testTag(backTestTag) else Modifier) {
                            ComposerGlyph("back")
                        }
                    },
                    actions = { trailing?.invoke(this) })
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .heightIn(min = NativeDetailTopBarHeight)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    NativeTopBarIconButton(
                        onClick = onBack,
                        contentDescription = backContentDescription,
                        modifier = if (backTestTag != null) Modifier.testTag(backTestTag) else Modifier,
                    ) {
                        ComposerGlyph("back")
                    }
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                        content = centerContent,
                    )
                    if (trailing != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            content = trailing,
                        )
                    }
                }
            }
            if (showDivider) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = nativeDetailTopBarBorderColor(colors),
                )
            }
        }
    }
}
