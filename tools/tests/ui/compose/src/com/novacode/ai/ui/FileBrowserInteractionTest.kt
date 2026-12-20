package com.novacode.ai.ui

import com.novacode.ai.feature.workspace.FileBrowserScreen

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import com.novacode.ai.core.design.AppTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.novacode.ai.runtime.EnvironmentSetting
import com.novacode.ai.runtime.EnvironmentSettingsAccess
import com.novacode.ai.runtime.EnvironmentSettingsState
import com.novacode.ai.session.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class,qualifiers="w393dp-h852dp")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
class FileBrowserInteractionTest {
    @get:Rule val rule=createAndroidComposeRule<ComponentActivity>()
    private class StorageAccess(granted: Boolean) : EnvironmentSettingsAccess {
        var granted = granted
        var openFails = false
        val opened = mutableListOf<EnvironmentSetting>()
        override fun read() = EnvironmentSettingsState(granted, false, false, false, false)
        override fun observe(onChanged: () -> Unit) = AutoCloseable {}
        override fun open(setting: EnvironmentSetting) {
            if (openFails) throw android.content.ActivityNotFoundException()
            opened += setting
        }
    }
    private val entries=listOf(
        FileEntry("src","/workspace/app/src",true),
        FileEntry(".git","/workspace/app/.git",true),
        FileEntry("Main.kt","/workspace/app/Main.kt",false,size=2048),
        FileEntry("README.md","/workspace/app/README.md",false,size=10),
    )

    @Test fun browseModeOpensFilesAndBreadcrumbsJumpToAncestors() {
        val browsed=mutableListOf<String>(); val previewed=mutableListOf<String>()
        val actions=object:CockpitActions by previewActions {
            override fun browseFiles(path:String) {browsed+=path}
            override fun previewFile(path:String) {previewed+=path}
        }
        rule.setContent {AppTheme {FileBrowserScreen(FileBrowser("/workspace/app",entries),actions)}}
        rule.onNodeWithText("文件").assertIsDisplayed()
        rule.onNodeWithText(".git").assertDoesNotExist()
        rule.onNodeWithText("Main.kt").performClick()
        rule.onNodeWithText("src").performClick()
        rule.onNodeWithText("workspace").performClick()
        rule.runOnIdle {
            assertEquals(listOf("/workspace/app/Main.kt"),previewed)
            assertEquals(listOf("/workspace/app/src","/workspace"),browsed)
        }
    }

    @Test fun pickModeSelectsSeveralItemsIncludingFoldersAndReferencesThemTogether() {
        val referenced=mutableListOf<List<String>>(); val previewed=mutableListOf<String>()
        val actions=object:CockpitActions by previewActions {
            override fun referenceFiles(paths:List<String>) {referenced+=paths}
            override fun previewFile(path:String) {previewed+=path}
        }
        rule.setContent {AppTheme {FileBrowserScreen(FileBrowser("/workspace/app",entries,picking=true),actions)}}
        rule.onNodeWithText("引用文件").assertIsDisplayed()
        rule.onNodeWithTag("file-browser-reference").assertIsNotEnabled()
        rule.onNodeWithText("Main.kt").performClick()
        rule.onNodeWithText("README.md").performClick()
        rule.onAllNodes(isToggleable())[0].performClick()
        rule.onNodeWithText("引用 3 项").performClick()
        rule.runOnIdle {
            assertTrue(previewed.isEmpty())
            assertEquals(1,referenced.size)
            assertEquals(setOf("/workspace/app/Main.kt","/workspace/app/README.md","/workspace/app/src"),referenced.single().toSet())
        }
    }

    @Test fun longPressInBrowseModeStartsSelection() {
        val referenced=mutableListOf<List<String>>()
        val actions=object:CockpitActions by previewActions {override fun referenceFiles(paths:List<String>) {referenced+=paths}}
        rule.setContent {AppTheme {FileBrowserScreen(FileBrowser("/workspace/app",entries),actions)}}
        rule.onNodeWithText("Main.kt").performTouchInput {longClick()}
        rule.onNodeWithText("引用 1 项").performClick()
        rule.runOnIdle {assertEquals(listOf(listOf("/workspace/app/Main.kt")),referenced)}
    }

