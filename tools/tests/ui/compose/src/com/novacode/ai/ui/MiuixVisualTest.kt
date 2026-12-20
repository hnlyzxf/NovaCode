package com.novacode.ai.ui

import com.novacode.ai.feature.settings.SettingsScreen
import com.novacode.ai.feature.workspace.FileBrowserScreen

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.novacode.ai.NovaCodeTheme
import com.novacode.ai.runtime.SwitchConfigurationAccess
import com.novacode.ai.session.*
import java.io.File
import org.json.JSONObject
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
class MiuixVisualTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private class Access : SwitchConfigurationAccess {
        override suspend fun call(path: String, body: JSONObject?): JSONObject = if (path == "/switch/clis") JSONObject("""{
            "busy":false,"jobs":[],"clis":[{"id":"codex","name":"Codex","managed":false,"installed":false,"version":"","source":"npm · @openai/codex"}]
        }""") else JSONObject("""{
            "providers":[{"id":"example","name":"Example Claude","cli":"claude","model":"example","baseUrl":"https://example.test","hasApiKey":true}],"active":{},"resources":[],"backups":[],"presets":[]
        }""")
    }
    private fun render(dark: Boolean) {
        var page by mutableStateOf("main")
        val access = Access()
        rule.setContent { NovaCodeTheme(darkTheme = dark) {
            key(page) {
                when (page) {
                    "conversation" -> CockpitScreen(CockpitState(selected = sampleView()), previewActions)
                    "files" -> FileBrowserScreen(FileBrowser("/workspace", listOf(
                        FileEntry("project", "/workspace/project", true), FileEntry("README.md", "/workspace/README.md", false, 1200)
                    ), pickingDirectory = true), previewActions)
                    else -> SettingsScreen(setOf("Codex"), { _, _ -> }, {}, initialPage = page, cliAccess = access, switchAccess = access)
                }
            }
        } }
        val output = File(System.getProperty("novacode.visualOutput", "build/miuix-visuals"))
        output.mkdirs()
        fun capture(name: String) {
            rule.waitForIdle()
            val root = if (name == "provider-editor") rule.onNode(isDialog()) else rule.onAllNodes(isRoot()).onLast()
            val bitmap = root.captureToImage().asAndroidBitmap()
            File(output, "$name-${if (dark) "dark" else "light"}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        for (next in listOf("main", "appearance", "profile", "switch", "files", "conversation")) {
            rule.runOnIdle { page = next }
            capture(next)
            if (next == "switch") {
                rule.onNodeWithText("编辑").performScrollTo().performClick()
                capture("provider-editor")
                rule.onNodeWithText("取消").performClick()
            }
        }
    }
    @Test fun lightNarrowScreens() = render(false)
    @Test fun darkNarrowScreens() = render(true)
}
