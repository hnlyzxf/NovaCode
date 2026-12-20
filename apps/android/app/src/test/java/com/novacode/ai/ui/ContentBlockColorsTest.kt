package com.novacode.ai.ui

import androidx.compose.ui.graphics.luminance
import com.novacode.ai.core.design.darkAppColorScheme
import com.novacode.ai.core.design.lightAppColorScheme
import com.novacode.ai.session.MediaResource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentBlockColorsTest {
    @Test fun contentBlockColorsDeriveDistinctOpaqueMiuixSurfaceTiersInBothThemes() {
        val schemes = listOf(lightAppColorScheme(), darkAppColorScheme())
        for (scheme in schemes) {
            val palette = contentBlockColors(scheme)
            for (color in listOf(palette.surface, palette.header, palette.selected, palette.tab)) {
                assertEquals(1f, color.alpha, 0f)
            }
            assertEquals(scheme.surfaceContainerLow, palette.surface)
            assertEquals(scheme.surfaceContainer, palette.header)
            assertNotEquals(scheme.background, palette.surface)
            assertNotEquals(palette.surface, palette.header)
            assertNotEquals(palette.selected, palette.tab)
        }
    }

    @Test fun processCardAndUserBubbleSurfacesFollowMonotonicHierarchyAcrossThemes() {
        val schemes = listOf(lightAppColorScheme(), darkAppColorScheme())
        for (scheme in schemes) {
            val dark = codePaletteDark(scheme)
            val card = processCardColors(scheme)
            val (bubbleBg, bubbleFg) = userBubbleColors(scheme)
            assertEquals(scheme.secondaryContainer, bubbleBg)
            assertEquals(scheme.onSecondaryContainer, bubbleFg)
            for (color in listOf(card.bandSurface, card.inputSurface, card.outputSurface, card.codeSurface, card.footerSurface)) {
                assertEquals(1f, color.alpha, 0f)
            }
            assertEquals(scheme.surfaceContainerLow, card.bandSurface)
            assertEquals(scheme.surfaceContainerLowest, card.inputSurface)
            assertEquals(scheme.surfaceContainerLowest, card.footerSurface)
            if (dark) {
                assertEquals(scheme.surfaceContainerHigh, card.outputSurface)
                assertEquals(scheme.surfaceContainerHigh, card.codeSurface)
                assertTrue(scheme.background.luminance() < card.bandSurface.luminance())
                assertTrue(card.bandSurface.luminance() < card.outputSurface.luminance())
                assertTrue(card.bandSurface.luminance() < card.codeSurface.luminance())
                assertTrue(card.inputSurface.luminance() < card.bandSurface.luminance())
                assertTrue(card.footerSurface.luminance() < card.bandSurface.luminance())
            } else {
                assertEquals(scheme.surfaceContainer, card.outputSurface)
                assertEquals(scheme.surfaceContainer, card.codeSurface)
                assertTrue(scheme.background.luminance() > card.bandSurface.luminance())
                assertTrue(card.bandSurface.luminance() > card.outputSurface.luminance())
                assertTrue(card.bandSurface.luminance() > card.codeSurface.luminance())
                assertTrue(card.inputSurface.luminance() > card.bandSurface.luminance())
                assertTrue(card.footerSurface.luminance() > card.bandSurface.luminance())
            }
            assertNotEquals(scheme.background, card.bandSurface)
            assertNotEquals(scheme.background, card.outputSurface)
            assertNotEquals(scheme.surface, card.outputSurface)
            assertNotEquals(scheme.background, card.codeSurface)
            assertNotEquals(scheme.surface, card.codeSurface)
            assertNotEquals(card.bandSurface, card.inputSurface)
            assertNotEquals(card.bandSurface, card.footerSurface)
            assertNotEquals(card.bandSurface, card.outputSurface)
            assertNotEquals(card.bandSurface, card.codeSurface)
            assertNotEquals(card.inputSurface, card.outputSurface)
            assertNotEquals(card.footerSurface, card.outputSurface)
            assertNotEquals(card.footerSurface, card.codeSurface)
            assertNotEquals(bubbleBg, scheme.background)
            assertNotEquals(bubbleBg, card.bandSurface)
            assertNotEquals(bubbleBg, card.inputSurface)
            assertNotEquals(bubbleBg, card.footerSurface)
            assertNotEquals(bubbleBg, card.outputSurface)
            assertNotEquals(bubbleBg, card.codeSurface)
            assertTrue(card.bandBorder.alpha in 0.4f..0.9f)
            assertTrue(card.border.alpha in 0.5f..0.9f)
        }
    }

    @Test fun pathMediaFileSymbolMatchesConversationFileCardHelperAcrossTypes() {
        val cases = listOf(
            Triple("/project/README.md", "README.md", MenuSymbol.ARTICLE),
            Triple("/project/Main.kt", "Main.kt", MenuSymbol.CODE),
            Triple("/project/App.java", "App.java", MenuSymbol.CODE),
            Triple("/project/config.json", "config.json", MenuSymbol.DATA),
            Triple("/project/spec.pdf", "spec.pdf", MenuSymbol.PDF),
            Triple("/project/icon.png", "icon.png", MenuSymbol.IMAGE),
            Triple("/project/demo.mp4", "demo.mp4", MenuSymbol.VIDEO),
            Triple("/project/bundle.zip", "bundle.zip", MenuSymbol.ARCHIVE),
            Triple("/project/run.sh", "run.sh", MenuSymbol.TERMINAL),
            Triple("/project/notes.txt", "notes.txt", MenuSymbol.TEXT),
            Triple("/project/blob.bin", "blob.bin", MenuSymbol.FILE),
        )
        for ((path, name, expected) in cases) {
            assertEquals(expected, mediaFileSymbol(path, name))
            assertEquals(mediaFileSymbol(MediaResource(source = path, name = name)), mediaFileSymbol(path, name))
        }
    }
}
