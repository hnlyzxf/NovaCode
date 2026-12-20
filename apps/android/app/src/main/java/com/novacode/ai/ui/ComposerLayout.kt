package com.novacode.ai.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt

@Composable
internal fun rememberComposerImeVisible(): Boolean {
    val insets = WindowInsets.ime
    val density = LocalDensity.current
    val visible by remember(insets, density) {
        derivedStateOf { insets.getBottom(density) > 0 }
    }
    return visible
}

// Read the animation in measurement so each frame does not recompose the conversation.
internal fun Modifier.composerAnimatedWidth(width: State<Float>): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    } else {
        val w = (constraints.maxWidth * width.value.coerceIn(0.88f, 1f))
            .roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth)
        val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = 0))
        layout(w, placeable.height) { placeable.placeRelative(0, 0) }
    }
}
