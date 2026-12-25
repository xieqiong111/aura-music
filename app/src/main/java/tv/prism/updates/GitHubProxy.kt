package tv.prism.updates

import android.content.Context
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.net.URLDecoder

internal sealed interface GitHubProxyConfig {
    data object Direct : GitHubProxyConfig

    data class NetworkProxy(
        val type: Proxy.Type,
        val host: String,
        val port: Int,
        val username: String = "",
        val password: String = "",
        val normalized: String,
    ) : GitHubProxyConfig

    data class UrlPrefix(val baseUrl: String) : GitHubProxyConfig
}

internal object GitHubProxy {
    const val MAX_LENGTH = 512

    fun parse(raw: String): GitHubProxyConfig {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return GitHubProxyConfig.Direct
        require(trimmed.length <= MAX_LENGTH) { "代理地址过长" }
        require(trimmed.none { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f }) {
            "代理地址不能包含空格或控制字符"
        }

        val schemeMatch = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://").find(trimmed)
        val scheme = schemeMatch?.groupValues?.get(1)?.lowercase()

        return when (scheme) {
            "socks5", "socks5h", "socks4", "socks" -> parseSocks(trimmed)
            "https" -> parseHttpsPrefix(trimmed)
            "http", null -> parseHttpProxy(if (scheme == null) "http://$trimmed" else trimmed, scheme != null)
            else -> throw IllegalArgumentException("仅支持 http://、socks5:// 代理或 https:// 加速反代地址")
        }
    }

    private fun parseSocks(value: String): GitHubProxyConfig.NetworkProxy {
        val forUri = value.replaceFirst(Regex("^(?i)socks5h://"), "socks5://")
        val uri = runCatching { URI(forUri) }.getOrNull()
            ?: throw IllegalArgumentException("SOCKS 代理地址格式无效")
        val host = uri.host?.trim()?.trimStart('[')?.trimEnd(']').orEmpty()
        require(host.isNotEmpty()) { "SOCKS 代理地址缺少主机名" }
        val port = uri.port
        require(port in 1..65535) { "SOCKS 代理需要指定端口，例如 socks5://192.168.1.2:7891" }
        require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") { "SOCKS 代理地址不应包含路径或参数" }
        require(uri.rawQuery.isNullOrEmpty() && uri.rawFragment.isNullOrEmpty()) { "SOCKS 代理地址不应包含路径或参数" }

        val userInfo = uri.rawUserInfo.orEmpty()
        val (username, password) = if (userInfo.isNotEmpty()) {
            val sep = userInfo.indexOf(':')
            if (sep >= 0) {
                decodePart(userInfo.substring(0, sep)) to decodePart(userInfo.substring(sep + 1))
            } else {
                decodePart(userInfo) to ""
            }
        } else "" to ""

        val authPrefix = if (userInfo.isNotEmpty()) "$userInfo@" else ""
        val normalized = "socks5://$authPrefix${formatHostPort(host, port)}"
        return GitHubProxyConfig.NetworkProxy(
            type = Proxy.Type.SOCKS,
            host = host,
            port = port,
            username = username,
            password = password,
            normalized = normalized,
        )
    }

    private fun parseHttpsPrefix(value: String): GitHubProxyConfig.UrlPrefix {
        val url = value.toHttpUrlOrNull() ?: throw IllegalArgumentException("代理地址格式无效")
        require(url.username.isEmpty() && url.password.isEmpty()) { "HTTPS 加速反代地址不支持内嵌账号密码" }
        require(url.query == null && url.fragment == null) { "HTTPS 加速反代地址不应包含查询参数" }
        val raw = url.toString()
        val baseUrl = if (raw.endsWith("/")) raw else "$raw/"
        return GitHubProxyConfig.UrlPrefix(baseUrl)
    }

