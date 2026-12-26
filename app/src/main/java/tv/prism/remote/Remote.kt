package tv.prism.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.Collections
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import tv.prism.BuildConfig
import tv.prism.sources.Plugins
import tv.prism.sources.SyncResult
import tv.prism.sources.Plugin
import tv.prism.library.Song
import tv.prism.playback.audioQualityLabel
import tv.prism.playback.PlaybackPhase
import tv.prism.sources.AccountFeedCacheExpiredException
import tv.prism.sources.AccountFeedEntryEligibility
import tv.prism.sources.AccountFeedPage
import tv.prism.sources.AccountFeedType
import tv.prism.sources.AccountPlaylistItem
import tv.prism.sources.PluginReplacement
import tv.prism.sources.accountFeedEligibility
import tv.prism.sources.cachedAccountInfo
import tv.prism.sources.clearAccountInfo
import tv.prism.sources.fetchAccountInfo
import tv.prism.sources.isCredentialKey

private val EXCLUDED_LAN_IFACE_PREFIXES = listOf(
    "tun", "tap", "ppp", "rmnet", "ccmni", "wwan", "clat", "v4-",
    "dummy", "p2p", "lo", "sit", "ip6tnl", "ip_vti", "xfrm", "r_submix",
)

private fun lanInterfacePriority(name: String): Int = when {
    name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan") ||
        name.startsWith("softap") || name.startsWith("wifi") || name.startsWith("wl") ||
        name.startsWith("mlan") -> 0
    name.startsWith("eth") || name.startsWith("en") || name.startsWith("usb") ||
        name.startsWith("rndis") -> 1
    else -> 2
}

private fun privateIpv4Priority(hostAddress: String): Int = when {
    hostAddress.startsWith("192.168.") -> 0
    hostAddress.startsWith("172.") -> 1
    else -> 2
}

private fun resolveLanIpv4Address(context: Context? = null): String? {
    if (context != null) {
        val fromActive = runCatching {
            val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
                ?: return@runCatching null
            val active = cm.activeNetwork ?: return@runCatching null
            val caps = cm.getNetworkCapabilities(active) ?: return@runCatching null
            val lanTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            val blockedTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            if (!lanTransport || blockedTransport) return@runCatching null
            cm.getLinkProperties(active)?.linkAddresses
                ?.mapNotNull { it.address as? Inet4Address }
                ?.filter { it.isSiteLocalAddress && !it.isLoopbackAddress }
                ?.mapNotNull { it.hostAddress }
                ?.minByOrNull(::privateIpv4Priority)
        }.getOrNull()
        if (!fromActive.isNullOrBlank()) return fromActive
    }
    val interfaces = runCatching {
        NetworkInterface.getNetworkInterfaces()?.let { Collections.list(it) }.orEmpty()
    }.getOrDefault(emptyList())
    return interfaces.asSequence()
        .filter { iface ->
            val name = iface.name?.lowercase(Locale.ROOT).orEmpty()
            runCatching { iface.isUp && !iface.isLoopback && !iface.isPointToPoint }.getOrDefault(false) &&
                EXCLUDED_LAN_IFACE_PREFIXES.none { prefix -> name.startsWith(prefix) }
        }
        .flatMap { iface ->
            val ifaceRank = lanInterfacePriority(iface.name?.lowercase(Locale.ROOT).orEmpty())
            Collections.list(iface.inetAddresses).asSequence()
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress && !it.isLoopbackAddress }
                .mapNotNull { addr ->
                    val host = addr.hostAddress ?: return@mapNotNull null
                    Triple(ifaceRank, privateIpv4Priority(host), host)
                }
        }
        .minWithOrNull(compareBy<Triple<Int, Int, String>>({ it.first }, { it.second }))
        ?.third
}

/**
 * A short lived, token protected page on the LAN.
 *
 * Two modes share one server: a one-shot form (plugin configuration, which still needs a
 * keyboard) and a live remote panel. The remote panel polls [snapshot] and posts commands to
 * [command]; both are marshalled to the main thread because they touch playback and Compose state.
 */
