package com.novacode.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.novacode.ai.NovaCodeTheme
import com.novacode.ai.session.*

@Preview(name = "Empty conversation", widthDp = 393, heightDp = 852)
@Composable
internal fun EmptyConversationPreview() = NovaCodeTheme(darkTheme = true) {
    val summary = SessionSummary("empty", "未命名会话", "root", "/workspace", cli = "DeepSeek Harness")
    CockpitScreen(CockpitState(sessions = listOf(summary), selected = SessionView(summary,
        connected = true, capabilityNotice = "原生 ACP 能力说明")), previewActions)
}
