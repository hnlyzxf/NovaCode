package com.novacode.ai.feature.settings

import com.novacode.ai.feature.accounts.AccountsSettingsContent
import com.novacode.ai.feature.appearance.AppearanceSettingsContent
import com.novacode.ai.feature.cli.CliToolsSettingsContent
import com.novacode.ai.feature.providers.SwitchSettingsContent

import com.novacode.ai.ui.*

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.novacode.ai.core.design.AppTheme
import top.yukonga.miuix.kmp.basic.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.novacode.ai.i18n.tr

@Composable
internal fun SettingsDialog(
    enabledClis: Set<String>,
    onToggleCli: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
    environment: String = com.novacode.ai.GuiProduct.environment,
    initialPage: String = "main",
    environmentAccess: com.novacode.ai.runtime.EnvironmentSettingsAccess? = null,
) {
    val hasEnvironmentSettings = environment == "noroot"
    var requestedPage by rememberSaveable { mutableStateOf(initialPage) }
    val subPage = requestedPage.takeUnless { it == "environment" && !hasEnvironmentSettings } ?: "main"
    GuiPageDialog(
        onDismissRequest = { if (subPage != "main") requestedPage = "main" else onDismiss() },
    ) {
        SettingsScreen(
            enabledClis = enabledClis,
            onToggleCli = onToggleCli,
            onDismiss = onDismiss,
            environment = environment,
            initialPage = initialPage,
            environmentAccess = environmentAccess,
            controlledPage = requestedPage,
            onControlledPageChange = { requestedPage = it },
        )
    }
}

