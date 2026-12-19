package tv.prism.playback

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.prism.ui.playback.dolbyBadgePalette

class DolbyBadgePaletteTest {
    @Test fun paletteAdaptsToCoverHue() {
        val crimson = dolbyBadgePalette(Color(0xFFC02838))
        val cobalt = dolbyBadgePalette(Color(0xFF2058B8))
        val emerald = dolbyBadgePalette(Color(0xFF1A8A5A))

        assertNotEquals(crimson.emblem, cobalt.emblem)
        assertNotEquals(cobalt.emblem, emerald.emblem)
        assertNotEquals(crimson.bgTop, cobalt.bgTop)
        assertNotEquals(cobalt.bgTop, emerald.bgTop)
        assertNotEquals(crimson.border, emerald.border)
    }

    @Test fun darkCoverKeepsEmblemAndTextLegible() {
        val dark = dolbyBadgePalette(Color(0xFF0A0A0D))
        assertTrue("Expected lifted emblem luminance, got ${dark.emblem.luminance()}", dark.emblem.luminance() >= 0.42f)
        assertTrue("Expected dark background top, got ${dark.bgTop.luminance()}", dark.bgTop.luminance() < 0.08f)
        assertTrue("Expected dark background bottom, got ${dark.bgBottom.luminance()}", dark.bgBottom.luminance() < 0.08f)
        assertTrue("Expected crisp light text, got ${dark.text.luminance()}", dark.text.luminance() > 0.7f)
    }

    @Test fun brightCoverKeepsBackgroundDarkForContrast() {
        val bright = dolbyBadgePalette(Color(0xFFE8E2D4))
        assertTrue("Expected dark bgTop for white text contrast, got ${bright.bgTop.luminance()}", bright.bgTop.luminance() < 0.25f)
        assertTrue("Expected dark bgBottom for white text contrast, got ${bright.bgBottom.luminance()}", bright.bgBottom.luminance() < 0.15f)
        assertTrue("Expected bright text, got ${bright.text.luminance()}", bright.text.luminance() > 0.7f)
    }
}
