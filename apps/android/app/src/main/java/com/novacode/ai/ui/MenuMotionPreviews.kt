package com.novacode.ai.ui

import androidx.compose.foundation.layout.*
import com.novacode.ai.core.design.AppTheme
import top.yukonga.miuix.kmp.basic.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.novacode.ai.NovaCodeTheme

@Preview(name = "Material action menu", widthDp = 393, heightDp = 852)
@Composable
internal fun MaterialActionMenuPreview() = NovaCodeTheme(darkTheme = false) {
    SessionTypography {
        Surface(Modifier.fillMaxSize(), color = AppTheme.colorScheme.background) {
            AppMenu(true, {}) {
                ActionMenuItem("终端", MenuSymbol.TERMINAL) {}
                ActionMenuItem("浏览器", MenuSymbol.BROWSER) {}
                ActionMenuItem("新建会话", MenuSymbol.NEW_CHAT) {}
            }
        }
    }
}
