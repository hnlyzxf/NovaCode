package com.novacode.ai.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import com.novacode.ai.core.design.AppTheme
import com.novacode.ai.feature.onboarding.*
import com.novacode.ai.runtime.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w393dp-h852dp")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
class OnboardingInteractionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private class Access : EnvironmentSettingsAccess {
        var state = EnvironmentSettingsState(false, false, false, false, false)
        val opened = mutableListOf<EnvironmentSetting>()
        val switch = MutableStateFlow(RootSwitchState())
        var switches = 0
        override val rootSwitch get() = switch
        override fun read() = state
        override fun observe(onChanged: () -> Unit) = AutoCloseable {}
        override fun open(setting: EnvironmentSetting) { opened += setting }
        override fun startRootSwitch() { switches++; switch.value = RootSwitchState(running = true, progress = "正在准备") }
    }
    private fun show(access: Access, complete: (OnboardingChoices) -> Unit = {}) {
        rule.setContent { AppTheme { OnboardingScreen(OnboardingChoices(setOf("Codex"), "Codex"), complete, access) } }
    }
    private fun next() { rule.onNodeWithTag("onboarding-next").performClick() }

    @Test fun standardModeChoosesToolsAndDefaultBeforeCompletingWithoutPermissions() {
        val access = Access()
        val completed = mutableListOf<OnboardingChoices>()
        show(access) { completed += it }
        rule.onNodeWithText("欢迎使用 NovaCode").assertIsDisplayed()
        rule.runOnIdle { assertTrue(access.opened.isEmpty()); assertTrue(completed.isEmpty()) }
        next()
        rule.onNodeWithText("OpenCode").performScrollTo().performClick()
        rule.onNodeWithTag("onboarding-default:OpenCode").performScrollTo().performClick()
        next()
        rule.onNodeWithText("默认工具：OpenCode").assertIsDisplayed()
        rule.runOnIdle { assertTrue(completed.isEmpty()); assertEquals(0, access.switches) }
        next()
        rule.runOnIdle { assertEquals(listOf(OnboardingChoices(setOf("Codex", "OpenCode"), "OpenCode")), completed) }
    }

    @Test fun storagePermissionIsUserInitiatedAndRefreshesAfterReturning() {
        val access = Access(); show(access)
        next(); next()
        rule.runOnIdle { assertTrue(access.opened.isEmpty()) }
        rule.onNodeWithText("手机存储").performClick()
        rule.runOnIdle { assertEquals(listOf(EnvironmentSetting.STORAGE), access.opened) }
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        access.state = access.state.copy(storageGranted = true)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.onNodeWithText("已开启 · 可选择手机中的工作区").assertIsDisplayed()
    }

    @Test fun rootModeRequiresConfirmationAndWaitsForSuccessfulSwitch() {
        val access = Access(); show(access)
        rule.onNodeWithText("Root 模式").performClick()
        next()
        rule.onNodeWithText("启用 Root 模式？").assertIsDisplayed()
        rule.runOnIdle { assertEquals(0, access.switches) }
        rule.onNodeWithText("取消").performClick()
        next()
        rule.onNodeWithTag("onboarding-confirm-root").performClick()
        rule.onNodeWithTag("onboarding-next").assertIsNotEnabled()
        rule.runOnIdle {
            assertEquals(1, access.switches)
            access.state = access.state.copy(rootModeEnabled = true)
            access.switch.value = RootSwitchState()
        }
        rule.onNodeWithText("2 / 3 · 选择 CLI 工具").assertIsDisplayed()
    }

    @Test fun failedRootSwitchAllowsStandardModeFallback() {
        val access = Access(); show(access)
        rule.onNodeWithText("Root 模式").performClick(); next()
        rule.onNodeWithTag("onboarding-confirm-root").performClick()
        rule.runOnIdle { access.switch.value = RootSwitchState(error = "未获得 Root 授权") }
        rule.onNodeWithText("未获得 Root 授权").assertIsDisplayed()
        rule.onNodeWithText("普通模式").performClick(); next()
        rule.onNodeWithText("2 / 3 · 选择 CLI 工具").assertIsDisplayed()
    }

    @Test fun lastToolCannotBeDisabledAndSelectionsSurviveGoingBack() {
        val access = Access(); val completed = mutableListOf<OnboardingChoices>()
        show(access) { completed += it }
        next()
        rule.onNodeWithText("Codex").performClick()
        rule.onNodeWithTag("onboarding-default:Codex").assertExists()
        rule.onNodeWithText("OpenCode").performClick()
        rule.onNodeWithTag("onboarding-default:OpenCode").performClick()
        next(); rule.onNodeWithText("上一步").performClick()
        rule.onNodeWithTag("onboarding-default:OpenCode").assert(hasText("默认工具"))
        next(); next()
        rule.runOnIdle { assertEquals("OpenCode", completed.single().defaultCli) }
    }

    @Test fun existingRootModeDoesNotSwitchAgainAndSaveFailureKeepsGuideOpen() {
        val access = Access().apply { state = state.copy(rootModeEnabled = true) }
        show(access) { throw java.io.IOException("write failed") }
        rule.onNodeWithText("当前已启用 Root 模式，无法在此切回普通模式。").assertIsDisplayed()
        next(); next()
        rule.onNodeWithText("后台运行").assertDoesNotExist()
        next()
        rule.onNodeWithText("无法保存设置，请重试。").assertIsDisplayed()
        rule.runOnIdle { assertEquals(0, access.switches) }
    }
}
