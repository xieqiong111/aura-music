package tv.prism.fn

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class FnMusicEngineTest {

    private class InMemoryProfileStore : FnProfileStore {
        private var root = JSONObject()

        @Synchronized
        override fun <T> access(write: Boolean, block: (JSONObject) -> T): T {
            val copy = JSONObject(root.toString())
            val res = block(copy)
            if (write) {
                root = JSONObject(copy.toString())
            }
            return res
        }
    }

    private fun MockWebServer.v4Url(path: String) =
        url(path).newBuilder().host("127.0.0.1").build()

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

    @Test fun anonymousDiscoveryAndVerifiedLogin() = runBlocking {
        MockWebServer().use { nas ->
            nas.start(InetAddress.getByName("127.0.0.1"), 0)
            val repo = FnMusic(InMemoryProfileStore(), FnWire(testClient()))
            nas.enqueue(MockResponse().setBody("<title> 飞牛音乐 </title>"))
            val route = repo.discover("127.0.0.1:${nas.port}/proxy", true)
            val probe = nas.takeRequest()
            assertEquals("GET", probe.method)
            assertEquals("/proxy/music/", probe.path)
            assertEquals(null, probe.getHeader("Cookie"))
            assertEquals(0L, probe.bodySize)
            assertTrue(repo.servers().isEmpty())
            nas.enqueue(MockResponse().setBody("""{"code":0,"data":{"userToken":"fixture"}}"""))
            nas.enqueue(MockResponse().setResponseCode(401))
            assertTrue(runCatching { repo.saveConnection(route, null, "", "actor", "test") }.isFailure)
            assertTrue(repo.servers().isEmpty())
            nas.enqueue(MockResponse().setBody("""{"code":0,"data":{"userToken":"fixture"}}"""))
            nas.enqueue(MockResponse().setBody("""{"code":0,"data":{"username":"actor"}}"""))
            val server = repo.saveConnection(route, null, "", "actor", "test")
            assertEquals(server.id, repo.activeId)
            val before = nas.requestCount
            assertTrue(runCatching {
                repo.updateServer(server.id, "", "127.0.0.1:${nas.port}/other", "actor", null, true)
            }.isFailure)
            assertEquals(before, nas.requestCount)
            assertEquals(server, repo.servers().single())
        }
    }

    @Test fun rejectOtherWebsitesAndAcceptApiOnlyProxy() = runBlocking {
        MockWebServer().use { nas ->
            nas.start(InetAddress.getByName("127.0.0.1"), 0)
            val repo = FnMusic(InMemoryProfileStore(), FnWire(testClient()))
            val input = nas.v4Url("/").toString()
            nas.enqueue(MockResponse().setBody("<title>Not music</title>"))
            nas.enqueue(MockResponse().setBody("<html>Login</html>"))
            assertTrue(runCatching { repo.discover(input, true) }.isFailure)
            nas.enqueue(MockResponse().setResponseCode(404))
            nas.enqueue(MockResponse().setResponseCode(401).setBody("""{"code":401,"msg":"login"}"""))
            assertEquals(nas.v4Url("/music/"), repo.discover(input, true).base)
            assertTrue(repo.servers().isEmpty())
        }
    }

    @Test
    fun `fn connect relay failover selects healthy allowed relay and skips failing ones`() = runBlocking {
        val connectServer = MockWebServer()
        val deadRelay = MockWebServer()
        val goodRelay = MockWebServer()
        connectServer.start()
        deadRelay.start()
        goodRelay.start()

        try {
            connectServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    JSONObject().put(
                        "code", 0
                    ).put(
                        "data", JSONObject().put(
                            "fn", JSONArray(listOf("evil.example.org", "bad1.fnos.net", "ok2.5ddd.com"))
                        )
                    ).toString()
                )
            )
            deadRelay.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))

            goodRelay.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path == "/music/" -> {
                            val cookie = request.getHeader("Cookie").orEmpty()
                            if (cookie.contains("mode=relay")) {
                                MockResponse().setResponseCode(200)
                                    .setBody("<html><head><title>飞牛音乐</title></head></html>")
                            } else {
                                MockResponse().setResponseCode(200)
                                    .addHeader("Set-Cookie", "mode=relay; Path=/")
                                    .setBody("<html><head><title>飞牛音乐</title></head></html>")
                            }
                        }
                        path == "/music/api/v1/user/password-login" ->
                            MockResponse().setResponseCode(200)
                                .setBody("""{"code":0,"data":{"userToken":"tok-1"}}""")
                        path == "/music/api/v1/user/me" ->
                            MockResponse().setResponseCode(200)
                                .setBody("""{"code":0,"data":{"username":"alice"}}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            val wire = FnWire(
                client = testClient(),
                connectEndpointUrl = connectServer.v4Url("/api/v1/fn/con").toString(),
                relayUrlFactory = { host ->
                    when (host) {
                        "bad1.fnos.net" -> deadRelay.v4Url("/music/")
                        "ok2.5ddd.com" -> goodRelay.v4Url("/music/")
                        else -> error("unexpected host: $host")
                    }
                },
                sleeper = {}
            )
            val store = InMemoryProfileStore()
            val repo = FnMusic(store = store, wire = wire)
            val route = repo.discover("myfn123", false)
            assertEquals(null, repo.activeId)
            assertEquals("myfn123", JSONObject(connectServer.takeRequest().body.readUtf8()).getString("fnId"))
            val server = repo.saveConnection(route, null, "", "alice", "secret123")
            assertEquals(1, connectServer.requestCount)
            assertEquals("https://fnos.net/myfn123/music/", server.address)

            assertEquals("myfn123", server.label)
            assertEquals("alice", server.username)
            assertEquals(1, deadRelay.requestCount)
            assertTrue(goodRelay.requestCount >= 3)
            store.access { root ->
                val obj = root.getJSONObject(server.id)
                assertEquals(goodRelay.v4Url("/music/").toString(), obj.getString("base"))
                assertEquals("tok-1", obj.getString("token"))
            }
        } finally {
            connectServer.shutdown()
            deadRelay.shutdown()
            goodRelay.shutdown()
        }
    }

    @Test
    fun `updateServer edits in place preserving cacheMiB and optional password`() = runBlocking {
        val nas = MockWebServer()
        nas.start(InetAddress.getByName("127.0.0.1"), 0)
        val store = InMemoryProfileStore()
        try {
            val loginUsers = mutableListOf<String>()
            nas.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.endsWith("/user/password-login") -> {
                            val body = JSONObject(request.body.readUtf8())
                            loginUsers += body.getString("username")
                            MockResponse().setResponseCode(200)
                                .setBody("""{"code":0,"data":{"userToken":"tok-${loginUsers.size}"}}""")
                        }
                        path.endsWith("/user/me") ->
                            MockResponse().setResponseCode(200)
                                .setBody("""{"code":0,"data":{"ok":true}}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            val repo = FnMusic(
                store = store,
                wire = FnWire(client = testClient(), sleeper = {}),
                metadataCache = FnMetadataCache()
            )
            val original = repo.connect(
                label = "Home NAS",
                address = nas.v4Url("/music/").toString(),
                username = "user1",
                password = "pw1",
                allowPrivateHttp = true
            )
            repo.setCacheLimitMiB(original.id, 256)

            val edited = repo.updateServer(
                id = original.id,
                label = "Studio NAS",
                address = nas.v4Url("/music/").toString(),
                username = "user2",
                password = null,
                allowPrivateHttp = true
            )

            assertEquals(original.id, edited.id)
            assertEquals("Studio NAS", edited.label)
            assertEquals("user2", edited.username)
            assertEquals(256, repo.cacheLimitMiB(original.id))
            assertEquals(listOf("user1", "user2"), loginUsers)
            store.access { root ->
                assertEquals("pw1".sha256(), root.getJSONObject(original.id).getString("digest"))
            }
        } finally {
            nas.shutdown()
        }
    }

    @Test
    fun `read retries transient 503 while mutation post never retries on 503`() = runBlocking {
        val nas = MockWebServer()
        nas.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val trackCalls = AtomicInteger(0)
            val favCalls = AtomicInteger(0)
            nas.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.endsWith("/user/password-login") ->
                            MockResponse().setResponseCode(200)
                                .setBody("""{"code":0,"data":{"userToken":"t1"}}""")
                        path.endsWith("/user/me") ->
                            MockResponse().setResponseCode(200).setBody("""{"code":0,"data":{}}""")
                        path.contains("/track/list") -> {
                            if (trackCalls.incrementAndGet() < 2) {
                                MockResponse().setResponseCode(503)
                            } else {
                                MockResponse().setResponseCode(200).setBody(
                                    JSONObject().put("code", 0).put(
                                        "data",
                                        JSONObject().put("total", 1).put("list", JSONArray().put(trackJson("t1", "Song 1")))
                                    ).toString()
                                )
                            }
                        }
                        path.endsWith("/favorite-track/create") -> {
                            favCalls.incrementAndGet()
                            MockResponse().setResponseCode(503)
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            val repo = FnMusic(
                store = InMemoryProfileStore(),
                wire = FnWire(client = testClient(), sleeper = {}),
                metadataCache = FnMetadataCache()
            )
            repo.connect("NAS", nas.v4Url("/music/").toString(), "u", "p", allowPrivateHttp = true)

            val page = repo.browse(FnKind.TRACKS, page = 1)
            assertEquals(2, trackCalls.get())
            assertEquals(1, page.tracks.size)

            try {
                repo.favorite(page.tracks.first(), true)
                fail("Expected HTTP 503 failure")
            } catch (e: FnHttpException) {
                assertEquals(503, e.code)
            }
            assertEquals("POST mutations must never auto-retry on 503", 1, favCalls.get())
        } finally {
            nas.shutdown()
        }
    }

    @Test
    fun `metadata cache skips random, hits cached browse, and invalidates on favorite or playlist mutations`() = runBlocking {
        val nas = MockWebServer()
        nas.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val albumHits = AtomicInteger(0)
            val favHits = AtomicInteger(0)
            val randomHits = AtomicInteger(0)
            val trackFavoriteOnServer = AtomicBoolean(false)

            nas.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.endsWith("/user/password-login") ->
                            MockResponse().setResponseCode(200).setBody("""{"code":0,"data":{"userToken":"t1"}}""")
                        path.endsWith("/user/me") ->
                            MockResponse().setResponseCode(200).setBody("""{"code":0,"data":{}}""")
                        path.contains("/track/album-detail/list") -> {
                            val n = albumHits.incrementAndGet()
                            val p = path.toHttpUrlOrDummy().queryParameter("page")?.toIntOrNull() ?: 1
                            val list = JSONArray()
                            if (p == 1) {
                                list.put(trackJson("tr-1", "A1", isFav = trackFavoriteOnServer.get()))
                                list.put(trackJson("tr-2", "A2"))
                            } else {
                                list.put(trackJson("tr-3", "A3"))
                            }
                            MockResponse().setResponseCode(200).setBody(
                                JSONObject().put("code", 0).put(
                                    "data",
                                    JSONObject().put("total", 62).put("list", list)
                                ).toString()
                            )
                        }
                        path.contains("/favorite-track/list") -> {
                            favHits.incrementAndGet()
                            val list = JSONArray()
                            if (trackFavoriteOnServer.get()) list.put(trackJson("tr-1", "A1", isFav = true))
                            MockResponse().setResponseCode(200).setBody(
                                JSONObject().put("code", 0).put("data", JSONObject().put("total", list.length()).put("list", list)).toString()
                            )
                        }
                        path.contains("/favorite-track/create") -> {
                            trackFavoriteOnServer.set(true)
                            MockResponse().setResponseCode(200).setBody("""{"code":0,"data":{}}""")
                        }
                        path.contains("/track/roam-start") -> {
                            val idx = randomHits.incrementAndGet()
                            MockResponse().setResponseCode(200).setBody(
                                JSONObject().put("code", 0).put(
                                    "data",
                                    JSONObject().put("current", trackJson("rnd-$idx", "Random $idx"))
                                ).toString()
                            )
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            val repo = FnMusic(
                store = InMemoryProfileStore(),
                wire = FnWire(client = testClient(), sleeper = {}),
                metadataCache = FnMetadataCache()
            )
            repo.connect("NAS", nas.v4Url("/music/").toString(), "u", "p", allowPrivateHttp = true)

            val allAlbum = repo.collectAllTracks(FnKind.ALBUM_TRACKS, parent = "alb-1")
            assertEquals(listOf("A1", "A2", "A3"), allAlbum.map { it.title })
            assertEquals(2, albumHits.get())

            // Second collect uses metadata cache (0 extra requests)
            val cachedAlbum = repo.collectAllTracks(FnKind.ALBUM_TRACKS, parent = "alb-1")
            assertEquals(listOf("A1", "A2", "A3"), cachedAlbum.map { it.title })
            assertEquals(2, albumHits.get())

            // Force refresh hits network again
            repo.browse(FnKind.ALBUM_TRACKS, page = 1, parent = "alb-1", forceRefresh = true)
            assertEquals(3, albumHits.get())

            // RANDOM never caches
            val r1 = repo.browse(FnKind.RANDOM)
            val r2 = repo.browse(FnKind.RANDOM)
            assertEquals("Random 1", r1.tracks.single().title)
            assertEquals("Random 2", r2.tracks.single().title)
            assertEquals(2, randomHits.get())

            // Favorite mutation bumps version, updates cached album view via override, and invalidates FAVORITES
            val beforeFavs = repo.browse(FnKind.FAVORITES)
            assertEquals(0, beforeFavs.tracks.size)
            assertEquals(1, favHits.get())

            val vBefore = repo.mutationVersion.value
            repo.favorite(allAlbum.first(), true)
            assertTrue(repo.mutationVersion.value > vBefore)
            assertTrue(repo.isFavorite(allAlbum.first()))

            val cachedAfterFav = repo.browse(FnKind.ALBUM_TRACKS, page = 1, parent = "alb-1")
            assertTrue(repo.isFavorite(cachedAfterFav.tracks.first()))
            assertEquals(3, albumHits.get())

            val afterFavs = repo.browse(FnKind.FAVORITES)
            assertEquals(2, favHits.get())
            assertEquals(listOf("A1"), afterFavs.tracks.map { it.title })
        } finally {
            nas.shutdown()
        }
    }

    @Test
    fun `stream reader reconnects mid-stream using Range and verifies ETag stability`() {
        val server = MockWebServer()
        server.start()
        try {
            val payload = ByteArray(1024) { i -> (i and 0xFF).toByte() }
            val requests = mutableListOf<String?>()

            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val range = request.getHeader("Range")
                    requests += range
                    return if (range == null) {
                        val partial = Buffer().write(payload, 0, 300)
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(partial) // drops after 300 bytes -> premature EOF
                            .setHeader("Content-Type", "audio/flac")
                            .setHeader("Content-Length", payload.size)
                            .setHeader("ETag", "\"v1\"")
                            .setSocketPolicy(SocketPolicy.DISCONNECT_AT_END)
                    } else {
                        MockResponse()
                            .setResponseCode(206)
                            .setHeader("Content-Type", "audio/flac")
                            .setHeader("Content-Range", "bytes 300-1023/1024")
                            .setHeader("Content-Length", 724)
                            .setHeader("ETag", "\"v1\"")
                            .setBody(Buffer().write(payload, 300, 724))
                    }
                }
            }

            val wire = FnWire(client = testClient(), sleeper = {})
            val reader = FnStreamReader(
                start = 0L,
                requestedLength = -1L,
                expectedCacheRevision = null,
                maxReconnects = 2,
                openStream = { range ->
                    val builder = okhttp3.Request.Builder().url(server.v4Url("/audio"))
                    if (range != null) builder.header("Range", range)
                    wire.raw(builder.build())
                }
            )
            assertEquals(1024L, reader.open())
            val out = ByteArray(1024)
            var total = 0
            while (total < out.size) {
                val n = reader.read(out, total, out.size - total)
                if (n < 0) break
                total += n
            }
            assertEquals(-1, reader.read(ByteArray(16), 0, 16))
            reader.close()

            assertEquals(1024, total)
            assertArrayEquals(payload, out)
            assertEquals(listOf(null, "bytes=300-1023"), requests)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `stream reader rejects ETag change during mid-stream reconnect`() {
        val server = MockWebServer()
        server.start()
        try {
            val chunk1 = ByteArray(100) { 1 }
            val chunk2 = ByteArray(100) { 2 }
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(Buffer().write(chunk1))
                    .setHeader("Content-Type", "audio/flac")
                    .setHeader("Content-Length", 200)
                    .setHeader("ETag", "\"old-rev\"")
                    .setSocketPolicy(SocketPolicy.DISCONNECT_AT_END)
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Type", "audio/flac")
                    .setHeader("Content-Range", "bytes 100-199/200")
                    .setHeader("Content-Length", 100)
                    .setHeader("ETag", "\"new-rev\"")
                    .setBody(Buffer().write(chunk2))
            )

            val wire = FnWire(client = testClient(), sleeper = {})
            val reader = FnStreamReader(
                start = 0L,
                requestedLength = -1L,
                expectedCacheRevision = null,
                openStream = { range ->
                    val builder = okhttp3.Request.Builder().url(server.v4Url("/audio"))
                    if (range != null) builder.header("Range", range)
                    wire.raw(builder.build())
                }
            )
            assertEquals(200L, reader.open())
            val buf = ByteArray(200)
            assertEquals(100, reader.read(buf, 0, 200))
            try {
                reader.read(buf, 100, 100)
                fail("Expected entity change rejection on reconnect")
            } catch (e: IOException) {
                assertTrue(e.message.orEmpty().contains("更改"))
            } finally {
                reader.close()
            }
        } finally {
            server.shutdown()
        }
    }

    private fun String.toHttpUrlOrDummy() = ("http://localhost$this").toHttpUrl()
}
