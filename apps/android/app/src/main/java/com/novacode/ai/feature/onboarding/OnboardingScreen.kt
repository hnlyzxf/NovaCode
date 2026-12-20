package com.novacode.ai.feature.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.novacode.ai.core.design.*
import com.novacode.ai.i18n.tr
import com.novacode.ai.runtime.*
import com.novacode.ai.session.CliCatalog
import com.novacode.ai.ui.*
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun OnboardingScreen(
    initialChoices: OnboardingChoices,
    onComplete: (OnboardingChoices) -> Unit,
    suppliedAccess: EnvironmentSettingsAccess? = null,
) {
    val context = LocalContext.current
    val access = suppliedAccess ?: remember(context) { AndroidEnvironmentSettingsAccess(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var state by remember(access) { mutableStateOf(runCatching { access.read() }.getOrNull()) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var rootSelected by rememberSaveable { mutableStateOf(state?.rootModeEnabled == true) }
    var enabledClis by rememberSaveable { mutableStateOf(initialChoices.enabledClis.toList()) }
    var defaultCli by rememberSaveable { mutableStateOf(initialChoices.defaultCli) }
    var confirmRoot by rememberSaveable { mutableStateOf(false) }
    var switchRequested by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val rootSwitch by access.rootSwitch.collectAsState()
    val busy = rootSwitch.running
    val rootEnabled = state?.rootModeEnabled == true
    fun refresh() { state = runCatching { access.read() }.getOrNull() }
    DisposableEffect(lifecycle, access) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(rootSwitch.running, rootSwitch.error) {
        refresh()
        if (state?.rootModeEnabled == true) rootSelected = true
        if (switchRequested && !rootSwitch.running) {
            if (state?.rootModeEnabled == true) {
                switchRequested = false
                page = 1
            }
        }
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    fun open(setting: EnvironmentSetting) {
        error = runCatching {
            if (setting == EnvironmentSetting.NOTIFICATIONS && Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else access.open(setting)
        }.exceptionOrNull()?.let { tr("无法打开系统设置，请稍后在设置中配置。", "Unable to open system settings. You can configure this later in Settings.") }
    }
    BackHandler(enabled = page > 0 && !busy) { page--; error = null }
    Surface(Modifier.fillMaxSize().testTag("onboarding-screen"), color = AppTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("欢迎使用 NovaCode", "Welcome to NovaCode"), style = AppTheme.typography.headlineMedium)
                Text(when (page) {
                    0 -> tr("1 / 3 · 选择工作模式", "1 / 3 · Choose your work mode")
                    1 -> tr("2 / 3 · 选择 CLI 工具", "2 / 3 · Choose CLI tools")
                    else -> tr("3 / 3 · 配置访问权限", "3 / 3 · Configure permissions")
                }, style = AppTheme.typography.titleMedium, color = AppTheme.colorScheme.onSurfaceVariant)
            }
            key(page) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (page) {
                        0 -> {
                            Text(
                                tr("选择内置 Debian 的运行方式。", "Choose how to run the built-in Debian environment."),
                                style = AppTheme.typography.bodySmall,
                                color = AppTheme.colorScheme.onSurfaceVariant,
                            )
                            SettingsGroup {
                                top.yukonga.miuix.kmp.preference.RadioButtonPreference(
                                    title = tr("普通模式", "Standard mode"),
                                    summary = tr("使用 PRoot，无需 Root。适合大多数设备。", "Uses PRoot without Root access. Suitable for most devices."),
                                    selected = !rootSelected,
                                    enabled = !busy && !rootEnabled,
                                    onClick = { if (!busy && !rootEnabled) rootSelected = false },
                                )
                                top.yukonga.miuix.kmp.preference.RadioButtonPreference(
                                    title = tr("Root 模式", "Root mode"),
                                    summary = tr("使用 Chroot，需要设备提供 Root 授权。", "Uses Chroot and requires Root access on your device."),
                                    selected = rootSelected,
                                    enabled = !busy && !rootEnabled,
                                    onClick = { if (!busy) rootSelected = true },
                                )
                            }
                            if (rootEnabled) Text(tr("当前已启用 Root 模式，无法在此切回普通模式。", "Root mode is already enabled and cannot be reverted here."), style = AppTheme.typography.bodySmall)
                            if (rootSelected && !rootEnabled) Text(
                                tr("切换到 Root 模式后无法直接切回普通模式。下一步会说明并确认。", "Switching to Root mode cannot be directly undone. The next step will explain and confirm the change."),
                                style = AppTheme.typography.bodySmall)
                            if (busy) {
                                SettingsLoadingState(rootSwitch.progress ?: tr("正在准备 Root 环境…", "Preparing the Root environment…"))
                            }
                            if (rootSelected) rootSwitch.error?.let { SettingsBanner(it, isError = true) }
                        }
                        1 -> {
                            Text(tr("选择会话列表中显示的工具，并指定默认工具。", "Choose the tools shown in your session list and select a default."))
                            Text(tr("安装、升级和账号配置可在进入应用后的设置中完成。", "Install, upgrade and configure accounts in Settings after setup."), style = AppTheme.typography.bodySmall)
                            CliCatalog.visibleIds.forEach { cli ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    ProviderSettingsRow(cli, cli in enabledClis) { checked ->
                                        if (checked) enabledClis = enabledClis + cli
                                        else if (enabledClis.size > 1) {
                                            enabledClis = enabledClis - cli
                                            if (defaultCli == cli) defaultCli = enabledClis.first()
                                        }
                                    }
                                    if (cli in enabledClis) TextButton(
                                        onClick = { defaultCli = cli }, modifier = Modifier.testTag("onboarding-default:$cli"),
                                    ) { Text(if (defaultCli == cli) tr("默认工具", "Default tool") else tr("设为默认", "Set as default")) }
                                }
                            }
                        }
                        else -> {
                            Text(tr("按需开启权限，也可以稍后在设置中配置。", "Enable the permissions you need, or configure them later in Settings."))
                            SettingsGroup {
                                SettingsNavigationItem(
                                    tr("手机存储", "Phone storage"),
                                    detail = if (state?.storageGranted == true) tr("已开启 · 可选择手机中的工作区", "Enabled · Choose workspaces on your phone")
                                    else tr("选择手机目录时需要所有文件访问权限", "All files access is required to choose folders on your phone"),
                                ) { open(EnvironmentSetting.STORAGE) }
                                SettingsNavigationItem(
                                    tr("通知", "Notifications"),
                                    detail = if (state?.notificationsEnabled == true) tr("已开启", "Enabled")
                                    else tr("接收任务进度与授权提醒", "Receive task updates and approval reminders"),
                                ) { open(EnvironmentSetting.NOTIFICATIONS) }
                                if (!rootEnabled) {
                                    SettingsNavigationItem(
                                        tr("后台运行", "Background operation"),
                                        detail = if (state?.batteryIgnored == true) tr("已允许", "Allowed")
                                        else tr("忽略电池优化，减少后台任务中断", "Ignore battery optimization to reduce background interruptions"),
                                    ) { open(EnvironmentSetting.BATTERY) }
                                }
                            }
                            Text(tr("默认工具：${CliCatalog.displayName(defaultCli)}", "Default tool: ${CliCatalog.displayName(defaultCli)}"), style = AppTheme.typography.titleSmall)
                        }
                    }
                    error?.let { SettingsBanner(it, isError = true) }
                    Spacer(Modifier.height(12.dp))
                }
            }
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (page > 0) SecondaryButton(onClick = { page--; error = null }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(tr("上一步", "Back")) }
                Button(
                    onClick = {
                        error = null
                        when {
                            page == 0 && rootSelected && !rootEnabled -> confirmRoot = true
                            page < 2 -> page++
                            else -> error = runCatching { onComplete(OnboardingChoices(enabledClis.toSet(), defaultCli)) }
                                .exceptionOrNull()?.let { tr("无法保存设置，请重试。", "Unable to save setup. Please try again.") }
                        }
                    }, enabled = !busy, modifier = Modifier.weight(1f).testTag("onboarding-next"),
                ) { Text(if (page == 2) tr("开始使用", "Get started") else tr("下一步", "Next")) }
            }
        }
    }
    if (confirmRoot) AppDialog(
        onDismissRequest = { confirmRoot = false },
        title = { Text(tr("启用 Root 模式？", "Enable Root mode?")) },
        text = { Text(tr("工作区文件和会话记录会保留，之后可在环境设置中切回普通模式。Root 模式每次运行都需要 Root 授权，切回普通模式时也需要一次授权来恢复文件权限。", "Workspace files and conversation history are preserved. You can return to standard mode in environment settings. Root mode requires Root access each time; returning to standard mode requires access once to restore file ownership.")) },
        confirmButton = { TextButton(onClick = {
            confirmRoot = false
            switchRequested = true
            error = runCatching { access.startRootSwitch() }.exceptionOrNull()?.let {
                switchRequested = false
                tr("无法启动 Root 切换，请重试或选择普通模式。", "Unable to start the Root switch. Retry or select standard mode.")
            }
        }, modifier = Modifier.testTag("onboarding-confirm-root")) { Text(tr("确认并授权", "Confirm and authorize")) } },
        dismissButton = { TextButton(onClick = { confirmRoot = false }) { Text(tr("取消", "Cancel")) } },
    )
}
