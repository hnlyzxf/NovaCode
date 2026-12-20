package com.novacode.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.novacode.ai.NovaCodeTheme
import com.novacode.ai.session.*

@Preview(name = "Direct creation · initial entry", widthDp = 393, heightDp = 852)
@Composable
internal fun DirectCreationInitialPreview() = NovaCodeTheme(darkTheme = false) {
    CockpitScreen(CockpitState(), previewActions)
}

@Preview(name = "Direct creation · native setup error", widthDp = 393, heightDp = 852)
@Composable
internal fun DirectCreationErrorPreview() = NovaCodeTheme(darkTheme = false) {
    val summary = SessionSummary("new-native", "未命名会话", "noroot", "/workspace", threadId = "native")
    CockpitScreen(CockpitState(sessions = listOf(summary), selected = SessionView(summary,
        error = "连接中断，请重新连接以继续初始化原会话。")), previewActions)
}

@Preview(name = "Archived · same CLI blank composer", widthDp = 393, heightDp = 852)
@Composable
internal fun ArchivedBlankPreview() = NovaCodeTheme(darkTheme = false) {
    CockpitScreen(CockpitState(blank = BlankSessionView(cli = "Claude Code")), previewActions)
}

@Preview(name = "Archived · draft before native create", widthDp = 393, heightDp = 852)
@Composable
internal fun ArchivedBlankDraftPreview() = NovaCodeTheme(darkTheme = false) {
    CockpitScreen(CockpitState(blank = BlankSessionView(cli = "Claude Code", draft = "继续检查工作区中的实现，先报告实际问题。")), previewActions)
}
