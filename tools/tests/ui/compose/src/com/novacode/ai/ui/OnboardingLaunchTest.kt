package com.novacode.ai.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.novacode.ai.MainActivity
import com.novacode.ai.NovaCodeApplication
import com.novacode.ai.feature.onboarding.OnboardingPreferences
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NovaCodeApplication::class, qualifiers = "w393dp-h852dp")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
class OnboardingLaunchTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun recreatedFirstLaunchKeepsGuideProgressAndDelaysSessions() {
        rule.onNodeWithTag("onboarding-screen").assertIsDisplayed()
        rule.onNodeWithTag("onboarding-next").performClick()
        rule.activityRule.scenario.recreate()
        rule.onNodeWithText("2 / 3 · 选择 CLI 工具").assertIsDisplayed()
        rule.runOnIdle {
            assertFalse(OnboardingPreferences(rule.activity).completed)
            val field = NovaCodeApplication::class.java.getDeclaredField("sessionsReady").apply { isAccessible = true }
            assertFalse(field.getBoolean(rule.activity.application))
        }
    }

    @Test fun completedGuideStaysCompletedAfterRecreatingMainActivity() {
        repeat(3) { rule.onNodeWithTag("onboarding-next").performClick() }
        rule.onNodeWithTag("onboarding-screen").assertDoesNotExist()
        rule.runOnIdle { assertTrue(OnboardingPreferences(rule.activity).completed) }
        rule.activityRule.scenario.recreate()
        rule.onNodeWithTag("onboarding-screen").assertDoesNotExist()
    }
}
