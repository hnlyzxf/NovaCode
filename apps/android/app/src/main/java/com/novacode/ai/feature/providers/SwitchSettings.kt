package com.novacode.ai.feature.providers

import com.novacode.ai.ui.*

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.novacode.ai.core.design.AppDialog
import com.novacode.ai.core.design.Button
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Card
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import com.novacode.ai.core.design.AppTheme
import com.novacode.ai.core.design.SecondaryButton
import com.novacode.ai.core.design.AppTextField
import top.yukonga.miuix.kmp.basic.Text
import com.novacode.ai.core.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.novacode.ai.i18n.tr
import com.novacode.ai.runtime.AndroidSwitchConfigurationAccess
import com.novacode.ai.runtime.SwitchConfigurationAccess
import com.novacode.ai.runtime.SwitchConfigurationCache
import com.novacode.ai.session.CliCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val switchCliNames = linkedMapOf("claude" to "Claude Code", "codex" to "Codex", "gemini" to "Gemini CLI", "opencode" to "OpenCode")
private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

private fun nativeConfigHint(switchId: String): Pair<String, String> = when (switchId) {
    "qoder" -> "~/.qoder" to "qoder"
    "kimi" -> "~/.kimi" to "kimi"
    "deepseek" -> "~/.deepseek" to "dsh"
    "grok" -> "~/.grok" to "grok"
    "codebuddy" -> "~/.codebuddy" to "codebuddy"
    "antigravity" -> "~/.antigravity" to "agy"
    "pi" -> "~/.pi" to "pi"
    else -> "~/.config/$switchId" to switchId
}

