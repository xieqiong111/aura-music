package tv.prism.playback

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.prism.ui.playback.playbackStatusGlyph

class PlayerStatusGlyphTest {

    @Test
    fun `status glyph matches current playback action`() {
        assertEquals("pause", playbackStatusGlyph(paused = false))
        assertEquals("play", playbackStatusGlyph(paused = true))
    }
}
