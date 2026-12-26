package tv.prism.ui

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.prism.ui.widgets.prismColors
import kotlin.math.max
import kotlin.math.min

class ThemePaletteTest {

    private fun contrastRatio(a: Float, b: Float): Float {
        val hi = max(a, b)
        val lo = min(a, b)
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test
    fun glassThemeHasGlassFlagAndHighContrastColors() {
        val glass = prismColors("glass")
        assertTrue(glass.isGlass)
        assertFalse(glass.isLight)
        assertTrue(
            "Expected strong foreground contrast on glass background",
            contrastRatio(glass.foreground.luminance(), glass.background.luminance()) >= 12f,
        )
        assertTrue(
            "Expected strong onAccent contrast on glass accent",
            contrastRatio(glass.onAccent.luminance(), glass.accent.luminance()) >= 8f,
        )
    }

    @Test
    fun existingThemesKeepOriginalFlags() {
        val gold = prismColors("gold")
        val porcelain = prismColors("porcelain")
        val mono = prismColors("mono")
        assertFalse(gold.isGlass)
        assertFalse(gold.isLight)
        assertFalse(porcelain.isGlass)
        assertTrue(porcelain.isLight)
        assertFalse(mono.isGlass)
        assertFalse(mono.isLight)
    }
}
