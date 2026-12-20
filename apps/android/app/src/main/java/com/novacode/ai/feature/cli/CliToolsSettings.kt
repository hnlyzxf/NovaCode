package com.novacode.ai.feature.cli

import com.novacode.ai.ui.*

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import com.novacode.ai.core.design.AppDialog
import com.novacode.ai.core.design.Button
import com.novacode.ai.core.design.CircularProgressIndicator
import com.novacode.ai.core.design.AppTheme
import com.novacode.ai.core.design.SecondaryButton
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import androidx.compose.foundation.layout.PaddingValues
import top.yukonga.miuix.kmp.basic.Text
import com.novacode.ai.core.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.novacode.ai.i18n.tr
import com.novacode.ai.runtime.AndroidSwitchConfigurationAccess
import com.novacode.ai.runtime.SwitchConfigurationAccess
import com.novacode.ai.runtime.SwitchConfigurationCache
import com.novacode.ai.session.CliCatalog
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private fun JSONArray.cliObjects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
private fun cliActionLabel(action: String): String = when (action) {
    "install" -> tr("安装", "Install")
    "upgrade" -> tr("升级", "Upgrade")
    "uninstall" -> tr("卸载", "Uninstall")
    else -> tr("检查更新", "Check updates")
}
private fun cliJobStatus(status: String): String = when (status) {
    "queued" -> tr("等待执行", "Queued")
    "running" -> tr("正在执行", "Running")
    "succeeded" -> tr("已完成", "Completed")
    "interrupted" -> tr("已中断", "Interrupted")
    else -> tr("失败", "Failed")
}
private fun cliOperation(row: JSONObject, action: String): JSONObject = JSONObject()
    .put("cli", row.getString("id")).put("action", action)
    .put("requestId", UUID.randomUUID().toString().replace("-", ""))

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ColumnScope.CliToolsSettingsContent(
    environment: String,
    enabledClis: Set<String>,
    onToggleCli: (String, Boolean) -> Unit,
    suppliedAccess: SwitchConfigurationAccess? = null,
) {
    val context = LocalContext.current
    val useCache = suppliedAccess == null
    val access = suppliedAccess ?: remember(context, environment) { AndroidSwitchConfigurationAccess(context, environment) }
    val scope = rememberCoroutineScope()
    var state by remember(environment, suppliedAccess) {
        mutableStateOf(if (useCache) SwitchConfigurationCache.peek(environment, "/switch/clis") else null)
    }
    var requesting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<Pair<JSONObject, JSONObject>?>(null) }
    var selectedJob by remember { mutableStateOf<JSONObject?>(null) }
    val active = state?.optBoolean("busy") == true
    val jobs = remember(state) { state?.optJSONArray("jobs")?.cliObjects().orEmpty() }
    val rows = remember(state) { state?.optJSONArray("clis")?.cliObjects() }

    suspend fun load() {
        try {
            state = access.call("/switch/clis")
            error = null
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: tr("读取 CLI 状态失败", "Failed to read CLI status") }
    }
    fun refresh() {
        if (!requesting) scope.launch {
            requesting = true
            try { load() } finally { requesting = false }
        }
    }
    fun submit(operation: JSONObject, closeConfirmation: Boolean = false) {
        if (requesting) return
        scope.launch {
            requesting = true; error = null
            try {
                state = access.call("/switch/clis/action", operation)
                if (closeConfirmation) confirmation = null
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = failure.message ?: tr("CLI 操作失败", "CLI operation failed") }
            finally { requesting = false }
        }
    }

    LaunchedEffect(access) { refresh() }
    LaunchedEffect(access, active) {
        if (active) while (true) {
            delay(1500)
            if (!requesting) load()
            if (state?.optBoolean("busy") != true) break
        }
    }
    SettingsHintText(
        tr("在当前 Linux 环境安装 CLI。离开本页后任务继续；返回即可查看结果。显示开关控制会话列表。",
            "Install CLIs in the current Linux environment. Jobs continue after leaving this page; return to view results. Toggles control the session list."),
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        SecondaryButton(enabled = !requesting, onClick = ::refresh) { Text(tr("刷新状态", "Refresh status")) }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            if (active || (requesting && state != null)) {
                CircularProgressIndicator(strokeWidth = 2.dp, size = 16.dp)
            }
            val rightNote = when {
                active -> tr("后台操作进行中", "Running in background")
                requesting && state != null -> tr("刷新中…", "Refreshing…")
                else -> state?.optString("nodeVersion")?.takeIf { it.isNotBlank() }?.let { "Node.js $it" }.orEmpty()
            }
            if (rightNote.isNotBlank()) {
                Text(rightNote, style = AppTheme.typography.bodySmall, color = AppTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    error?.let { SettingsBanner(it, isError = true, modifier = Modifier.testTag("cli-error")) }
    if (state == null && error == null) SettingsLoadingState(tr("正在检测 CLI 工具…", "Checking CLI tools…"))
    if (jobs.isNotEmpty()) {
        val recentJobs = jobs.take(5)
        SettingsGroup(title = tr("最近操作", "Recent operations")) {
            recentJobs.forEach { job ->
                val cliName = rows?.firstOrNull { it.optString("id") == job.optString("cli") }?.optString("name") ?: job.optString("cli")
                ArrowPreference(
                    title = "$cliName · ${cliActionLabel(job.optString("action"))}",
                    endActions = {
                        Text(
                            cliJobStatus(job.optString("status")),
                            style = AppTheme.typography.bodySmall,
                            color = AppTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { selectedJob = job },
                    modifier = Modifier.testTag("cli-job-${job.getString("id")}"),
                )
            }
        }
    }
    if (rows == null) CliCatalog.visibleSortedIds.forEach { cli ->
        ProviderSettingsRow(cli, checked = cli in enabledClis) { onToggleCli(cli, it) }
    } else rows.forEach { row ->
        val id = row.getString("id")
        val name = row.getString("name")
        val managed = row.optBoolean("managed")
        val installed = row.optBoolean("installed")
        Card(cornerRadius = SettingsCardRadius, insideMargin = PaddingValues(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("cli-card-$id")) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (name in CliCatalog.ids) ProviderSettingsRow(name, name in enabledClis, inCard = true) { onToggleCli(name, it) }
                else Text(name, style = AppTheme.typography.titleMedium)
                Text(when {
                    managed && row.optBoolean("healthy") -> tr("NovaCode 托管", "Managed by NovaCode")
                    managed -> tr("托管程序需要修复，可重新升级", "Managed installation needs repair; upgrade to reinstall")
                    installed -> tr("外部安装", "External installation")
                    else -> tr("尚未安装", "Not installed")
                }, style = AppTheme.typography.labelLarge)
                Text(tr("当前版本：", "Installed version: ") + row.optString("version").ifBlank { tr("未检测", "Unknown") },
                    style = AppTheme.typography.bodySmall)
                Text(tr("来源：", "Source: ") + row.optString("source"), style = AppTheme.typography.bodySmall)
                row.optString("latestVersion").takeIf { it.isNotBlank() }?.let { Text(tr("最新版本：", "Latest version: ") + it, style = AppTheme.typography.bodySmall) }
                row.optString("nodeRequired").takeIf { it.isNotBlank() }?.let { Text("Node.js $it", style = AppTheme.typography.bodySmall) }
                row.optString("externalPath").takeIf { it.isNotBlank() }?.let {
                    Text(tr("外部路径：", "External path: ") + it, style = AppTheme.typography.bodySmall)
                    if (!managed) Text(tr("可安装独立托管副本。外部安装请使用原安装方式升级或卸载。", "You can install a separate managed copy. Upgrade or uninstall external copies using their original installer."), style = AppTheme.typography.bodySmall)
                }
                row.optString("note").takeIf { it.isNotBlank() }?.let { Text(it, style = AppTheme.typography.bodySmall) }
                row.optString("checkError").takeIf { it.isNotBlank() }?.let { Text(it, color = AppTheme.colorScheme.error, style = AppTheme.typography.bodySmall) }
                val rowJob = jobs.firstOrNull { it.optString("cli") == id && it.optString("status") in setOf("queued", "running") }
                if (rowJob != null) {
                    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.novacode.ai.core.design.LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            "${cliActionLabel(rowJob.optString("action"))} · ${cliJobStatus(rowJob.optString("status"))}",
                            style = AppTheme.typography.labelMedium,
                            color = AppTheme.colorScheme.primary,
                        )
                    }
                }
                Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryButton(
                            enabled = !requesting && !active,
                            modifier = Modifier.weight(1f).testTag("cli-check-$id"),
                            onClick = { submit(cliOperation(row, "check")) },
                        ) { Text(tr("检查更新", "Check updates")) }
                        Button(
                            enabled = !requesting && !active,
                            modifier = Modifier.weight(1f).testTag("cli-install-$id"),
                            onClick = { confirmation = row to cliOperation(row, if (managed) "upgrade" else "install") },
                        ) {
                            Text(if (managed) tr("升级 / 修复", "Upgrade / repair") else if (installed) tr("安装托管副本", "Install copy") else tr("安装", "Install"))
                        }
                    }
                    if (managed) {
                        TextButton(
                            enabled = !requesting && !active,
                            modifier = Modifier.fillMaxWidth().testTag("cli-uninstall-$id"),
                            onClick = { confirmation = row to cliOperation(row, "uninstall") },
                        ) { Text(tr("卸载", "Uninstall"), color = AppTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    confirmation?.let { (row, operation) ->
        val action = operation.getString("action")
        AppDialog(onDismissRequest = { if (!requesting) confirmation = null },
            title = { Text("${cliActionLabel(action)} ${row.getString("name")}？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (action == "uninstall") tr("删除 NovaCode 托管的程序文件，保留账号、配置和工作区。外部安装不受影响。请先结束此 CLI 的当前任务。",
                        "Remove NovaCode-managed program files and preserve accounts, configuration and workspaces. External copies are preserved. Finish this CLI's active tasks first.")
                    else tr("从以下官方来源下载当前版本并安装到独立目录。升级失败时保留原版本。请先结束此 CLI 的当前任务。",
                        "Download the current release from the official source below into a separate directory. A failed upgrade keeps the previous version. Finish this CLI's active tasks first."))
                    Text(row.optString("source"), style = AppTheme.typography.bodySmall)
                    error?.let { Text(it, color = AppTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(enabled = !requesting && !active, onClick = { submit(operation, true) }, modifier = Modifier.testTag("cli-confirm")) { Text(tr("确认执行", "Confirm")) } },
            dismissButton = { TextButton(enabled = !requesting, onClick = { confirmation = null }) { Text(tr("取消", "Cancel")) } })
    }
    selectedJob?.let { selected ->
        val job = jobs.firstOrNull { it.optString("id") == selected.optString("id") } ?: selected
        AppDialog(onDismissRequest = { selectedJob = null }, title = { Text(tr("操作日志", "Operation log") + " · " + cliJobStatus(job.optString("status"))) },
            text = {
                SelectionContainer {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        job.optString("error").takeIf { it.isNotBlank() }?.let { Text(it, color = AppTheme.colorScheme.error) }
                        Text(job.optString("log").ifBlank { tr("等待日志…", "Waiting for output…") }, fontFamily = FontFamily.Monospace,
                            style = AppTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedJob = null }) { Text(tr("关闭", "Close")) } },
            dismissButton = {
                if (job.optString("status") in setOf("failed", "interrupted")) TextButton(enabled = !requesting && !active, onClick = {
                    val row = rows?.firstOrNull { it.optString("id") == job.optString("cli") }
                    if (row != null) {
                        val operation = cliOperation(row, job.getString("action"))
                        selectedJob = null
                        if (job.optString("action") == "check") submit(operation) else confirmation = row to operation
                    }
                }) { Text(tr("重试", "Retry")) }
            })
    }
}