@Composable
internal fun ColumnScope.SwitchSettingsContent(
    environment: String,
    suppliedAccess: SwitchConfigurationAccess? = null,
    enabledClis: Set<String> = CliCatalog.ids.toSet(),
) {
    val context = LocalContext.current
    val useCache = suppliedAccess == null
    val access = suppliedAccess ?: remember(context, environment) { AndroidSwitchConfigurationAccess(context, environment) }
    val scope = rememberCoroutineScope()
    val visibleCliIds = remember(enabledClis) {
        val enabled = CliCatalog.enabledSwitchIds(enabledClis)
        CliCatalog.visibleSortedIds
            .map { CliCatalog.switchIdForCatalog(it) }
            .filter { it in enabled }
            .distinct()
    }
    var state by remember(environment, suppliedAccess) {
        mutableStateOf(if (useCache) SwitchConfigurationCache.peek(environment, "/switch/state") else null)
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var cli by remember(visibleCliIds) { mutableStateOf(visibleCliIds.firstOrNull() ?: "codex") }
    var tab by remember { mutableStateOf("providers") }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var repositorySkill by remember { mutableStateOf(false) }
    var editingResource by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, JSONObject>?>(null) }
    var diagnostic by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }

    fun request(path: String, body: JSONObject? = null, onSuccess: () -> Unit = {}) {
        if (busy) return
        scope.launch {
            busy = true; error = null; notice = null
            try {
                state = access.call(path, body)
                onSuccess()
                if (body != null) notice = tr("已保存。配置将在 CLI 下次启动时生效，请先结束当前任务。", "Saved. Configuration applies on the next CLI launch; finish active tasks first.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: tr("配置操作失败", "Configuration operation failed")
            } finally { busy = false }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && !busy) scope.launch {
            busy = true; error = null
            try {
                val data = access.call("/switch/export", JSONObject()).getJSONObject("data").toString(2)
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(data.toByteArray(Charsets.UTF_8)) }
                }
                notice = tr("已导出，文件包含 API Key，请妥善保存。", "Exported. The file contains API keys; store it privately.")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = failure.message }
            finally { busy = false }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) scope.launch {
            busy = true; error = null
            try {
                val data = withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openInputStream(uri)).use {
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = it.read(buffer)
                            if (count < 0) break
                            require(output.size() + count <= 8 * 1024 * 1024) { tr("导入文件超过 8 MiB", "Import file exceeds 8 MiB") }
                            output.write(buffer, 0, count)
                        }
                        JSONObject(output.toString("UTF-8"))
                    }
                }
                state = access.call("/switch/import", JSONObject().put("data", data))
                notice = tr("已导入配置，选择条目后再启用。", "Imported. Select entries to activate them.")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = failure.message }
            finally { busy = false }
        }
    }
    LaunchedEffect(access) { request("/switch/state") }

    SettingsHintText(tr("配置写入当前 Debian 环境，并在修改前备份。用量统计继续在会话侧栏查看。", "Writes configuration in the current Debian environment with backups. Usage remains available in the session sidebar."))
    if (visibleCliIds.isEmpty()) {
        SettingsBanner(
            tr("尚未启用任何 CLI 工具，请先在「CLI 工具」中开启。", "No CLI tools are enabled yet. Enable one in CLI tools first."),
            isError = false,
        )
        return
    }
    val cliLabels = remember(visibleCliIds) { visibleCliIds.map { CliCatalog.switchDisplayName(it) } }
    val selectedCliIndex = visibleCliIds.indexOf(cli).coerceAtLeast(0)
    if (visibleCliIds.size <= 3) {
        TabRow(tabs = cliLabels, selectedTabIndex = selectedCliIndex,
            onTabSelected = { cli = visibleCliIds[it] }, modifier = Modifier.fillMaxWidth())
    } else {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            visibleCliIds.forEachIndexed { idx, id ->
                val selected = idx == selectedCliIndex
                if (selected) {
                    Button(onClick = { cli = id }) { Text(cliLabels[idx]) }
                } else {
                    SecondaryButton(onClick = { cli = id }) { Text(cliLabels[idx]) }
                }
            }
        }
    }
    val isSwitchManaged = cli in CliCatalog.switchManagedIds
    if (!isSwitchManaged) {
        val (configDir, command) = nativeConfigHint(cli)
        val label = CliCatalog.switchDisplayName(cli)
        SettingsBanner(
            tr(
                "$label 当前由原生 CLI 配置管理，暂不支持在此直接写入自定义供应商预设。",
                "$label is managed by its native CLI configuration and does not yet support custom provider presets here.",
            ),
            isError = false,
        )
        SettingsGroup(title = tr("原生配置信息", "Native configuration")) {
            top.yukonga.miuix.kmp.basic.BasicComponent(
                title = tr("配置目录", "Config directory"),
                endActions = {
                    Text(configDir, style = AppTheme.typography.bodySmall, color = AppTheme.colorScheme.onSurfaceVariant)
                },
            )
            top.yukonga.miuix.kmp.basic.BasicComponent(
                title = tr("终端命令", "Terminal command"),
                endActions = {
                    Text(command, style = AppTheme.typography.bodySmall, color = AppTheme.colorScheme.onSurfaceVariant)
                },
            )
        }
        return
    }
    val tabs = listOf("providers" to tr("供应商", "Providers"), "resources" to tr("扩展", "Resources"), "backups" to tr("备份", "Backups"))
    TabRow(tabs = tabs.map { it.second }, selectedTabIndex = tabs.indexOfFirst { it.first == tab },
        onTabSelected = { tab = tabs[it].first }, modifier = Modifier.fillMaxWidth())
    if (state == null && error == null) SettingsLoadingState(tr("正在加载配置…", "Loading configuration…"))
    else if (busy) com.novacode.ai.core.design.LinearProgressIndicator(Modifier.fillMaxWidth())
    if (editing == null) error?.let { SettingsBanner(it, isError = true) }
    diagnostic?.let { SettingsBanner(it, isError = false) }
    notice?.let { SettingsBanner(it, isError = false) }
    if (tab == "providers") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = {
                editingResource = false
                editing = state?.optJSONArray("presets")?.objects()?.firstOrNull { it.optString("cli") == cli }?.let { JSONObject(it.toString()) }
                    ?: JSONObject().put("cli", cli)
            }) { Text(tr("添加供应商", "Add provider")) }
            SecondaryButton(enabled = !busy, onClick = { request("/switch/providers/import-current", JSONObject().put("cli", cli)) }) { Text(tr("读取现有", "Import current")) }
        }
        val profiles = state?.optJSONArray("providers")?.objects().orEmpty().filter { it.optString("cli") == cli }
        if (profiles.isEmpty()) Text(tr("还没有供应商，填入地址、模型和 API Key 即可添加。", "Add an endpoint, model and API key to create a provider."))
        profiles.forEach { profile ->
            val active = state?.optJSONObject("active")?.optString(cli) == profile.optString("id")
            val profileId = profile.optString("id")
            val savedModels = remember(profile, SwitchConfigurationCache.snapshotVersion) {
                val arr = profile.optJSONArray("models")
                buildList {
                    if (arr != null) for (i in 0 until arr.length()) arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    SwitchConfigurationCache.getProviderModels(context, profileId).forEach { if (it !in this) add(it) }
                    val primary = profile.optString("model").trim()
                    if (primary.isNotEmpty() && primary !in this) add(0, primary)
                }.distinct()
            }
            SwitchCard {
                Text(profile.optString("name") + if (active) tr(" · 当前", " · Active") else "", style = AppTheme.typography.titleMedium)
                Text(
                    when {
                        profile.optString("authMode") == "official" -> tr("官方账号", "Official account")
                        savedModels.size > 1 -> "${savedModels.first()}  +${savedModels.size - 1} " + tr("个模型", "models")
                        else -> savedModels.firstOrNull().orEmpty()
                    },
                )
                Text(profile.optString("baseUrl"), style = AppTheme.typography.bodySmall)
                FlowRow {
                    TextButton(enabled = !busy, onClick = { confirm = "/switch/providers/activate" to JSONObject().put("id", profile.getString("id")) }) { Text(tr("切换", "Activate")) }
                    TextButton(enabled = !busy, onClick = { editingResource = false; editing = JSONObject(profile.toString()) }) { Text(tr("编辑", "Edit")) }
                    TextButton(enabled = !busy && !active, onClick = { confirm = "/switch/providers/delete" to JSONObject().put("id", profile.getString("id")) }) { Text(tr("删除", "Delete")) }
                }
            }
        }
    } else if (tab == "resources") {
        Text(tr("MCP 配置使用 JSON；提示词和 Skill 使用 Markdown。", "Use JSON for MCP and Markdown for prompts and Skills."))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("mcp" to "MCP", "prompt" to tr("提示词", "Prompt"), "skill" to "Skill").forEach { (kind, title) ->
                SecondaryButton(enabled = !busy && !(cli == "opencode" && kind == "prompt"), onClick = {
                    editingResource = true; editing = JSONObject().put("cli", cli).put("kind", kind)
                }) { Text("+ $title") }
            }
        }
        SecondaryButton(enabled = !busy, onClick = { repositorySkill = true; error = null }) { Text(tr("从仓库导入 Skill", "Import a repository Skill")) }
        val resources = state?.optJSONArray("resources")?.objects().orEmpty().filter { it.optString("cli") == cli }
        if (resources.isEmpty()) Text(tr("暂无配置，添加后点击启用。", "No resources. Add one and enable it."))
        resources.forEach { resource ->
            val enabled = resource.optBoolean("enabled")
            SwitchCard {
                Text(resource.optString("name") + " · " + resource.optString("kind"), style = AppTheme.typography.titleMedium)
                Text(if (enabled) tr("已启用", "Enabled") else tr("未启用", "Disabled"), color = AppTheme.colorScheme.primary)
                FlowRow {
                    TextButton(enabled = !busy, onClick = { confirm = "/switch/resources/toggle" to JSONObject().put("id", resource.getString("id")) }) {
                        Text(if (enabled) tr("停用", "Disable") else tr("启用", "Enable"))
                    }
                    TextButton(enabled = !busy, onClick = { editingResource = true; editing = JSONObject(resource.toString()) }) { Text(tr("编辑", "Edit")) }
                    if (resource.optString("kind") == "mcp") TextButton(enabled = !busy, onClick = {
                        scope.launch {
                            busy = true; error = null; diagnostic = null
                            try {
                                val result = access.call("/switch/mcp/test", JSONObject().put("id", resource.getString("id")))
                                diagnostic = tr("连接成功", "Connected") + " · " + result.optString("server") + " · " + result.optString("protocolVersion")
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (failure: Exception) { error = failure.message }
                            finally { busy = false }
                        }
                    }) { Text(tr("测试连接", "Test connection")) }
                    if (resource.has("source")) TextButton(enabled = !busy, onClick = {
                        request("/switch/skills/update", JSONObject().put("id", resource.getString("id")))
                    }) { Text(tr("更新仓库 Skill", "Update repository Skill")) }
                    TextButton(enabled = !busy && !enabled, onClick = { confirm = "/switch/resources/delete" to JSONObject().put("id", resource.getString("id")) }) { Text(tr("删除", "Delete")) }
                }
            }
        }
    } else {
        Text(tr("恢复会还原该次修改前的配置；如果文件已被再次修改，请先恢复较新的备份。", "Restore recovers the configuration before that change. Restore newer changes first if files have been modified again."))
        state?.optJSONArray("backups")?.objects().orEmpty().forEach { backup ->
            SwitchCard {
                Text(backup.optString("label"))
                Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(backup.optLong("created") * 1000)), style = AppTheme.typography.bodySmall)
                TextButton(enabled = !busy, onClick = { confirm = "/switch/backups/restore" to JSONObject().put("id", backup.getString("id")) }) { Text(tr("恢复", "Restore")) }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) }) { Text(tr("导入", "Import")) }
        SecondaryButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { exporting = true }) { Text(tr("导出", "Export")) }
        TextButton(enabled = !busy, onClick = { request("/switch/state") }) { Text(tr("刷新", "Refresh")) }
    }
    Text(tr("本版本支持直连配置。代理协议转换、自动故障转移和云同步尚未实现。", "This version supports direct configuration. Proxy protocol conversion, automatic failover and cloud sync are not implemented."),
        style = AppTheme.typography.bodySmall, color = AppTheme.colorScheme.onSurfaceVariant)
    if (repositorySkill) RepositorySkillDialog(!busy, error, onDismiss = { if (!busy) { repositorySkill = false; error = null } }, onImport = {
        request("/switch/skills/import", it.put("cli", cli)) { repositorySkill = false }
    })
    editing?.let { entry ->
        SwitchEntryDialog(entry, editingResource, !busy, error, access, onDismiss = { if (!busy) { editing = null; error = null } }, onSave = { payload ->
            val path = if (editingResource) "/switch/resources/save" else "/switch/providers/save"
            request(path, payload) {
                if (!editingResource) {
                    val savedName = payload.optString("name")
                    val savedCli = payload.optString("cli")
                    val typedKey = payload.optString("apiKey")
                    val modelsArr = payload.optJSONArray("models")
                    val savedList = buildList {
                        if (modelsArr != null) for (i in 0 until modelsArr.length()) modelsArr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                        payload.optString("model").trim().takeIf { it.isNotEmpty() && it !in this }?.let { add(0, it) }
                    }.distinct()
                    val resolvedId = payload.optString("id").takeIf { it.isNotBlank() }
                        ?: state?.optJSONArray("providers")?.objects()?.lastOrNull {
                            it.optString("cli") == savedCli && it.optString("name") == savedName
                        }?.optString("id").orEmpty()
                    if (resolvedId.isNotBlank()) {
                        if (payload.optString("authMode") == "official") {
                            SwitchConfigurationCache.removeProvider(context, resolvedId)
                        } else {
                            if (typedKey.isNotBlank()) SwitchConfigurationCache.saveProviderKey(context, resolvedId, typedKey)
                            SwitchConfigurationCache.saveProviderModels(context, resolvedId, savedList)
                        }
                    }
                }
                editing = null
            }
        })
    }
    confirm?.let { operation ->
        AppDialog(onDismissRequest = { confirm = null }, title = { Text(tr("应用配置修改？", "Apply configuration change?")) },
            text = { Text(tr("会修改当前环境的 CLI 配置并自动备份。请先结束当前任务；启用 MCP 或 Skill 前应检查其内容。", "Changes CLI configuration with an automatic backup. Finish active tasks first; review MCP and Skill contents before enabling.")) },
            confirmButton = { TextButton(onClick = {
                confirm = null
                if (operation.first == "/switch/providers/delete") {
                    val deletedId = operation.second.optString("id")
                    request(operation.first, operation.second) {
                        SwitchConfigurationCache.removeProvider(context, deletedId)
                    }
                } else {
                    request(operation.first, operation.second)
                }
            }) { Text(tr("应用", "Apply")) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(tr("取消", "Cancel")) } })
    }
    if (exporting) AppDialog(onDismissRequest = { exporting = false }, title = { Text(tr("导出配置", "Export configuration")) },
        text = { Text(tr("导出文件包含 API Key 和扩展配置，请选择私密存储位置。", "The export contains API keys and resource configuration. Choose a private location.")) },
        confirmButton = { TextButton(onClick = { exporting = false; exportLauncher.launch("novacode-config.json") }) { Text(tr("选择位置", "Choose location")) } },
        dismissButton = { TextButton(onClick = { exporting = false }) { Text(tr("取消", "Cancel")) } })
}

