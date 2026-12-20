package com.novacode.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.novacode.ai.NovaCodeTheme
import com.novacode.ai.session.SessionSummary

@Preview(name = "Session rename", widthDp = 393, heightDp = 600)
@Composable
internal fun SessionRenamePreview() = NovaCodeTheme(darkTheme = false) {
    SessionTypography {
        SessionRenameDialog(SessionSummary("rename", "修复终端里的链接预览", "noroot", "/workspace"), { _, _ -> }, {})
    }
}
