package com.novacode.ai.ui

import com.novacode.ai.feature.settings.SettingsScreen

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.novacode.ai.NovaCodeTheme
import com.novacode.ai.core.preferences.AppearancePreferences
import com.novacode.ai.core.preferences.ThemeMode
import com.novacode.ai.runtime.SwitchConfigurationAccess
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w320dp-h780dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
class NovaCodeSettingsInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private class Access : SwitchConfigurationAccess {
        val calls = mutableListOf<Pair<String, JSONObject?>>()
        override suspend fun call(path: String, body: JSONObject?): JSONObject {
            calls += path to body
            return when (path) {
                "/switch/models" -> JSONObject("""{"models":[{"id":"example-new","name":"Example New"}]}""")
                "/switch/accounts" -> JSONObject("""{"accounts":[{"cli":"codex","credentialsPresent":false,"job":{}}]}""")
                else -> JSONObject("""{"providers":[{"id":"example","cli":"claude","name":"Example Claude","baseUrl":"https://example.test","model":"old","hasApiKey":true}],"active":{},"resources":[],"backups":[],"presets":[]} """)
            }
        }
    }
    private fun show(access: Access, page: String = "main") {
        rule.setContent { NovaCodeTheme {
            SettingsScreen(setOf("Codex"), { _, _ -> }, {}, initialPage = page, switchAccess = access, cliAccess = access)
        } }
    }
    @Test fun appearanceSelectionAppliesPersistsAndReturnsWithoutPageResidue() {
        val access = Access()
        AppearancePreferences.setMode(rule.activity, ThemeMode.System)
        show(access)
        rule.onNodeWithText("外观").performClick()
        rule.onNodeWithTag("theme-dark").performClick()
        rule.runOnIdle { assertEquals(ThemeMode.Dark, AppearancePreferences.mode(rule.activity)) }
        rule.onNodeWithTag("settings-back").performClick()
        rule.onNodeWithTag("theme-dark").assertDoesNotExist()
        rule.onNodeWithText("CLI 工具").assertExists()
        rule.onNodeWithText("外观").performClick()
        rule.onNodeWithTag("theme-dark").assertIsSelected()
        rule.onNodeWithTag("theme-light").performClick()
        rule.runOnIdle { assertEquals(ThemeMode.Light, AppearancePreferences.mode(rule.activity)) }
        rule.onNodeWithTag("theme-system").performClick()
    }
    @Test fun providerDiscoveryUsesUnsavedAddressAndKeepsKeyBlankForStoredLookup() {
        val access = Access()
        show(access, "switch")
        rule.onNodeWithText("编辑").performScrollTo().performClick()
        rule.onNodeWithText("Base URL").performTextClearance()
        rule.onNodeWithText("Base URL").performTextInput("https://draft.example/v1")
        rule.onNodeWithText("获取模型列表").performScrollTo().performClick()
        rule.onNodeWithText("example-new").performScrollTo().performClick()
        rule.onNodeWithText("保存").performClick()
        rule.runOnIdle {
            val discovery = access.calls.single { it.first == "/switch/models" }.second!!
            assertEquals("https://draft.example/v1", discovery.getString("baseUrl"))
            assertEquals("", discovery.getString("apiKey"))
            assertEquals("example", discovery.getString("id"))
            val save = access.calls.single { it.first == "/switch/providers/save" }.second!!
            assertEquals("example-new", save.getString("model"))
        }
    }
    @Test fun officialProviderDoesNotRequireCustomAddressOrKey() {
        val access = Access()
        show(access, "switch")
        rule.onNodeWithText("添加供应商").performScrollTo().performClick()
        rule.onNodeWithText("名称").performTextInput("Official Claude")
        rule.onNodeWithText("官方账号", substring = false).performClick()
        rule.onNodeWithText("Base URL").assertDoesNotExist()
        rule.onNodeWithText("保存").assertIsEnabled().performClick()
        rule.runOnIdle { assertEquals("official", access.calls.single { it.first == "/switch/providers/save" }.second!!.getString("authMode")) }
    }
}
