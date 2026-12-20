package com.novacode.ai.browser

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import com.novacode.ai.NovaCodeApplication
import com.novacode.ai.NovaCodeTheme
import com.novacode.ai.ui.AttachedBrowserPane
import com.novacode.ai.ui.LocalAgentBrowser
import com.novacode.ai.ui.SessionTypography

class BrowserActivity : ComponentActivity() {
    private var ownerSessionId: String? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val owner = intent.getStringExtra("sessionId") ?: run { finish(); return }
        val app = application as NovaCodeApplication
        if (app.sessions.state.value.sessions.none { it.id == owner }) { finish(); return }
        ownerSessionId = owner
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
        setContent {
            CompositionLocalProvider(LocalAgentBrowser provides app.browser) {
                NovaCodeTheme {
                    SessionTypography {
                        PredictiveBackHandler { progress ->
                            progress.collect {}
                            finish()
                        }
                        AttachedBrowserPane(
                            sessionId = owner,
                            active = true,
                            onBack = ::finish,
                            onQuoteSelection = { quote ->
                                app.sessions.appendDraft(owner, quote)
                                finish()
                            },
                        )
                    }
                }
            }
        }
    }
    override fun onStart() {
        super.onStart()
        val app = application as NovaCodeApplication
        app.browser.onActivityStarted(this)
        ownerSessionId?.let { app.sessions.onActivityStarted(this, it) }
    }
    override fun onStop() {
        val app = application as NovaCodeApplication
        app.browser.onActivityStopped(this)
        app.sessions.onActivityStopped(this)
        super.onStop()
    }
}
