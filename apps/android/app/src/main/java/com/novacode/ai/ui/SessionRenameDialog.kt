package com.novacode.ai.ui

import com.novacode.ai.i18n.tr

import androidx.compose.foundation.layout.fillMaxWidth
import com.novacode.ai.core.design.AppTextField
import com.novacode.ai.core.design.Button
import com.novacode.ai.core.design.TextButton
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.novacode.ai.session.SessionSummary

@Composable
internal fun SessionRenameDialog(session: SessionSummary, onRename: (String, String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable(session.id) { mutableStateOf(session.title) }
    AppModalDialog(
        title = tr("重命名会话", "Rename session"),
        onDismiss = onDismiss,
        confirmButton = {
            Button(enabled = text.isNotBlank(), onClick = {
                onRename(session.id, text.trim())
                onDismiss()
            }) { Text(tr("保存", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("取消", "Cancel")) } },
    ) {
        AppTextField(
            value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = tr("会话名称", "Session name"),
        )
    }
}
