package com.novacode.ai.ui

import com.novacode.ai.feature.providers.SwitchSettingsContent

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.novacode.ai.core.design.AppTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.novacode.ai.runtime.SwitchConfigurationAccess
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
@Config(sdk = [35], application = Application::class, qualifiers = "w393dp-h852dp")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
class SwitchSettingsInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private class Access : SwitchConfigurationAccess {
        val calls = mutableListOf<Pair<String, JSONObject?>>()
        var fails = false
        var saveFails = false
        override suspend fun call(path: String, body: JSONObject?): JSONObject {
            calls += path to body
            check(!fails) { "fixture read failure" }
            if (path.endsWith("/save")) check(!saveFails) { "fixture save failure" }
            return JSONObject("""{
                "version":1,"active":{},"providers":[
                    {"id":"claude-test","name":"Example Claude","cli":"claude","baseUrl":"https://example.test","model":"example","hasApiKey":true},
                    {"id":"codex-test","name":"Example Codex","cli":"codex","baseUrl":"https://example.test","model":"example","hasApiKey":true}
                ],"resources":[],"backups":[],"presets":[]
            }""")
        }
    }

    private fun show(access: Access) {
        rule.setContent {
            AppTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    SwitchSettingsContent("noroot", access, enabledClis = setOf("Claude Code", "Codex", "OpenCode"))
                }
            }
        }
    }

    @Test fun openingAndChangingCliOnlyReadsConfiguration() {
        val access = Access()
        show(access)
        rule.onNodeWithText("Example Claude").assertExists()
        rule.onNodeWithText("Codex").performClick()
        rule.onNodeWithText("Example Codex").assertExists()
        rule.runOnIdle {
            assertEquals(listOf("/switch/state"), access.calls.map { it.first })
            assertTrue(access.calls.all { it.second == null })
        }
    }

    @Test fun switchingRequiresTheConcreteConfirmationBeforeWriting() {
        val access = Access()
        show(access)
        rule.onNodeWithText("切换").performScrollTo().performClick()
        rule.onNodeWithText("应用配置修改？").assertExists()
        rule.runOnIdle { assertFalse(access.calls.any { it.first.endsWith("activate") }) }
        rule.onNodeWithText("应用").performClick()
        rule.runOnIdle {
            val activation = access.calls.single { it.first == "/switch/providers/activate" }
            assertEquals("claude-test", activation.second?.getString("id"))
        }
    }

    @Test fun readFailureIsShownAndRefreshRetriesTheSameRead() {
        val access = Access().apply { fails = true }
        show(access)
        rule.onNodeWithText("fixture read failure").assertExists()
        rule.runOnIdle { access.fails = false }
        rule.onNodeWithText("刷新").performScrollTo().performClick()
        rule.onNodeWithText("Example Claude").assertExists()
        rule.runOnIdle { assertEquals(2, access.calls.count { it.first == "/switch/state" }) }
    }

    @Test fun failedSaveKeepsTheEditedFormForRetry() {
        val access = Access().apply { saveFails = true }
        show(access)
        rule.onNodeWithText("编辑").performScrollTo().performClick()
        rule.onNodeWithText("名称").performTextInput(" updated")
        rule.onNodeWithText("保存").performClick()
        rule.onNodeWithText("fixture save failure").assertExists()
        rule.onNodeWithText("编辑供应商").assertExists()
        rule.runOnIdle { access.saveFails = false }
        rule.onNodeWithText("保存").performClick()
        rule.runOnIdle {
            val saves = access.calls.filter { it.first == "/switch/providers/save" }
            assertEquals(2, saves.size)
            assertEquals(saves[0].second?.getString("name"), saves[1].second?.getString("name"))
        }
    }
}
