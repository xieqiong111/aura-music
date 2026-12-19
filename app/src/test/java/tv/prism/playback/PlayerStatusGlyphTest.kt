package tv.prism.playback

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.prism.ui.playback.playbackStatusGlyph

class PlayerStatusGlyphTest {

    @Test
    fun `status glyph matches current playback state`() {
        assertEquals("play", playbackStatusGlyph(paused = false))
        assertEquals("pause", playbackStatusGlyph(paused = true))
    }
}
