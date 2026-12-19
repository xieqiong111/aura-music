package tv.prism.fn

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import okhttp3.Interceptor
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException

/** Pure stream reader with validated mid-stream Range reconnect and entity revision pinning. */
internal class FnStreamReader(
    private val start: Long,
    private val requestedLength: Long,
    private val expectedCacheRevision: String?,
    private val maxReconnects: Int = 2,
    private val openStream: (rangeHeader: String?) -> Response
) {
    private var reply: Response? = null
    private var stream: InputStream? = null
    private var currentOffset: Long = start
    private var remaining: Long = -1L
    private var expectedTotalEnd: Long? = null
    private var pinnedEntityTag: String? = null
    private var pinnedTotalSize: Long? = null
    private var reconnectAttempts: Int = 0
    private var opened: Boolean = false

    fun open(): Long {
        check(!opened)
        val end = if (requestedLength >= 0L) (start + requestedLength - 1L).also { require(it >= start) } else null
        expectedTotalEnd = end
        val range = if (start == 0L && end == null) null else "bytes=$start-${end ?: ""}"
        val response = openStream(range)
        try {
            val contentRange = validateResponse(response, start, isReconnect = false)
            val body = response.body ?: throw IOException("飞牛未返回音频")
            val type = body.contentType()?.toString().orEmpty()
            if (type.startsWith("text/") || type.contains("json")) throw IOException("服务器返回了网页或 JSON，而非音频")
            remaining = when {
                requestedLength >= 0L -> requestedLength
                body.contentLength() >= 0L -> body.contentLength()
                contentRange != null -> contentRange.end - start + 1L
                else -> -1L
            }
            pinnedEntityTag = extractEntityTag(response)
            pinnedTotalSize = extractTotalSize(response, contentRange, start)
            stream = BufferedInputStream(body.byteStream(), 32 * 1024)
            reply = response
            opened = true
            return remaining
        } catch (t: Throwable) {
            response.close()
            throw t
        }
    }

    fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return -1
        while (true) {
            val requested = if (remaining >= 0L) minOf(length.toLong(), remaining).toInt() else length
            val activeStream = stream ?: throw IOException("音频流未打开")
            val error: IOException = try {
                val n = activeStream.read(buffer, offset, requested)
                if (n >= 0) {
                    currentOffset += n
                    if (remaining > 0L) remaining -= n
                    return n
                }
                if (remaining > 0L) EOFException("音频流提前结束") else return -1
            } catch (e: InterruptedIOException) {
                throw e
            } catch (e: IOException) {
                e
            }
            if (!canReconnect() || reconnectAttempts >= maxReconnects) {
                throw error
            }
            reconnectAttempts++
            reconnect()
        }
    }

    private fun canReconnect(): Boolean = currentOffset > 0L || pinnedTotalSize != null || expectedTotalEnd != null

    private fun reconnect() {
        closeQuietly()
        val end = expectedTotalEnd ?: pinnedTotalSize?.takeIf { it > 0L }?.let { it - 1L }
        val range = "bytes=$currentOffset-${end ?: ""}"
        val response = openStream(range)
        try {
            val contentRange = validateResponse(response, currentOffset, isReconnect = true)
            val currentTag = extractEntityTag(response)
            val oldTag = pinnedEntityTag
            if (oldTag != null && currentTag != null && oldTag != currentTag) {
                throw IOException("音频内容已更改，需重新打开曲目")
            }
            val currentTotal = extractTotalSize(response, contentRange, currentOffset)
            val oldTotal = pinnedTotalSize
            if (oldTotal != null && currentTotal != null && oldTotal != currentTotal) {
                throw IOException("音频内容已更改，需重新打开曲目")
            }
            val body = response.body ?: throw IOException("飞牛未返回音频")
            val type = body.contentType()?.toString().orEmpty()
            if (type.startsWith("text/") || type.contains("json")) throw IOException("服务器返回了网页或 JSON，而非音频")
            if (remaining < 0L) {
                val fallbackTotal = oldTotal ?: currentTotal
                if (fallbackTotal != null && fallbackTotal >= currentOffset) {
                    remaining = fallbackTotal - currentOffset
                } else if (body.contentLength() >= 0L) {
                    remaining = body.contentLength()
                }
            }
            stream = BufferedInputStream(body.byteStream(), 32 * 1024)
            reply = response
        } catch (t: Throwable) {
            response.close()
            throw t
        }
    }

    private data class ContentRange(val start: Long, val end: Long, val total: Long?)

    private fun validateResponse(response: Response, expectedStart: Long, isReconnect: Boolean): ContentRange? {
        if (!isReconnect && expectedCacheRevision != null && response.isSuccessful) {
            val size = if (response.code == 206) response.header("Content-Range")?.substringAfterLast('/') else response.header("Content-Length")
            val tag = extractEntityTag(response)
            if (size == null || tag == null || "$size:$tag" != expectedCacheRevision) {
                throw IOException("音频内容已更改，需重新打开曲目")
            }
        }
        if (!response.isSuccessful) throw IOException("飞牛原始流 HTTP ${response.code}")
        if ((expectedStart > 0L || isReconnect) && response.code != 206) {
            throw IOException("服务器未接受 Range，无法定位到指定位置")
        }
        if (response.code != 206) return null
        val match = CONTENT_RANGE_REGEX.matchEntire(response.header("Content-Range").orEmpty())
            ?: throw IOException("服务器返回的字节范围无效")
        val rangeStart = match.groupValues[1].toLongOrNull() ?: throw IOException("服务器返回的起始位置不匹配")
        val rangeEnd = match.groupValues[2].toLongOrNull() ?: -1L
        if (rangeStart != expectedStart || rangeEnd < expectedStart) {
            throw IOException("服务器返回的起始位置不匹配")
        }
        val total = match.groupValues[3].takeIf { it != "*" }?.toLongOrNull()
        return ContentRange(rangeStart, rangeEnd, total)
    }

    private fun extractEntityTag(response: Response): String? =
        response.header("ETag")?.takeIf { it.startsWith('"') && it.endsWith('"') } ?: response.header("Last-Modified")

    private fun extractTotalSize(response: Response, contentRange: ContentRange?, expectedStart: Long): Long? =
        contentRange?.total ?: if (expectedStart == 0L) response.body?.contentLength()?.takeIf { it >= 0L } else null

    private fun closeQuietly() {
        try {
            reply?.close()
        } finally {
            stream = null
            reply = null
        }
    }

    fun close() {
        try {
            closeQuietly()
        } finally {
            opened = false
        }
    }

    companion object {
        private val CONTENT_RANGE_REGEX = Regex("bytes (\\d+)-(\\d+)/(\\d+|\\*)", RegexOption.IGNORE_CASE)
    }
}