    @Test fun pickDirectoryModeShowsFoldersOnlyAndConfirmsCurrentPath() {
        val browsed = mutableListOf<String>()
        val selectedWorkspaces = mutableListOf<String>()
        val actions = object : CockpitActions by previewActions {
            override fun browseFiles(path: String) { browsed += path }
            override fun selectWorkspace(path: String) { selectedWorkspaces += path }
        }
        rule.setContent { AppTheme { FileBrowserScreen(FileBrowser("/workspace/app", entries, pickingDirectory = true), actions) } }
        rule.onNodeWithText("选择工作区").assertIsDisplayed()
        rule.onNodeWithText("src").assertIsDisplayed()
        rule.onNodeWithText("Main.kt").assertDoesNotExist()
        rule.onNodeWithText("README.md").assertDoesNotExist()
        rule.onNodeWithText("src").performClick()
        rule.onNodeWithTag("file-browser-select-workspace").performClick()
        rule.runOnIdle {
            assertEquals(listOf("/workspace/app/src"), browsed)
            assertEquals(listOf("/workspace/app"), selectedWorkspaces)
        }
    }

    @Test fun phoneStorageShortcutBrowsesOutsideDebianAndSelectsLogicalFolder() {
        val access = StorageAccess(true)
        val selected = mutableListOf<String>()
        var browser by mutableStateOf(FileBrowser("/workspace", emptyList(), pickingDirectory = true))
        val actions = object : CockpitActions by previewActions {
            override fun browseFiles(path: String) {
                browser = FileBrowser(path, if (path == "/storage/emulated/0") listOf(
                    FileEntry("Download", "$path/Download", true),
                    FileEntry("note.txt", "$path/note.txt", false),
                ) else emptyList(), pickingDirectory = true)
            }
            override fun selectWorkspace(path: String) { selected += path }
        }
        rule.setContent { AppTheme { FileBrowserScreen(browser, actions, access) } }
        rule.onNodeWithTag("file-browser-phone-storage").performClick()
        rule.onNodeWithText("Download").performClick()
        rule.onNodeWithText("note.txt").assertDoesNotExist()
        rule.onNodeWithTag("file-browser-select-workspace").performClick()
        rule.runOnIdle {
            assertEquals(listOf("/storage/emulated/0/Download"), selected)
            assertTrue(access.opened.isEmpty())
        }
    }

    @Test fun grantingStorageOnReturnReloadsCurrentEmptyDirectory() {
        val access = StorageAccess(false)
        val browsed = mutableListOf<String>()
        val actions = object : CockpitActions by previewActions {
            override fun browseFiles(path: String) { browsed += path }
        }
        rule.setContent { AppTheme { FileBrowserScreen(
            FileBrowser("/storage/emulated/0", emptyList(), pickingDirectory = true), actions, access,
        ) } }
        rule.onNodeWithTag("file-browser-phone-storage").performClick()
        rule.runOnIdle {
            assertEquals(listOf(EnvironmentSetting.STORAGE), access.opened)
            assertTrue(browsed.isEmpty())
        }
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        access.granted = true
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.runOnIdle { assertEquals(listOf("/storage/emulated/0"), browsed) }
    }

    @Test fun phoneStorageShortcutRefreshesExistingFailedFolder() {
        val access = StorageAccess(true)
        val browsed = mutableListOf<String>()
        val actions = object : CockpitActions by previewActions {
            override fun browseFiles(path: String) { browsed += path }
        }
        rule.setContent { AppTheme { FileBrowserScreen(
            FileBrowser("/storage/emulated/0", emptyList(), error = "Permission denied", pickingDirectory = true), actions, access,
        ) } }
        rule.onNodeWithTag("file-browser-phone-storage").performClick()
        rule.runOnIdle { assertEquals(listOf("/storage/emulated/0"), browsed) }
    }

    @Test fun deniedStorageReturnKeepsWorkspaceAndAllowsBuiltInNavigation() {
        val access = StorageAccess(false)
        val browsed = mutableListOf<String>()
        val actions = object : CockpitActions by previewActions {
            override fun browseFiles(path: String) { browsed += path }
        }
        rule.setContent { AppTheme { FileBrowserScreen(FileBrowser("/root", emptyList(), pickingDirectory = true), actions, access) } }
        rule.onNodeWithTag("file-browser-phone-storage").performClick()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.runOnIdle { assertTrue(browsed.isEmpty()) }
        rule.onNodeWithText("内置工作区").performClick()
        rule.runOnIdle { assertEquals(listOf("/workspace"), browsed) }
    }

    @Test fun missingStorageSettingsShowsRecoveryMessage() {
        val access = StorageAccess(false).apply { openFails = true }
        rule.setContent { AppTheme { FileBrowserScreen(FileBrowser("/workspace", emptyList(), pickingDirectory = true), previewActions, access) } }
        rule.onNodeWithTag("file-browser-phone-storage").performClick()
        rule.onNodeWithText("无法打开权限设置，请在系统设置中为 NovaCode 开启所有文件访问权限。").assertIsDisplayed()
    }
}
