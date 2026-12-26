package music.aura.remote

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class RemoteRelease(
    val tag: String,
    val downloadUrl: String,
    val size: Long,
    val sha256: String,
    val notes: String,
    val pageUrl: String,
    val source: String,
)

sealed interface RemoteProxySpec {
    data object Direct : RemoteProxySpec
    data class Network(
        val type: Proxy.Type,
        val host: String,
        val port: Int,
        val username: String = "",
        val password: String = "",
        val normalized: String,
    ) : RemoteProxySpec
    data class UrlPrefix(val baseUrl: String) : RemoteProxySpec
}

object RemoteUpdater {
    const val DEFAULT_REPOSITORY = "xieqiong111/aura-music"
    const val ASSET_NAME = "Aura-Remote.apk"
    private val SEMVER = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$")
    private val SHA256_HEX = Regex("^[0-9a-f]{64}$")

    private val baseHttp by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(3, TimeUnit.MINUTES)
            .followSslRedirects(true)
            .build()
    }

    fun compareSemVer(a: String, b: String): Int? {
        val ma = SEMVER.matchEntire(a.trim()) ?: return null
        val mb = SEMVER.matchEntire(b.trim()) ?: return null
        for (i in 1..3) {
            val va = ma.groupValues[i].toIntOrNull() ?: return null
            val vb = mb.groupValues[i].toIntOrNull() ?: return null
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    fun parseProxySpec(raw: String): RemoteProxySpec {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return RemoteProxySpec.Direct
        require(trimmed.length <= 512) { "代理地址过长" }
        require(trimmed.none { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f }) {
            "代理地址不能包含空格或控制字符"
        }
        val scheme = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://").find(trimmed)?.groupValues?.get(1)?.lowercase()
        return when (scheme) {
            "https" -> {
                val url = trimmed.toHttpUrlOrNull() ?: throw IllegalArgumentException("HTTPS 反代地址格式无效")
                require(url.username.isEmpty() && url.password.isEmpty()) { "HTTPS 反代不支持内嵌账号密码" }
                require(url.query == null && url.fragment == null) { "HTTPS 反代地址不应包含查询参数" }
                val s = url.toString()
                RemoteProxySpec.UrlPrefix(if (s.endsWith("/")) s else "$s/")
            }
            "socks5", "socks5h", "socks4", "socks" -> {
                val uri = runCatching { URI(trimmed.replaceFirst(Regex("^(?i)socks5h://"), "socks5://")) }.getOrNull()
                    ?: throw IllegalArgumentException("SOCKS 代理地址格式无效")
                val host = uri.host?.trim()?.trimStart('[')?.trimEnd(']').orEmpty()
                require(host.isNotEmpty() && uri.port in 1..65535) { "SOCKS 代理需要主机和端口" }
                require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") { "SOCKS 代理不应包含路径" }
                val info = uri.rawUserInfo.orEmpty()
                val (u, p) = if (info.contains(':')) {
                    decode(info.substringBefore(':')) to decode(info.substringAfter(':'))
                } else decode(info) to ""
                val hostPort = if (":" in host) "[$host]:${uri.port}" else "$host:${uri.port}"
                val auth = if (info.isNotEmpty()) "$info@" else ""
                RemoteProxySpec.Network(Proxy.Type.SOCKS, host, uri.port, u, p, "socks5://$auth$hostPort")
            }
            "http", null -> {
                val withScheme = if (scheme == null) "http://$trimmed" else trimmed
                val authority = withScheme.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
                val hostPort = authority.substringAfterLast('@')
                val hasPort = if (hostPort.startsWith("[")) {
                    val end = hostPort.indexOf(']')
                    end > 0 && end + 1 < hostPort.length && hostPort[end + 1] == ':' &&
                        hostPort.substring(end + 2).toIntOrNull() in 1..65535
                } else {
                    val colon = hostPort.lastIndexOf(':')
                    colon > 0 && hostPort.substring(colon + 1).toIntOrNull() in 1..65535
                }
                require(hasPort) { "HTTP 代理需要指定端口，例如 http://192.168.1.2:7890" }
                val url = withScheme.toHttpUrlOrNull() ?: throw IllegalArgumentException("HTTP 代理地址格式无效")
                require(url.encodedPath == "/" && url.query == null && url.fragment == null) { "HTTP 代理不应包含路径" }
                val host = url.host.trimStart('[').trimEnd(']')
                val hp = if (":" in host) "[$host]:${url.port}" else "$host:${url.port}"
                val auth = if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
                    if (url.encodedPassword.isNotEmpty()) "${url.encodedUsername}:${url.encodedPassword}@" else "${url.encodedUsername}@"
                } else ""
                RemoteProxySpec.Network(Proxy.Type.HTTP, host, url.port, url.username, url.password, "http://$auth$hp")
            }
            else -> throw IllegalArgumentException("仅支持 http://、socks5:// 或 https:// 反代地址")
        }
    }

    private fun decode(s: String): String =
        runCatching { URLDecoder.decode(s, Charsets.UTF_8.name()) }.getOrDefault(s)

    private fun isGitHubHost(host: String): Boolean {
        val h = host.lowercase()
        return h == "github.com" || h == "api.github.com" ||
            h == "objects.githubusercontent.com" || h == "release-assets.githubusercontent.com" ||
            h.endsWith(".github.com") || h.endsWith(".githubusercontent.com")
    }

    fun rewriteGitHubUrl(url: String, proxyRaw: String): String {
        val spec = runCatching { parseProxySpec(proxyRaw) }.getOrDefault(RemoteProxySpec.Direct)
        val parsed = url.toHttpUrlOrNull() ?: return url
        return if (spec is RemoteProxySpec.UrlPrefix && isGitHubHost(parsed.host)) {
            "${spec.baseUrl}$url"
        } else {
            url
        }
    }

    fun isTrustedDownloadUrl(url: String, proxyRaw: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (parsed.scheme != "https") return false
        if (isGitHubHost(parsed.host)) return true
        val spec = runCatching { parseProxySpec(proxyRaw) }.getOrDefault(RemoteProxySpec.Direct)
        if (spec is RemoteProxySpec.UrlPrefix) {
            val prefixHost = spec.baseUrl.toHttpUrlOrNull()?.host?.lowercase() ?: return false
            return parsed.host.lowercase() == prefixHost && url.startsWith(spec.baseUrl)
        }
        return false
    }

    private fun clientFor(spec: RemoteProxySpec): OkHttpClient {
        if (spec !is RemoteProxySpec.Network) return baseHttp
        val proxy = Proxy(spec.type, InetSocketAddress.createUnresolved(spec.host, spec.port))
        val builder = baseHttp.newBuilder().proxy(proxy)
        if (spec.type == Proxy.Type.HTTP && (spec.username.isNotEmpty() || spec.password.isNotEmpty())) {
            val cred = Credentials.basic(spec.username, spec.password)
            builder.proxyAuthenticator { _, response ->
                if (response.request.header("Proxy-Authorization") != null) null
                else response.request.newBuilder().header("Proxy-Authorization", cred).build()
            }
        }
        return builder.build()
    }

    fun parseReleaseJson(root: JSONObject, source: String, proxyRaw: String = ""): RemoteRelease? {
        val tag = root.optString("tag_name").trim()
        if (!SEMVER.matches(tag)) return null
        val assets = root.optJSONArray("assets") ?: return null
        var matched: JSONObject? = null
        for (i in 0 until assets.length()) {
            val item = assets.optJSONObject(i) ?: continue
            if (item.optString("name") == ASSET_NAME) {
                matched = item
                break
            }
        }
        val asset = matched ?: return null
        val rawDownload = asset.optString("browser_download_url").trim()
        if (rawDownload.isEmpty() || !isTrustedDownloadUrl(rawDownload, "")) return null
        val size = asset.optLong("size", 0L).coerceAtLeast(0L)
        val rawDigest = asset.optString("digest").trim().lowercase()
        val sha256 = rawDigest.removePrefix("sha256:").takeIf { SHA256_HEX.matches(it) }.orEmpty()
        val notes = root.optString("body").trim().take(2000)
        val pageUrl = root.optString("html_url").trim()
            .ifBlank { "https://github.com/$DEFAULT_REPOSITORY/releases/tag/$tag" }
        val finalUrl = rewriteGitHubUrl(rawDownload, proxyRaw)
        if (!isTrustedDownloadUrl(finalUrl, proxyRaw)) return null
        return RemoteRelease(
            tag = tag,
            downloadUrl = finalUrl,
            size = size,
            sha256 = sha256,
            notes = notes,
            pageUrl = pageUrl,
            source = source,
        )
    }

    fun checkLatest(
        currentVersion: String,
        proxyRaw: String,
        repository: String = DEFAULT_REPOSITORY,
    ): Result<RemoteRelease?> = runCatching {
        val spec = parseProxySpec(proxyRaw)
        val client = clientFor(spec)
        val apiUrl = rewriteGitHubUrl("https://api.github.com/repos/$repository/releases/latest", proxyRaw)
        val sourceLabel = when (spec) {
            RemoteProxySpec.Direct -> "GitHub"
            is RemoteProxySpec.Network -> if (spec.type == Proxy.Type.SOCKS) "GitHub (SOCKS5)" else "GitHub (HTTP 代理)"
            is RemoteProxySpec.UrlPrefix -> "GitHub (反代)"
        }
        val req = Request.Builder()
            .url(apiUrl)
            .get()
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "AuraRemote/$currentVersion")
            .build()
        val body = client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IOException("检查更新失败：HTTP ${res.code}")
            res.body?.string().orEmpty()
        }
        val release = parseReleaseJson(JSONObject(body), sourceLabel, proxyRaw)
            ?: throw IOException("未在最新发布中找到 $ASSET_NAME")
        val cmp = compareSemVer(release.tag, currentVersion)
            ?: throw IOException("无法比较版本号：${release.tag}")
        if (cmp > 0) release else null
    }

    fun downloadApk(
        context: Context,
        release: RemoteRelease,
        proxyRaw: String,
        onProgress: (Long, Long) -> Unit,
    ): Result<File> = runCatching {
        require(isTrustedDownloadUrl(release.downloadUrl, proxyRaw)) { "下载地址不受信任" }
        val spec = parseProxySpec(proxyRaw)
        val client = clientFor(spec)
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, ASSET_NAME)
        val temp = File(dir, "$ASSET_NAME.part")
        val req = Request.Builder()
            .url(release.downloadUrl)
            .get()
            .header("User-Agent", "AuraRemote/${BuildConfig.VERSION_NAME}")
            .build()
        val digest = MessageDigest.getInstance("SHA-256")
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IOException("下载失败：HTTP ${res.code}")
            val body = res.body ?: throw IOException("下载内容为空")
            val total = if (release.size > 0L) release.size else body.contentLength().coerceAtLeast(0L)
            var received = 0L
            var lastReport = 0L
            body.byteStream().use { input ->
                temp.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        received += n
                        if (received - lastReport >= 64 * 1024 || (total > 0 && received >= total)) {
                            lastReport = received
                            onProgress(received, total)
                        }
                    }
                }
            }
            if (release.sha256.isNotBlank()) {
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (actual != release.sha256) {
                    temp.delete()
                    throw IOException("安装包校验失败（SHA-256 不匹配）")
                }
            }
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        target
    }

    fun installApk(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
