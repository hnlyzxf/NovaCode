package com.novacode.ai

import androidx.compose.runtime.setValue
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import com.novacode.ai.core.design.AppDialog
import com.novacode.ai.core.design.TextButton
import com.novacode.ai.i18n.tr
import top.yukonga.miuix.kmp.basic.Text
import com.novacode.ai.feature.onboarding.OnboardingPreferences
import com.novacode.ai.feature.onboarding.OnboardingScreen
import com.novacode.ai.session.SessionController
import com.novacode.ai.ui.CockpitScreen
import com.novacode.ai.ui.LocalAgentBrowser

class MainActivity : ComponentActivity() {
    private val sessions get() = (application as NovaCodeApplication).sessions
    private val onboarding by lazy { OnboardingPreferences(this) }
    private var showOnboarding by mutableStateOf(false)
    private var activityStarted = false
    private var cockpitAttached = false
    private var pendingSessionId: String? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
        showOnboarding = savedInstanceState?.getBoolean("showOnboarding")
            ?: (!onboarding.completed || intent.getBooleanExtra("showOnboarding", false))
        pendingSessionId = if (savedInstanceState != null) savedInstanceState.getString("pendingSessionId")
            else intent.getStringExtra("sessionId")
        setContent {
            val app = application as NovaCodeApplication
            CompositionLocalProvider(LocalAgentBrowser provides app.browser) {
                NovaCodeTheme {
                    if (showOnboarding) {
                        val initialChoices = remember { onboarding.read() }
                        OnboardingScreen(initialChoices, onComplete = { choices ->
                            sessions.configureDefaultCli(choices.defaultCli)
                            onboarding.complete(choices)
                            intent.removeExtra("showOnboarding")
                            showOnboarding = false
                            attachCockpit()
                            openPendingSession()
                        })
                    } else MainCockpitHost(sessions, onConfirmExit = { finish() })
                }
            }
        }
        if (!showOnboarding) openPendingSession()
    }
    private fun openPendingSession() {
        pendingSessionId?.let(sessions::openSession)
        pendingSessionId = null
    }
    private fun attachCockpit() {
        if (!activityStarted || showOnboarding || cockpitAttached) return
        val app = application as NovaCodeApplication
        sessions.onActivityStarted(this)
        app.browser.onActivityStarted(this)
        cockpitAttached = true
    }
    private fun detachCockpit() {
        if (!cockpitAttached) return
        val app = application as NovaCodeApplication
        app.browser.onActivityStopped(this)
        sessions.onActivityStopped(this)
        sessions.saveDrafts()
        cockpitAttached = false
    }
    override fun onStart() {
        super.onStart()
        activityStarted = true
        attachCockpit()
    }
    override fun onStop() {
        activityStarted = false
        detachCockpit()
        super.onStop()
    }
    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations && com.novacode.ai.runtime.DebianRootMode.isEnabled(this)) {
            com.novacode.ai.root.ShellService.cleanupRootBackgroundProcesses(applicationContext)
        }
        super.onDestroy()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingSessionId = intent.getStringExtra("sessionId")
        if (intent.getBooleanExtra("showOnboarding", false)) {
            detachCockpit()
            showOnboarding = true
        }
        if (!showOnboarding) openPendingSession()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("showOnboarding", showOnboarding)
        outState.putString("pendingSessionId", pendingSessionId)
        super.onSaveInstanceState(outState)
    }
}

@Composable
private fun MainCockpitHost(sessions: SessionController, onConfirmExit: () -> Unit) {
    val state by sessions.state.collectAsState()
    val currentSessionId = remember(sessions) { { sessions.state.value.selected?.summary?.id } }
    val currentBlankKey = remember(sessions) { { sessions.state.value.blank.key } }
    var confirmExit by remember { mutableStateOf(false) }
    BackHandler(enabled = !confirmExit) { confirmExit = true }
    CockpitScreen(
        state,
        sessions,
        currentSessionId = currentSessionId,
        currentBlankKey = currentBlankKey,
    )
    if (confirmExit) {
        AppDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text(tr("退出 NovaCode？", "Exit NovaCode?")) },
            text = { Text(tr("退出后将停止当前运行的后台环境与服务进程，会话记录会保留。", "Exiting stops running background environments and service processes. Conversation history is preserved.")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmExit = false
                    onConfirmExit()
                }) { Text(tr("退出", "Exit")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmExit = false }) { Text(tr("取消", "Cancel")) }
            },
        )
    }
}
