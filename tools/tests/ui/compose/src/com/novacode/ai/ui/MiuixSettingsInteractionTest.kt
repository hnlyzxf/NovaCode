package com.novacode.ai.ui

import com.novacode.ai.feature.settings.SettingsScreen

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.novacode.ai.NovaCodeTheme
import com.novacode.ai.runtime.SwitchConfigurationAccess
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w320dp-h780dp")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
class MiuixSettingsInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private class Access : SwitchConfigurationAccess {
        val calls = mutableListOf<Pair<String, JSONObject?>>()
        override suspend fun call(path: String, body: JSONObject?): JSONObject {
            calls += path to body
            return if (path == "/switch/clis") JSONObject("""{
                "busy":false,"jobs":[],"clis":[{"id":"codex","name":"Codex",
                "managed":false,"installed":false,"version":"","source":"npm · @openai/codex"}]
            }""") else JSONObject("""{
                "providers":[{"id":"test","name":"Example Claude","cli":"claude","model":"example",
                "baseUrl":"https://example.test","hasApiKey":true}],"active":{},"resources":[],"backups":[],"presets":[]
            }""")
        }
    }

    private fun show(access: Access, dark: Boolean, page: String = "main") {
        rule.setContent {
            NovaCodeTheme(darkTheme = dark) {
                SettingsScreen(setOf("Claude Code", "Codex"), { _, _ -> }, {}, initialPage = page,
                    cliAccess = access, switchAccess = access)
            }
        }
    }

    @Test fun settingsNavigationOpensCliManagementAndReturnsWithoutInstalling() {
        val access = Access()
        show(access, dark = false)
        rule.onNodeWithText("CLI 工具").performClick()
        rule.onNodeWithTag("cli-install-codex").performScrollTo().performClick()
        rule.onNodeWithText("安装 Codex？").assertExists()
        rule.onNodeWithText("取消").performClick()
        rule.onNodeWithTag("settings-back").performClick()
        rule.onNodeWithText("供应商与扩展").assertExists()
        rule.runOnIdle {
            assertEquals(listOf("/switch/clis"), access.calls.map { it.first })
            assertTrue(access.calls.all { it.second == null })
        }
    }

    @Test fun darkNarrowScreenCanOpenAndCancelProviderConfirmation() {
        val access = Access()
        show(access, dark = true, page = "switch")
        rule.onNodeWithText("切换").performScrollTo().performClick()
        rule.onNodeWithText("应用配置修改？").assertExists()
        rule.onNodeWithText("取消").performClick()
        rule.onNodeWithText("Example Claude").assertExists()
        rule.runOnIdle { assertTrue(access.calls.all { it.second == null }) }
    }
}
