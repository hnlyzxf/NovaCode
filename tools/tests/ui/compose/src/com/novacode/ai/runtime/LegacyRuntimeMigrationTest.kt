package com.novacode.ai.runtime

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LegacyRuntimeMigrationTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun guestFile(path: String, text: String): File = File(LinuxEnvironment.root(context), path).apply {
        parentFile!!.mkdirs()
        writeText(text)
    }

    @Test fun shellMigrationPreservesCustomUnicodeSettingsAndCanRunTwice() {
        val custom = "# 用户配置\nexport EDITOR=vim\n"
        val legacy = "# BEGIN LUMA SHELL TOOLS\n[[ ! -r /opt/luma/shell/init.sh ]] || source /opt/luma/shell/init.sh\n# END LUMA SHELL TOOLS\n"
        val bashrc = guestFile("root/.bashrc", custom + legacy + "alias ll='ls -la'\n")
        guestFile("etc/profile.d/luma.sh", "export LUMA_NATIVE_SOCKET=old\nsource /opt/luma/shell/init.sh\n")
        LegacyRuntimeMigration.shell(context)
        LegacyRuntimeMigration.shell(context)
        assertEquals(custom + "alias ll='ls -la'\n", bashrc.readText())
        assertFalse(File(LinuxEnvironment.root(context), "etc/profile.d/luma.sh").exists())
    }

    @Test fun shellMigrationKeepsAnUnmanagedProfileAndWorksWithoutAnOldBashrc() {
        val profile = guestFile("etc/profile.d/luma.sh", "export USER_CUSTOM_SETTING=keep\n")
        LegacyRuntimeMigration.shell(context)
        assertEquals("export USER_CUSTOM_SETTING=keep\n", profile.readText())
    }

    @Test fun readinessMigrationKeepsExistingInstallationReady() {
        val marker = guestFile(".luma-ready", "installed")
        LegacyRuntimeMigration.readyMarker(context)
        LegacyRuntimeMigration.readyMarker(context)
        assertFalse(marker.exists())
        assertEquals("installed", File(LinuxEnvironment.root(context), ".novacode-ready").readText())
        assertTrue(LinuxEnvironment.ready(context))
    }
}
