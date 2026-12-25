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

    @Test
    fun `mergeSupplementalTranslation handles 350ms to 550ms cross-source drift while rejecting large mismatch`() {
        val timed = listOf(
            LyricLine(
                timeMs = 10_000L,
                text = "First line",
                words = listOf(LyricWord(10_000L, "First ", 10_500L), LyricWord(10_500L, "line", 11_000L))
            ),
            LyricLine(
                timeMs = 20_000L,
                text = "Second line",
                words = listOf(LyricWord(20_000L, "Second ", 20_500L), LyricWord(20_500L, "line", 21_000L))
            )
        )
        val primary = LyricPayload(
            text = "[00:10.00]First line\n[00:20.00]Second line",
            source = "LRCLIB",
            sourceId = LyricSources.LRCLIB,
            timedLines = timed
        )
        val drifted = LyricPayload(
            text = "[00:10.35]First line\n[00:20.55]Second line",
            translation = "[00:10.35]第一行\n[00:20.55]第二行",
            source = "网易云音乐",
            sourceId = LyricSources.NETEASE
        )
        val merged = LyricSources.mergeSupplementalTranslation(primary, drifted)
        val lines = merged.lines()
        assertEquals(2, lines.size)
        assertEquals("第一行", lines[0].translation)
        assertEquals("第二行", lines[1].translation)
        assertEquals(2, lines[0].words?.size)

        val mismatched = LyricPayload(
            text = "[00:15.00]Other song",
            translation = "[00:15.00]完全不匹配的译文",
            source = "网易云音乐",
            sourceId = LyricSources.NETEASE
        )
        val rejected = LyricSources.mergeSupplementalTranslation(primary, mismatched)
        assertSame(primary, rejected)
    }

    @Test
    fun `extracts inline bracketed and bilingual translations below lyric line`() {
        val bracketed = Lyrics.parse("[00:10.00]そうやって決めたのに [明明都已就此下定决心]").single()
        assertEquals("そうやって決めたのに", bracketed.text)
        assertEquals("明明都已就此下定决心", bracketed.translation)
        assertEquals(listOf("明明都已就此下定决心"), bracketed.supportingLines)

        val fullBracket = Lyrics.parse("[00:12.00]君と歩く夜【与你同行的夜晚】").single()
        assertEquals("君と歩く夜", fullBracket.text)
        assertEquals("与你同行的夜晚", fullBracket.translation)

        val paren = Lyrics.parse("[00:14.00]Starlight in the sky（星空之光）").single()
        assertEquals("Starlight in the sky", paren.text)
        assertEquals("星空之光", paren.translation)

        val slash = Lyrics.parse("[00:16.00]夜空に咲く花 / 绽放于夜空的花").single()
        assertEquals("夜空に咲く花", slash.text)
        assertEquals("绽放于夜空的花", slash.translation)

        // Non-translation brackets & credits stay untouched
        assertEquals("[Chorus]", Lyrics.parse("[00:18.00]La la la [Chorus]").single().text.takeLast(8))
        assertEquals("君が「好き」と言った", Lyrics.parse("[00:20.00]君が「好き」と言った").single().text)
        assertEquals("Yeah (oh yeah)", Lyrics.parse("[00:22.00]Yeah (oh yeah)").single().text)
        assertEquals("かぐや (cv.夏吉ゆうこ)", Lyrics.parse("[00:24.00]かぐや (cv.夏吉ゆうこ)").single().text)

        // Word-level timing trims trailing translation tokens
        val timed = LyricLine(
            timeMs = 10_000L,
            text = "Hello world [你好世界]",
            words = listOf(
                LyricWord(10_000L, "Hello ", 10_500L),
                LyricWord(10_500L, "world ", 11_000L),
                LyricWord(11_000L, "[你好世界]", 12_000L),
            ),
        )
        val trimmed = Lyrics.extractInlineTranslation(timed)
        assertEquals("Hello world", trimmed.text)
        assertEquals("你好世界", trimmed.translation)
        assertEquals(2, trimmed.words?.size)

        // timedLines payload path also extracts inline translation
        val payload = LyricPayload(
            text = "",
            source = "LRCLIB",
            sourceId = LyricSources.LRCLIB,
            timedLines = listOf(timed),
        )
        assertEquals("你好世界", payload.lines().single().translation)

        // Wrapped bracket translation in additionalLines is unwrapped cleanly
        val wrapped = LyricLine(
            timeMs = 10_000L,
            text = "そうやって決めたのに",
            additionalLines = listOf("[明明都已就此下定决心]"),
        )
        assertEquals(listOf("明明都已就此下定决心"), Lyrics.extractInlineTranslation(wrapped).supportingLines)
    }

    @Test
    fun `translation button feedback messages cover all states`() {
        assertEquals(
            "翻译歌词 · 已关闭",
            tv.prism.ui.playback.translationFeedbackMessage(enabled = false, hasSubLyrics = true, translating = false, neteaseEnabled = true),
        )
        assertEquals(
            "翻译歌词 · 已开启",
            tv.prism.ui.playback.translationFeedbackMessage(enabled = true, hasSubLyrics = true, translating = false, neteaseEnabled = false),
        )
        assertEquals(
            "翻译歌词 · 已开启，正在匹配译文…",
            tv.prism.ui.playback.translationFeedbackMessage(enabled = true, hasSubLyrics = false, translating = true, neteaseEnabled = true),
        )
        assertTrue(
            tv.prism.ui.playback.translationFeedbackMessage(enabled = true, hasSubLyrics = false, translating = false, neteaseEnabled = false)
                .contains("网易云补译"),
        )
        assertEquals(
            "翻译歌词 · 已开启（当前曲目暂无可用译文）",
            tv.prism.ui.playback.translationFeedbackMessage(enabled = true, hasSubLyrics = false, translating = false, neteaseEnabled = true),
        )
        assertEquals("翻译歌词 · 已匹配并显示译文", tv.prism.ui.playback.translationFinishMessage(hasSubLyrics = true))
        assertEquals("翻译歌词 · 未找到该曲目的译文", tv.prism.ui.playback.translationFinishMessage(hasSubLyrics = false))
    }
}
