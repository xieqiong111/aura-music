package tv.prism.ui.playback

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BackdropRenderTest {

    @Test
    fun backdropCacheKeyTracksPaletteLightModeAndQuantizedCenter() {
        val paletteA = CoverBackdropPalette(
            c1 = Color(0xFF112233),
            c2 = Color(0xFF223344),
            c3 = Color(0xFF334455),
            c4 = Color(0xFF445566),
        )
        val paletteB = paletteA.copy(c1 = Color(0xFF552233))

        val base = backdropMeshCacheKey(paletteA, 0.25f, 0.50f, isLight = false)
        assertEquals(base, backdropMeshCacheKey(paletteA, 0.254f, 0.496f, isLight = false))
        assertNotEquals(base, backdropMeshCacheKey(paletteB, 0.25f, 0.50f, isLight = false))
        assertNotEquals(base, backdropMeshCacheKey(paletteA, 0.25f, 0.50f, isLight = true))
        assertNotEquals(base, backdropMeshCacheKey(paletteA, 0.30f, 0.50f, isLight = false))
    }

    @Test
    fun lyricTopFadeBucketClampsAndQuantizesMonotonically() {
        assertEquals(0, lyricTopFadeBucket(0f, 0.12f, 8))
        assertEquals(0, lyricTopFadeBucket(-0.05f, 0.12f, 8))
        assertEquals(4, lyricTopFadeBucket(0.06f, 0.12f, 8))
        assertEquals(8, lyricTopFadeBucket(0.12f, 0.12f, 8))
        assertEquals(8, lyricTopFadeBucket(0.50f, 0.12f, 8))
        assertEquals(0, lyricTopFadeBucket(0.05f, 0f, 8))
    }
}
