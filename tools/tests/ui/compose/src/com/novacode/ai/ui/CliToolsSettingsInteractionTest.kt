package com.novacode.ai.ui

import com.novacode.ai.feature.cli.CliToolsSettingsContent

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.novacode.ai.core.design.AppTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
class CliToolsSettingsInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private class Access : SwitchConfigurationAccess {
        val calls = mutableListOf<Pair<String, JSONObject?>>()
        var readFails = false
        var writeFails = false
        var busy = false
        var failedJob = false
        override suspend fun call(path: String, body: JSONObject?): JSONObject {
            calls += path to body?.let { JSONObject(it.toString()) }
            if (body == null) check(!readFails) { "fixture read failure" }
            else check(!writeFails) { "fixture operation failure" }
            return JSONObject("""{
                "busy":$busy,"managedBin":"/home/test/.local/share/novacode/bin","nodeVersion":"v24.0.0",
                "clis":[
                    {"id":"codex","name":"Codex","managed":false,"installed":false,"healthy":false,"version":"","source":"npm · @openai/codex"},
                    {"id":"claude","name":"Claude Code","managed":true,"installed":true,"healthy":true,"version":"2.1.0","source":"npm · @anthropic-ai/claude-code"},
                    {"id":"opencode","name":"OpenCode","managed":false,"installed":true,"healthy":false,"version":"1.0.0","source":"npm · opencode-ai","externalPath":"/usr/local/bin/opencode"}
                ],"jobs":${if (failedJob) """[{"id":"failed-job","cli":"claude","action":"upgrade","status":"failed","log":"fixture installation log","error":"fixture job failure"}]""" else "[]"}
            }""")
        }
    }

    private fun show(access: Access, onToggle: (String, Boolean) -> Unit = { _, _ -> }) {
        rule.setContent {
            AppTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    CliToolsSettingsContent("noroot", setOf("Codex"), onToggle, access)
                }
            }
        }
    }

    @Test fun openingReadsStateAndVisibilityToggleDoesNotInstall() {
        val access = Access()
        var toggled = ""
        show(access) { cli, _ -> toggled = cli }
        rule.onNodeWithText("Codex").performScrollTo().performClick()
        rule.runOnIdle {
            assertEquals("Codex", toggled)
            assertEquals(listOf("/switch/clis"), access.calls.map { it.first })
            assertTrue(access.calls.all { it.second == null })
        }
    }

    @Test fun installingRequiresConfirmationAndSendsConcreteRequest() {
        val access = Access()
        show(access)
        rule.onNodeWithTag("cli-install-codex").performScrollTo().performClick()
        rule.onNodeWithText("安装 Codex？").assertExists()
        rule.runOnIdle { assertFalse(access.calls.any { it.second != null }) }
        rule.onNodeWithTag("cli-confirm").performClick()
        rule.runOnIdle {
            val request = access.calls.single { it.second != null }
            assertEquals("/switch/clis/action", request.first)
            assertEquals("codex", request.second?.getString("cli"))
            assertEquals("install", request.second?.getString("action"))
            assertTrue(Regex("[a-f0-9]{32}").matches(request.second!!.getString("requestId")))
        }
    }

    @Test fun uninstallExplainsPreservationAndCancellationDoesNotWrite() {
        val access = Access()
        show(access)
        rule.onNodeWithTag("cli-uninstall-claude").performScrollTo().performClick()
        rule.onNodeWithText("卸载 Claude Code？").assertExists()
        rule.onNodeWithText("删除 NovaCode 托管的程序文件，保留账号、配置和工作区。外部安装不受影响。请先结束此 CLI 的当前任务。").assertExists()
        rule.onNodeWithText("取消").performClick()
        rule.runOnIdle { assertTrue(access.calls.all { it.second == null }) }
    }

    @Test fun externalInstallHasManagedCopyActionAndNoEnabledUninstall() {
        val access = Access()
        show(access)
        rule.onNodeWithTag("cli-uninstall-opencode").assertDoesNotExist()
        rule.runOnIdle { assertTrue(access.calls.all { it.second == null }) }
        rule.onNodeWithTag("cli-install-opencode").performScrollTo().performClick()
        rule.onNodeWithText("安装 OpenCode？").assertExists()
    }

    @Test fun failedRequestKeepsConfirmationAndReusesRequestIdOnRetry() {
        val access = Access().apply { writeFails = true }
        show(access)
        rule.onNodeWithTag("cli-install-codex").performScrollTo().performClick()
        rule.onNodeWithTag("cli-confirm").performClick()
        rule.onNodeWithText("安装 Codex？").assertExists()
        rule.runOnIdle { access.writeFails = false }
        rule.onNodeWithTag("cli-confirm").performClick()
        rule.runOnIdle {
            val requests = access.calls.mapNotNull { it.second }
            assertEquals(2, requests.size)
            assertEquals(requests[0].getString("requestId"), requests[1].getString("requestId"))
        }
    }

    @Test fun readFailureIsShownAndRefreshRetries() {
        val access = Access().apply { readFails = true }
        show(access)
        rule.onNodeWithTag("cli-error").assertExists()
        rule.runOnIdle { access.readFails = false }
        rule.onNodeWithText("刷新状态").performClick()
        rule.onNodeWithTag("cli-card-codex").assertExists()
        rule.runOnIdle { assertEquals(2, access.calls.count { it.first == "/switch/clis" }) }
    }

    @Test fun failedJobLogCanBeViewedAndRetriedWithConfirmation() {
        val access = Access().apply { failedJob = true }
        show(access)
        rule.onNodeWithTag("cli-job-failed-job").performScrollTo().performClick()
        rule.onNodeWithText("fixture installation log").assertExists()
        rule.onNodeWithText("重试").performClick()
        rule.onNodeWithText("升级 Claude Code？").assertExists()
        rule.runOnIdle { assertTrue(access.calls.all { it.second == null }) }
    }
}
