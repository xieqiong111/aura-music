package tv.prism.fn

import com.sun.net.httpserver.HttpServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger

/** Host-JVM protocol vectors. No real account, personal metadata, NAS, relay service or Internet required at runtime. */
fun main() {
    var passed=0
    fun test(label:String,run:()->Unit) {run();passed++;println("PASS $label")}
    val w=FnWire()
    val signer=AuthxSigner({"123456"},{1700000000000L})
    test("GET public compatibility vector (sorted decoded UTF-8 query)") {
        check(signer.sign("GET","/music/api/v1/track/list",listOf("size" to "12","sort" to "createdAt,desc","page" to "1"),null).endsWith("2f1a1949508596a507ff2d8573e19005"))
    }
    test("POST exact JSON signature vector") {
        check(signer.sign("POST","/music/api/v1/user/password-login",emptyList(),"""{"username":"user","password":"hash","deviceId":"device"}""").endsWith("563ded6de14100a640b16eb46e5d646e"))
    }
    test("default blocks cleartext and embedded credentials") {
        listOf("http://127.0.0.1","http://example.net","https://user:pw@nas.example","https://example.net/?token=foo").forEach { check(runCatching { w.input(it,false) }.isFailure) }
    }
    test("explicit LAN HTTP numeric only; no DNS downgrade") {
        check(w.input("http://192.168.1.10:5666",true).host=="192.168.1.10")
        check(runCatching {w.input("http://private.example",true)}.isFailure)
        check(runCatching {w.input("http://93.184.216.34",true)}.isFailure)
    }
    test("proxy subpath is retained; no duplicate music prefix") {
        listOf("https://example.net/prefix","https://example.net/prefix/music/").forEach {
            check(w.api(w.base(w.input(it,false)),"track/list").encodedPath=="/prefix/music/api/v1/track/list")
        }
    }
    val mock=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
    val auth=AtomicInteger()
    val base="http://127.0.0.1:${mock.address.port}/music/".toHttpUrl()
    mock.createContext("/") { e->
        val path=e.requestURI.path
        val status:Int;val data:ByteArray
        when {
            path.endsWith("/login")->{
                if(e.requestHeaders.getFirst("authx")?.matches(Regex("nonce=[0-9]{6}&timestamp=[0-9]+&sign=[a-f0-9]{32}"))==true && String(e.requestBody.readBytes()).contains("test-only")) auth.incrementAndGet()
                status=200;data="""{"code":0,"data":{"userToken":"fixture"}}""".toByteArray()
            }
            path.endsWith("/bad")-> {status=200;data="""{"code":9007,"msg":"private server message","data":{}}""".toByteArray()}
            path.endsWith("/expired")-> {status=401;data=byteArrayOf(1)}
            path.endsWith("/partial")->{
                val valid=e.requestHeaders.getFirst("Cookie")=="music-token=session%2Fexample" && e.requestHeaders.getFirst("Range")=="bytes=3-5" && e.requestHeaders.getFirst("authx")!=null
                status=if(valid) 206 else 403;data="abc".toByteArray();e.responseHeaders.add("Content-Range","bytes 3-5/99")
            }
            path.endsWith("/redirect")-> {status=302;data=byteArrayOf(1);e.responseHeaders.add("Location","/music/partial")}
            path.endsWith("/downgrade")-> {status=302;data=byteArrayOf(1);e.responseHeaders.add("Location","http://untrusted.example/audio")}
            else-> {status=404;data=byteArrayOf(0)}
        }
        e.sendResponseHeaders(status,data.size.toLong());e.responseBody.use {it.write(data)}
    }
    mock.start()
    try {
        test("actual HTTP signed JSON login fixture") {
            val data=w.json(w.request(base.resolve("login")!!,JSONObject().put("user","test-only"))); check(data.getString("userToken")=="fixture" && auth.get()==1)
        }
        test("business code failure excludes server-supplied private text") {
            val err=runCatching {w.json(w.request(base.resolve("bad")!!))}.exceptionOrNull();check(err!=null && err.message=="飞牛业务错误 9007")
        }
        test("HTTP 401 distinguished from valid code=0") {
            check(runCatching {w.json(w.request(base.resolve("expired")!!))}.exceptionOrNull() is FnUnauthorized)
        }
        test("Range + scoped signed cookie backed by real HTTP partial response") {
            w.raw(w.request(base.resolve("partial")!!,token="session/example",range="bytes=3-5")).use {check(it.code==206 && it.body!!.string()=="abc")}
        }
        test("same-service temporary redirect re-signs and preserves Range") {
            val token="session/example";val range="bytes=3-5"
            w.media(w.request(base.resolve("redirect")!!,token=token,range=range),base,token,false,range).use {check(it.code==206 && it.body!!.string()=="abc")}
        }
        test("cross-origin cleartext temporary URL rejected before requesting it") {
            check(runCatching {w.media(w.request(base.resolve("downgrade")!!),base,"session",false,null).close()}.exceptionOrNull()?.message?.contains("HTTPS")==true)
        }
        test("HTTP 503 classified as transient retryable failure unlike 401 and business errors") {
            val attempts=AtomicInteger()
            val data=w.readWithRetry(2) {
                val n=attempts.incrementAndGet()
                if(n<2) throw FnHttpException(503)
                JSONObject().put("retried",n)
            }
            check(attempts.get()==2 && data.getInt("retried")==2)
            check(!w.isTransientFailure(FnUnauthorized()))
            check(!w.isTransientFailure(FnHttpException(404)))
            check(!w.isTransientFailure(FnApiException("飞牛业务错误 9007")))
        }
    } finally {mock.stop(0);w.client.dispatcher.executorService.shutdown();w.client.connectionPool.evictAll()}
    println("$passed passed")
}
