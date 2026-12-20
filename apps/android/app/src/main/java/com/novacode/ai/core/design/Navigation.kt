package com.novacode.ai.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

internal enum class AppDrawerValue { Closed, Open }

@Stable
internal class AppDrawerState(initialValue: AppDrawerValue = AppDrawerValue.Closed) {
    private val progress = Animatable(if (initialValue == AppDrawerValue.Open) 1f else 0f)
    internal var drawerWidthPx by mutableFloatStateOf(0f)

    var currentValue by mutableStateOf(initialValue)
        private set
    var targetValue by mutableStateOf(initialValue)
        private set

    val isOpen: Boolean get() = currentValue == AppDrawerValue.Open
    val isClosed: Boolean get() = currentValue == AppDrawerValue.Closed

    val currentOffset: Float
        get() = if (drawerWidthPx > 0f) -drawerWidthPx * (1f - progress.value) else Float.NaN

    suspend fun open() = animateTo(AppDrawerValue.Open)
    suspend fun close() = animateTo(AppDrawerValue.Closed)

    suspend fun animateTo(
        target: AppDrawerValue,
        anim: AnimationSpec<Float> = tween(durationMillis = 260),
    ) {
        targetValue = target
        val dest = if (target == AppDrawerValue.Open) 1f else 0f
        try {
            progress.animateTo(dest, anim)
            currentValue = target
        } finally {
            currentValue = if (progress.value >= 0.5f) AppDrawerValue.Open else AppDrawerValue.Closed
            targetValue = currentValue
        }
    }

    suspend fun dispatchRawDelta(deltaPx: Float) {
        val width = drawerWidthPx
        if (width <= 0f) return
        val next = (progress.value + deltaPx / width).coerceIn(0f, 1f)
        progress.snapTo(next)
        targetValue = if (next >= 0.5f) AppDrawerValue.Open else AppDrawerValue.Closed
    }

    suspend fun settle(velocityPxPerSec: Float) {
        val open = when {
            velocityPxPerSec > 400f -> true
            velocityPxPerSec < -400f -> false
            else -> progress.value >= 0.5f
        }
        animateTo(if (open) AppDrawerValue.Open else AppDrawerValue.Closed)
    }

    companion object {
        val Saver: Saver<AppDrawerState, AppDrawerValue> = Saver(
            save = { it.currentValue },
            restore = { AppDrawerState(it) },
        )
    }
}

@Composable
internal fun rememberAppDrawerState(initialValue: AppDrawerValue = AppDrawerValue.Closed): AppDrawerState =
    rememberSaveable(saver = AppDrawerState.Saver) { AppDrawerState(initialValue) }

internal val DefaultAppDrawerWidth = 316.dp

@Composable
internal fun AppNavigationDrawer(
    drawerContent: @Composable () -> Unit,
    drawerState: AppDrawerState,
    modifier: Modifier = Modifier,
    gesturesEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val widthPx = with(LocalDensity.current) { DefaultAppDrawerWidth.toPx() }
    drawerState.drawerWidthPx = widthPx

    val dragState = rememberDraggableState { delta ->
        scope.launch { drawerState.dispatchRawDelta(delta) }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (!gesturesEnabled) Modifier
                else Modifier.draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = drawerState.isOpen || gesturesEnabled,
                    onDragStopped = { velocity ->
                        scope.launch { drawerState.settle(velocity) }
                    },
                ),
            ),
    ) {
        val offsetPx = if (drawerState.currentOffset.isFinite()) drawerState.currentOffset else -widthPx
        val contentShift = (widthPx + offsetPx).coerceIn(0f, widthPx)
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = contentShift.roundToInt().toFloat() },
        ) {
            content()
        }
        if (contentShift > 0.5f || drawerState.isOpen || drawerState.targetValue == AppDrawerValue.Open) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .graphicsLayer { translationX = offsetPx.roundToInt().toFloat() },
            ) {
                drawerContent()
            }
        }
    }
}

@Composable
internal fun AppDrawerSheet(
    modifier: Modifier = Modifier,
    drawerShape: Shape = RectangleShape,
    drawerContainerColor: Color = MiuixTheme.colorScheme.surfaceContainer,
    windowInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.width(DefaultAppDrawerWidth).fillMaxHeight(),
        shape = drawerShape,
        color = drawerContainerColor,
    ) {
        Column(Modifier.fillMaxHeight().windowInsetsPadding(windowInsets), content = content)
    }
}
