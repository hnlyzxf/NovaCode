package com.novacode.ai

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import com.novacode.ai.session.SessionController
import com.novacode.ai.session.SessionManagementBinding
import com.novacode.ai.session.SessionManagementServer

class NovaCodeApplication : Application() {
    val browser by lazy { com.novacode.ai.browser.AgentBrowser(this) }
    @Volatile private var sessionsReady = false
    val sessions: SessionController by lazy { SessionController(this).also { sessionsReady = true } }
    private val managementScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val management by lazy {
        SessionManagementBinding(this) { token -> SessionManagementServer(token, { sessions.manage(it) }, managementScope) }
    }
    override fun onCreate() {
        super.onCreate()
        com.novacode.ai.i18n.NovaCodeI18n.onConfigurationChanged(resources.configuration)
        com.novacode.ai.ui.NovaCodeSelectionConfiguration.initialize()
        if (getProcessName() == packageName) {
            management
            if (com.novacode.ai.runtime.DebianRootMode.isEnabled(this)) {
                Thread({ com.novacode.ai.runtime.DebianRootMode.refreshInstalled(this) }, "NovaCodeRootRefresh").start()
            }
        }
    }
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.novacode.ai.i18n.NovaCodeI18n.onConfigurationChanged(newConfig)
        if (sessionsReady) sessions.onLocaleChanged()
    }
    private fun clearUiCaches() {
        com.novacode.ai.ui.MediaFrameCache.clear()
        com.novacode.ai.ui.clearFormulaBitmapCache()
        com.novacode.ai.ui.clearTypesetCache()
        com.novacode.ai.ui.clearEditPreviewCache()
        com.novacode.ai.ui.clearCodeHighlightCaches()
        com.novacode.ai.ui.clearIntralineCache()
    }
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            clearUiCaches()
        }
    }
    override fun onLowMemory() {
        super.onLowMemory()
        clearUiCaches()
    }
}