class PhoneInput(
    private val context: Context,
    private val fields: List<Pair<String, String>> = emptyList(),
    private val snapshot: ((clientId: String) -> String)? = null,
    private val command: (suspend (clientId: String, String) -> String)? = null,
    private val initialValues: Map<String, String> = emptyMap(),
    private val formTitle: String = "填写配置",
    private val formMessage: String = "留空的配置项不修改。填写后回到电视确认并保存。",
    private val theme: String = "gold",
    private val allowRepeatSubmit: Boolean = false,
    private val onClientActivity: ((clientId: String, kind: String) -> Unit)? = null,
    private val cover: ((songKey: String) -> Pair<String, ByteArray>?)? = null,
    private val lyricsProvider: ((songKey: String) -> String)? = null,
    private val submit: (Map<String, String>) -> Unit = {},
) : AutoCloseable {
    init { require(fields.size <= 30) { "扫码输入最多支持 30 个字段" } }
    private val address = resolveLanIpv4Address(context)
        ?: throw IllegalStateException("未找到局域网地址，请先连接 Wi-Fi 或开启热点")
    private val remote = snapshot != null
    // Debug sessions have separate, stable ADB ports; a form never interrupts the remote.
    private val socket = ServerSocket().apply {
        try {
            reuseAddress = true
            bind(InetSocketAddress(address, 0))
            soTimeout = 1000
        } catch (e: Exception) { close(); throw e }
    }
    /* Dedicated acceptor + enough workers so speculative browser preconnect sockets or multiple party phones never starve /state polling. */
    private val acceptor = Executors.newSingleThreadExecutor()
    private val workers = Executors.newFixedThreadPool(12)
    private val main = Handler(Looper.getMainLooper())
    private val used = AtomicBoolean(false)
    private val template = context.applicationContext.assets.open(if (remote) "phone_remote.html" else "phone_input.html")
        .bufferedReader().use { it.readText() }
    private val token = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it.toInt() and 255) }
    private val scriptNonce = ByteArray(18).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it.toInt() and 255) }
    val url = "http://$address:${socket.localPort}/$token"
    val qr: Bitmap = qrCodeBitmap(url)

    init { acceptor.execute {
        while (!socket.isClosed) {
            try {
                val client = socket.accept()
                workers.execute { runCatching { handle(client) } }
            } catch (_: java.net.SocketTimeoutException) {
            } catch (_: Exception) { if (socket.isClosed) break }
        }
    } }

    private fun <T> onMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            check(!socket.isClosed) { "会话已结束" }
            return block()
        }
        val latch = CountDownLatch(1)
        @Suppress("UNCHECKED_CAST") val holder = arrayOfNulls<Any>(1) as Array<T?>
        var error: Throwable? = null
        main.post {
            try {
                check(!socket.isClosed) { "会话已结束" }
                holder[0] = block()
            } catch (t: Throwable) { error = t } finally { latch.countDown() }
        }
        check(latch.await(3, TimeUnit.SECONDS)) { "电视未响应" }
        error?.let { throw it }
        @Suppress("UNCHECKED_CAST") return holder[0] as T
    }

    private fun handle(socket: Socket) {
        socket.use { client ->
        var authorized = false
        var receivedAnyByte = false
        try {
            client.soTimeout = CLIENT_READ_TIMEOUT_MS
            val input = client.getInputStream().buffered()
            fun line(): String {
                val bytes = java.io.ByteArrayOutputStream()
                while (bytes.size() < 8192) {
                    val b = input.read()
                    if (b < 0) break
                    receivedAnyByte = true
                    if (b == 10) break
                    if (b != 13) bytes.write(b)
                }
                require(bytes.size() < 8192) { "请求过大" }
                return bytes.toString("UTF-8")
            }
            fun body(length: Int): String {
                val bytes = ByteArray(length); var offset = 0
                while (offset < length) {
                    val n = input.read(bytes, offset, length - offset)
                    require(n > 0) { "请求中断" }
                    receivedAnyByte = true
                    offset += n
                }
                return bytes.toString(Charsets.UTF_8)
            }
            val requestLine = line()
            if (!receivedAnyByte) return
            val request = requestLine.split(' ')
            val rawPath = request.getOrNull(1) ?: ""
            val path = rawPath.substringBefore('?')
            require(request.size >= 2) { "无效请求" }
            val headers = mutableMapOf<String, String>()
            while (true) { val h = line(); if (h.isEmpty()) break; require(headers.size < 64) { "请求头过多" }; val i = h.indexOf(':'); if (i > 0) headers[h.substring(0, i).lowercase()] = h.substring(i + 1).trim() }
            val hostHeader = headers["host"]
            val forwarded = client.inetAddress.isLoopbackAddress && hostHeader in setOf("127.0.0.1:${socket.localPort}", "localhost:${socket.localPort}")
            require(hostHeader == "$address:${socket.localPort}" || forwarded) { "无效主机" }
            val origin = headers["origin"]
            require(origin == null || origin == "http://$hostHeader") { "无效来源" }
            // A stable local entry for an explicitly opened debug session. LAN clients and
            // release builds still need the random token; only GET may use this alias.
            val isCover = path == "/$token/cover"
            val isLyrics = path == "/$token/lyrics"
            val isState = path == "/$token/state"
            val isAction = path == "/$token/action"
            require(path == "/$token" || isState || isAction || isCover || isLyrics) { "无效地址" }
            authorized = true

            val queryString = rawPath.substringAfter('?', "")
            val cidParam = queryString.split('&').firstNotNullOfOrNull { part ->
                val pair = part.split('=', limit = 2)
                if (pair.size == 2 && pair[0] == "cid") runCatching { URLDecoder.decode(pair[1], "UTF-8") }.getOrNull() else null
            }?.takeIf { CLIENT_ID_PATTERN.matches(it) }
            val keyParam = queryString.split('&').firstNotNullOfOrNull { part ->
                val pair = part.split('=', limit = 2)
                if (pair.size == 2 && pair[0] == "k") runCatching { URLDecoder.decode(pair[1], "UTF-8") }.getOrNull() else null
            }?.take(512).orEmpty()
            val fallbackClientId = "${client.inetAddress.hostAddress.orEmpty()}|${headers["user-agent"].orEmpty().take(80)}"
            val clientId = cidParam ?: fallbackClientId
            val length = headers["content-length"]?.toIntOrNull() ?: 0
            /* A restore upload carries a whole backup JSON (up to 4 MB raw, slightly larger after
               JSON string escaping); form inputs support up to 30 fields of 4 KiB each. */
            val bodyLimit = if (isAction) 6 * 1024 * 1024 else 131_072
            require(length in 0..bodyLimit) { "请求过大" }

            when {
                request[0] == "GET" && isCover -> {
                    val result = cover?.invoke(keyParam)
                    if (result != null) {
                        replyBytes(client, 200, result.first, result.second, "private, max-age=300")
                    } else {
                        replyBytes(client, 404, "text/plain; charset=utf-8", "Not Found".toByteArray(Charsets.UTF_8))
                    }
                }
                request[0] == "GET" && isLyrics -> {
                    val json = lyricsProvider?.let { lp -> onMain { lp(keyParam) } }
                        ?: """{"songKey":"","subLyrics":false,"lines":[]}"""
                    reply(client, 200, "application/json; charset=utf-8", json)
                }
                request[0] == "GET" && isState -> {
                    onClientActivity?.let { cb -> main.post { cb(clientId, "state") } }
                    val json = snapshot?.let { snap -> onMain { snap(clientId) } } ?: error("遥控不可用")
                    reply(client, 200, "application/json; charset=utf-8", json)
                }
                request[0] == "GET" && !isAction -> {
                    onClientActivity?.let { cb -> main.post { cb(clientId, "page") } }
                    val html = if (remote) template.replace("{{base}}", JSONObject.quote("/$token")).replace("{{nonce}}", scriptNonce)
                    else {
                        val inputs = fields.mapIndexed { index, (key, label) ->
                            val secret = isCredentialKey(key)
                            val isUrl = key.equals("url", ignoreCase = true)
                            val initial = if (secret) "" else initialValues[key].orEmpty().take(4096)
                            val placeholder = when {
                                isUrl -> "粘贴链接，支持直接粘贴整段分享文案"
                                secret -> "粘贴或输入凭据内容"
                                else -> "输入${escape(label)}"
                            }
                            "<div class=\"field-block\">" +
                                "<div class=\"field-head\"><label for=\"field-$index\">${escape(label)}</label>" +
                                "<span class=\"field-tools\">" +
                                (if (secret) "<button type=\"button\" class=\"chip-btn\" data-secret-toggle=\"field-$index\" aria-pressed=\"false\">显示</button>" else "") +
                                "<button type=\"button\" class=\"chip-btn\" data-clear-field=\"field-$index\"${if (initial.isEmpty()) " hidden" else ""}>清空</button>" +
                                "</span></div>" +
                                "<input id=\"field-$index\" type=\"${if (secret) "password" else if (isUrl) "url" else "text"}\" name=\"${escape(key)}\" maxlength=\"4096\" autocomplete=\"off\" placeholder=\"$placeholder\"${if (isUrl) " data-url-field=\"1\"" else ""} value=\"${escape(initial)}\">" +
                                "<p class=\"field-hint\" data-hint-for=\"field-$index\" hidden></p>" +
                                "</div>"
                        }.joinToString("")
                        inputPage(formTitle, formMessage,
                            "<form method=\"post\" action=\"/$token\">$inputs<button type=\"submit\">填写到电视</button></form>")
                    }
                    reply(client, 200, "text/html; charset=utf-8", html)
                }
                request[0] == "POST" && isAction -> {
                    require(command != null) { "遥控不可用" }
                    /* JSON is not a simple form content type, so a cross-site form cannot reach this. */
                    require(headers["content-type"]?.startsWith("application/json") == true) { "无效请求" }
                    /* Commands are tiny; the large case is the backup restore upload. */
                    require(length in 1..(6 * 1024 * 1024)) { "请求过大" }
                    if (headers["expect"]?.equals("100-continue", ignoreCase = true) == true) {
                        client.getOutputStream().apply { write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray()); flush() }
                    }
                    val payload = body(length)
                    val actionCid = runCatching { JSONObject(payload).optString("cid") }.getOrNull()
                        ?.takeIf { CLIENT_ID_PATTERN.matches(it) } ?: clientId
                    onClientActivity?.let { cb -> main.post { cb(actionCid, "action") } }
                    // Only the HTTP worker waits; commands may suspend for backup IO.
                    val result = runBlocking {
                        withTimeout(30_000) {
                            withContext(Dispatchers.Main) {
                                check(!this@PhoneInput.socket.isClosed) { "会话已结束" }
                                command!!.invoke(actionCid, payload)
                            }
                        }
                    }
                    reply(client, 200, "application/json; charset=utf-8", result)
                }
                request[0] == "POST" && !isState -> {
                    require(fields.isNotEmpty()) { "无效请求" }
                    require(headers["content-type"]?.startsWith("application/x-www-form-urlencoded") == true) { "无效请求" }
                    require(length in 1..131_072) { "请求过大" }
                    if (headers["expect"]?.equals("100-continue", ignoreCase = true) == true) {
                        client.getOutputStream().apply { write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray()); flush() }
                    }
                    val data = body(length).split('&').mapNotNull { part ->
                        val pair = part.split('=', limit = 2); if (pair.size != 2) null else URLDecoder.decode(pair[0], "UTF-8") to URLDecoder.decode(pair[1], "UTF-8")
                    }.toMap().filterKeys { key -> fields.any { it.first == key } }
                    require(data.values.all { it.length <= 4096 })
                    if (!allowRepeatSubmit) require(used.compareAndSet(false, true)) { "输入已完成" }
                    try {
                        val doneHtml = if (allowRepeatSubmit) {
                            "<div class=\"result-mark\" aria-hidden=\"true\"><svg viewBox=\"0 0 24 24\"><path d=\"m5 12 4 4 10-10\"/></svg></div>" +
                                "<a class=\"button\" href=\"/$token\">继续修改或重新填写</a>"
                        } else {
                            "<div class=\"result-mark\" aria-hidden=\"true\"><svg viewBox=\"0 0 24 24\"><path d=\"m5 12 4 4 10-10\"/></svg></div>"
                        }
                        reply(client, 200, "text/html; charset=utf-8", inputPage("已发送到电视", "已回填电视输入框，尚未执行操作。请回到电视确认。", doneHtml))
                    } finally {
                        // The submit callback shuts the input service down: send the result
                        // page first; a dropped connection still submits what was received.
                        main.post { submit(data) }
                    }
                }
                else -> reply(client, 405, "text/plain; charset=utf-8", "Method Not Allowed")
            }
        } catch (e: Exception) {
            // Speculative browser preconnect sockets close or time out before sending any bytes;
            // silently drop them instead of writing an HTTP 400 error into a pooled connection.
            if (!receivedAnyByte) return
            val errorMessage = when (e) {
                is java.net.SocketTimeoutException -> "连接超时，请返回重试"
                else -> e.message
            }
            runCatching {
                if (!remote && authorized) {
                    val content = if (used.get()) "<p>此输入已完成，请回到电视继续操作。</p>"
                        else "<a class=\"button\" href=\"/$token\">返回填写</a>"
                    reply(client, 400, "text/html; charset=utf-8", inputPage("未能发送", errorMessage ?: "请检查填写内容后重试。", content))
                } else if (remote && authorized) {
                    reply(client, 400, "application/json; charset=utf-8", JSONObject().put("ok", false).put("error", errorMessage ?: "请求失败").toString())
                } else reply(client, 400, "text/plain; charset=utf-8", errorMessage ?: "Bad Request")
            }
        }
        }
    }

    private fun inputPage(title: String, message: String, content: String): String = template
        .replace("{{nonce}}", token)
        .replace("{{theme}}", escape(theme))
        .replace("{{title}}", escape(title))
        .replace("{{message}}", escape(message))
        .replace("{{content}}", content)

    private fun reply(client: Socket, code: Int, type: String, body: String) {
        replyBytes(client, code, type, body.toByteArray(Charsets.UTF_8), "no-store")
    }

    private fun replyBytes(
        client: Socket,
        code: Int,
        type: String,
        bytes: ByteArray,
        cacheControl: String = "no-store",
    ) {
        val status = when (code) {
            200 -> "OK"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            else -> "Bad Request"
        }
        val csp = if (remote)
            "default-src 'none'; style-src 'unsafe-inline'; script-src 'nonce-$scriptNonce'; connect-src 'self'; img-src 'self' data:; form-action 'self'; base-uri 'none'; frame-ancestors 'none'"
        else
            "default-src 'none'; style-src 'unsafe-inline'; script-src 'nonce-$token'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'"
        client.getOutputStream().apply {
            write("HTTP/1.1 $code $status\r\nContent-Type: $type\r\nCache-Control: $cacheControl\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: $csp\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(bytes); flush()
        }
    }

    override fun close() {
        runCatching { socket.close() }
        acceptor.shutdownNow()
        workers.shutdownNow()
    }
    companion object {
        private const val CLIENT_READ_TIMEOUT_MS = 15_000
        private const val DEBUG_REMOTE_PORT = 8765
        private const val DEBUG_FORM_PORT = 8766
        private val CLIENT_ID_PATTERN = Regex("^[A-Za-z0-9_-]{1,32}$")
        private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    }
}

