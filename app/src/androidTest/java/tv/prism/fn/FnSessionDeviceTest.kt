package tv.prism.fn

import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** Instrumentation only. Isolated synthetic loopback NAS, Android Keystore, real Media3 DataSpec; no real credentials. */
@RunWith(AndroidJUnit4::class)
class FnSessionDeviceTest {
    @Test fun loginCatalogLrcSeekCacheAndReauthentication() = runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val repo=FnMusic.get(ctx); val mock=MockWebServer()
        val logins=AtomicInteger();val valid=AtomicInteger();val mutations=AtomicInteger()
        val rangeCorrect=AtomicInteger()
        fun ok(data:String)=MockResponse().setHeader("Content-Type","application/json").setBody("""{"code":0,"data":$data}""")
        mock.dispatcher=object:Dispatcher(){
            override fun dispatch(request:RecordedRequest):MockResponse {
                val p=request.path.orEmpty().substringBefore('?')
                if (p == "/music/") {
                    if (request.getHeader("Cookie") != null || request.method != "GET") return MockResponse().setResponseCode(403)
                    return MockResponse().setBody("<title>飞牛音乐</title>")
                }
                if(p.endsWith("password-login")) {
                    val json=JSONObject(request.body.readUtf8());if(json.optString("password")!="fixture".sha256()) return MockResponse().setResponseCode(403)
                    val i=logins.incrementAndGet();valid.set(i);return ok("""{"userToken":"fake$i"}""")
                }
                if(request.getHeader("Cookie")!="music-token=fake${valid.get()}")return MockResponse().setResponseCode(401)
                return when {
                    p.endsWith("static/cover") -> MockResponse()
                        .setHeader("Content-Type", "image/webp")
                        .setBody(request.requestUrl?.queryParameter("size").orEmpty())
                    p.endsWith("user/me")->ok("""{"name":"test"}""")
                    p.endsWith("track/list")->ok("""{"list":[{"guid":"g1","title":"夜曲","duration":120000,"artists":[{"name":"A"},{"name":"B"}],"discNo":2,"trackNo":3,"audioSpec":{"sampleRate":192000}}],"total":1}""")
                    p.endsWith("lyric/list")->ok("""{"preferred":"ly","list":[{"guid":"ly","isLRC":true,"content":"[00:01.20]夜"}]}""")
                    p.endsWith("favorite-track/create")-> {mutations.incrementAndGet(); ok("{}")}
                    p.endsWith("track/stream")->{
                        val range=request.getHeader("Range");val first=range?.substringAfter('=')?.substringBefore('-')?.toIntOrNull() ?:0
                        val end=range?.substringAfter('-')?.toIntOrNull() ?:9
                        if(range!=null)rangeCorrect.incrementAndGet()
                        val reply=MockResponse().setHeader("Content-Type","audio/flac").setHeader("ETag","\"fixture-v1\"").setBody("0123456789".substring(first,end+1))
                        if(range!=null) reply.setResponseCode(206).setHeader("Content-Range","bytes $first-$end/10")
                        reply
                    }
                    else->MockResponse().setResponseCode(404)
                }
            }
        }
        var id:String?=null
        try {
            mock.start()
            val host=mock.url("/").newBuilder().host("127.0.0.1").build()
            val route = repo.discover("127.0.0.1:${host.port}", true)
            assertEquals(0, logins.get())
            val profile = repo.saveConnection(route, null, "fixture", "actor", "fixture")
            id = profile.id
            assertEquals(id,repo.activeId);assertEquals(0,repo.cacheLimitMiB(id))
            valid.set(-1)
            val song=repo.browse(FnKind.TRACKS).tracks.single()
            assertEquals(2,logins.get());assertEquals("夜曲",song.title);assertEquals("A / B",song.artist);assertEquals(2,song.data.getInt("discNo"))
            assertEquals("[00:01.20]夜",repo.lyrics(song));assertFalse(song.data.toString().contains("fake"))
            val uri=Uri.parse(FnMusic.mediaSource(song).getString("url"))
            assertEquals(FnMusic.HOST,uri.host);assertNull(uri.query)
            val cover = FnMusic.link("cover", profile.id, "fixture")
            val large = requireNotNull(FnMusic.largeCoverUrl(cover))
            assertNull(FnMusic.largeCoverUrl("https://example.org/cover/abc"))
            val images = okhttp3.OkHttpClient.Builder().addInterceptor(FnCoverInterceptor(ctx)).build()
            for ((url, expected) in listOf(cover to "512", large to "1024")) {
                images.newCall(okhttp3.Request.Builder().url(url).build()).execute().use {
                    assertEquals(expected, it.body?.string())
                }
            }
            repo.setCacheLimitMiB(id,64)
            repeat(2) {
                val source=FnCachedSource(ctx)
                try {assertEquals(3L,source.open(DataSpec.Builder().setUri(uri).setPosition(4).setLength(3).build()))
                    val buf=ByteArray(3);var used=0
                    while(used<3){val n=source.read(buf,used,3-used);assertTrue(n>0);used+=n}
                    assertEquals("456",String(buf))
                } finally {source.close()}
            }
            assertTrue(rangeCorrect.get()>=2)
            valid.set(-1);assertTrue(runCatching {repo.favorite(song,true)}.isFailure)
            assertEquals(0,mutations.get());repo.favorite(song,true);assertEquals(1,mutations.get())
            repo.remove(profile.id);id=null;assertTrue(runCatching {repo.lyrics(song)}.isFailure)
        } finally { id?.let {repo.remove(it)};mock.shutdown() }; Unit
    }
}
