package com.novacode.ai.ui

import androidx.compose.foundation.layout.*
import com.novacode.ai.core.design.AppTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.novacode.ai.NovaCodeTheme
import com.novacode.ai.session.CockpitState
import com.novacode.ai.session.ConversationItem
import com.novacode.ai.session.SubAgentDetailView
import com.novacode.ai.session.SubAgentState

@Preview(name = "Scroll detached glass overlay", widthDp = 393, heightDp = 852)
@Composable
internal fun ScrollOverlayPreview() = NovaCodeTheme(darkTheme = true) {
    SessionTypography { ConversationTypography {
        val view = queueAgentsFixture(queue = false, agents = true)
        AppScaffold(
            wrapTop = false,
            wrapBottom = false,
            topBar = { ConversationHeader(view, previewActions, {}, {}) },
            bottomBar = { ComposerPanel(Modifier.fillMaxWidth(0.88f)) { CompactComposer(CockpitState(selected = view), view, previewActions, {}, {}) } },
            overlay = { padding ->
                ConversationScrollOverlay(
                    visible = true,
                    padding = padding,
                    subAgents = view.subAgents,
                    onJump = {},
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                repeat(7) { index ->
                    Text("对话 ${index + 1}", style = AppTheme.typography.titleMedium)
                    Text("列表正文是玻璃的背景；子代理胶囊与回到底部按钮位于同一悬浮层。", style = AppTheme.typography.bodyMedium)
                }
            }
        }
    } }
}

@Preview(name = "Sub-agent read-only full screen detail", widthDp = 393, heightDp = 852)
@Composable
internal fun SubAgentDetailPreview() = NovaCodeTheme(darkTheme = false) {
    SessionTypography {
        val agent = SubAgentState(
            id = "agent-protocol",
            name = "协议与布局检查",
            role = "explorer",
            turnId = "turn-1",
            itemId = "spawn",
            task = "核对子代理胶囊圆心对齐、队列避让与全屏只读详情。",
            status = "running",
            detail = "已完成顶底控件 44dp 圆心对齐与 8dp 避让核对。",
        )
        val detail = SubAgentDetailView(
            parentSessionId = "session-1",
            agent = agent,
            modelLabel = "GPT-5.4",
            effort = "high",
            messages = listOf(
                ConversationItem("t1", "tool", text = "读取 AppSurfaces.kt", kind = "read", outcome = "succeeded"),
                ConversationItem("a1", "assistant", text = "### 检查结论\n顶部与底部圆心对齐，阅读留白仅作用于消息列表。"),
            ),
        )
        SubAgentDetailScreen(detail = detail, cli = "Codex", actions = previewActions, onBack = {})
    }
}
