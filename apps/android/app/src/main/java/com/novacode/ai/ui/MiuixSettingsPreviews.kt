package com.novacode.ai.ui

import com.novacode.ai.feature.settings.SettingsScreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import com.novacode.ai.NovaCodeTheme
import com.novacode.ai.runtime.SwitchConfigurationAccess
import org.json.JSONObject

private class SettingsPreviewAccess : SwitchConfigurationAccess {
    override suspend fun call(path: String, body: JSONObject?): JSONObject = when (path) {
        "/switch/clis" -> JSONObject("""{
            "busy":false,"nodeVersion":"v24.22.1","jobs":[],"clis":[
                {"id":"codex","name":"Codex","managed":true,"installed":true,"healthy":true,
                 "version":"0.1.0","latestVersion":"0.2.0","source":"npm · @openai/codex"},
                {"id":"claude","name":"Claude Code","managed":false,"installed":false,
                 "version":"","source":"npm · @anthropic-ai/claude-code"},
                {"id":"gemini","name":"Gemini CLI","managed":false,"installed":false,
                 "version":"","source":"npm · @google/gemini-cli"}
            ]
        }""")
        else -> JSONObject("""{
            "active":{"claude":"preview"},"providers":[
                {"id":"preview","name":"自定义供应商","cli":"claude",
                 "model":"example-model","baseUrl":"https://api.example.com","hasApiKey":true}
            ],"resources":[],"backups":[],"presets":[]
        }""")
    }
}

@Preview(name = "Miuix settings", widthDp = 393, heightDp = 852, showSystemUi = true)
@Composable
internal fun MiuixSettingsPreview(@PreviewParameter(IconThemeProvider::class) dark: Boolean) {
    NovaCodeTheme(darkTheme = dark) {
        SettingsScreen(setOf("Codex"), { _, _ -> }, {})
    }
}

@Preview(name = "Miuix CLI management", widthDp = 393, heightDp = 852, showSystemUi = true)
@Composable
internal fun MiuixCliPreview(@PreviewParameter(IconThemeProvider::class) dark: Boolean) {
    val access = remember { SettingsPreviewAccess() }
    NovaCodeTheme(darkTheme = dark) {
        SettingsScreen(setOf("Codex"), { _, _ -> }, {}, initialPage = "profile", cliAccess = access)
    }
}

@Preview(name = "Miuix provider configuration", widthDp = 320, heightDp = 780, showSystemUi = true)
@Composable
internal fun MiuixSwitchPreview(@PreviewParameter(IconThemeProvider::class) dark: Boolean) {
    val access = remember { SettingsPreviewAccess() }
    NovaCodeTheme(darkTheme = dark) {
        SettingsScreen(setOf("Codex"), { _, _ -> }, {}, initialPage = "switch", switchAccess = access)
    }
}
