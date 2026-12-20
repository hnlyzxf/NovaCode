package com.novacode.ai.ui

import com.novacode.ai.i18n.tr

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import com.novacode.ai.core.design.AppTheme
import com.novacode.ai.core.design.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.IconButton
import com.novacode.ai.core.design.AppColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.novacode.ai.session.CockpitActions
import com.novacode.ai.session.ConversationItem

internal fun userBubbleColors(colors: AppColorScheme): Pair<Color, Color> =
    colors.secondaryContainer to colors.onSecondaryContainer

@Composable
internal fun UserMessageBubble(item: ConversationItem, actions: CockpitActions) {
    val colors = AppTheme.colorScheme
    val (bubbleBg, bubbleFg) = userBubbleColors(colors)
    Column(
        Modifier.fillMaxWidth().testTag("user-message:${item.id}"),
        horizontalAlignment = Alignment.End,
    ) {
        val media = messageMedia(item)
        var mediaVisible by remember(item.id, media) { mutableStateOf(media.isNotEmpty()) }
        if (media.isNotEmpty()) {
            MessageMedia(media, user = true, onVisibilityChanged = { visible -> mediaVisible = visible })
            if (mediaVisible && item.text.isNotEmpty()) Spacer(Modifier.height(8.dp))
        }
        if (item.text.isNotEmpty()) Surface(
            shape = NovaCodeCardShape(18.dp),
            color = bubbleBg,
            modifier = Modifier.widthIn(max = 316.dp).testTag("user-bubble:${item.id}"),
        ) {
            NovaCodeSelectionContainer {
                Text(item.text, Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    style = AppTheme.typography.bodyLarge, color = bubbleFg)
            }
        }
        UserDeliveryCaption(item, actions)
    }
}

@Composable
private fun UserDeliveryCaption(item: ConversationItem, actions: CockpitActions) {
    val recoverable = item.delivery == "rejected" || item.canRecover
    val caption = when (item.delivery) {
        "pending", "unknown" -> tr("发送中", "Sending")
        "rejected" -> tr("未发送", "Not sent")
        else -> null
    }
    var retainedDelivery by remember(item.id) { mutableStateOf(item.delivery) }
    var retainedRecoverable by remember(item.id) { mutableStateOf(recoverable) }
    SideEffect {
        if (caption != null) {
            retainedDelivery = item.delivery
            retainedRecoverable = recoverable
        }
    }
    AnimatedVisibility(
        visible = caption != null,
        enter = collapsibleEnter(),
        exit = collapsibleExit(),
    ) {
        val effectiveText = caption ?: if (retainedDelivery == "rejected") tr("未发送", "Not sent") else tr("发送中", "Sending")
        val isSending = effectiveText == "发送中" || effectiveText == "Sending"
        Row(
            Modifier.widthIn(max = 316.dp).padding(top = 4.dp, start = 8.dp, end = 8.dp)
                .testTag("user-delivery:${item.id}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSending) {
                CircularProgressIndicator(
                    strokeWidth = 1.6.dp,
                    size = 11.dp,
                    color = AppTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                effectiveText,
                color = AppTheme.colorScheme.onSurfaceVariant,
                style = AppTheme.typography.labelSmall,
            )
            if (retainedDelivery == "rejected" || retainedRecoverable) {
                IconButton(
                    onClick = { actions.recoverSubmission(item.id) },
                    enabled = recoverable,
                    modifier = Modifier.size(32.dp).semantics { contentDescription = tr("编辑未发送消息", "Edit unsent message") },
                ) {
                    MenuIcon(MenuSymbol.EDIT, size = 14.dp)
                }
            }
        }
    }
}
