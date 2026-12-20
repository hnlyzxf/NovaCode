package com.novacode.ai.core.design

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class AppMenuColors(
    val text: Color,
    val leading: Color,
    val trailing: Color,
    val disabledText: Color,
    val disabledLeading: Color,
    val disabledTrailing: Color,
)

internal object AppMenuDefaults {
    val containerColor: Color
        @Composable get() = MiuixTheme.colorScheme.surfaceContainer
    val ShadowElevation = 12.dp

    @Composable
    fun itemColors(
        textColor: Color = MiuixTheme.colorScheme.onSurface,
        leadingIconColor: Color = textColor,
        trailingIconColor: Color = textColor,
        disabledTextColor: Color = MiuixTheme.colorScheme.disabledOnSurface,
        disabledLeadingIconColor: Color = disabledTextColor,
        disabledTrailingIconColor: Color = disabledTextColor,
    ) = AppMenuColors(textColor, leadingIconColor, trailingIconColor,
        disabledTextColor, disabledLeadingIconColor, disabledTrailingIconColor)
}

@Composable
internal fun AppMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    colors: AppMenuColors = AppMenuDefaults.itemColors(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
) {
    BasicComponent(modifier = modifier, onClick = onClick, enabled = enabled, role = Role.Button,
        insideMargin = contentPadding,
        startAction = leadingIcon?.let { icon -> {
            CompositionLocalProvider(LocalContentColor provides if (enabled) colors.leading else colors.disabledLeading) { icon() }
        } },
        endActions = trailingIcon?.let { icon -> {
            CompositionLocalProvider(LocalContentColor provides if (enabled) colors.trailing else colors.disabledTrailing) { icon() }
        } }) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) colors.text else colors.disabledText) { text() }
    }
}

internal fun Modifier.minimumInteractiveComponentSize(): Modifier = sizeIn(minWidth = 44.dp, minHeight = 44.dp)
