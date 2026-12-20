package com.novacode.ai.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.novacode.ai.i18n.tr
import com.novacode.ai.session.CliCatalog
import com.novacode.ai.session.CockpitActions
import com.novacode.ai.session.SessionView
import com.novacode.ai.session.UserRequest

@Composable
internal fun AppModalDialog(
    title: String,
    subtitle: String = "",
    onDismiss: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!LocalSessionInteractive.current) {
        SideEffect(onDismiss)
        return
    }
    top.yukonga.miuix.kmp.window.WindowDialog(show = true, title = title,
        summary = subtitle.takeIf { it.isNotBlank() }, onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                dismissButton?.invoke()
                Spacer(Modifier.width(8.dp))
                confirmButton()
            }
        }
    }
}

internal fun requestConnectionReady(view: SessionView, requestId: String): Boolean =
    view.requests.any { it.id == requestId } &&
        (view.connected || (view.summary.cli in CliCatalog.bridged && view.loading))

internal fun requestDialogPresentation(title: String, body: String): Pair<String, String> {
    val cleanTitle = title.trim()
    val firstLine = cleanTitle.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    val isMultilineOrLong = cleanTitle.contains('\n') || cleanTitle.length > 72
    if (!isMultilineOrLong) return cleanTitle.ifEmpty { tr("工具授权", "Tool authorization") } to body
    val header = when {
        firstLine.isEmpty() -> tr("工具授权", "Tool authorization")
        firstLine.length > 72 -> firstLine.take(72) + "…"
        cleanTitle.contains('\n') -> "$firstLine…"
        else -> firstLine
    }
    val redundantSingleCommandJson = body.trim().startsWith("{") && runCatching {
        val obj = org.json.JSONObject(body)
        obj.length() == 1 && (obj.optString("CommandLine") == cleanTitle || obj.optString("command") == cleanTitle)
    }.getOrDefault(false)
    val detailBody = when {
        body.isBlank() || redundantSingleCommandJson -> "```\n$cleanTitle\n```"
        body.contains(cleanTitle) -> body
        else -> "```\n$cleanTitle\n```\n\n$body"
    }
    return header to detailBody
}

@Composable
internal fun RequestDialog(
    request: UserRequest,
    actions: CockpitActions,
    canRespond: Boolean = true,
    reconnecting: Boolean = false,
    closing: Boolean = false,
    onDismiss: () -> Unit,
) {
    RequestSheet(
        request = request,
        actions = actions,
        canRespond = canRespond,
        reconnecting = reconnecting,
        closing = closing,
        onDismiss = onDismiss,
    )
}

internal fun requestQuestionCaption(header: String, prompt: String): Pair<String, String> {
    fun normalize(value: String) = value.trim().replace(Regex("^\\d+\\s*[.、:：)）]\\s*"), "").replace(Regex("\\s+"), " ").trim()
    val h = header.trim()
    val p = prompt.trim()
    return when {
        h.isEmpty() -> "" to p
        p.isEmpty() || normalize(h) == normalize(p) -> h to ""
        else -> h to p
    }
}
