package com.novacode.ai.ui

import androidx.compose.foundation.layout.*
import com.novacode.ai.core.design.AppTheme
import top.yukonga.miuix.kmp.basic.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.novacode.ai.NovaCodeTheme

@Composable
private fun ProviderAlignmentFrame(dark: Boolean) = NovaCodeTheme(darkTheme = dark) { ConversationTypography {
    Surface(color = AppTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                Modifier.width(minOf(300.dp, maxWidth - 64.dp)),
                shape = NovaCodeCardShape(24.dp),
                color = if (dark) AppTheme.colorScheme.surfaceContainerHigh else AppTheme.colorScheme.surfaceContainerLowest,
            ) {
                Column(Modifier.padding(vertical = 8.dp)) {
                    ActionMenuItem(
                        "模型", MenuSymbol.MODEL,
                        description = "Gemini 4 Argon with a long model name",
                        badge = if (dark) "google-vertex" else "organization-long-provider-id",
                        badgeOnDescription = true,
                        trailing = MenuSymbol.UP,
                    ) {}
                    ActionMenuItem(
                        "模型 · 任务运行中", MenuSymbol.MODEL,
                        description = "Gemini 4 Argon with a long model name",
                        badge = "google-vertex", badgeOnDescription = true,
                        trailing = MenuSymbol.DOWN, enabled = false,
                    ) {}
                    Surface(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                        shape = NovaCodeCardShape(16.dp),
                        color = AppTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f),
                    ) {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            ActionMenuItem("GPT-6-Astra", MenuSymbol.MODEL, badge = "openai", selected = true, selectionAtStart = true) {}
                            ActionMenuItem("Claude", MenuSymbol.MODEL, badge = "anthropic", selectionAtStart = true) {}
                            ActionMenuItem("Flint 40B Free", MenuSymbol.MODEL, badge = "opencode", selectionAtStart = true) {}
                            ActionMenuItem("Crouton Alpha Free", MenuSymbol.MODEL, badge = "opencode", selectionAtStart = true) {}
                            ActionMenuItem("Long Reasoning Model Name", MenuSymbol.MODEL, badge = "organization-long-provider-id", selectionAtStart = true) {}
                            ActionMenuItem("Local model", MenuSymbol.MODEL, selectionAtStart = true) {}
                        }
                    }
                }
            }
        }
    }
} }

@Preview(name = "Model providers · current scale", widthDp = 393, heightDp = 450)
@Composable
internal fun ModelProviderAlignmentPreview() = ProviderAlignmentFrame(true)

@Preview(name = "Model providers · narrow", widthDp = 260, heightDp = 450)
@Composable
internal fun ModelProviderNarrowAlignmentPreview() = ProviderAlignmentFrame(false)
