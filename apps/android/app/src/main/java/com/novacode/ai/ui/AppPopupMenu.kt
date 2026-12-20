package com.novacode.ai.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class AppMenuPlacement { Start, End, Center }
internal class AppMenuAnchor {
    var bounds by mutableStateOf(Rect.Zero)
    var sourceColor: Color = Color.Transparent
}
@Composable
internal fun rememberAppMenuAnchor(): AppMenuAnchor = remember { AppMenuAnchor() }
internal class AppMenuRows {
    internal class Row(var enabled: Boolean, var onClick: () -> Unit) { var coordinates: LayoutCoordinates? = null }
    val rows = mutableListOf<Row>()
    var held by mutableStateOf<Row?>(null)
}
internal val LocalAppMenuRows = compositionLocalOf<AppMenuRows?> { null }

@Composable
internal fun AppPopupMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    anchor: AppMenuAnchor?,
    width: Dp = 228.dp,
    placement: AppMenuPlacement = AppMenuPlacement.End,
    preferAbove: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    AppMenu(expanded, onDismiss, width, content = content)
}

@Composable
internal fun Modifier.appMenuAnchor(
    anchor: AppMenuAnchor,
    enabled: Boolean,
    onOpen: () -> Unit,
    elastic: ElasticPressState? = null,
    stretch: Boolean = true,
    sourceColor: Color = Color.Transparent,
    touchTarget: Boolean = false,
): Modifier {
    val haptic = LocalHapticFeedback.current
    anchor.sourceColor = sourceColor
    return this.blockHorizontalPageSwipe(enabled).clickable(enabled = enabled) { haptic.tick(); onOpen() }
}
