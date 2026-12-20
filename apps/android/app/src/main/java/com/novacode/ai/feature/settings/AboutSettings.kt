package com.novacode.ai.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.novacode.ai.BuildConfig
import com.novacode.ai.core.design.AppDialog
import com.novacode.ai.core.design.AppTheme
import com.novacode.ai.core.design.CircularProgressIndicator
import com.novacode.ai.core.design.LinearProgressIndicator
import com.novacode.ai.core.design.TextButton
import com.novacode.ai.core.update.AppUpdater
import com.novacode.ai.core.update.ReleaseInfo
import com.novacode.ai.core.update.UpdateCheckResult
import com.novacode.ai.i18n.tr
import com.novacode.ai.ui.SettingsBanner
import com.novacode.ai.ui.SettingsGroup
import com.novacode.ai.ui.SettingsHintText
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun ColumnScope.AboutSettingsContent(environment: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val versionLabel = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    val envLabel = if (environment == "root") "Root (Chroot)" else "PRoot"
    val abiLabel = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "arm64-v8a" }

    var checking by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var bannerError by remember { mutableStateOf(false) }
    var detectedRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var downloadedBytes by remember { mutableLongStateOf(0L) }
    var totalBytes by remember { mutableLongStateOf(0L) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    fun copyText(label: String, value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, tr("已复制：", "Copied: ") + value, Toast.LENGTH_SHORT).show()
    }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, tr("无法打开浏览器", "Unable to open browser"), Toast.LENGTH_SHORT).show()
        }
    }

    fun startCheck() {
        if (checking) return
        scope.launch {
            checking = true
            statusText = null
            bannerError = false
            try {
                when (val result = AppUpdater.checkForUpdate()) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        detectedRelease = result.release
                        showUpdateDialog = true
                        downloadedApk = null
                        downloadError = null
                        downloadedBytes = 0L
                        totalBytes = result.release.apkSizeBytes
                        statusText = tr("发现新版本 ${result.release.tagName}", "New version ${result.release.tagName} available")
                    }
                    is UpdateCheckResult.UpToDate -> {
                        statusText = tr("当前已是最新版本（${result.currentVersion}）", "Up to date (${result.currentVersion})")
                    }
                    is UpdateCheckResult.NoRelease -> {
                        statusText = result.message
                    }
                    is UpdateCheckResult.Failed -> {
                        bannerError = true
                        statusText = result.message
                    }
                }
            } finally {
                checking = false
            }
        }
    }

    fun startDownload(release: ReleaseInfo) {
        if (downloading) return
        downloading = true
        downloadError = null
        downloadedBytes = 0L
        totalBytes = release.apkSizeBytes
        downloadJob = scope.launch {
            try {
                val apk = AppUpdater.downloadApk(context, release) { done, total ->
                    downloadedBytes = done
                    if (total > 0L) totalBytes = total
                }
                downloadedApk = apk
                val launched = AppUpdater.installApk(context, apk)
                if (!launched) {
                    Toast.makeText(
                        context,
                        tr("请允许安装未知应用后返回点击「安装更新」", "Allow installing unknown apps, then tap Install update"),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } catch (_: CancellationException) {
                downloadError = tr("已取消下载", "Download cancelled")
            } catch (e: Exception) {
                downloadError = e.message ?: tr("下载失败", "Download failed")
            } finally {
                downloading = false
                downloadJob = null
            }
        }
    }

    SettingsGroup(title = tr("版本更新", "Updates")) {
        ArrowPreference(
            title = tr("检查更新", "Check for updates"),
            summary = tr("来源：GitHub Releases", "Source: GitHub Releases"),
            endActions = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (checking) {
                        CircularProgressIndicator(strokeWidth = 2.dp, size = 16.dp)
                    } else {
                        Text(
                            text = when {
                                detectedRelease != null -> detectedRelease!!.tagName
                                bannerError -> tr("检查失败", "Failed")
                                statusText != null -> tr("已是最新", "Up to date")
                                else -> BuildConfig.VERSION_NAME
                            },
                            style = AppTheme.typography.bodySmall,
                            color = if (detectedRelease != null) AppTheme.colorScheme.primary else AppTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            onClick = {
                if (detectedRelease != null) {
                    showUpdateDialog = true
                } else {
                    startCheck()
                }
            },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        )
        ArrowPreference(
            title = tr("项目仓库", "Repository"),
            summary = "github.com/hnlyzxf/NovaCode",
            onClick = { openUrl(AppUpdater.REPO_URL) },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        )
    }

    statusText?.let { msg ->
        SettingsBanner(msg, isError = bannerError)
    }

    SettingsGroup(title = tr("应用信息", "Application")) {
        InfoValueRow(title = tr("应用名称", "App name"), value = "NovaCode")
        InfoValueRow(title = tr("版本号", "Version"), value = versionLabel) {
            copyText(tr("版本号", "Version"), versionLabel)
        }
        InfoValueRow(title = tr("运行环境", "Runtime"), value = envLabel)
        InfoValueRow(title = tr("设备架构", "Architecture"), value = abiLabel)
        InfoValueRow(title = tr("包名", "Package"), value = BuildConfig.APPLICATION_ID) {
            copyText(tr("包名", "Package"), BuildConfig.APPLICATION_ID)
        }
    }

    SettingsGroup(title = tr("系统与组件", "Stack & open source")) {
        InfoValueRow(title = "MIUIX", value = "0.9.4 · Apache-2.0")
        InfoValueRow(title = tr("终端内核", "Terminal engine"), value = "Ghostty VT · libtermux")
        InfoValueRow(title = "Markdown", value = "CommonMark · JLatexMath")
        InfoValueRow(title = tr("网络栈", "Networking"), value = "OkHttp 5")
    }

    SettingsHintText(tr("NovaCode 为本地 Debian AI 终端工作台。", "NovaCode is a local Debian AI terminal workspace."))

    if (showUpdateDialog) detectedRelease?.let { release ->
        val progress = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
        AppDialog(
            onDismissRequest = {
                if (!downloading) showUpdateDialog = false
            },
            title = { Text(tr("发现新版本 ${release.tagName}", "Update available: ${release.tagName}")) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = tr("当前版本：${BuildConfig.VERSION_NAME}", "Current version: ${BuildConfig.VERSION_NAME}"),
                        style = AppTheme.typography.bodySmall,
                        color = AppTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!release.apkName.isNullOrBlank()) {
                        val sizeStr = AppUpdater.formatBytes(release.apkSizeBytes)
                        Text(
                            text = if (sizeStr.isNotBlank()) "${release.apkName} · $sizeStr" else release.apkName,
                            style = AppTheme.typography.bodySmall,
                            color = AppTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (release.notes.isNotBlank()) {
                        Text(release.notes, style = AppTheme.typography.bodySmall)
                    } else {
                        Text(
                            tr("暂无更新说明。", "No release notes provided."),
                            style = AppTheme.typography.bodySmall,
                            color = AppTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (downloading) {
                        Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (progress != null) {
                                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            val doneLabel = AppUpdater.formatBytes(downloadedBytes)
                            val totalLabel = AppUpdater.formatBytes(totalBytes)
                            val pct = progress?.let { "${(it * 100).toInt()}%" }.orEmpty()
                            Text(
                                text = if (totalLabel.isNotBlank()) "$doneLabel / $totalLabel  $pct" else doneLabel.ifBlank { tr("正在下载…", "Downloading…") },
                                style = AppTheme.typography.labelSmall,
                                color = AppTheme.colorScheme.primary,
                            )
                        }
                    }
                    downloadError?.let { err ->
                        Text(err, style = AppTheme.typography.bodySmall, color = AppTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                when {
                    downloading -> TextButton(onClick = { downloadJob?.cancel() }) {
                        Text(tr("取消下载", "Cancel"))
                    }
                    downloadedApk != null -> TextButton(onClick = {
                        downloadedApk?.let { apk ->
                            val launched = AppUpdater.installApk(context, apk)
                            if (!launched) {
                                Toast.makeText(
                                    context,
                                    tr("请允许安装未知应用后再次点击安装", "Allow unknown app installs, then tap Install again"),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    }) {
                        Text(tr("安装更新", "Install"))
                    }
                    release.apkUrl != null -> TextButton(onClick = { startDownload(release) }) {
                        Text(tr("立即下载", "Download"))
                    }
                    else -> TextButton(onClick = { openUrl(release.htmlUrl) }) {
                        Text(tr("前往发布页", "Open release"))
                    }
                }
            },
            dismissButton = {
                if (!downloading) {
                    TextButton(onClick = { showUpdateDialog = false }) { Text(tr("稍后", "Later")) }
                }
            },
        )
    }
}

@Composable
private fun InfoValueRow(
    title: String,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    val endContent: @Composable () -> Unit = {
        Text(
            text = value,
            style = AppTheme.typography.bodySmall,
            color = AppTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (onClick != null) {
        ArrowPreference(
            title = title,
            endActions = { endContent() },
            onClick = onClick,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        )
    } else {
        BasicComponent(
            title = title,
            endActions = { endContent() },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}
