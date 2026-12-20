package tv.prism.ui.playback

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.prism.ui.widgets.extractQuadrantPalette

class CoverBackdropPaletteTest {
    @Test
    fun extractsFourQuadrantsInExpectedOrder() {
        val w = 4
        val h = 4
        val tl = 0xFFFF0000.toInt()
        val tr = 0xFF00FF00.toInt()
        val bl = 0xFF0000FF.toInt()
        val br = 0xFFFFFF00.toInt()
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            when {
                y < 2 && x < 2 -> tl
                y >= 2 && x < 2 -> bl
                y >= 2 && x >= 2 -> br
                else -> tr
            }
        }
        val quad = extractQuadrantPalette(pixels, w, h)
        assertEquals(listOf(tl, bl, br, tr), quad)
    }

    @Test
    fun darkBackdropClampsBrightCoverLuminanceForContrast() {
        val whiteStops = List(4) { 0xFFFFFFFF.toInt() }
        val palette = deriveCoverBackdropPalette(
            stops = whiteStops,
            fallbackAccent = Color(0xFFE2C383),
            background = Color(0xFF0C0B09),
            isLight = false,
        )
        assertTrue(palette.c1.luminance() < 0.35f)
        assertTrue(palette.c2.luminance() < 0.25f)
        assertTrue(palette.c3.luminance() < 0.20f)
        assertTrue(palette.c4.luminance() < 0.35f)
    }

    @Test
    fun lightBackdropBlendsSoftlyTowardPorcelainBackground() {
        val vividBlue = List(4) { 0xFF0044FF.toInt() }
        val bg = Color(0xFFF6F2EA)
        val palette = deriveCoverBackdropPalette(
            stops = vividBlue,
            fallbackAccent = Color(0xFF8C6B32),
            background = bg,
            isLight = true,
        )
        assertTrue(palette.c1.luminance() > 0.40f)
        assertTrue(palette.c3.luminance() > 0.50f)
    }

    @Test
    fun zoomImmersionScalesLyricSizesLargerThanNormalImmersion() {
        val normal = lyricSizes("标准", immersion = true, zoomed = false)
        val zoomed = lyricSizes("标准", immersion = true, zoomed = true)
        assertTrue(zoomed.text > normal.text)
        assertTrue(zoomed.line > normal.line)
        assertTrue(zoomed.support > normal.support)
    }
}
