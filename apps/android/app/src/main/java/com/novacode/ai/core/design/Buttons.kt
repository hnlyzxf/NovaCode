package com.novacode.ai.core.design

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonColors
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal object ButtonDefaults {
    val MinWidth = MiuixButtonDefaults.MinWidth

    @Composable
    fun buttonColors(
        containerColor: Color = MiuixTheme.colorScheme.primary,
        contentColor: Color = MiuixTheme.colorScheme.onPrimary,
        disabledContainerColor: Color = MiuixTheme.colorScheme.disabledPrimaryButton,
        disabledContentColor: Color = MiuixTheme.colorScheme.disabledOnPrimaryButton,
    ): ButtonColors = MiuixButtonDefaults.buttonColors(
        color = containerColor, contentColor = contentColor,
        disabledColor = disabledContainerColor, disabledContentColor = disabledContentColor,
    )

    @Composable
    fun textButtonColors(
        contentColor: Color = MiuixTheme.colorScheme.primary,
        disabledContentColor: Color = MiuixTheme.colorScheme.disabledOnSurface,
    ): ButtonColors = MiuixButtonDefaults.buttonColors(
        color = Color.Transparent, disabledColor = Color.Transparent,
        contentColor = contentColor, disabledContentColor = disabledContentColor,
    )
}

@Composable
internal fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = MiuixButtonDefaults.buttonColorsPrimary(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    MiuixButton(onClick = onClick, modifier = modifier, enabled = enabled, colors = colors,
        insideMargin = contentPadding, minHeight = 44.dp, content = content)
}

@Composable
internal fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    MiuixButton(onClick = onClick, modifier = modifier, enabled = enabled, colors = colors,
        insideMargin = contentPadding, minHeight = 40.dp, content = content)
}

@Composable
internal fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    MiuixButton(onClick = onClick, modifier = modifier, enabled = enabled,
        insideMargin = contentPadding, minHeight = 44.dp, content = content)
}

@Composable
internal fun FilledIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    IconButton(onClick = onClick, modifier = modifier, enabled = enabled,
        backgroundColor = if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.disabledPrimaryButton,
        minWidth = 34.dp, minHeight = 34.dp) {
        androidx.compose.runtime.CompositionLocalProvider(
            top.yukonga.miuix.kmp.theme.LocalContentColor provides
                if (enabled) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.disabledOnPrimaryButton,
            content = content,
        )
    }
}
