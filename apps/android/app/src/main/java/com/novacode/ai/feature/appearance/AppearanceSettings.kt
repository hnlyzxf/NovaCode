package com.novacode.ai.feature.appearance

import com.novacode.ai.ui.*

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import com.novacode.ai.core.preferences.AppearancePreferences
import com.novacode.ai.core.preferences.ThemeMode
import com.novacode.ai.i18n.tr
import com.novacode.ai.core.design.AppTheme
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.RadioButtonPreference

@Composable
internal fun ColumnScope.AppearanceSettingsContent() {
    val context = LocalContext.current
    val mode = AppearancePreferences.observe()
    Column(modifier = Modifier.fillMaxWidth()) {
        SmallTitle(text = tr("主题", "Theme"), insideMargin = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp))
        Card(modifier = Modifier.fillMaxWidth(), cornerRadius = SettingsCardRadius, insideMargin = PaddingValues(0.dp)) {
            ThemeMode.entries.forEach { choice ->
                RadioButtonPreference(
                    title = when (choice) {
                        ThemeMode.System -> tr("跟随系统", "Follow system")
                        ThemeMode.Light -> tr("明亮", "Light")
                        ThemeMode.Dark -> tr("深色", "Dark")
                    },
                    selected = choice == mode,
                    onClick = { AppearancePreferences.setMode(context, choice) },
                    modifier = Modifier.testTag("theme-${choice.name.lowercase()}").semantics { selected = choice == mode },
                )
            }
        }
    }
    SettingsHintText(
        tr("选择立即应用，重启后保持。跟随系统会随设备主题自动切换。", "Applies immediately and persists across restarts. System mode follows the device theme."),
    )
}