@Composable
private fun SwitchCard(content: @Composable ColumnScope.() -> Unit) {
    Card(cornerRadius = SettingsCardRadius, insideMargin = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun SwitchEntryDialog(entry: JSONObject, resource: Boolean, enabled: Boolean, error: String?, access: SwitchConfigurationAccess, onDismiss: () -> Unit, onSave: (JSONObject) -> Unit) {
    var name by remember(entry) { mutableStateOf(entry.optString("name")) }
    var base by remember(entry) { mutableStateOf(entry.optString("baseUrl")) }
    var model by remember(entry) { mutableStateOf(entry.optString("model")) }
    val dialogContext = LocalContext.current
    val entryId = remember(entry) { entry.optString("id").ifBlank { java.util.UUID.randomUUID().toString() } }
    var selectedModels by remember(entry) {
        val arr = entry.optJSONArray("models")
        val initial = buildList {
            if (arr != null) for (i in 0 until arr.length()) arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
            if (arr == null) SwitchConfigurationCache.getProviderModels(dialogContext, entryId).forEach { if (it !in this) add(it) }
            val primary = entry.optString("model").trim()
            if (primary.isNotEmpty() && primary !in this) add(0, primary)
        }.distinct()
        val primary = entry.optString("model").trim()
        mutableStateOf(if (primary.isNotEmpty()) listOf(primary) + initial.filterNot { it == primary } else initial)
    }
    var apiKey by remember(entry) { mutableStateOf("") }
    var content by remember(entry) { mutableStateOf(entry.optString("content")) }
    var authMode by remember(entry) { mutableStateOf(entry.optString("authMode", "api")) }
    var protocol by remember(entry) { mutableStateOf(entry.optString("protocol", when (entry.optString("cli")) { "claude" -> "anthropic"; "gemini" -> "gemini"; else -> "openai" })) }
    var models by remember(entry) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var query by remember(entry) { mutableStateOf("") }
    var discovering by remember(entry) { mutableStateOf(false) }
    var discoveryError by remember(entry) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val kind = entry.optString("kind")
    val hasAnyModel = selectedModels.isNotEmpty() || model.isNotBlank()
    val valid = name.isNotBlank() && if (resource) content.isNotBlank() && (kind != "mcp" || runCatching { JSONObject(content) }.isSuccess) else
        authMode == "official" || (base.isNotBlank() && hasAnyModel && (apiKey.isNotBlank() || entry.optBoolean("hasApiKey")))
    AppDialog(onDismissRequest = onDismiss,
        title = { Text(if (resource) tr("编辑扩展", "Edit resource") else tr("编辑供应商", "Edit provider")) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                error?.let { SettingsBanner(it, isError = true) }
                Text(
                    CliCatalog.switchDisplayName(entry.optString("cli")),
                    style = AppTheme.typography.labelLarge,
                    color = AppTheme.colorScheme.onSurfaceVariant,
                )
                AppTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    label = tr("名称", "Name"), supportingText = {
                        if (resource && kind != "prompt") Text(tr("仅字母、数字、下划线和连字符", "Letters, digits, underscores and hyphens"))
                    })
                if (resource) {
                    if (kind == "mcp") McpEditor(content) { content = it } else AppTextField(value = content, onValueChange = { content = it }, minLines = 6, maxLines = 12,
                        label = if (kind == "mcp") "MCP JSON" else "Markdown",
                        supportingText = { Text(if (kind == "mcp") "{\"command\":\"npx\",\"args\":[\"-y\",\"your-mcp-server\"]}" else tr("输入完整内容", "Enter full content")) })
                } else {
                    val dialogTabColors = TabRowDefaults.tabRowColors(
                        backgroundColor = AppTheme.colorScheme.surfaceContainerLow,
                        selectedBackgroundColor = AppTheme.colorScheme.surfaceContainerHighest,
                        contentColor = AppTheme.colorScheme.onSurfaceVariant,
                        selectedContentColor = AppTheme.colorScheme.onSurface,
                    )
                    TabRowWithContour(
                        tabs = listOf(tr("自定义 API", "Custom API"), tr("官方账号", "Official account")),
                        selectedTabIndex = if (authMode == "official") 1 else 0,
                        onTabSelected = { authMode = if (it == 0) "api" else "official" },
                        colors = dialogTabColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (authMode == "official") {
                        Text(
                            tr("使用官方 CLI 的账号凭据。保存并切换后，可在设置 → 官方账号登录。", "Uses official CLI credentials. Save and activate, then sign in under Settings → Official accounts."),
                            style = AppTheme.typography.bodySmall,
                            color = AppTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                    val protocols = listOf("openai", "anthropic", "gemini")
                    TabRowWithContour(
                        tabs = listOf("OpenAI", "Anthropic", "Gemini"),
                        selectedTabIndex = protocols.indexOf(protocol).coerceAtLeast(0),
                        onTabSelected = { protocol = protocols[it] },
                        colors = dialogTabColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AppTextField(value = base, onValueChange = { base = it }, singleLine = true, label = "Base URL")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        AppTextField(
                            value = model,
                            onValueChange = { model = it },
                            singleLine = true,
                            label = tr("添加或输入模型 ID", "Add or enter model ID"),
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            enabled = model.isNotBlank(),
                            onClick = {
                                val id = model.trim()
                                if (id.isNotEmpty() && id !in selectedModels) {
                                    selectedModels = selectedModels + id
                                }
                                model = ""
                            },
                        ) { Text(tr("添加", "Add")) }
                    }
                    if (selectedModels.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                tr("已添加模型（${selectedModels.size}，首项为默认）", "Added models (${selectedModels.size}, first is default)"),
                                style = AppTheme.typography.labelSmall,
                                color = AppTheme.colorScheme.onSurfaceVariant,
                            )
                            selectedModels.forEachIndexed { idx, mid ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (idx == 0) "★ $mid" else mid,
                                        style = AppTheme.typography.bodySmall,
                                        color = if (idx == 0) AppTheme.colorScheme.primary else AppTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (idx > 0) {
                                        TextButton(onClick = {
                                            selectedModels = listOf(mid) + selectedModels.filterNot { it == mid }
                                        }) { Text(tr("设为默认", "Default")) }
                                    }
                                    TextButton(onClick = {
                                        selectedModels = selectedModels.filterNot { it == mid }
                                    }) { Text(tr("移除", "Remove"), color = AppTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                    AppTextField(value = apiKey, onValueChange = { apiKey = it }, singleLine = true, label = "API Key",
                        visualTransformation = PasswordVisualTransformation(), supportingText = { Text(tr("编辑时留空保留原 Key", "Leave blank to keep the existing key")) })
                    SecondaryButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !discovering && base.isNotBlank() && (apiKey.isNotBlank() || entry.optBoolean("hasApiKey")),
                        onClick = {
                        scope.launch {
                            discovering = true; discoveryError = null
                            try {
                                val effectiveKey = apiKey.trim().ifBlank {
                                    SwitchConfigurationCache.getProviderKey(dialogContext, entryId).orEmpty()
                                }
                                models = if (effectiveKey.isNotBlank()) {
                                    discoverModelsViaAndroid(baseUrl = base, apiKey = effectiveKey, protocol = protocol)
                                } else {
                                    val result = access.call("/switch/models", JSONObject(entry.toString()).put("baseUrl", base)
                                        .put("apiKey", apiKey).put("protocol", protocol))
                                    result.getJSONArray("models").objects()
                                }
                                if (models.isEmpty()) discoveryError = tr("未返回模型，可手动输入模型 ID。", "No models returned. Enter a model ID manually.")
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (failure: Exception) { discoveryError = failure.message }
                            finally { discovering = false }
                        }
                    }) { Text(if (discovering) tr("正在获取…", "Fetching…") else tr("获取模型列表", "Fetch models")) }
                    discoveryError?.let { SettingsBanner(it, isError = true) }
                    if (models.isNotEmpty()) {
                        AppTextField(value = query, onValueChange = { query = it }, singleLine = true, label = tr("搜索模型（点击多选）", "Search models (tap to toggle)"))
                        Column(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                            models.filter { it.optString("id").contains(query, true) || it.optString("name").contains(query, true) }.forEach { item ->
                                val mid = item.getString("id")
                                val picked = mid in selectedModels
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                ) {
                                    TextButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = {
                                            selectedModels = if (picked) {
                                                selectedModels.filterNot { it == mid }
                                            } else {
                                                selectedModels + mid
                                            }
                                        },
                                    ) {
                                        Text(
                                            text = (if (picked) "✓  " else "+  ") + mid,
                                            color = if (picked) AppTheme.colorScheme.primary else AppTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }

                }
            }
        },
        confirmButton = { TextButton(enabled = valid && enabled, onClick = {
            val result = JSONObject(entry.toString()).put("name", name)
            if (resource) {
                result.put("content", content)
            } else {
                result.put("id", entryId)
                val finalModels = buildList {
                    addAll(selectedModels)
                    val typed = model.trim()
                    if (typed.isNotEmpty() && typed !in this) add(typed)
                }.distinct()
                val primary = finalModels.firstOrNull().orEmpty()
                result.put("baseUrl", base)
                    .put("model", primary)
                    .put("models", JSONArray(finalModels))
                    .put("apiKey", apiKey)
                    .put("authMode", authMode)
                    .put("protocol", protocol)
            }
            onSave(result)
        }) { Text(tr("保存", "Save")) } },
        dismissButton = { TextButton(enabled = enabled, onClick = onDismiss) { Text(tr("取消", "Cancel")) } })
}
