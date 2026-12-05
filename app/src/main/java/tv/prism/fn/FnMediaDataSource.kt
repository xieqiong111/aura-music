package tv.prism.fn

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import okhttp3.Interceptor
import okhttp3.Response
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/** Authenticated Range transport without exposing a cookie or NAS URL to MediaItems, resumes or remote JSON. */
@androidx.annotation.OptIn(UnstableApi::class)
class FnMediaDataSource(context:Context):BaseDataSource(true) {
    private val repo=FnMusic.get(context)
    private var reply:Response?=null
    private var stream:InputStream?=null
    private var source:Uri?=null
    private var remaining=C.LENGTH_UNSET.toLong()
    private var opened=false
    override fun open(dataSpec:DataSpec):Long {
        check(!opened); transferInitializing(dataSpec)
        val uri=dataSpec.uri
        require(uri.scheme=="https" && uri.host==FnMusic.HOST && uri.pathSegments.size==3 && uri.pathSegments[0]=="audio")
        val start=dataSpec.position
        val end=if(dataSpec.length!=C.LENGTH_UNSET.toLong()) (start + dataSpec.length - 1).also { require(it >= start) } else null
        val range=if(start==0L && end==null) null else "bytes=$start-${end?:""}"
        val response=repo.openResource(uri.pathSegments[1],uri.pathSegments[2],cover=false,range=range)
        try {
            val expected=dataSpec.httpRequestHeaders["X-Aura-Cache-Revision"]
            if(expected!=null && response.isSuccessful) {
                val size=if(response.code==206) response.header("Content-Range")?.substringAfterLast('/') else response.header("Content-Length")
                val tag=response.header("ETag")?.takeIf {it.startsWith('"') && it.endsWith('"')} ?: response.header("Last-Modified")
                if(size==null || tag==null || "$size:$tag"!=expected) throw IOException("音频内容已更改，需重新打开曲目")
            }
            if(!response.isSuccessful) throw IOException("飞牛原始流 HTTP ${response.code}")
            if(start>0 && response.code!=206) throw IOException("服务器未接受 Range，无法定位到指定位置")
            val m=if(response.code==206) Regex("bytes (\\d+)-(\\d+)/(?:\\d+|\\*)",RegexOption.IGNORE_CASE).matchEntire(response.header("Content-Range").orEmpty()) ?: throw IOException("服务器返回的字节范围无效") else null
            if(m!=null && (m.groupValues[1].toLongOrNull()!=start || (m.groupValues[2].toLongOrNull()?:-1)<start)) throw IOException("服务器返回的起始位置不匹配")
            val body=response.body ?: throw IOException("飞牛未返回音频")
            val type=body.contentType()?.toString().orEmpty()
            if(type.startsWith("text/") || type.contains("json")) throw IOException("服务器返回了网页或 JSON，而非音频")
            remaining=when {
                dataSpec.length != C.LENGTH_UNSET.toLong()->dataSpec.length
                body.contentLength()>=0->body.contentLength()
                m!=null->m.groupValues[2].toLong()-start+1
                else->C.LENGTH_UNSET.toLong()
            }
            stream=body.byteStream();source=uri;reply=response;opened=true;transferStarted(dataSpec)
            return remaining
        } catch(t:Throwable) {response.close();throw t}
    }
    override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
        if(length==0) return 0
        if(remaining==0L)return C.RESULT_END_OF_INPUT
        val requested=if(remaining>=0) minOf(length.toLong(),remaining).toInt() else length
        val n=stream?.read(buffer,offset,requested) ?: throw IOException("音频流未打开")
        if(n<0) { if(remaining>0)throw EOFException("音频流提前结束");return C.RESULT_END_OF_INPUT }
        if(remaining>0)remaining-=n;bytesTransferred(n);return n
    }
    override fun getUri():Uri?=source
    override fun close() {
        try { reply?.close() } finally { stream=null;reply=null;source=null;if(opened){opened=false;transferEnded()} }
    }
}
/** Only our reserved URL gets resolved. The NAS response never redirects credentials to third parties. */
class FnCoverInterceptor(private val context:Context):Interceptor {
    override fun intercept(chain:Interceptor.Chain):Response {
        val req=chain.request(); val url=req.url
        if(url.host!=FnMusic.HOST) return chain.proceed(req)
        val path=url.pathSegments
        if(req.method!="GET" || !url.isHttps || path.size!=3 || path[0]!="cover") throw IOException("无效的飞牛封面请求")
        val r=FnMusic.get(context).openResource(path[1],path[2],cover=true)
        // Only return an image; not an authentication HTML, error JSON, redirect, or cookie.
        if(!r.isSuccessful || r.body?.contentType()?.type!="image" || (r.body?.contentLength() ?: -1)>16*1024*1024) { val code=r.code;r.close();throw IOException("飞牛未返回可用封面 ($code)") }
        return r.newBuilder().request(req).networkResponse(null).priorResponse(null).cacheResponse(null).removeHeader("Set-Cookie").removeHeader("Location").build()
    }
}
