package tv.prism.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricTranslationTest {

    @Test
    fun `parses bilingual aligned LRC translation and supporting lines`() {
        val original = """
            [00:10.00]Hello world
            [00:15.00]Good night
        """.trimIndent()
        val translation = """
            [00:10.05]你好世界
            [00:15.00]晚安
        """.trimIndent()

        val lines = Lyrics.parse(original, translation)
        assertEquals(2, lines.size)
        assertEquals("Hello world", lines[0].text)
        assertEquals("你好世界", lines[0].translation)
        assertEquals(listOf("你好世界"), lines[0].supportingLines)
        assertEquals("晚安", lines[1].translation)
    }

    @Test
    fun `mergeSupplementalTranslation adds translation while preserving word-level timing and skipping existing translation`() {
        val timed = listOf(
            LyricLine(
                timeMs = 10_000L,
                text = "Hello",
                translation = null,
                words = listOf(LyricWord(10_000L, "Hel", 10_500L), LyricWord(10_500L, "lo", 11_000L))
            )
        )
        val primaryNoTrans = LyricPayload(
            text = "[00:10.00]Hello",
            source = "LRCLIB",
            sourceId = LyricSources.LRCLIB,
            timedLines = timed
        )
        val neteaseWithTrans = LyricPayload(
            text = "[00:10.00]Hello",
            translation = "[00:10.02]你好",
            romanization = "[00:10.02]ni hao",
            source = "网易云音乐",
            sourceId = LyricSources.NETEASE
        )

        val merged = LyricSources.mergeSupplementalTranslation(primaryNoTrans, neteaseWithTrans)
        val mergedLines = merged.lines()
        assertEquals("你好", mergedLines.single().translation)
        assertEquals("ni hao", mergedLines.single().romanization)
        assertEquals(2, mergedLines.single().words?.size)

        // Existing primary translation must never be clobbered
        val primaryWithTrans = LyricPayload(
            text = "[00:10.00]Hello",
            translation = "[00:10.00]原生译文",
            source = "飞牛音乐",
            sourceId = LyricSources.PLUGIN
        )
        val untouched = LyricSources.mergeSupplementalTranslation(primaryWithTrans, neteaseWithTrans)
        assertSame(primaryWithTrans, untouched)
        assertTrue(untouched.lines().single().translation == "原生译文")
    }
}
