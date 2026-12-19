package tv.prism.fn

import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

internal class FnHttpException(val code: Int, message: String = "飞牛 HTTP $code") : IOException(message)
internal class FnApiException(message: String) : IOException(message)

/** Only the public client protocol is signed. No interceptors, proxy tracing, body logs or alternative host fallback. */
internal class FnWire(
    val client: OkHttpClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .dispatcher(Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        })
        .retryOnConnectionFailure(false).connectTimeout(10, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build(),
    private val connectEndpointUrl: String = "https://fnos.net/api/v1/fn/con",
    private val relayUrlFactory: (String) -> HttpUrl = { host -> "https://$host/music/".toHttpUrl() },
    private val sleeper: (Long) -> Unit = { ms -> Thread.sleep(ms) }
) {
    private val signer=AuthxSigner()
    fun input(value: String, allowHttp: Boolean) = FnAddress.parse(value, allowHttp)
    fun base(url: HttpUrl) = FnAddress.base(url)

    /** Anonymous discovery only. Proxies may expose just the music API without the web app. */
    fun probe(base: HttpUrl) {
        val page = Request.Builder().url(base).header("Accept", "text/html").build()
        raw(page).use { r ->
            if (r.isSuccessful && musicPage(r)) return
            if (r.isRedirect) throw FnApiException("服务器要求跳转，请直接填写跳转后的地址")
        }
        raw(request(api(base, "user/me"))).use { r ->
            val json = runCatching { JSONObject(r.peekBody(65536).string()) }.getOrNull()
            if ((r.isSuccessful || r.code == 401 || r.code == 403) &&
                json?.opt("code") is Number && (json.has("msg") || json.has("message") || json.has("data"))) return
            throw FnApiException("没有找到飞牛音乐，请检查端口、音乐应用和反代路径")
        }
    }

    private fun musicPage(r: Response) =
        MUSIC_TITLE.containsMatchIn(r.peekBody(512 * 1024).string())

    fun api(base:HttpUrl,path:String,params:Map<String,String> = emptyMap()):HttpUrl {
        require(path.matches(Regex("[a-z0-9/-]+")) && !path.startsWith("/"))
        return base.newBuilder().addPathSegments("api/v1/$path").apply { params.forEach { (k,v)->addQueryParameter(k,v) } }.build()
    }
    fun request(url:HttpUrl,body:JSONObject?=null,token:String="",relay:Boolean=false,range:String?=null):Request {
        val payload=body?.toString()
        val params=(0 until url.querySize).map { url.queryParameterName(it) to url.queryParameterValue(it).orEmpty() }
        val ck=listOfNotNull(if(relay) "mode=relay" else null,if(token.isNotEmpty()) "music-token="+URLEncoder.encode(token,"UTF-8").replace("+","%20") else null).joinToString("; ")
        return Request.Builder().url(url).apply {
            if(payload!=null) post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            header("authx",signer.sign(if(payload==null) "GET" else "POST", url.encodedPath,params,payload))
            if(ck.isNotEmpty()) header("Cookie",ck)
            if(range!=null) header("Range",range)
        }.build()
    }
    fun raw(request:Request):Response = client.newCall(request).execute()
    private val mediaClient: OkHttpClient by lazy {
        client.newBuilder()
            .dispatcher(Dispatcher().apply {
                maxRequests = 16
                maxRequestsPerHost = 8
            })
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
    /** Temporary media redirects only. No DNS-to-LAN bounce, inherited cookies, authx or Range leakage to an arbitrary port. */
    private val publicMedia by lazy {
        client.newBuilder()
            .readTimeout(30, TimeUnit.SECONDS)
            .proxy(java.net.Proxy.NO_PROXY).dns(object:okhttp3.Dns {
            override fun lookup(hostname:String):List<InetAddress> {
                val records=okhttp3.Dns.SYSTEM.lookup(hostname)
                if(records.isEmpty() || records.any { a->a.isAnyLocalAddress || a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress ||
                    a.isMulticastAddress || (a.address.size==16 && ((a.address[0].toInt() and 254)==252)) ||
                    (a.address.size==4 && (a.address[0].toInt() and 255) in listOf(0,100,127,192,198)) })
                    throw java.net.UnknownHostException("拒绝非公网媒体跳转")
                return records
            }
        }).build()
    }
    fun media(request:Request,base:HttpUrl,token:String,relay:Boolean,range:String?):Response {
        var result=mediaClient.newCall(request).execute()
        var external=false
        repeat(4) {
            if(!result.isRedirect) return result
            val to=result.header("Location")?.let(result.request.url::resolve);result.close()
            if(to==null || to.username.isNotEmpty() || to.password.isNotEmpty() || to.fragment!=null)
                throw IOException("媒体跳转地址无效")
            val same=to.scheme==base.scheme && to.host==base.host && to.port==base.port && to.encodedPath.startsWith(base.encodedPath)
            if(same && !external) { result=mediaClient.newCall(this.request(to,token=token,relay=relay,range=range)).execute() }
            else {
                if(!to.isHttps || to.port!=443) throw IOException("仅允许 HTTPS 公网临时音频地址")
                external=true
                val clean=Request.Builder().url(to).apply { if(range!=null) header("Range",range) }.build()
                result=try {publicMedia.newCall(clean).execute()} catch(e:IOException) {throw IOException("临时音频地址无法连接")}
            }
        }
        if(!result.isRedirect) return result
        result.close();throw IOException("媒体跳转次数过多")
    }
    fun json(request:Request):JSONObject = raw(request).use { decode(it) }
    fun readWithRetry(maxRetries: Int = 2, block: () -> JSONObject): JSONObject {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: IOException) {
                if (attempt >= maxRetries || !isTransientFailure(e)) throw e
                attempt++
                try {
                    sleeper(250L * attempt)
                } catch (ie: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw e
                }
            }
        }
    }
    internal fun isTransientFailure(e: IOException): Boolean = when (e) {
        is FnUnauthorized -> false
        is FnApiException -> false
        is FnHttpException -> e.code in RETRYABLE_HTTP_CODES
        else -> true
    }
    fun decode(r:Response):JSONObject {
        if(r.code==401) throw FnUnauthorized()
        if(!r.isSuccessful) throw FnHttpException(r.code)
        val body=r.body ?: throw FnApiException("服务器没有返回数据")
        if(body.source().request(4*1024*1024L+1)) throw FnApiException("接口结果超过 4 MiB；请减小分页")
        val json=try { JSONObject(body.string()) } catch(_:Exception) {throw FnApiException("接口未返回飞牛 JSON；请检查反代路径")}
        val code=json.optInt("code",-1)
        if(code!=0) throw FnApiException("飞牛业务错误 $code")
        return json.optJSONObject("data") ?: JSONObject()
    }
    private fun activate(fnId:String,relay:HttpUrl):Boolean {
        var mode=false
        repeat(3) {
            val request=Request.Builder().url(relay).header("Referer","https://fnos.net/$fnId/music/").header("Accept","text/html").apply { if(mode) header("Cookie","mode=relay") }.build()
            raw(request).use { r ->
                mode=mode || r.headers("Set-Cookie").any { it.substringBefore(';').trim()=="mode=relay" }
                if(r.isRedirect) {
                    val next=r.header("Location")?.let(relay::resolve)
                    if(next!=relay) throw IOException("中继激活返回非预期地址")
                } else {
                    if(!r.isSuccessful || !musicPage(r)) throw IOException("中继未返回飞牛音乐")
                    return mode
                }
            }
        }
        throw IOException("中继激活重定向次数过多")
    }
    fun endpoint(input:HttpUrl):Pair<HttpUrl,Boolean> {
        if(input.host!="fnos.net") return base(input) to false
        require(input.isHttps && input.port==443) { "FN Connect 需要 HTTPS" }
        val parts=input.pathSegments.filter { it.isNotEmpty() }
        require(parts.size in 1..2 && (parts.size==1 || parts[1]=="music")) { "FN Connect 入口应为 https://fnos.net/FNID/music/" }
        val id=parts.first(); require(id.matches(Regex("[A-Za-z0-9_-]{6,64}"))) { "FN ID 无效" }
        val location=connectEndpointUrl.toHttpUrl(); val payload=JSONObject().put("fnId",id).toString()
        val now=System.currentTimeMillis().toString(); val nonce=(100000+SecureRandom().nextInt(900000)).toString()
        val signature=listOf(AUTHX_PREFIX,location.encodedPath,nonce,now,payload.md5(),"zIGtkc3dqZnJpd29qZXJqa2w7c").joinToString("_").md5()
        val grave=96.toChar()
        val response=readWithRetry {
            json(Request.Builder().url(location).post(payload.toRequestBody("application/json".toMediaType())).header("authx","nonce=$nonce&timestamp=$now&sign=$signature").header("fn-sign","trim_connect${grave}$id${grave}$now${grave}anna".sha256()).build())
        }
        val candidates=response.optJSONArray("fn") ?: throw IOException("未找到中继")
        val relays=(0 until candidates.length()).map { candidates.optString(it).lowercase() }.filter {
            it.matches(Regex("[a-z0-9.-]+")) && (it.endsWith(".fnos.net") || it.endsWith(".5ddd.com"))
        }.distinct()
        if (relays.isEmpty()) throw IOException("未找到已知域名范围内的 HTTPS 中继")
        var lastError: IOException? = null
        for (relay in relays) {
            val url = relayUrlFactory(relay)
            try {
                return url to activate(id, url)
            } catch (e: IOException) {
                lastError = e
            }
        }
        throw lastError ?: IOException("所有中继节点均不可用")
    }
    companion object {
        private val MUSIC_TITLE = Regex("""<title[^>]*>\s*(飞牛音乐|FnMusic)\s*</title>""", RegexOption.IGNORE_CASE)
        private val RETRYABLE_HTTP_CODES = setOf(408, 429, 502, 503, 504)
    }
}
internal class FnUnauthorized:IOException("飞牛会话已失效")
