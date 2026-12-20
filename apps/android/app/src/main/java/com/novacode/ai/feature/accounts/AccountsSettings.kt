package com.novacode.ai.feature.accounts

import com.novacode.ai.ui.*

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.novacode.ai.i18n.tr
import com.novacode.ai.runtime.AndroidSwitchConfigurationAccess
import com.novacode.ai.runtime.SwitchConfigurationAccess
import com.novacode.ai.runtime.SwitchConfigurationCache
import com.novacode.ai.session.CliCatalog
import com.novacode.ai.core.design.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text

private val AccountUrlRegex = Regex("https?://[^\\s<>]+", RegexOption.IGNORE_CASE)

private fun JSONObject?.hasRunningAccountJob(): Boolean {
    val rows = this?.optJSONArray("accounts") ?: return false
    for (index in 0 until rows.length()) {
        val status = rows.optJSONObject(index)?.optJSONObject("job")?.optString("status")
        if (status == "running") return true
    }
    return false
}

@Composable
internal fun ColumnScope.AccountsSettingsContent(
    environment: String,
    suppliedAccess: SwitchConfigurationAccess? = null,
    enabledClis: Set<String> = CliCatalog.ids.toSet(),
) {
    val context = LocalContext.current
    val useCache = suppliedAccess == null
    val access = suppliedAccess ?: remember(context, environment) { AndroidSwitchConfigurationAccess(context, environment) }
    val scope = rememberCoroutineScope()
    var state by remember(environment, suppliedAccess) {
        mutableStateOf(if (useCache) SwitchConfigurationCache.peek(environment, "/switch/accounts") else null)
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var logout by remember { mutableStateOf<String?>(null) }
    val hasRunningJob = remember(state) { state.hasRunningAccountJob() }

    fun request(path: String, cli: String, input: String? = null) {
        if (busy) return
        scope.launch {
            busy = true; error = null
            try {
                val body = JSONObject().put("cli", cli)
                if (input != null) body.put("input", input)
                state = access.call(path, body)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = failure.message }
            finally { busy = false }
        }
    }
    // Always fetch once on open to revalidate stale cache (or load initial state).
    LaunchedEffect(access) {
        try {
            state = access.call("/switch/accounts")
            error = null
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message }
    }
    // Only poll when an interactive login job is actively running.
    LaunchedEffect(access, hasRunningJob) {
        if (!hasRunningJob) return@LaunchedEffect
        while (isActive) {
            delay(2500)
            if (!busy) {
                try {
                    state = access.call("/switch/accounts")
                    error = null
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { error = failure.message }
            }
        }
    }
    SettingsHintText(
        tr("登录会切换为官方配置并备份自定义配置。先结束当前任务；凭据由官方 CLI 管理。", "Sign-in activates official configuration and backs up custom settings. Finish active tasks first. Credentials are managed by the official CLI."),
    )
    error?.let { SettingsBanner(it, isError = true) }
    if (state == null && error == null) SettingsLoadingState(tr("正在读取官方账号状态…", "Loading official accounts…"))
    val enabledSwitchIds = remember(enabledClis) { CliCatalog.enabledSwitchIds(enabledClis) }
    val rows = remember(state, enabledSwitchIds) {
        val array = state?.optJSONArray("accounts") ?: return@remember emptyList()
        (0 until array.length()).map { array.getJSONObject(it) }
            .filter { it.optString("cli") in enabledSwitchIds }
    }
    if (state != null && rows.isEmpty() && error == null) {
        SettingsBanner(
            tr(
                "当前启用的 CLI 工具无需在此配置官方账号。如需管理其他工具的官方登录，请先在「CLI 工具」中开启对应工具。",
                "No currently enabled CLI uses official account sign-in here. Enable the corresponding tool in CLI tools first if needed.",
            ),
            isError = false,
        )
    }
    for (account in rows) {
        val cli = account.getString("cli")
        key(cli) {
            val job = remember(account) { account.optJSONObject("job") ?: JSONObject() }
            val running = job.optString("status") == "running"
            val present = account.optBoolean("credentialsPresent")
            val displayName = when (cli) { "claude" -> "Claude Code"; "codex" -> "Codex"; "gemini" -> "Gemini CLI"; else -> "OpenCode" }
            var input by remember(cli) { mutableStateOf("") }
            Card(modifier = Modifier.fillMaxWidth(), cornerRadius = SettingsCardRadius, insideMargin = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        ProviderIcon(displayName, selected = present, size = 34.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(displayName, style = AppTheme.typography.titleMedium)
                            Text(
                                if (present) tr("已检测到官方凭据", "Official credentials detected") else tr("未检测到官方凭据", "No official credentials detected"),
                                style = AppTheme.typography.labelMedium,
                                color = if (present) AppTheme.colorScheme.primary else AppTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        tr("凭据存在不代表远端会话仍有效，可重新登录刷新授权。", "Stored credentials may expire. Sign in again to refresh authorization."),
                        style = AppTheme.typography.bodySmall,
                        color = AppTheme.colorScheme.onSurfaceVariant,
                    )
                    val status = job.optString("status")
                    if (status.isNotBlank()) Text(when (status) {
                        "running" -> tr("等待授权", "Waiting for authorization")
                        "completed" -> tr("登录流程已结束", "Login flow completed")
                        "cancelled" -> tr("已取消", "Cancelled")
                        "timed_out" -> tr("授权已超时，请重试", "Authorization timed out; retry")
                        else -> tr("登录失败，请查看日志后重试", "Login failed; review the log and retry")
                    })
                    val log = job.optString("log")
                    if (log.isNotBlank()) {
                        val trimmedLog = remember(log) { log.takeLast(12000) }
                        val urls = remember(trimmedLog) {
                            AccountUrlRegex.findAll(trimmedLog)
                                .map { it.value.trimEnd('.', ',', ')') }
                                .distinct()
                                .take(4)
                                .toList()
                        }
                        Text(trimmedLog, style = AppTheme.typography.bodySmall)
                        urls.forEach { url ->
                            TextButton(onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    .onFailure { error = tr("无法打开登录地址", "Unable to open login URL") }
                            }) { Text(tr("打开授权页面", "Open authorization page")) }
                        }
                    }
                    if (running) {
                        AppTextField(value = input, onValueChange = { input = it }, singleLine = true, label = tr("验证码或登录输入", "Code or login input"))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(enabled = !busy, modifier = Modifier.weight(1f), onClick = { request("/switch/accounts/input", cli, input); input = "" }) { Text(tr("发送 / 确认", "Send / Enter")) }
                                TextButton(enabled = !busy, onClick = { request("/switch/accounts/input", cli, "\u001b[A") }) { Text("↑") }
                                TextButton(enabled = !busy, onClick = { request("/switch/accounts/input", cli, "\u001b[B") }) { Text("↓") }
                            }
                            SecondaryButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { request("/switch/accounts/cancel", cli) }) { Text(tr("取消登录", "Cancel login")) }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { logout = cli }) { Text(tr("退出账号", "Sign out")) }
                            Button(enabled = !busy, modifier = Modifier.weight(1f), onClick = { request("/switch/accounts/login", cli) }) { Text(tr("官方登录", "Official sign-in")) }
                        }
                    }
                }
            }
        }
    }
    logout?.let { cli ->
        AppDialog(onDismissRequest = { logout = null }, title = { Text(tr("退出官方账号？", "Sign out of the official account?")) },
            text = { Text(tr("将取消登录任务并清除该 CLI 的官方登录凭据。", "Cancels the login task and clears this CLI's official credentials.")) },
            confirmButton = { TextButton(onClick = { logout = null; request("/switch/accounts/logout", cli) }) { Text(tr("退出", "Sign out")) } },
            dismissButton = { TextButton(onClick = { logout = null }) { Text(tr("取消", "Cancel")) } })
    }
}
