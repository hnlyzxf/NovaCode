package com.novacode.ai.ui

import com.novacode.ai.i18n.tr

import androidx.compose.foundation.layout.*
import com.novacode.ai.core.design.CircularProgressIndicator
import top.yukonga.miuix.kmp.theme.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.novacode.ai.session.CockpitActions
import com.novacode.ai.session.MediaResource

@Composable
internal fun MediaSaveButton(
    resource: MediaResource?,
    actions: CockpitActions?,
    onFeedback: (String) -> Unit,
) = key(resource) { MediaSaveButtonContent(resource, actions, onFeedback) }

@Composable
private fun MediaSaveButtonContent(resource: MediaResource?, actions: CockpitActions?, onFeedback: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var saving by remember(resource) { mutableStateOf(false) }
    var saved by remember(resource) { mutableStateOf(false) }
    val interactive = LocalSessionInteractive.current
    val saveElastic = rememberElasticPress()
    AppPanel(
        Modifier.size(FloatingChromeSize)
            .appClickable(enabled = resource != null && actions != null && interactive && !saving && !saved,
                press = saveElastic, onClick = {
                    if (!saving && !saved && resource != null && actions != null) {
                        saving = true
                        scope.launch {
                            try {
                                actions.saveMedia(resource)
                                saved = true
                                onFeedback(tr("已保存", "Saved"))
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (failure: Exception) { onFeedback(failure.message?.take(120)?.ifBlank { null } ?: tr("无法保存", "Failed to save")) }
                            finally { saving = false }
                        }
                    }
                })
            .semantics {
                contentDescription = tr("保存原文件", "Save original file")
                stateDescription = when { saving -> tr("正在保存", "Saving"); saved -> tr("已保存", "Saved"); else -> "" }
            },
        cornerRadius = FloatingChromeRadius,
        press = saveElastic,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.glyphPulse(saving to saved), contentAlignment = Alignment.Center) {
                if (saving) CircularProgressIndicator(strokeWidth = 2.dp, size = 20.dp)
                else CompositionLocalProvider(LocalContentColor provides LocalContentColor.current.copy(alpha = if (resource == null || actions == null) .38f else 1f)) {
                    MenuIcon(if (saved) MenuSymbol.CHECK else MenuSymbol.DOWNLOAD, size = 20.dp)
                }
            }
        }
    }
}