    private fun parseHttpProxy(value: String, hadScheme: Boolean): GitHubProxyConfig.NetworkProxy {
        require(hasExplicitPort(value)) { "HTTP 代理需要指定端口，例如 http://192.168.1.2:7890" }
        val url = value.toHttpUrlOrNull() ?: throw IllegalArgumentException(
            if (hadScheme) "HTTP 代理地址格式无效" else "代理地址格式无效，例如 192.168.1.2:7890",
        )
        require(url.host.isNotBlank()) { "HTTP 代理地址缺少主机名" }
        require(url.port in 1..65535) { "HTTP 代理需要指定有效端口（1-65535）" }
        require(url.encodedPath == "/" && url.query == null && url.fragment == null) {
            "HTTP 代理地址不应包含路径或查询参数"
        }
        val auth = if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
            val encodedUser = url.encodedUsername
            val encodedPass = url.encodedPassword
            if (encodedPass.isNotEmpty()) "$encodedUser:$encodedPass@" else "$encodedUser@"
        } else ""
        val host = url.host.trimStart('[').trimEnd(']')
        val normalized = "http://$auth${formatHostPort(host, url.port)}"
        return GitHubProxyConfig.NetworkProxy(
            type = Proxy.Type.HTTP,
            host = host,
            port = url.port,
            username = url.username,
            password = url.password,
            normalized = normalized,
        )
    }

    private fun hasExplicitPort(httpUrl: String): Boolean {
        val afterScheme = httpUrl.substringAfter("://")
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostPort = authority.substringAfterLast('@')
        return if (hostPort.startsWith("[")) {
            val end = hostPort.indexOf(']')
            end > 0 && end + 1 < hostPort.length && hostPort[end + 1] == ':' &&
                hostPort.substring(end + 2).toIntOrNull() in 1..65535
        } else {
            val colon = hostPort.lastIndexOf(':')
            colon > 0 && hostPort.substring(colon + 1).toIntOrNull() in 1..65535
        }
    }

    private fun decodePart(value: String): String =
        runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)

    private fun formatHostPort(host: String, port: Int): String =
        if (":" in host) "[$host]:$port" else "$host:$port"

    fun normalize(raw: String): String = when (val config = parse(raw)) {
        GitHubProxyConfig.Direct -> ""
        is GitHubProxyConfig.NetworkProxy -> config.normalized
        is GitHubProxyConfig.UrlPrefix -> config.baseUrl
    }

    fun displaySummary(raw: String): String {
        val config = runCatching { parse(raw) }.getOrDefault(GitHubProxyConfig.Direct)
        return when (config) {
            GitHubProxyConfig.Direct -> "未设置（直连 GitHub）"
            is GitHubProxyConfig.NetworkProxy -> {
                val hasAuth = config.username.isNotEmpty() || config.password.isNotEmpty()
                val label = if (config.type == Proxy.Type.SOCKS) "SOCKS5 代理" else "HTTP 代理"
                val suffix = if (hasAuth) "（需认证）" else ""
                "$label · ${formatHostPort(config.host, config.port)}$suffix"
            }
            is GitHubProxyConfig.UrlPrefix ->
                "加速反代 · ${config.baseUrl.removePrefix("https://").removeSuffix("/")}"
        }
    }

    fun safeEditableValue(raw: String): String {
        val config = runCatching { parse(raw) }.getOrDefault(GitHubProxyConfig.Direct)
        return when (config) {
            GitHubProxyConfig.Direct -> ""
            is GitHubProxyConfig.NetworkProxy -> {
                if (config.username.isNotEmpty() || config.password.isNotEmpty()) {
                    val scheme = if (config.type == Proxy.Type.SOCKS) "socks5" else "http"
                    "$scheme://${formatHostPort(config.host, config.port)}"
                } else {
                    config.normalized
                }
            }
            is GitHubProxyConfig.UrlPrefix -> config.baseUrl
        }
    }

    fun isGitHubHost(host: String): Boolean {
        val h = host.lowercase()
        return h == "github.com" || h.endsWith(".github.com") ||
            h == "githubusercontent.com" || h.endsWith(".githubusercontent.com")
    }

    fun isGitHubUrl(url: String): Boolean =
        url.toHttpUrlOrNull()?.host?.let(::isGitHubHost) == true

    fun rewriteUrl(url: String, config: GitHubProxyConfig): String =
        if (config is GitHubProxyConfig.UrlPrefix && isGitHubUrl(url)) {
            "${config.baseUrl}$url"
        } else {
            url
        }

    fun applyToClient(base: OkHttpClient, config: GitHubProxyConfig): OkHttpClient {
        if (config !is GitHubProxyConfig.NetworkProxy) return base
        val proxy = Proxy(config.type, InetSocketAddress.createUnresolved(config.host, config.port))
        val builder = base.newBuilder().proxy(proxy)
        if (config.type == Proxy.Type.HTTP && (config.username.isNotEmpty() || config.password.isNotEmpty())) {
            val credential = Credentials.basic(config.username, config.password)
            builder.proxyAuthenticator { _, response ->
                if (response.request.header("Proxy-Authorization") != null) null
                else response.request.newBuilder().header("Proxy-Authorization", credential).build()
            }
        }
        return builder.build()
    }
}

internal object GitHubProxyStore {
    private const val PREFS_NAME = "network_proxy"
    private const val KEY_GITHUB_PROXY = "github_proxy"

    fun readRaw(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_GITHUB_PROXY, "")
            .orEmpty()

    fun readConfig(context: Context): GitHubProxyConfig =
        runCatching { GitHubProxy.parse(readRaw(context)) }.getOrDefault(GitHubProxyConfig.Direct)

    fun save(context: Context, raw: String): String {
        val normalized = GitHubProxy.normalize(raw)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GITHUB_PROXY, normalized)
            .apply()
        return normalized
    }
}
