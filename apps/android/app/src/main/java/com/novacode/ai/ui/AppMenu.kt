package com.novacode.ai.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.window.WindowListPopup

internal val LocalMenuActive = compositionLocalOf { true }
internal val LocalMenuViewportHeight = compositionLocalOf<() -> Int> { { Int.MAX_VALUE } }

@Composable
internal fun AppMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    width: Dp = 228.dp,
    horizontalAlignment: Alignment.Horizontal? = null,
    preferAbove: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!LocalSessionInteractive.current) {
        SideEffect { if (expanded) onDismiss() }
        return
    }
    WindowListPopup(show = expanded, onDismissRequest = onDismiss, minWidth = width, maxHeight = 560.dp) {
        CompositionLocalProvider(LocalMenuActive provides expanded) {
            Column(Modifier.widthIn(max = width).verticalScroll(rememberScrollState())
                .testTag("action-menu-carrier"), content = content)
        }
    }
}
