package com.novacode.ai.ui

import android.app.Application
import android.content.Context
import com.novacode.ai.feature.onboarding.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OnboardingPreferencesTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    @Test fun freshInstallIsIncompleteAndCompletionPersistsChoices() {
        val setup = OnboardingPreferences(context)
        assertFalse(setup.completed)
        assertEquals(OnboardingChoices(setOf("Codex"), "Codex"), setup.read())
        val choices = OnboardingChoices(setOf("Codex", "OpenCode"), "OpenCode")
        setup.complete(choices)
        val restored = OnboardingPreferences(context)
        assertTrue(restored.completed)
        assertEquals(choices, restored.read())
    }
    @Test fun existingToolPreferencesArePrefilledAndInvalidDefaultsAreRepaired() {
        context.getSharedPreferences("cockpit-navigation", Context.MODE_PRIVATE).edit()
            .putStringSet("enabled_clis", setOf("OpenCode", "removed-tool"))
            .putString("default_cli", "removed-tool").commit()
        assertEquals(OnboardingChoices(setOf("OpenCode"), "OpenCode"), OnboardingPreferences(context).read())
    }
    @Test fun invalidSelectionDoesNotMarkSetupCompleted() {
        val setup = OnboardingPreferences(context)
        for (choices in listOf(OnboardingChoices(emptySet(), "Codex"), OnboardingChoices(setOf("Codex"), "OpenCode"))) {
            assertThrows(IllegalArgumentException::class.java) { setup.complete(choices) }
            assertFalse(setup.completed)
        }
    }
}