/** Rendered locally with crisp rounded modules and high error correction for instant phone scanning. */
fun qrCodeBitmap(text: String, size: Int = 320, reserveCenter: Boolean = false): Bitmap {
    val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")
    val qr = Encoder.encode(text, ErrorCorrectionLevel.H, hints)
    val matrix = qr.matrix ?: error("二维码生成失败")
    val modules = matrix.width
    val quiet = 2
    val total = modules + quiet * 2
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    val cell = size.toFloat() / total.toFloat()
    val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF101114.toInt() }
    val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }

    fun inFinder(x: Int, y: Int): Boolean =
        (x < 7 && y < 7) || (x >= modules - 7 && y < 7) || (x < 7 && y >= modules - 7)

    fun drawFinder(mx: Int, my: Int) {
        val left = (mx + quiet) * cell
        val top = (my + quiet) * cell
        val outer = cell * 7f
        val midInset = cell
        val innerInset = cell * 2f
        canvas.drawRoundRect(RectF(left, top, left + outer, top + outer), cell * 1.6f, cell * 1.6f, darkPaint)
        canvas.drawRoundRect(RectF(left + midInset, top + midInset, left + outer - midInset, top + outer - midInset), cell * 1.05f, cell * 1.05f, lightPaint)
        canvas.drawRoundRect(RectF(left + innerInset, top + innerInset, left + outer - innerInset, top + outer - innerInset), cell * 0.8f, cell * 0.8f, darkPaint)
    }

    drawFinder(0, 0)
    drawFinder(modules - 7, 0)
    drawFinder(0, modules - 7)

    val inset = cell * 0.08f
    val radius = cell * 0.36f
    val halfClear = if (reserveCenter) (modules * 0.105f).toInt().coerceIn(3, 4) else -1
    val mid = modules / 2
    val rect = RectF()
    for (y in 0 until modules) {
        for (x in 0 until modules) {
            if (inFinder(x, y) || matrix.get(x, y).toInt() != 1) continue
            if (halfClear >= 0 && kotlin.math.abs(x - mid) <= halfClear && kotlin.math.abs(y - mid) <= halfClear) continue
            val l = (x + quiet) * cell + inset
            val t = (y + quiet) * cell + inset
            rect.set(l, t, l + cell - inset * 2f, t + cell - inset * 2f)
            canvas.drawRoundRect(rect, radius, radius, darkPaint)
        }
    }
    return bitmap
}

