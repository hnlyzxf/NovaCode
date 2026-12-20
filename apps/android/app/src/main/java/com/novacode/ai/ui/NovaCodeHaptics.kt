package com.novacode.ai.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import com.termux.view.NovaCodeHapticsPrefs

internal fun isNovaCodeHapticsEnabled(context: Context): Boolean = NovaCodeHapticsPrefs.isEnabled(context)

internal fun setNovaCodeHapticsEnabled(context: Context, enabled: Boolean) {
    NovaCodeHapticsPrefs.setEnabled(context, enabled)
}

internal class NovaCodeHapticFeedback(private val view: View) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        NovaCodeHapticsPrefs.performIfEnabled(view, resolveConstant(hapticFeedbackType))
    }

    internal companion object {
        @SuppressLint("InlinedApi")
        internal fun resolveConstant(
            hapticFeedbackType: HapticFeedbackType,
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): Int = when (hapticFeedbackType) {
            HapticFeedbackType.LongPress -> HapticFeedbackConstants.LONG_PRESS
            HapticFeedbackType.VirtualKey,
            HapticFeedbackType.KeyboardTap,
            HapticFeedbackType.ToggleOn,
            HapticFeedbackType.ToggleOff -> HapticFeedbackConstants.VIRTUAL_KEY
            HapticFeedbackType.ContextClick -> if (sdkInt >= 23) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.CLOCK_TICK
            HapticFeedbackType.Confirm -> if (sdkInt >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            HapticFeedbackType.Reject -> if (sdkInt >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            HapticFeedbackType.SegmentFrequentTick -> if (sdkInt >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            HapticFeedbackType.SegmentTick -> if (sdkInt >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            HapticFeedbackType.TextHandleMove,
            HapticFeedbackType.GestureThresholdActivate,
            HapticFeedbackType.GestureEnd -> HapticFeedbackConstants.CLOCK_TICK
            else -> HapticFeedbackConstants.CLOCK_TICK
        }
    }
}

internal fun HapticFeedback.tick() = performHapticFeedback(HapticFeedbackType.TextHandleMove)

internal fun HapticFeedback.tap() = performHapticFeedback(HapticFeedbackType.VirtualKey)

internal fun HapticFeedback.longPress() = performHapticFeedback(HapticFeedbackType.LongPress)

internal fun HapticFeedback.sliderStep() = performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)

internal fun HapticFeedback.sliderDetent() = performHapticFeedback(HapticFeedbackType.SegmentTick)

@Composable
internal fun ProvideNovaCodeHaptics(content: @Composable () -> Unit) {
    val current = LocalHapticFeedback.current
    if (current is NovaCodeHapticFeedback) {
        content()
        return
    }
    val view = LocalView.current
    val novacode = remember(view) { NovaCodeHapticFeedback(view) }
    CompositionLocalProvider(LocalHapticFeedback provides novacode, content = content)
}
