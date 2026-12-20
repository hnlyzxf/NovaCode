package com.novacode.ai.feature.providers

import com.novacode.ai.ui.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.novacode.ai.core.design.*
import com.novacode.ai.i18n.tr
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun McpEditor(value: String, onValueChange: (String) -> Unit) {
    val initial = remember { runCatching { JSONObject(value) }.getOrDefault(JSONObject()) }
    var transport by remember { mutableStateOf(if (initial.has("url")) 1 else 0) }
    var command by remember { mutableStateOf(initial.optString("command")) }
    var args by remember { mutableStateOf(initial.optJSONArray("args")?.toString() ?: "[]") }
    var env by remember { mutableStateOf(initial.optJSONObject("env")?.toString() ?: "{}") }
    var url by remember { mutableStateOf(initial.optString("url")) }
    var headers by remember { mutableStateOf(initial.optJSONObject("headers")?.toString() ?: "{}") }
    var error by remember { mutableStateOf<String?>(null) }
    fun update() {
        try {
            val result = if (transport == 0) JSONObject().put("command", command).put("args", JSONArray(args)).put("env", JSONObject(env))
                else JSONObject().put("url", url).put("headers", JSONObject(headers))
            onValueChange(result.toString(2)); error = null
        } catch (failure: Exception) {
            onValueChange("")
            error = tr("参数必须是 JSON 数组，环境变量和请求头必须是 JSON 对象。", "Arguments must be a JSON array; environment and headers must be JSON objects.")
        }
    }
    val dialogTabColors = TabRowDefaults.tabRowColors(
        backgroundColor = AppTheme.colorScheme.surfaceContainerLow,
        selectedBackgroundColor = AppTheme.colorScheme.surfaceContainerHighest,
        contentColor = AppTheme.colorScheme.onSurfaceVariant,
        selectedContentColor = AppTheme.colorScheme.onSurface,
    )
    TabRowWithContour(
        tabs = listOf("stdio", "HTTP", "JSON"),
        selectedTabIndex = transport,
        onTabSelected = { transport = it; if (it != 2) update() },
        colors = dialogTabColors,
        modifier = Modifier.fillMaxWidth(),
    )
    when (transport) {
        0 -> {
            AppTextField(value = command, onValueChange = { command = it; update() }, label = tr("启动命令", "Command"), singleLine = true)
            AppTextField(value = args, onValueChange = { args = it; update() }, label = tr("参数（JSON 数组）", "Arguments (JSON array)"))
            AppTextField(value = env, onValueChange = { env = it; update() }, label = tr("环境变量（JSON）", "Environment (JSON)"))
        }
        1 -> {
            AppTextField(value = url, onValueChange = { url = it; update() }, label = "MCP URL", singleLine = true)
            AppTextField(value = headers, onValueChange = { headers = it; update() }, label = tr("请求头（JSON）", "Headers (JSON)"))
        }
        else -> AppTextField(value = value, onValueChange = onValueChange, minLines = 6, maxLines = 12, label = "MCP JSON")
    }
    error?.let { Text(it, color = AppTheme.colorScheme.error) }
}

@Composable
internal fun RepositorySkillDialog(enabled: Boolean, error: String?, onDismiss: () -> Unit, onImport: (JSONObject) -> Unit) {
    var repository by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    var ref by remember { mutableStateOf("HEAD") }
    var name by remember { mutableStateOf("") }
    AppDialog(onDismissRequest = onDismiss, title = { Text(tr("从仓库导入 Skill", "Import a repository Skill")) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                error?.let { SettingsBanner(it, isError = true) }
                AppTextField(value = repository, onValueChange = { repository = it }, singleLine = true, label = tr("公开 Git 仓库 HTTPS 地址", "Public Git repository HTTPS URL"))
                AppTextField(value = path, onValueChange = { path = it }, singleLine = true, label = tr("SKILL.md 所在目录", "Directory containing SKILL.md"))
                AppTextField(value = ref, onValueChange = { ref = it }, singleLine = true, label = tr("分支、标签或提交", "Branch, tag or commit"))
                AppTextField(value = name, onValueChange = { name = it }, singleLine = true, label = tr("名称（可选）", "Name (optional)"))
                Text(tr("导入包含目录内附属文件；保存后可检查，再启用。", "Imports accompanying files. Review the saved Skill before enabling it."))
            }
        },
        confirmButton = { TextButton(enabled = enabled && repository.startsWith("https://"), onClick = {
            onImport(JSONObject().put("name", name).put("source", JSONObject().put("repository", repository).put("path", path).put("ref", ref)))
        }) { Text(if (enabled) tr("导入", "Import") else tr("正在导入…", "Importing…")) } },
        dismissButton = { TextButton(enabled = enabled, onClick = onDismiss) { Text(tr("取消", "Cancel")) } })
}
