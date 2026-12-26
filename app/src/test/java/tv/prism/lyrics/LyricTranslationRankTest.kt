package tv.prism.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricTranslationRankTest {
    @Test
    fun prefersTranslatedCandidateWhenTranslationEnabled() {
        val plain = LyricPayload(
            text = "[00:01.00]Hello world",
            source = "LRCLIB",
            score = 80,
            sourceId = LyricSources.LRCLIB,
        )
        val translated = LyricPayload(
            text = "[00:01.00]Hello world",
            translation = "[00:01.00]你好世界",
            source = "网易云音乐",
            score = 60,
            sourceId = LyricSources.NETEASE,
        )
        val results = listOf(LyricLookup.Found(plain), LyricLookup.Found(translated))

        val withPref = LyricSources.pickBestExternal(results, preferTranslation = true) as LyricLookup.Found
        assertEquals(LyricSources.NETEASE, withPref.payload.sourceId)

        val withoutPref = LyricSources.pickBestExternal(results, preferTranslation = false) as LyricLookup.Found
        assertEquals(LyricSources.LRCLIB, withoutPref.payload.sourceId)
    }

    @Test
    fun fallsBackToFailedOrMissingWhenNoHits() {
        assertTrue(LyricSources.pickBestExternal(listOf(LyricLookup.Missing, LyricLookup.Failed), true) is LyricLookup.Failed)
        assertTrue(LyricSources.pickBestExternal(listOf(LyricLookup.Missing), true) is LyricLookup.Missing)
    }
}
