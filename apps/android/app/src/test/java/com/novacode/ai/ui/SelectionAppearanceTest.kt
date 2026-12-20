package com.novacode.ai.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.novacode.ai.core.design.darkAppColorScheme
import com.novacode.ai.core.design.lightAppColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionAppearanceTest {
    private fun contrastRatio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test fun selectionBackingKeepsActualBodyAndBubbleColorsReadableInBothThemes() {
        var minimum = Double.MAX_VALUE
        for (colors in listOf(lightAppColorScheme(), darkAppColorScheme())) {
            val selection = nativeTextSelectionColors(colors)
            val (bubbleBg, bubbleFg) = userBubbleColors(colors)
            assertEquals(colors.primary, selection.handleColor)
            assertEquals(1f, selection.backgroundColor.alpha)
            assertNotEquals(colors.secondaryContainer, selection.backgroundColor)
            assertNotEquals(bubbleBg, selection.backgroundColor)
            assertNotEquals(colors.surfaceContainerHigh, selection.backgroundColor)
            for (ink in listOf(colors.onSurface, colors.onSecondaryContainer, bubbleFg, colors.onSurfaceVariant)) {
                val contrast = contrastRatio(ink, selection.backgroundColor)
                minimum = minOf(minimum, contrast)
                assertTrue("selected text contrast=$contrast", contrast >= 4.5)
            }
        }
        println("SELECTION_CONTRAST themes=2 minimum=$minimum")
    }
}
