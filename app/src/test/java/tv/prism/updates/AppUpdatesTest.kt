package tv.prism.updates

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.prism.BuildConfig

class AppUpdatesTest {
    @Test
    fun defaultsPointToIndependentAuraRepositoryAndApk() {
        assertEquals("xieqiong111/aura-music", BuildConfig.UPDATE_REPOSITORY)
        assertTrue(BuildConfig.AURA_UPDATE_FEED_CONFIGURED)
        assertEquals("Aura-Music.apk", AppUpdates.APK_NAME)
    }

    @Test
    fun parseAcceptsAuraMusicApkAndRejectsLegacyOrUntrustedAsset() {
        val digest = "a".repeat(64)
        val valid = JSONObject()
            .put("tag_name", "v0.13.1")
            .put("draft", false)
            .put("prerelease", false)
            .put("html_url", "https://github.com/xieqiong111/aura-music/releases/tag/v0.13.1")
            .put("body", "Aura Music update")
            .put(
                "assets",
                JSONArray().put(
                    JSONObject()
                        .put("name", "Aura-Music.apk")
                        .put("state", "uploaded")
                        .put("size", 1024L)
                        .put("digest", "sha256:$digest")
                        .put("browser_download_url", "https://github.com/xieqiong111/aura-music/releases/download/v0.13.1/Aura-Music.apk"),
                ),
            )
        val release = AppUpdates.parseRelease(valid, "GitHub", "xieqiong111/aura-music")
        assertEquals("v0.13.1", release.tag)
        assertEquals(digest, release.sha256)

        val legacy = JSONObject(valid.toString()).apply {
            getJSONArray("assets").getJSONObject(0).put("name", "PrismAura.apk")
        }
        assertTrue(runCatching { AppUpdates.parseRelease(legacy, "GitHub", "xieqiong111/aura-music") }.isFailure)

        val foreign = JSONObject(valid.toString()).apply {
            getJSONArray("assets").getJSONObject(0)
                .put("browser_download_url", "https://github.com/shellvon/prismaura-tv/releases/download/v0.13.1/Aura-Music.apk")
        }
        assertTrue(runCatching { AppUpdates.parseRelease(foreign, "GitHub", "xieqiong111/aura-music") }.isFailure)
        assertTrue(runCatching { AppUpdates.parseRelease(foreign, "GitHub 代理", "xieqiong111/aura-music") }.isFailure)

        val proxied = AppUpdates.parseRelease(valid, "GitHub 代理", "xieqiong111/aura-music")
        assertEquals("v0.13.1", proxied.tag)
        assertEquals("GitHub 代理", proxied.source)

        val versionedBodyHash = JSONObject()
            .put("tag_name", "v0.13.2")
            .put("draft", false)
            .put("prerelease", false)
            .put("html_url", "https://github.com/xieqiong111/aura-music/releases/tag/v0.13.2")
            .put("body", "Release notes\n$digest  Aura-Music-v0.13.2.apk\n")
            .put(
                "assets",
                JSONArray().put(
                    JSONObject()
                        .put("name", "Aura-Music-v0.13.2.apk")
                        .put("state", "uploaded")
                        .put("size", 2048L)
                        .put("browser_download_url", "https://github.com/xieqiong111/aura-music/releases/download/v0.13.2/Aura-Music-v0.13.2.apk"),
                ),
            )
        val parsedFallback = AppUpdates.parseRelease(versionedBodyHash, "GitHub", "xieqiong111/aura-music")
        assertEquals("v0.13.2", parsedFallback.tag)
        assertEquals(digest, parsedFallback.sha256)
    }
}