internal class PhoneRemoteCommands(
    private val isRestoring: () -> Boolean,
    private val isPartyMode: () -> Boolean = { false },
    private val playback: Playback,
    private val search: Search,
    private val sources: Sources,
    private val app: App,
    val accountFeeds: AccountFeeds? = null,
    private val aura: (suspend (String, String) -> String)? = null,
) {
    data class Playback(
        val toggle: () -> Unit,
        val step: (Int) -> Unit,
        val favorite: () -> Unit,
        val seek: (Long) -> Unit,
        val playQueueItem: (index: Int, key: String) -> Unit,
        val queuePage: (Int) -> Unit,
        val removeQueue: (clientId: String, index: Int, key: String) -> Unit = { _, _, _ -> },
        val availableQualities: () -> List<String> = { emptyList() },
        val quality: (String) -> Unit,
        val mv: ((Boolean) -> Unit)? = null,
        val mvAction: ((String) -> Unit)? = null,
    )

    data class Search(
        val start: (clientId: String, query: String) -> Unit,
        val select: (clientId: String, generation: Int, key: String, play: Boolean, next: Boolean, guest: String) -> Unit,
        val more: (clientId: String) -> Unit,
        val type: (String) -> Unit,
        val source: (clientId: String, id: String) -> Unit,
        val subscription: (String) -> Unit,
    )

    data class App(
        val preference: (key: String, value: String) -> Unit,
        val toggleMiniLyrics: () -> Unit,
        val homeShelf: (id: String, visible: Boolean) -> Unit,
        val showPlayer: (Boolean) -> Unit,
        val page: (String) -> Unit,
        val backup: suspend () -> String,
        val restore: (String) -> Unit,
        val testGithubProxy: (suspend (String) -> Pair<Boolean, String>)? = null,
    )

    data class AccountSheetPage(
        val title: String,
        val subtitle: String,
        val artwork: String,
        val songs: List<Song>,
        val page: Int,
        val hasMore: Boolean,
    )

    data class AccountFeeds(
        val resolvePlugin: (pluginId: String) -> Plugin?,
        val revisionOf: (plugin: Plugin) -> String,
        val sessionRevisionOf: (plugin: Plugin) -> String = revisionOf,
        val fetchFeed: suspend (plugin: Plugin, type: AccountFeedType, append: Boolean, forceRefresh: Boolean, basePage: AccountFeedPage?) -> AccountFeedPage,
        val fetchSheetPage: suspend (plugin: Plugin, rawItem: JSONObject, page: Int) -> AccountSheetPage,
        val openSheetOnTv: (plugin: Plugin, rawItem: JSONObject) -> Unit,
        val playSingle: (song: Song) -> Unit,
        val playCollection: (songs: List<Song>, shuffle: Boolean) -> Unit,
        val enqueueSong: (song: Song, next: Boolean) -> Boolean,
        val playPersonalRadar: (plugin: Plugin, songs: List<Song>, startIndex: Int, loadedPage: Int, hasMore: Boolean, shuffle: Boolean) -> Unit = { _, songs, startIndex, _, _, shuffle ->
            if (shuffle || startIndex <= 0) playCollection(songs, shuffle) else playSingle(songs[startIndex])
        },
    )

    private sealed class FeedTokenEntry {
        abstract val pluginId: String
        abstract val revision: String
        abstract val feedPage: AccountFeedPage?

        class Playlists(
            override val pluginId: String,
            override val revision: String,
            val playlists: List<AccountPlaylistItem>,
            override val feedPage: AccountFeedPage? = null,
        ) : FeedTokenEntry()

        class Tracks(
            override val pluginId: String,
            override val revision: String,
            val songs: List<Song>,
            val sourceRawItem: JSONObject? = null,
            val title: String = "",
            val subtitle: String = "",
            val artwork: String = "",
            val feedType: AccountFeedType? = null,
            val loadedPage: Int = 1,
            val hasMore: Boolean = false,
            override val feedPage: AccountFeedPage? = null,
        ) : FeedTokenEntry()
    }

    private val feedTokenLock = Any()
    private val feedTokenRandom = SecureRandom()
    private val feedTokens = LinkedHashMap<String, FeedTokenEntry>(64, 0.75f, true)

    private sealed class TokenLookup {
        class Found(val plugin: Plugin, val entry: FeedTokenEntry) : TokenLookup()
        class Failed(val errorJson: String) : TokenLookup()
    }

    private fun storeFeedToken(entry: FeedTokenEntry, existingToken: String? = null): String = synchronized(feedTokenLock) {
        val token = existingToken?.takeIf { it.isNotBlank() } ?: ByteArray(12).also { feedTokenRandom.nextBytes(it) }
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        feedTokens[token] = entry
        while (feedTokens.size > MAX_FEED_TOKENS) {
            val eldest = feedTokens.entries.iterator().next().key
            feedTokens.remove(eldest)
        }
        token
    }

    private fun getFeedToken(token: String): FeedTokenEntry? = synchronized(feedTokenLock) {
        feedTokens[token]
    }

    private fun removeFeedToken(token: String) = synchronized(feedTokenLock) {
        feedTokens.remove(token)
    }

    private fun feedError(message: String, code: String? = null): String =
        JSONObject()
            .put("ok", false)
            .apply { if (!code.isNullOrBlank()) put("code", code) }
            .put("error", message)
            .put("message", message)
            .toString()

    private fun resolveValidToken(feeds: AccountFeeds, token: String): TokenLookup {
        if (token.isBlank()) return TokenLookup.Failed(feedError(TOKEN_EXPIRED_ERROR, CODE_TOKEN_EXPIRED))
        val entry = getFeedToken(token)
            ?: return TokenLookup.Failed(feedError(TOKEN_EXPIRED_ERROR, CODE_TOKEN_EXPIRED))
        val plugin = feeds.resolvePlugin(entry.pluginId)
        if (plugin == null || !plugin.enabled || feeds.sessionRevisionOf(plugin) != entry.revision) {
            removeFeedToken(token)
            return TokenLookup.Failed(feedError(STALE_FEED_ERROR, CODE_SESSION_CHANGED))
        }
        return TokenLookup.Found(plugin, entry)
    }

    private fun playlistItemsJson(playlists: List<AccountPlaylistItem>): JSONArray =
        JSONArray().also { arr ->
            playlists.forEachIndexed { index, item ->
                arr.put(
                    JSONObject()
                        .put("index", index)
                        .put("id", item.id)
                        .put("title", item.title)
                        .put("artist", item.artist)
                        .put("artwork", item.artwork)
                        .put("worksNum", item.worksNum ?: JSONObject.NULL)
                        .put("description", item.description),
                )
            }
        }

    private fun trackItemsJson(songs: List<Song>): JSONArray =
        JSONArray().also { arr ->
            songs.forEachIndexed { index, song ->
                arr.put(
                    JSONObject()
                        .put("index", index)
                        .put("key", song.key)
                        .put("title", song.title)
                        .put("artist", song.artist)
                        .put("album", song.album)
                        .put("artwork", song.artwork)
                        .put("duration", song.durationLabel)
                        .put("hasMv", song.hasMv),
                )
            }
        }

    private suspend fun handleAccountFeed(value: String): String {
        val feeds = accountFeeds ?: return feedError("当前暂不支持账号内容")
        val payload = JSONObject(value)
        val pluginId = payload.optString("id").trim()
        val type = AccountFeedType.parse(payload.optString("kind")) ?: return feedError("未知账号内容类型")
        val append = payload.optBoolean("append", false)
        val refresh = payload.optBoolean("refresh", false)
        val existingToken = payload.optString("token").trim()
        val plugin = feeds.resolvePlugin(pluginId) ?: return feedError("音源不存在", CODE_SESSION_CHANGED)
        if (!plugin.enabled) return feedError("该音源已停用，请先启用", CODE_SESSION_CHANGED)
        if (!type.isSupportedBy(plugin.capabilities)) return feedError("该音源不支持${type.title}", CODE_SESSION_CHANGED)
        val expectedSessionRevision = feeds.sessionRevisionOf(plugin)
        val expectedCacheRevision = feeds.revisionOf(plugin)
        val basePage = if (append && existingToken.isNotEmpty()) {
            getFeedToken(existingToken)?.feedPage?.takeIf { it.pluginId == plugin.id && it.type == type }
        } else null
        val page = try {
            feeds.fetchFeed(plugin, type, append, refresh, basePage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AccountFeedCacheExpiredException) {
            return feedError(e.message?.takeIf { it.isNotBlank() } ?: CACHE_EXPIRED_ERROR, CODE_CACHE_EXPIRED)
        } catch (e: Exception) {
            return feedError(e.message?.takeIf { it.isNotBlank() } ?: "加载失败")
        }
        val latest = feeds.resolvePlugin(plugin.id)
        if (latest == null || !latest.enabled || !type.isSupportedBy(latest.capabilities) ||
            feeds.sessionRevisionOf(latest) != expectedSessionRevision
        ) {
            return feedError(STALE_FEED_ERROR, CODE_SESSION_CHANGED)
        }
        if (feeds.revisionOf(latest) != expectedCacheRevision ||
            (page.revision.isNotBlank() && page.revision != expectedCacheRevision)
        ) {
            return feedError(CACHE_EXPIRED_ERROR, CODE_CACHE_EXPIRED)
        }
        val token = if (type.isPlaylistFeed) {
            storeFeedToken(
                FeedTokenEntry.Playlists(
                    pluginId = latest.id,
                    revision = expectedSessionRevision,
                    playlists = page.playlists,
                    feedPage = page,
                ),
            )
        } else {
            storeFeedToken(
                FeedTokenEntry.Tracks(
                    pluginId = latest.id,
                    revision = expectedSessionRevision,
                    songs = page.songs,
                    title = type.title,
                    feedType = type,
                    loadedPage = page.loadedPage,
                    hasMore = page.hasMore,
                    feedPage = page,
                ),
            )
        }
        return JSONObject()
            .put("ok", true)
            .put("kind", type.wireValue)
            .put("title", type.title)
            .put("pluginId", latest.id)
            .put("pluginName", latest.displayName)
            .put("isPlaylist", type.isPlaylistFeed)
            .put("token", token)
            .put("page", page.loadedPage)
            .put("isEnd", !page.hasMore)
            .put("items", if (type.isPlaylistFeed) playlistItemsJson(page.playlists) else trackItemsJson(page.songs))
            .toString()
    }

    private suspend fun handleAccountFeedSheet(value: String): String {
        val feeds = accountFeeds ?: return feedError("当前暂不支持账号内容")
        val payload = JSONObject(value)
        val existingSheetToken = payload.optString("sheetToken").trim()
        if (existingSheetToken.isNotEmpty()) {
            val resolved = when (val lookup = resolveValidToken(feeds, existingSheetToken)) {
                is TokenLookup.Found -> lookup
                is TokenLookup.Failed -> return lookup.errorJson
            }
            val plugin = resolved.plugin
            val entry = resolved.entry
            if (entry !is FeedTokenEntry.Tracks || entry.sourceRawItem == null) {
                removeFeedToken(existingSheetToken)
                return feedError(TOKEN_EXPIRED_ERROR, CODE_TOKEN_EXPIRED)
            }
            val requestedPage = payload.optInt("page", entry.loadedPage + 1).coerceAtLeast(1)
            val sheetPage = try {
                feeds.fetchSheetPage(plugin, JSONObject(entry.sourceRawItem.toString()), requestedPage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return feedError(e.message?.takeIf { it.isNotBlank() } ?: "加载歌单失败")
            }
            val latest = feeds.resolvePlugin(plugin.id)
            if (latest == null || !latest.enabled || feeds.sessionRevisionOf(latest) != entry.revision) {
                removeFeedToken(existingSheetToken)
                return feedError(STALE_FEED_ERROR, CODE_SESSION_CHANGED)
            }
            val merged = if (requestedPage <= 1) {
                sheetPage.songs.distinctBy { it.key }.take(MAX_SHEET_SONGS)
            } else {
                (entry.songs + sheetPage.songs).distinctBy { it.key }.take(MAX_SHEET_SONGS)
            }
            val hasMore = sheetPage.hasMore && merged.size < MAX_SHEET_SONGS
            val title = sheetPage.title.ifBlank { entry.title }
            val subtitle = sheetPage.subtitle.ifBlank { entry.subtitle }
            val artwork = sheetPage.artwork.ifBlank { entry.artwork }
            val nextToken = storeFeedToken(
                FeedTokenEntry.Tracks(
                    pluginId = latest.id,
                    revision = entry.revision,
                    songs = merged,
                    sourceRawItem = JSONObject(entry.sourceRawItem.toString()),
                    title = title,
                    subtitle = subtitle,
                    artwork = artwork,
                    loadedPage = sheetPage.page,
                    hasMore = hasMore,
                ),
                existingToken = existingSheetToken,
            )
            return JSONObject()
                .put("ok", true)
                .put("sheetToken", nextToken)
                .put("title", title)
                .put("subtitle", subtitle)
                .put("artwork", artwork)
                .put("page", sheetPage.page)
                .put("isEnd", !hasMore)
                .put("items", trackItemsJson(merged))
                .toString()
        }

        val token = payload.optString("token").trim()
        val itemIndex = payload.optInt("itemIndex", -1)
        val requestedPage = payload.optInt("page", 1).coerceAtLeast(1)
        val resolved = when (val lookup = resolveValidToken(feeds, token)) {
            is TokenLookup.Found -> lookup
            is TokenLookup.Failed -> return lookup.errorJson
        }
        val plugin = resolved.plugin
        val entry = resolved.entry
        if (entry !is FeedTokenEntry.Playlists) return feedError(TOKEN_EXPIRED_ERROR, CODE_TOKEN_EXPIRED)
        val item = entry.playlists.getOrNull(itemIndex) ?: return feedError("歌单已失效，请刷新")
        val rawItem = item.copyRaw()
        val sheetPage = try {
            feeds.fetchSheetPage(plugin, rawItem, requestedPage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return feedError(e.message?.takeIf { it.isNotBlank() } ?: "加载歌单失败")
        }
        val latest = feeds.resolvePlugin(plugin.id)
        if (latest == null || !latest.enabled || feeds.sessionRevisionOf(latest) != entry.revision) {
            removeFeedToken(token)
            return feedError(STALE_FEED_ERROR, CODE_SESSION_CHANGED)
        }
        val songs = sheetPage.songs.distinctBy { it.key }.take(MAX_SHEET_SONGS)
        val hasMore = sheetPage.hasMore && songs.size < MAX_SHEET_SONGS
        val title = sheetPage.title.ifBlank { item.title }
        val subtitle = sheetPage.subtitle.ifBlank {
            listOfNotNull(
                item.artist.takeIf { it.isNotBlank() },
                item.worksNum?.let { "$it 首" },
            ).joinToString(" · ")
        }
        val artwork = sheetPage.artwork.ifBlank { item.artwork }
        val sheetToken = storeFeedToken(
            FeedTokenEntry.Tracks(
                pluginId = latest.id,
                revision = entry.revision,
                songs = songs,
                sourceRawItem = item.copyRaw(),
                title = title,
                subtitle = subtitle,
                artwork = artwork,
                loadedPage = sheetPage.page,
                hasMore = hasMore,
            ),
        )
        return JSONObject()
            .put("ok", true)
            .put("sheetToken", sheetToken)
            .put("title", title)
            .put("subtitle", subtitle)
            .put("artwork", artwork)
            .put("page", sheetPage.page)
            .put("isEnd", !hasMore)
            .put("items", trackItemsJson(songs))
            .toString()
    }

    private fun handleAccountFeedOpenSheet(value: String): String {
        val feeds = accountFeeds ?: return feedError("当前暂不支持账号内容")
        val payload = JSONObject(value)
        val sheetToken = payload.optString("sheetToken").trim()
        if (sheetToken.isNotEmpty()) {
            val resolved = when (val lookup = resolveValidToken(feeds, sheetToken)) {
                is TokenLookup.Found -> lookup
                is TokenLookup.Failed -> return lookup.errorJson
            }
            val entry = resolved.entry
            if (entry !is FeedTokenEntry.Tracks || entry.sourceRawItem == null) {
                return feedError(TOKEN_EXPIRED_ERROR, CODE_TOKEN_EXPIRED)
            }
            feeds.openSheetOnTv(resolved.plugin, JSONObject(entry.sourceRawItem.toString()))
            return JSONObject().put("ok", true).put("message", "已在电视打开歌单").toString()
        }
        val token = payload.optString("token").trim()
        val itemIndex = payload.optInt("itemIndex", -1)
        val resolved = when (val lookup = resolveValidToken(feeds, token)) {
            is TokenLookup.Found -> lookup
            is TokenLookup.Failed -> return lookup.errorJson
        }
        val entry = resolved.entry
        if (entry !is FeedTokenEntry.Playlists) return feedError(TOKEN_EXPIRED_ERROR, CODE_TOKEN_EXPIRED)
        val item = entry.playlists.getOrNull(itemIndex) ?: return feedError("歌单已失效，请刷新")
        feeds.openSheetOnTv(resolved.plugin, item.copyRaw())
        return JSONObject().put("ok", true).put("message", "已在电视打开歌单").toString()
    }

    private fun handleAccountFeedPlay(value: String): String {
        val feeds = accountFeeds ?: return feedError("当前暂不支持账号内容")
        val payload = JSONObject(value)
        val token = payload.optString("token").trim()
        val resolved = when (val lookup = resolveValidToken(feeds, token)) {
            is TokenLookup.Found -> lookup
            is TokenLookup.Failed -> return lookup.errorJson
        }
        val plugin = resolved.plugin
        val entry = resolved.entry
        if (entry !is FeedTokenEntry.Tracks) return feedError(TOKEN_EXPIRED_ERROR, CODE_TOKEN_EXPIRED)
        if (payload.optBoolean("playAll", false)) {
            if (entry.songs.isEmpty()) return feedError("暂无可播放歌曲")
            val shuffle = payload.optBoolean("shuffle", false)
            if (entry.feedType == AccountFeedType.PERSONAL_RADAR) {
                feeds.playPersonalRadar(
                    plugin,
                    entry.songs,
                    if (shuffle) entry.songs.indices.random() else 0,
                    entry.loadedPage,
                    entry.hasMore,
                    shuffle,
                )
                return JSONObject()
                    .put("ok", true)
                    .put("message", if (shuffle) "已开始随机播放私人雷达" else "已开始播放私人雷达（自动续曲）")
                    .toString()
            }
            feeds.playCollection(entry.songs, shuffle)
            return JSONObject().put("ok", true).put("message", if (shuffle) "已开始随机播放" else "已开始播放全部").toString()
        }
        val index = payload.optInt("index", -1)
        val song = entry.songs.getOrNull(index) ?: return feedError("歌曲已失效，请刷新")
        if (entry.feedType == AccountFeedType.PERSONAL_RADAR) {
            feeds.playPersonalRadar(plugin, entry.songs, index, entry.loadedPage, entry.hasMore, false)
            return JSONObject().put("ok", true).put("message", "正在播放私人雷达：${song.title}").toString()
        }
        feeds.playSingle(song)
        return JSONObject().put("ok", true).put("message", "正在播放：${song.title}").toString()
    }

    private fun handleAccountFeedQueue(value: String): String {
        val feeds = accountFeeds ?: return feedError("当前暂不支持账号内容")
        val payload = JSONObject(value)
        val token = payload.optString("token").trim()
        val resolved = when (val lookup = resolveValidToken(feeds, token)) {
            is TokenLookup.Found -> lookup
            is TokenLookup.Failed -> return lookup.errorJson
        }
        val entry = resolved.entry
        if (entry !is FeedTokenEntry.Tracks) return feedError(TOKEN_EXPIRED_ERROR, CODE_TOKEN_EXPIRED)
        val index = payload.optInt("index", -1)
        val song = entry.songs.getOrNull(index) ?: return feedError("歌曲已失效，请刷新")
        val next = payload.optBoolean("next", false)
        val added = feeds.enqueueSong(song, next)
        val msg = when {
            !added -> "这首歌已是当前曲目"
            next -> "已设为下一首：${song.title}"
            else -> "已添加到播放队列：${song.title}"
        }
        return JSONObject().put("ok", true).put("message", msg).toString()
    }

    suspend fun execute(clientId: String, raw: String): String = try {
        val request = JSONObject(raw)
        check(!isRestoring()) { "正在恢复备份，请稍候" }
        val type = request.optString("type")
        val value = request.optString("value").trim()
        if (isPartyMode() && type !in partyAllowedCommands) {
            error("聚会点歌模式已开启，仅支持搜索点歌与查看队列")
        }
        dispatch(clientId, type, value)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        JSONObject().put("ok", false).put("error", error.message ?: "操作失败").toString()
    }

    suspend fun execute(raw: String): String = execute("", raw)

    private suspend fun dispatch(clientId: String, type: String, value: String): String {
        when (type) {
            "aura" -> return aura?.invoke(clientId, value) ?: feedError("Aura 遥控不可用")
            "playPause" -> playback.toggle()
            "next" -> playback.step(1)
            "prev" -> playback.step(-1)
            "favorite" -> playback.favorite()
            "seek" -> playback.seek(value.toLongOrNull() ?: error("位置无效"))
            "queuePlay" -> {
                val payload = JSONObject(value)
                playback.playQueueItem(payload.getInt("index"), payload.getString("key"))
            }
            "queueRemove" -> {
                val payload = JSONObject(value)
                playback.removeQueue(clientId, payload.getInt("index"), payload.getString("key"))
            }
            "queuePage" -> playback.queuePage(value.toIntOrNull() ?: error("页码无效"))
            "quality" -> {
                val allowed = playback.availableQualities().ifEmpty { defaultQualityTiers }
                require(value in allowed) { "未知音质" }
                playback.quality(value)
            }
            "openMv", "closeMv" -> playback.mv?.invoke(type == "openMv") ?: error("当前不支持 MV 控制")
            "mvRestart", "mvLoop", "mvSpeed", "mvFill" -> playback.mvAction?.invoke(type) ?: error("当前未在播放 MV")
            "theme", "mode" -> app.preference(type, value)
            "miniLyrics" -> app.toggleMiniLyrics()
            "preference" -> {
                val payload = JSONObject(value)
                app.preference(payload.getString("key"), payload.getString("value"))
            }
            "homeShelf" -> {
                val payload = JSONObject(value)
                app.homeShelf(payload.getString("id"), payload.getBoolean("visible"))
            }
            "search" -> {
                require(value.isNotEmpty()) { "请输入搜索内容" }
                search.start(clientId, value)
            }
            "playSearchResult", "queueSearchResult" -> {
                val payload = JSONObject(value)
                val play = type == "playSearchResult"
                val placement = if (play) "next" else payload.getString("placement")
                require(placement == "next" || placement == "last") { "未知队列操作" }
                val guest = truncateCodePoints(payload.optString("guest").trim(), 12)
                search.select(clientId, payload.getInt("generation"), payload.getString("key"), play, placement == "next", guest)
            }
            "searchMore" -> search.more(clientId)
            "searchType" -> search.type(value)
            "searchSource" -> search.source(clientId, value)
            "subscriptionSearch" -> search.subscription(value)
            "import", "importFile", "importSheet", "sourceToggle", "sourceUpdate", "sourceRemove",
            "sourceConfig", "sourceAccountRefresh", "subscriptionUpdate", "subscriptionRemove", "sourcesUpdate" ->
                return sources.execute(type, value)
            "accountFeed" -> return handleAccountFeed(value)
            "accountFeedSheet" -> return handleAccountFeedSheet(value)
            "accountFeedOpenSheet" -> return handleAccountFeedOpenSheet(value)
            "accountFeedPlay" -> return handleAccountFeedPlay(value)
            "accountFeedQueue" -> return handleAccountFeedQueue(value)
            "importReplace" -> {
                val payload = JSONObject(value)
                sources.resolveReplacement(payload.getString("id"), "replace", payload.getString("targetId"))
            }
            "importCancel", "importNew" ->
                sources.resolveReplacement(value, if (type == "importNew") "new" else "cancel", null)
            "player", "closePlayer" -> app.showPlayer(type == "player")
            "page" -> {
                require(value in pages) { "未知页面" }
                app.page(value)
            }
            "backup" -> return JSONObject().put("ok", true).put("data", app.backup()).toString()
            "testGithubProxy" -> {
                val (ok, summary) = app.testGithubProxy?.invoke(value) ?: error("当前不支持代理测试")
                return JSONObject().put("ok", ok).put(if (ok) "message" else "error", summary).toString()
            }
            "restore" -> {
                require(value.isNotEmpty()) { "备份内容为空" }
                app.restore(value)
            }
            else -> error("未知操作")
        }
        return JSONObject().put("ok", true).toString()
    }

    class Sources(
        private val plugins: Plugins,
        private val runContentTask: (String, String, suspend ((String) -> Unit) -> SyncResult) -> String,
        private val importPlaylist: (name: String, url: String) -> String,
        val resolveReplacement: (id: String, action: String, targetId: String?) -> Unit,
    ) {
        fun execute(type: String, value: String): String = when (type) {
            "import" -> {
                require(value.isNotEmpty()) { "请输入插件或订阅地址" }
                runContentTask("import", "正在导入音源…") { progress ->
                    plugins.importUrl(value) { done, total, label -> progress("正在导入 $done/$total：$label") }
                }
            }
            "importFile" -> {
                val source = JSONObject(value).getString("source")
                require(source.toByteArray(Charsets.UTF_8).size <= Plugins.MAX_SCRIPT) { "插件文件超过 ${Plugins.MAX_SCRIPT / 1024} KiB" }
                runContentTask("import", "正在导入插件文件…") { plugins.importSource(source) }
            }
            "importSheet" -> {
                val payload = JSONObject(value)
                val url = payload.optString("url").trim()
                require(url.isNotEmpty()) { "请输入歌单或单曲链接" }
                importPlaylist(payload.optString("name"), url)
            }
            "sourceToggle", "sourceUpdate", "sourceRemove", "sourceConfig", "sourceAccountRefresh" -> changeSource(type, value)
            "subscriptionUpdate", "subscriptionRemove", "sourcesUpdate" -> changeSubscription(type, value)
            else -> error("未知音源操作")
        }

        private fun changeSource(type: String, value: String): String {
            val payload = if (type == "sourceConfig") JSONObject(value) else null
            val id = payload?.getString("id") ?: value
            val state = plugins.state.value
            val plugin = state.plugins.firstOrNull { it.id == id } ?: error("音源不存在")
            if (type == "sourceRemove") require(plugin.phoneCanRemove(state.subscriptions)) {
                "这是订阅带回的音源，请移除对应订阅"
            }
            val values = payload?.getJSONObject("values")
            val clearKeysArr = payload?.optJSONArray("clearKeys")
            val clearKeys = if (clearKeysArr != null) {
                (0 until clearKeysArr.length()).mapNotNull { clearKeysArr.optString(it).takeIf { k -> k.isNotBlank() } }.toSet()
            } else emptySet()
            if (values != null) {
                val allowed = plugin.metadata.optJSONArray("userVariables") ?: JSONArray()
                val keys = (0 until allowed.length()).mapNotNull { allowed.optJSONObject(it)?.optString("key") }.toSet()
                require(values.keys().asSequence().all {
                    it in keys && values.opt(it) is String && values.getString(it).length <= 4096
                } && clearKeys.all { it in keys }) { "配置项无效" }
            }
            return runContentTask("source:$id", if (type == "sourceAccountRefresh") "正在检查 ${plugin.displayName} 账号状态…" else "正在处理 ${plugin.displayName}…") {
                when (type) {
                    "sourceUpdate" -> plugins.refresh(id)
                    "sourceRemove" -> {
                        plugins.remove(id)
                        plugins.clearAccountInfo(id)
                        SyncResult("已删除音源：${plugin.displayName}")
                    }
                    "sourceAccountRefresh" -> {
                        val info = plugins.fetchAccountInfo(plugin)
                        val nick = info.profile.nickname.takeIf { it.isNotBlank() }?.let { "（$it）" }.orEmpty()
                        SyncResult("${plugin.displayName}：${info.status.label}$nick")
                    }
                    "sourceConfig" -> {
                        val merged = JSONObject(plugin.variables.toString())
                        values?.keys()?.forEach { key ->
                            val submitted = values.getString(key)
                            val isSecret = isCredentialKey(key)
                            when {
                                key in clearKeys -> merged.put(key, "")
                                isSecret && submitted.isEmpty() -> Unit // Preserve stored secret when form input left blank.
                                else -> merged.put(key, submitted)
                            }
                        }
                        clearKeys.forEach { key -> merged.put(key, "") }
                        plugins.setVariables(id, merged)
                        if (plugin.capabilities.has("accountInfo") && plugin.source.isNotBlank()) {
                            val info = plugins.fetchAccountInfo(plugin.copy(variables = merged))
                            SyncResult("已保存 ${plugin.displayName} 的配置；账号状态：${info.status.label}")
                        } else {
                            SyncResult("已保存 ${plugin.displayName} 的配置；尚未验证登录或播放")
                        }
                    }
                    else -> {
                        plugins.setEnabled(id, !plugin.enabled)
                        SyncResult(if (plugin.enabled) "已停用 ${plugin.displayName}" else "已启用 ${plugin.displayName}")
                    }
                }
            }
        }

        private fun changeSubscription(type: String, value: String): String {
            if (type != "sourcesUpdate") require(value in plugins.state.value.subscriptions) { "订阅已不存在" }
            return runContentTask("sources", "正在处理订阅…") { progress ->
                when (type) {
                    "subscriptionRemove" -> {
                        plugins.removeSubscription(value)
                        SyncResult("已移除订阅及其音源；收藏与歌单保留")
                    }
                    "subscriptionUpdate" -> plugins.importUrl(value) { done, total, label -> progress("正在更新 $done/$total：$label") }
                    else -> plugins.syncAll { done, total, label -> progress("正在更新 $done/$total：$label") }
                }
            }
        }
    }

    private companion object {
        const val MAX_FEED_TOKENS = 48
        const val MAX_SHEET_SONGS = 500
        const val CODE_TOKEN_EXPIRED = "token_expired"
        const val CODE_CACHE_EXPIRED = "cache_expired"
        const val CODE_SESSION_CHANGED = "session_changed"
        const val TOKEN_EXPIRED_ERROR = "列表会话已过期，正在刷新"
        const val CACHE_EXPIRED_ERROR = "列表缓存已过期，请刷新"
        const val STALE_FEED_ERROR = "登录状态或音源配置已变更，请刷新"
        val defaultQualityTiers = listOf("low", "standard", "high", "super")
        val pages = setOf("home", "search", "library", "discover", "plugins", "fnmusic", "fncatalog", "fnmine", "fnsearch")
        val partyAllowedCommands = setOf("search", "queueSearchResult", "searchMore", "searchSource", "queueRemove")

        private fun truncateCodePoints(text: String, maxCodePoints: Int): String {
            if (text.codePointCount(0, text.length) <= maxCodePoints) return text
            return text.substring(0, text.offsetByCodePoints(0, maxCodePoints))
        }
    }
}

internal fun Plugin.phoneCanRemove(subscriptions: List<String>): Boolean =
    origin.isBlank() && url !in subscriptions

/** The H5 contract stays here. The Activity supplies live values for each poll. */
internal class PhoneRemoteSnapshot {
    private val json = JSONObject()

    fun playback(
        queue: List<Song>, queueIndex: Int, order: List<Int>, offset: Int, stream: Song?,
        playing: Boolean, position: Long, duration: Long, quality: String, streamFormat: String,
        mode: String, radioActive: Boolean, favorite: Boolean, qualities: List<String>,
        phase: PlaybackPhase, advancing: Boolean, seekable: Boolean,
        streamBadges: List<String> = emptyList(),
        hasMv: Boolean = false, mvActive: Boolean = false, mvTitle: String = "",
        mvArtist: String = "", mvSongKey: String = "",
        mvQuality: String = "", mvLoop: Boolean = false, mvSpeed: Float = 1f,
        mvFill: Boolean = false, mvCanPrev: Boolean = false, mvCanNext: Boolean = false,
        mvStatus: String = "",
        partyMode: Boolean = false,
        clientId: String = "",
        partyRequesters: Map<String, String> = emptyMap(),
        partyRequesterClients: Map<String, String> = emptyMap(),
        personalRadarActive: Boolean = false,
        personalRadarSource: String = "",
        personalRadarLoading: Boolean = false,
        hasCover: Boolean = false,
        album: String = "",
        streamSpec: String = "",
        audioPrimary: String = "",
        dolbyBadge: String = "",
    ) {
        val song = queue.getOrNull(queueIndex)
        val cursor = order.indexOf(queueIndex).coerceAtLeast(0)
        val start = when {
            partyMode -> (cursor - 60).coerceAtLeast(0).coerceAtMost((order.size - 200).coerceAtLeast(0))
            offset < 0 -> (cursor - 100).coerceIn(0, (order.size - 200).coerceAtLeast(0))
            else -> offset.coerceIn(0, (order.size - 1).coerceAtLeast(0))
        }
        val items = JSONArray()
        // Keep the 1.2 s poll bounded even when a playlist contains thousands of songs.
        order.drop(start).take(200).forEachIndexed { relative, index ->
            val item = queue[index]
            val requester = partyRequesters[item.key].orEmpty()
            val ownerClient = partyRequesterClients[item.key].orEmpty()
            items.put(JSONObject().put("title", item.title).put("artist", item.artist).put("index", index)
                .put("position", start + relative).put("key", item.key)
                .apply {
                    if (requester.isNotEmpty()) put("guest", requester)
                    if (partyMode && clientId.isNotEmpty() && ownerClient == clientId) put("mine", true)
                })
        }
        val activeSongKey = if (mvActive) mvSongKey.ifBlank { song?.key.orEmpty() } else song?.key.orEmpty()
        json.put("songKey", activeSongKey)
            .put("partyMode", partyMode)
            .put("playbackPhase", phase.name)
            .put("playbackMessage", phase.message)
            .put("advancing", advancing)
            .put("seekable", if (mvActive) seekable else (seekable && !phase.holdControls))
            .put("hasMv", hasMv)
            .put("mvActive", mvActive)
            .put("mvTitle", mvTitle)
            .put("mvArtist", mvArtist)
            .put("mvQuality", mvQuality)
            .put("mvLoop", mvLoop)
            .put("mvSpeed", mvSpeed.toDouble())
            .put("mvFill", mvFill)
            .put("mvCanPrev", mvCanPrev)
            .put("mvCanNext", mvCanNext)
            .put("mvStatus", mvStatus)
            .put("title", song?.title.orEmpty())
            .put("artist", song?.artist.orEmpty())
            .put("source", stream?.sourceLabel.orEmpty())
            .put("playing", playing)
            .put("position", position)
            .put("duration", duration)
            .put("quality", quality)
            .put("qualityLabel", audioQualityLabel(quality))
            .put("streamFormat", streamFormat)
            .put("streamSpec", streamSpec)
            .put("audioPrimary", audioPrimary)
            .put("dolbyBadge", dolbyBadge)
            .put("hasCover", hasCover)
            .put("album", album)
            .put("streamBadges", JSONArray(streamBadges))
            .put("mode", mode)
            .put("radioActive", radioActive)
            .put("personalRadarActive", personalRadarActive)
            .put("personalRadarSource", personalRadarSource)
            .put("personalRadarLoading", personalRadarLoading)
            .put("favorite", favorite)
            .put("queueSize", queue.size)
            .put("queueIndex", if (queue.isEmpty()) 0 else cursor + 1)
            .put("queueSongs", items)
            .put("qualities", JSONArray(qualities.map { tier ->
                JSONObject().put("id", tier).put("label", audioQualityLabel(tier))
            }))
    }

    fun preferences(
        miniLyrics: Boolean, theme: String, reduceMotion: Boolean, autoSourceFallback: Boolean,
        preferredQuality: String,
        hideHeading: Boolean, lyricLrclib: Boolean, lyricKugou: Boolean, lyricNetease: Boolean,
        lyricFontLevel: String, subLyrics: Boolean, pluginWorkerLimit: Int, automaticWorkers: Int,
        recommendationSource: String, chartSource: String, shelves: List<Pair<String, String>>, hiddenShelves: Set<String>,
        oledPixelShift: Boolean = true, playerIdleEnabled: Boolean = false,
        playerIdleMinutes: Int = 5, playerIdleAction: String = "gallery",
        partyMode: Boolean = false,
        playerLyrics: Boolean = true, immersionZoom: Boolean = false,
        fnConnected: Boolean = false,
        githubProxy: String = "",
        githubProxySummary: String = "",
        sleepTimerMode: String = "off",
        sleepTimerLabel: String = "关闭",
    ) {
        json.put("preferredQuality", preferredQuality)
            .put("hideHeading", hideHeading)
            .put("lyricLrclib", lyricLrclib)
            .put("lyricKugou", lyricKugou)
            .put("lyricNetease", lyricNetease)
            .put("miniLyrics", miniLyrics)
            .put("playerLyrics", playerLyrics)
            .put("immersionZoom", immersionZoom)
            .put("fnConnected", fnConnected)
            .put("githubProxy", githubProxy)
            .put("githubProxySummary", githubProxySummary)
            .put("sleepTimerMode", sleepTimerMode)
            .put("sleepTimerLabel", sleepTimerLabel)
            .put("theme", theme)
            .put("reduceMotion", reduceMotion)
            .put("oledPixelShift", oledPixelShift)
            .put("playerIdleEnabled", playerIdleEnabled)
            .put("playerIdleMinutes", playerIdleMinutes)
            .put("playerIdleAction", playerIdleAction)
            .put("partyMode", partyMode)
            .put("autoSourceFallback", autoSourceFallback)
            .put("lyricFontLevel", lyricFontLevel)
            .put("subLyrics", subLyrics)
            .put("pluginWorkerLimit", pluginWorkerLimit)
            .put("automaticWorkers", automaticWorkers)
            .put("recommendationSource", recommendationSource)
            .put("chartSource", chartSource)
            .put("homeShelves", JSONArray(shelves.map { (id, name) ->
                JSONObject().put("id", id).put("name", name).put("visible", id !in hiddenShelves)
            }))
    }

    fun sources(
        plugins: Plugins,
        importTarget: String,
        importCapableCount: Int,
        replacement: PluginReplacement?,
        partyMode: Boolean = false,
    ) {
        val state = plugins.state.value
        if (partyMode) {
            // Party guests may only filter search sources; never expose credentials or subscription URLs.
            json.put("sources", JSONArray(state.plugins.map { plugin ->
                JSONObject().put("id", plugin.id)
                    .put("name", plugin.displayName)
                    .put("enabled", plugin.enabled)
                    .put("supportsSearch", plugin.capabilities.has("search"))
            }))
            return
        }
        json.put("maxPluginBytes", Plugins.MAX_SCRIPT)
            .put("subscriptions", JSONArray(state.subscriptions))
            .put("subscriptionDescriptions", JSONObject(state.subscriptionDescriptions))
            .put("importTarget", importTarget)
            .put("importCapableCount", importCapableCount)
            .put("pluginReplacement", replacement?.let {
                JSONObject().put("id", it.incoming.id).put("name", it.incoming.name)
                    .put("author", it.incoming.metadata.optString("author"))
                    .put("newVersion", it.incoming.metadata.optString("version"))
                    .put("candidates", JSONArray(it.candidates.map { candidate ->
                        JSONObject().put("id", candidate.id).put("name", candidate.name)
                            .put("author", candidate.metadata.optString("author"))
                            .put("version", candidate.metadata.optString("version"))
                            .put("blocker", it.replacementBlocker(candidate).orEmpty())
                    }))
            })
            .put("sources", JSONArray(state.plugins.map { plugin ->
                val subscription = state.subscriptions.firstOrNull { it == plugin.origin || it == plugin.url }
                val capabilities = plugin.capabilities
                val supportsAccountInfo = capabilities.has("accountInfo")
                val cachedAccount = if (supportsAccountInfo) plugins.cachedAccountInfo(plugin.id) else null
                val feedEligibility = plugins.accountFeedEligibility(plugin, cachedAccount)
                val capabilityLabels = capabilities.labels + if (supportsAccountInfo) listOf("账号信息") else emptyList()
                JSONObject().put("id", plugin.id).put("name", plugin.displayName)
                    .put("groupId", subscription.orEmpty())
                    .put("groupName", subscription?.let(plugins::subscriptionLabel) ?: "单独安装")
                    .put("supportsRecommendations", capabilities.recommendations)
                    .put("supportsCharts", capabilities.charts)
                    .put("supportsSearch", capabilities.has("search"))
                    .put("supportsAccountInfo", supportsAccountInfo)
                    .put("supportsUserPlaylists", capabilities.userPlaylists)
                    .put("supportsDailyRecommend", capabilities.dailyRecommend)
                    .put("supportsPersonalRadar", capabilities.personalRadar)
                    .put("accountFeedReady", feedEligibility == AccountFeedEntryEligibility.READY)
                    .put("accountFeedNeedsLogin", feedEligibility == AccountFeedEntryEligibility.NEEDS_LOGIN)
                    .put("author", plugin.metadata.optString("author"))
                    .put("enabled", plugin.enabled)
                    .put("version", plugin.metadata.optString("version"))
                    .put("capabilities", JSONArray(capabilityLabels))
                    .put("canUpdate", plugin.updateUrl.isNotBlank())
                    .put("canRemove", plugin.phoneCanRemove(state.subscriptions))
                    .put("fields", fields(plugin))
                    .apply {
                        cachedAccount?.let { put("accountInfo", it.toJson()) }
                    }
            }))
    }

    private fun fields(plugin: Plugin): JSONArray {
        val fields = JSONArray()
        val variables = plugin.metadata.optJSONArray("userVariables") ?: return fields
        for (i in 0 until variables.length()) {
            val field = variables.optJSONObject(i) ?: continue
            val key = field.optString("key")
            if (key.isBlank()) continue
            val isSecret = isCredentialKey(key)
            val raw = plugin.variables.optString(key)
            fields.put(JSONObject().put("key", key)
                .put("title", field.optString("title").ifBlank { field.optString("name").ifBlank { key } })
                .put("hint", field.optString("hint"))
                .put("secret", isSecret)
                .put("hasValue", raw.isNotEmpty())
                .put("value", if (isSecret) "" else raw))
        }
        return fields
    }

    fun search(
        type: String, term: String, generation: Int, running: Boolean, hasMore: Boolean,
        songs: List<Song>, entityCount: Int, currentKey: String?, choices: List<Pair<String, String>>,
        sources: Set<String>,
    ) {
        json.put("searchType", type)
            .put("searchTerm", term)
            .put("searchGeneration", generation)
            .put("searchBusy", running)
            .put("searchHasMore", hasMore)
            .put("searchResultCount", if (type == "music") songs.size else entityCount)
            .put("searchResults", if (type == "music") JSONArray(songs.take(200).map { track ->
                JSONObject().put("key", track.key).put("title", track.title.take(300))
                    .put("artist", track.artist.take(200)).put("album", track.album.take(200))
                    .put("source", track.sourceLabel.take(120)).put("duration", track.durationLabel)
                    .put("current", track.key == currentKey)
            }) else JSONArray())
            .put("searchTypeOptions", JSONArray(choices.map { (id, label) ->
                JSONObject().put("id", id).put("label", label)
            }))
            .put("searchSources", JSONArray(sources))
    }

    fun activity(
        status: String, page: String, playerOpen: Boolean, busy: Boolean,
        restoring: Boolean, restoreMessage: String, restoreFailed: Boolean,
        tasks: Map<String, ContentTask>,
    ) {
        json.put("status", status)
            .put("page", page)
            .put("playerOpen", playerOpen)
            .put("importBusy", busy)
            .put("restoreBusy", restoring)
            .put("restoreMessage", restoreMessage)
            .put("restoreFailed", restoreFailed)
            .put("tasks", JSONObject().also { output ->
                tasks.forEach { (key, task) ->
                    output.put(key, JSONObject().put("revision", task.revision).put("message", task.message)
                        .put("running", task.running).put("failed", task.failed))
                }
            })
    }

    fun encode(): String = json.toString()
}

internal data class ContentTask(val revision: Long, val message: String, val running: Boolean = true, val failed: Boolean = false)

/**
 * Lightweight read-only LAN server for the startup crash diagnostic dialog so scanning the QR
 * in WeChat or any mobile browser opens the full stack trace with one-tap copy & support email.
 */
internal class CrashReportServer(private val report: String) : java.io.Closeable {
    private val address = resolveLanIpv4Address()
        ?: throw IllegalStateException("未找到局域网地址")
    private val socket = ServerSocket().apply {
        try {
            reuseAddress = true
            bind(InetSocketAddress(0))
            soTimeout = 1000
        } catch (e: Exception) { close(); throw e }
    }
    private val acceptor = Executors.newSingleThreadExecutor()
    private val workers = Executors.newFixedThreadPool(4)
    private val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it.toInt() and 255) }
    val url = "http://$address:${socket.localPort}/$token"

    init {
        acceptor.execute {
            while (!socket.isClosed) {
                try {
                    val client = socket.accept()
                    workers.execute { runCatching { serve(client) } }
                } catch (_: java.net.SocketTimeoutException) {
                } catch (_: Exception) { if (socket.isClosed) break }
            }
        }
    }

    private fun serve(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 4000
            val input = client.getInputStream().buffered()
            fun line(): String {
                val bytes = java.io.ByteArrayOutputStream()
                while (bytes.size() < 4096) {
                    val b = input.read(); if (b < 0 || b == 10) break
                    if (b != 13) bytes.write(b)
                }
                return bytes.toString("UTF-8")
            }
            val req = line().split(' ')
            val path = req.getOrNull(1)?.substringBefore('?') ?: ""
            while (line().isNotEmpty()) { /* drain headers */ }
            if (req.getOrNull(0) != "GET" || path != "/$token") {
                val msg = "Not Found".toByteArray(Charsets.UTF_8)
                client.getOutputStream().apply {
                    write("HTTP/1.1 404 Not Found\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${msg.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(msg); flush()
                }
                return
            }
            val safeReport = report.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            val html = """<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>PrismAura 崩溃诊断</title>
<style>
  :root{color-scheme:dark}
  *{box-sizing:border-box}
  body{margin:0;padding:18px 16px 36px;background:#0b0c0f;color:#f3efe6;font:14px/1.6 -apple-system,BlinkMacSystemFont,"PingFang SC",sans-serif}
  .wrap{max-width:680px;margin:0 auto}
  .badge{display:inline-block;padding:3px 10px;border-radius:999px;border:1px solid rgba(232,199,141,.38);background:rgba(232,199,141,.12);color:#e8c78d;font-size:12px}
  h1{margin:10px 0 6px;font-size:20px;font-weight:600}
  .hint{margin:0 0 14px;color:#aba59a;font-size:13px}
  .actions{display:flex;flex-wrap:wrap;gap:10px;margin-bottom:14px}
  .btn{border:none;border-radius:12px;padding:11px 16px;font-size:14px;font-weight:600;cursor:pointer;text-decoration:none;display:inline-flex;align-items:center;justify-content:center}
  .btn-primary{background:#e8c78d;color:#17120b;flex:1 1 200px}
  .btn-ghost{background:#181a20;color:#f3efe6;border:1px solid #2c2f38}
  .msg{min-height:20px;margin:0 0 10px;font-size:12px;color:#8ee5a4}
  pre{margin:0;padding:14px;border-radius:12px;background:#13151a;border:1px solid #262932;color:#dcd6ca;font:12px/1.5 ui-monospace,SFMono-Regular,Menlo,monospace;white-space:pre-wrap;word-break:break-all;overflow:auto;max-height:62vh}
</style></head>
<body><div class="wrap">
  <span class="badge">Aura Music · 崩溃诊断</span>
  <h1>查看并复制异常堆栈</h1>
  <p class="hint">请点击下方按钮一键复制完整堆栈日志，然后前往 GitHub 提交 Issue 以便排查。</p>
  <div class="actions">
    <button class="btn btn-primary" id="copy-trace" type="button">一键复制完整崩溃日志</button>
    <a class="btn btn-ghost" href="https://github.com/xieqiong111/aura-music/issues" target="_blank" rel="noopener">GitHub Issues ↗</a>
  </div>
  <p class="msg" id="feedback"></p>
  <pre id="trace">$safeReport</pre>
</div>
<script nonce="$token">
  function copyText(text, label){
    var fb = document.getElementById("feedback");
    function fallback(){
      var ta = document.createElement("textarea");
      ta.value = text; ta.setAttribute("readonly", ""); ta.style.position = "fixed"; ta.style.opacity = "0";
      document.body.appendChild(ta); ta.select(); try { ta.setSelectionRange(0, text.length); } catch (e) {}
      var ok = false; try { ok = document.execCommand("copy"); } catch (e) {}
      ta.remove();
      fb.textContent = ok ? label : "自动复制受限，请长按下方日志全选复制";
    }
    if (navigator.clipboard && window.isSecureContext) {
      navigator.clipboard.writeText(text).then(function(){ fb.textContent = label; }, fallback);
    } else fallback();
  }
  document.getElementById("copy-trace").addEventListener("click", function(){
    copyText(document.getElementById("trace").textContent, "✓ 已复制完整崩溃堆栈，可前往 GitHub Issues 粘贴提交");
  });
</script></body></html>"""
            val bytes = html.toByteArray(Charsets.UTF_8)
            val csp = "default-src 'none'; style-src 'unsafe-inline'; script-src 'nonce-$token'; base-uri 'none'"
            client.getOutputStream().apply {
                write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nContent-Security-Policy: $csp\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                write(bytes); flush()
            }
        }
    }

    override fun close() {
        runCatching { socket.close() }
        acceptor.shutdownNow()
        workers.shutdownNow()
    }
}
