package com.novacode.ai.session

import android.app.Application
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DefaultCliConfigurationTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    @Test fun freshNavigationUsesConfiguredDefaultTool() {
        context.getSharedPreferences("cockpit-navigation", Context.MODE_PRIVATE).edit()
            .putString("default_cli", "OpenCode").commit()
        assertEquals("OpenCode", SessionController(context).state.value.blank.cli)
    }
    @Test fun savedNavigationIsPreservedUntilUserExplicitlyChangesDefault() {
        val store = SessionStore(context)
        store.navigation.initialized = true
        store.navigation.blank.cli = "pi"
        store.navigation.blank.text = "保留草稿"
        store.saveDurable(emptyList())
        context.getSharedPreferences("cockpit-navigation", Context.MODE_PRIVATE).edit()
            .putString("default_cli", "OpenCode").commit()
        val controller = SessionController(context)
        assertEquals("pi", controller.state.value.blank.cli)
        controller.configureDefaultCli("OpenCode")
        assertEquals("OpenCode", controller.state.value.blank.cli)
        assertEquals("保留草稿", controller.state.value.blank.draft)
        assertTrue(controller.state.value.sessions.isEmpty())
    }
    @Test fun invalidDefaultCannotReplaceCurrentTool() {
        val controller = SessionController(context)
        assertThrows(IllegalArgumentException::class.java) { controller.configureDefaultCli("unknown") }
        assertEquals("Codex", controller.state.value.blank.cli)
    }
}