/** Authenticated Range transport without exposing a cookie or NAS URL to MediaItems, resumes or remote JSON. */
@androidx.annotation.OptIn(UnstableApi::class)
class FnMediaDataSource(context:Context):BaseDataSource(true) {
    private val repo=FnMusic.get(context)
    private var reader:FnStreamReader?=null
    private var source:Uri?=null
    private var opened=false
    override fun open(dataSpec:DataSpec):Long {
        check(!opened); transferInitializing(dataSpec)
        val uri=dataSpec.uri
        require(uri.scheme=="https" && uri.host==FnMusic.HOST && uri.pathSegments.size==3 && uri.pathSegments[0]=="audio")
        val streamReader = FnStreamReader(
            start = dataSpec.position,
            requestedLength = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else -1L,
            expectedCacheRevision = dataSpec.httpRequestHeaders["X-Aura-Cache-Revision"],
            openStream = { range -> repo.openResource(uri.pathSegments[1], uri.pathSegments[2], cover = false, range = range) }
        )
        val length = streamReader.open()
        reader = streamReader
        source = uri
        opened = true
        transferStarted(dataSpec)
        return if (length >= 0L) length else C.LENGTH_UNSET.toLong()
    }
    override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
        val activeReader = reader ?: throw IOException("音频流未打开")
        val n = activeReader.read(buffer, offset, length)
        if (n < 0) return C.RESULT_END_OF_INPUT
        if (n > 0) bytesTransferred(n)
        return n
    }
    override fun getUri():Uri?=source
    override fun close() {
        try { reader?.close() } finally { reader=null;source=null;if(opened){opened=false;transferEnded()} }
    }
}
/** Only our reserved URL gets resolved. The NAS response never redirects credentials to third parties. */
class FnCoverInterceptor(private val context:Context):Interceptor {
    override fun intercept(chain:Interceptor.Chain):Response {
        val req=chain.request(); val url=req.url
        if(url.host!=FnMusic.HOST) return chain.proceed(req)
        val path=url.pathSegments
        if(req.method!="GET" || !url.isHttps || path.size!=3 || path[0]!="cover") throw IOException("无效的飞牛封面请求")
        val r=FnMusic.get(context).openResource(path[1], path[2], cover = true,
            largeCover = url.queryParameter("size") == "1024")
        // Only return an image; not an authentication HTML, error JSON, redirect, or cookie.
        if(!r.isSuccessful || r.body?.contentType()?.type!="image" || (r.body?.contentLength() ?: -1)>16*1024*1024) { val code=r.code;r.close();throw IOException("飞牛未返回可用封面 ($code)") }
        return r.newBuilder().request(req).networkResponse(null).priorResponse(null).cacheResponse(null).removeHeader("Set-Cookie").removeHeader("Location").build()
    }
}
