package com.novacode.ai.ui

import androidx.compose.ui.platform.LocalHapticFeedback

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import com.novacode.ai.core.design.AppTheme
import top.yukonga.miuix.kmp.basic.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novacode.ai.R
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.preference.SwitchPreference

internal fun cliDisplayLabel(cli: String): String = when (cli) {
    "pi" -> "Pi"
    "DeepSeek Harness" -> "Deepseek"
    "CodeBuddy Code" -> "CodeBuddy"
    "Qoder CLI" -> "Qoder"
    else -> cli
}

@DrawableRes
internal fun providerIconResource(cli: String): Int = when (cli) {
    "Codex" -> R.drawable.ic_provider_openai
    "OpenCode" -> R.drawable.ic_provider_opencode
    "pi" -> R.drawable.ic_provider_pi
    "DeepSeek Harness" -> R.drawable.ic_provider_deepseek
    "Kimi Code" -> R.drawable.ic_provider_kimi
    "Claude Code" -> R.drawable.ic_provider_claude
    "Antigravity" -> R.drawable.ic_provider_antigravity
    "Qoder CLI" -> R.drawable.ic_provider_qoder
    "Grok Build" -> R.drawable.ic_provider_grok
    "CodeBuddy Code" -> R.drawable.ic_provider_codebuddy
    else -> R.drawable.ic_menu_terminal
}

@Composable
internal fun ProviderIcon(cli: String, selected: Boolean, size: Dp = 30.dp) {
    val colors = AppTheme.colorScheme
    Box(
        Modifier.size(size).background(
            if (selected) colors.primary else colors.surfaceContainerHighest,
            CircleShape,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(providerIconResource(cli)),
            contentDescription = null,
            modifier = Modifier.size(size * 0.62f),
            tint = if (selected) colors.onPrimary else colors.onSurfaceVariant,
        )
    }
}

@Composable
internal fun ProviderSettingsRow(
    cli: String,
    checked: Boolean,
    inCard: Boolean = false,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val content: @Composable () -> Unit = {
        SwitchPreference(
            title = cliDisplayLabel(cli),
            checked = checked,
            insideMargin = if (inCard) PaddingValues(0.dp) else PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            startAction = { ProviderIcon(cli, selected = checked, size = 34.dp) },
            onCheckedChange = {
                haptic.tick()
                onCheckedChange(it)
            },
        )
    }
    if (inCard) {
        content()
    } else {
        Card(modifier = Modifier.fillMaxWidth(), cornerRadius = SettingsCardRadius, insideMargin = PaddingValues(0.dp)) {
            content()
        }
    }
}
