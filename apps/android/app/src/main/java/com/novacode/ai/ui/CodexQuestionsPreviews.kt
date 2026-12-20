package com.novacode.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.novacode.ai.NovaCodeTheme
import com.novacode.ai.agent.CodexAsyncQuestions
import com.novacode.ai.agent.CodexProjection
import com.novacode.ai.agent.obj
import org.json.JSONArray

@Preview(name = "Native async question", widthDp = 393, heightDp = 852)
@Composable internal fun CodexAsyncQuestionPreview() = NovaCodeTheme(darkTheme = false) {
    val item = CodexProjection.item(obj("type" to "agentMessage", "id" to "native-call", "delivery" to "async", "questions" to JSONArray()
        .put(obj("title" to "本次使用哪条验证路径？", "options" to JSONArray(listOf("先跑隔离验证", "先检查协议差异"))))))
    SessionTypography { RequestDialog(CodexAsyncQuestions.pending(listOf(item)).single(), previewActions) {} }
}
