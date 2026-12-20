package com.novacode.ai.feature.onboarding

import android.content.Context
import com.novacode.ai.session.CliCatalog
import java.io.IOException

internal data class OnboardingChoices(val enabledClis: Set<String>, val defaultCli: String)

internal class OnboardingPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("cockpit-navigation", Context.MODE_PRIVATE)
    val completed: Boolean get() = preferences.getBoolean("onboarding_complete", false)

    fun read(): OnboardingChoices {
        val allowed = CliCatalog.visibleIds.toSet()
        val enabled = preferences.getStringSet("enabled_clis", null)?.intersect(allowed)
            ?.takeIf { it.isNotEmpty() } ?: setOf("Codex")
        val default = preferences.getString("default_cli", "Codex")?.takeIf { it in enabled }
            ?: CliCatalog.visibleIds.first { it in enabled }
        return OnboardingChoices(enabled, default)
    }

    fun complete(choices: OnboardingChoices) {
        require(choices.enabledClis.isNotEmpty() && choices.enabledClis.all { it in CliCatalog.visibleIds })
        require(choices.defaultCli in choices.enabledClis)
        if (!preferences.edit().putStringSet("enabled_clis", choices.enabledClis)
                .putString("default_cli", choices.defaultCli).putBoolean("onboarding_complete", true).commit()) {
            throw IOException("Unable to save setup")
        }
    }
}