@Composable
internal fun SettingsScreen(
    enabledClis: Set<String>,
    onToggleCli: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
    environment: String = com.novacode.ai.GuiProduct.environment,
    initialPage: String = "main",
    environmentAccess: com.novacode.ai.runtime.EnvironmentSettingsAccess? = null,
    controlledPage: String? = null,
    onControlledPageChange: ((String) -> Unit)? = null,
    cliAccess: com.novacode.ai.runtime.SwitchConfigurationAccess? = null,
    switchAccess: com.novacode.ai.runtime.SwitchConfigurationAccess? = null,
) {
    val hasEnvironmentSettings = environment == "noroot"
    var internalPage by rememberSaveable { mutableStateOf(initialPage) }
    val rawPage = controlledPage ?: internalPage
    val subPage = rawPage.takeUnless { it == "environment" && !hasEnvironmentSettings } ?: "main"
    fun go(page: String) {
        if (onControlledPageChange != null) onControlledPageChange(page) else internalPage = page
    }

    val colors = AppTheme.colorScheme
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val prefetchContext = LocalContext.current
    if (cliAccess == null && switchAccess == null) {
        LaunchedEffect(environment) {
            com.novacode.ai.runtime.SwitchConfigurationCache.prefetch(prefetchContext, environment)
        }
    }
    androidx.activity.compose.BackHandler(enabled = subPage != "main") { go("main") }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.background,
    ) {
        Column(Modifier.fillMaxSize()) {
            SettingsLargeHeader(
                onBack = { if (subPage != "main") go("main") else onDismiss() },
                title = when (subPage) {
                    "profile" -> tr("CLI 工具", "CLI tools")
                    "environment" -> tr("环境设置", "Environment")
                    "switch" -> tr("供应商与扩展", "Providers and resources")
                    "appearance" -> tr("外观", "Appearance")
                    "accounts" -> tr("官方账号", "Official accounts")
                    "about" -> tr("关于", "About")
                    else -> tr("设置", "Settings")
                },
                subtitle = if (subPage == "main") "${com.novacode.ai.BuildConfig.VERSION_NAME} (${com.novacode.ai.BuildConfig.VERSION_CODE})" else null,
                backTestTag = "settings-back",
            )
            androidx.compose.runtime.key(subPage) {
                val page = subPage
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = 4.dp,
                            bottom = bottomInset + 24.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (page == "main") {
                        val context = LocalContext.current
                        val realHaptic = LocalHapticFeedback.current
                        val silentHaptic = remember {
                            object : HapticFeedback {
                                override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
                            }
                        }
                        var cursorTrailEnabled by remember(context) {
                            mutableStateOf(com.termux.view.TerminalCursorTrailPrefs.isEnabled(context))
                        }
                        var hapticsEnabled by remember(context) {
                            mutableStateOf(isNovaCodeHapticsEnabled(context))
                        }
                        SettingsGroup(title = tr("外观与体验", "Appearance & experience")) {
                            SettingsNavigationItem(tr("外观", "Appearance"), MenuSymbol.LIGHTBULB,
                                tr("跟随系统 · 明亮 · 深色", "System · Light · Dark")) { go("appearance") }
                            SettingsGroupDivider()
                            SettingsToggleItem(
                                title = tr("终端光标拖尾", "Terminal cursor trail"),
                                symbol = MenuSymbol.CURSOR_TRAIL,
                                detail = "",
                                checked = cursorTrailEnabled,
                            ) {
                                val next = !cursorTrailEnabled
                                com.termux.view.TerminalCursorTrailPrefs.setEnabled(context, next)
                                cursorTrailEnabled = next
                            }
                            SettingsGroupDivider()
                            CompositionLocalProvider(LocalHapticFeedback provides silentHaptic) {
                                SettingsToggleItem(
                                    title = tr("震动反馈", "Haptic feedback"),
                                    symbol = MenuSymbol.VIBRATE,
                                    detail = "",
                                    checked = hapticsEnabled,
                                ) {
                                    val next = !hapticsEnabled
                                    setNovaCodeHapticsEnabled(context, next)
                                    hapticsEnabled = next
                                    if (next) realHaptic.tick()
                                }
                            }
                        }
                        SettingsGroup(title = tr("账号与工具", "Accounts & tools")) {
                            SettingsNavigationItem(tr("官方账号", "Official accounts"), MenuSymbol.LOCK,
                                tr("登录 · 状态 · 退出", "Sign in · Status · Sign out")) { go("accounts") }
                            SettingsGroupDivider()
                            SettingsNavigationItem(tr("CLI 工具", "CLI tools"), MenuSymbol.TERMINAL,
                                tr("安装 · 升级 · 卸载 · 操作日志", "Install · Upgrade · Uninstall · Logs")) { go("profile") }
                            SettingsGroupDivider()
                            SettingsNavigationItem(tr("供应商与扩展", "Providers and resources"), MenuSymbol.EXTENSION,
                                tr("供应商 · MCP · 提示词 · Skills", "Providers · MCP · Prompts · Skills")) { go("switch") }
                        }
                        SettingsGroup(title = tr("系统与环境", "System & environment")) {
                            if (hasEnvironmentSettings) {
                                SettingsNavigationItem(tr("环境设置", "Environment"), MenuSymbol.TOOLBOX) { go("environment") }
                            }
                            SettingsNavigationItem(tr("启动引导", "Startup guide"), MenuSymbol.PLAN,
                                tr("工作模式 · 默认工具 · 访问权限", "Work mode · Default tool · Permissions")) {
                                context.startActivity(android.content.Intent(context, com.novacode.ai.MainActivity::class.java)
                                    .putExtra("showOnboarding", true).addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
                            }
                            SettingsNavigationItem(
                                title = tr("关于", "About"),
                                detail = tr("版本信息 · 运行环境 · 开源组件", "Version · Runtime · Open source"),
                                endValue = com.novacode.ai.BuildConfig.VERSION_NAME,
                            ) { go("about") }
                        }
                    } else if (page == "appearance") {
                        AppearanceSettingsContent()
                    } else if (page == "accounts") {
                        AccountsSettingsContent(environment, switchAccess, enabledClis = enabledClis)
                    } else if (page == "environment" && hasEnvironmentSettings) {
                        EnvironmentSettingsContent(environmentAccess)
                    } else if (page == "switch") {
                        SwitchSettingsContent(environment, switchAccess, enabledClis = enabledClis)
                    } else if (page == "about") {
                        AboutSettingsContent(environment)
                    } else {
                        CliToolsSettingsContent(environment, enabledClis, onToggleCli, cliAccess)
                    }
                }
            }
        }
    }
}

