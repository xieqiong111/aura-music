package music.aura.remote

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteUpdaterTest {
    @Test
    fun comparesSemVerCorrectly() {
        assertTrue(RemoteUpdater.compareSemVer("v1.4.0", "0.13.5")!! > 0)
        assertEquals(0, RemoteUpdater.compareSemVer("1.4.0", "v1.4.0"))
        assertTrue(RemoteUpdater.compareSemVer("v0.13.5", "1.4.0")!! < 0)
        assertNull(RemoteUpdater.compareSemVer("1.4", "1.4.0"))
    }

    @Test
    fun parsesOnlyAuraRemoteAssetAndRewritesWithHttpsProxy() {
        val sha = "a".repeat(64)
        val root = JSONObject()
            .put("tag_name", "v1.4.0")
            .put("body", "更新说明")
            .put("html_url", "https://github.com/xieqiong111/aura-music/releases/tag/v1.4.0")
            .put(
                "assets",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("name", "Aura-Music.apk")
                            .put("browser_download_url", "https://github.com/xieqiong111/aura-music/releases/download/v1.4.0/Aura-Music.apk")
                            .put("size", 20_000_000),
                    )
                    .put(
                        JSONObject()
                            .put("name", "Aura-Remote.apk")
                            .put("browser_download_url", "https://github.com/xieqiong111/aura-music/releases/download/v1.4.0/Aura-Remote.apk")
                            .put("size", 5_000_000)
                            .put("digest", "sha256:$sha"),
                    ),
            )

        val direct = RemoteUpdater.parseReleaseJson(root, "GitHub", "")
        assertNotNull(direct)
        assertEquals("v1.4.0", direct!!.tag)
        assertEquals(5_000_000L, direct.size)
        assertEquals(sha, direct.sha256)
        assertTrue(direct.downloadUrl.endsWith("/Aura-Remote.apk"))

        val proxied = RemoteUpdater.parseReleaseJson(root, "GitHub (反代)", "https://gh-proxy.com")
        assertNotNull(proxied)
        assertEquals(
            "https://gh-proxy.com/https://github.com/xieqiong111/aura-music/releases/download/v1.4.0/Aura-Remote.apk",
            proxied!!.downloadUrl,
        )
        assertTrue(RemoteUpdater.isTrustedDownloadUrl(proxied.downloadUrl, "https://gh-proxy.com"))
        assertFalse(RemoteUpdater.isTrustedDownloadUrl("https://evil.example/Aura-Remote.apk", "https://gh-proxy.com"))
    }

    @Test
    fun rejectsUntrustedAssetHost() {
        val root = JSONObject()
            .put("tag_name", "v1.4.0")
            .put(
                "assets",
                JSONArray().put(
                    JSONObject()
                        .put("name", "Aura-Remote.apk")
                        .put("browser_download_url", "https://evil.example/Aura-Remote.apk")
                        .put("size", 1000),
                ),
            )
        assertNull(RemoteUpdater.parseReleaseJson(root, "GitHub"))
    }
}
