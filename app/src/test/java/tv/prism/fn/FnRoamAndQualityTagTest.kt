package tv.prism.fn

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.prism.ui.aura.fnTrackQualityTag
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class FnRoamAndQualityTagTest {

    private class InMemoryProfileStore : FnProfileStore {
        private var root = JSONObject()
        @Synchronized
        override fun <T> access(write: Boolean, block: (JSONObject) -> T): T {
            val copy = JSONObject(root.toString())
            val res = block(copy)
            if (write) root = JSONObject(copy.toString())
            return res
        }
    }

    private fun testClient(): OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private fun trackJson(guid: String, title: String, isFav: Boolean = false): JSONObject =
        JSONObject()
            .put("guid", guid)
            .put("title", title)
            .put("duration", 180000)
            .put("isFavorite", isFav)
            .put("artists", JSONArray().put(JSONObject().put("guid", "a1").put("name", "Artist")))
            .put("album", JSONObject().put("guid", "alb1").put("name", "Album"))

    @Test fun qualityTagFormatsSpatialAndHiResSpecs() {
        assertNull(fnTrackQualityTag(null))
        assertEquals(
            "Dolby Atmos",
            fnTrackQualityTag(JSONObject().put("format", "mp4").put("codec", "eac3-joc").put("channel", 6)),
        )
        assertEquals(
            "TrueHD 7.1",
            fnTrackQualityTag(JSONObject().put("format", "mkv").put("codec", "truehd").put("channel", 8)),
        )
        assertEquals(
            "5.1 · EAC3",
            fnTrackQualityTag(JSONObject().put("format", "m4a").put("codec", "ec-3").put("channel", 6)),
        )
        assertEquals(
            "DTS",
            fnTrackQualityTag(JSONObject().put("format", "mka").put("codec", "dts").put("channel", 2)),
        )
        assertEquals(
            "DSD",
            fnTrackQualityTag(JSONObject().put("format", "dsf").put("codec", "dsd")),
        )
        assertEquals(
            "24bit · 96kHz",
            fnTrackQualityTag(JSONObject().put("format", "flac").put("bitDepth", 24).put("sampleRate", 96000)),
        )
        assertEquals(
            "FLAC",
            fnTrackQualityTag(JSONObject().put("format", "flac")),
        )
    }

    @Test fun roamBatchDeduplicatesExcludesAndSupplementsFromCatalog() = runBlocking {
        MockWebServer().use { nas ->
            nas.start(InetAddress.getByName("127.0.0.1"), 0)
            val roamCall = AtomicInteger(0)
            nas.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl?.encodedPath.orEmpty()
                    return when {
                        path.endsWith("/user/password-login") ->
                            MockResponse().setBody("""{"code":0,"data":{"userToken":"tok"}}""")
                        path.endsWith("/user/me") ->
                            MockResponse().setBody("""{"code":0,"data":{"username":"tester"}}""")
                        path.endsWith("/track/roam-start") -> {
                            val idx = roamCall.getAndIncrement()
                            val body = when (idx) {
                                0 -> JSONObject()
                                    .put("current", JSONObject().put("track", trackJson("t1", "Song 1")))
                                    .put("next", JSONObject().put("track", trackJson("t2", "Song 2")))
                                1 -> JSONObject()
                                    .put("current", JSONObject().put("track", trackJson("t2", "Song 2")))
                                    .put("next", JSONObject().put("track", trackJson("t3", "Song 3")))
                                else -> JSONObject()
                                    .put("current", JSONObject().put("track", trackJson("t1", "Song 1")))
                                    .put("next", JSONObject().put("track", trackJson("t3", "Song 3")))
                            }
                            MockResponse().setBody(JSONObject().put("code", 0).put("data", body).toString())
                        }
                        path.endsWith("/play-history/list") -> {
                            val arr = JSONArray()
                                .put(trackJson("t4", "Song 4"))
                                .put(trackJson("t5", "Song 5"))
                            MockResponse().setBody(JSONObject().put("code", 0).put("data", JSONObject().put("list", arr).put("total", 2)).toString())
                        }
                        path.endsWith("/favorite-track/list") -> {
                            val arr = JSONArray().put(trackJson("t6", "Song 6", isFav = true))
                            MockResponse().setBody(JSONObject().put("code", 0).put("data", JSONObject().put("list", arr).put("total", 1)).toString())
                        }
                        path.endsWith("/track/list") -> {
                            val arr = JSONArray()
                                .put(trackJson("t7", "Song 7"))
                                .put(trackJson("t8", "Song 8"))
                            MockResponse().setBody(JSONObject().put("code", 0).put("data", JSONObject().put("list", arr).put("total", 2)).toString())
                        }
                        path.endsWith("/favorite-track/create") ->
                            MockResponse().setBody("""{"code":0,"data":{}}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            val repo = FnMusic(InMemoryProfileStore(), FnWire(testClient()))
            val route = FnMusic.Connection(
                nas.url("/music/").newBuilder().host("127.0.0.1").build(),
                nas.url("/music/").newBuilder().host("127.0.0.1").build(),
                relay = false,
            )
            val server = repo.saveConnection(route, null, "Test NAS", "tester", "secret")
            val excludedKey = "${FnMusic.ID}:${server.id}:t1"

            // First mark t3 as favorite via override
            val t3Song = fnSong(server.id, trackJson("t3", "Song 3", isFav = false))!!
            repo.favorite(t3Song, true)

            val batch = repo.roamBatch(count = 6, excludeKeys = setOf(excludedKey))
            val guids = batch.map { it.data.optString("fnGuid") }
            assertEquals("Expected unique tracks without t1: $guids", guids.size, guids.toSet().size)
            assertFalse("Excluded track t1 should not appear", "t1" in guids)
            assertTrue("Expected roam track t2", "t2" in guids)
            assertTrue("Expected roam track t3", "t3" in guids)
            assertEquals(6, batch.size)
            val returnedT3 = batch.first { it.data.optString("fnGuid") == "t3" }
            assertTrue("Favorite override should be applied to roam track", returnedT3.data.optBoolean("fnFavorite"))
        }
    }

    @Test fun mostPlayedSupportsExplicitCountsFrequencyFallbackAndEmptyHistory() = runBlocking {
        // Case 1: explicit playCount & play_count alias
        MockWebServer().use { nas ->
            nas.start(InetAddress.getByName("127.0.0.1"), 0)
            nas.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl?.encodedPath.orEmpty()
                    return when {
                        path.endsWith("/user/password-login") ->
                            MockResponse().setBody("""{"code":0,"data":{"userToken":"tok"}}""")
                        path.endsWith("/user/me") ->
                            MockResponse().setBody("""{"code":0,"data":{"username":"tester"}}""")
                        path.endsWith("/play-history/list") -> {
                            val arr = JSONArray()
                                .put(trackJson("a", "Low").put("playCount", 2))
                                .put(trackJson("b", "High").put("play_count", 9))
                                .put(trackJson("c", "Mid").put("playCount", 5))
                            MockResponse().setBody(JSONObject().put("code", 0).put("data", JSONObject().put("list", arr).put("total", 3)).toString())
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            val repo = FnMusic(InMemoryProfileStore(), FnWire(testClient()))
            val url = nas.url("/music/").newBuilder().host("127.0.0.1").build()
            repo.saveConnection(FnMusic.Connection(url, url, false), null, "NAS", "tester", "secret")
            val page = repo.browse(FnKind.MOST_PLAYED)
            assertEquals(listOf("b", "c", "a"), page.tracks.map { it.data.optString("fnGuid") })
            assertEquals(9, page.tracks.first().data.optInt("playCount"))
        }

        // Case 2: no explicit playCount -> frequency aggregation fallback
        MockWebServer().use { nas ->
            nas.start(InetAddress.getByName("127.0.0.1"), 0)
            nas.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl?.encodedPath.orEmpty()
                    return when {
                        path.endsWith("/user/password-login") ->
                            MockResponse().setBody("""{"code":0,"data":{"userToken":"tok"}}""")
                        path.endsWith("/user/me") ->
                            MockResponse().setBody("""{"code":0,"data":{"username":"tester"}}""")
                        path.endsWith("/play-history/list") -> {
                            val arr = JSONArray()
                                .put(trackJson("x", "Played Once"))
                                .put(trackJson("y", "Played Thrice"))
                                .put(trackJson("y", "Played Thrice"))
                                .put(trackJson("y", "Played Thrice"))
                            MockResponse().setBody(JSONObject().put("code", 0).put("data", JSONObject().put("list", arr).put("total", 4)).toString())
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            val repo = FnMusic(InMemoryProfileStore(), FnWire(testClient()))
            val url = nas.url("/music/").newBuilder().host("127.0.0.1").build()
            repo.saveConnection(FnMusic.Connection(url, url, false), null, "NAS", "tester", "secret")
            val page = repo.browse(FnKind.MOST_PLAYED)
            assertEquals(listOf("y", "x"), page.tracks.map { it.data.optString("fnGuid") })
            assertEquals(3, page.tracks.first().data.optInt("playCount"))
        }

        // Case 3: empty history returns empty page without throwing
        MockWebServer().use { nas ->
            nas.start(InetAddress.getByName("127.0.0.1"), 0)
            nas.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl?.encodedPath.orEmpty()
                    return when {
                        path.endsWith("/user/password-login") ->
                            MockResponse().setBody("""{"code":0,"data":{"userToken":"tok"}}""")
                        path.endsWith("/user/me") ->
                            MockResponse().setBody("""{"code":0,"data":{"username":"tester"}}""")
                        path.endsWith("/play-history/list") ->
                            MockResponse().setBody("""{"code":0,"data":{"list":[],"total":0}}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            val repo = FnMusic(InMemoryProfileStore(), FnWire(testClient()))
            val url = nas.url("/music/").newBuilder().host("127.0.0.1").build()
            repo.saveConnection(FnMusic.Connection(url, url, false), null, "NAS", "tester", "secret")
            val page = repo.browse(FnKind.MOST_PLAYED)
            assertTrue(page.tracks.isEmpty())
            assertFalse(page.hasMore)
        }
    }
}
