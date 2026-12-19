package tv.prism.fn

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress

/** No DNS or network traffic while the remote is typing. Only literal LAN addresses may use HTTP. */
internal object FnAddress {
    private val idPattern = Regex("[A-Za-z0-9_-]{6,64}")
    private val scheme = Regex("^https?://", RegexOption.IGNORE_CASE)
    private val unsafePath = Regex("%2f|%5c|%00", RegexOption.IGNORE_CASE)

    fun parse(value: String, allowHttp: Boolean = false): HttpUrl {
        val text = value.trim()
        require(text.isNotEmpty() && text.length <= 2048) { "请输入服务器地址或飞牛 ID" }
        require(text.none { it.isWhitespace() || it.isISOControl() || it in "@?#\\" }) {
            "请去掉空格、账号和链接中的附加参数"
        }
        if (idPattern.matches(text)) return connectUrl(text)
        val explicit = scheme.containsMatchIn(text)
        val rest = text.replaceFirst(scheme, "")
        val authority = rest.substringBefore('/')
        require(authority.isNotEmpty() && (!authority.endsWith(':') || authority.endsWith("::")) &&
            '%' !in authority && "://" !in rest) { "请检查地址和端口" }
        val ipv6 = !explicit && !authority.startsWith('[') && authority.count { it == ':' } >= 2
        val normalized = when {
            explicit -> text
            ipv6 -> "https://[$authority]" + rest.removePrefix(authority)
            else -> "https://$rest"
        }
        val url = normalized.toHttpUrlOrNull() ?: throw IllegalArgumentException("请检查服务器地址或端口")
        require(!unsafePath.containsMatchIn(url.encodedPath)) { "服务器路径无效" }
        if (url.host == "fnos.net") {
            val parts = url.pathSegments.dropLastWhile(String::isEmpty)
            require(url.isHttps && url.port == 443 && parts.size in 1..2 &&
                (parts.size == 1 || parts[1] == "music")) { "请直接填写飞牛 ID，或使用 fnos.net/飞牛ID" }
            return connectUrl(parts.first())
        }
        if (!explicit && !ipv6 && '.' !in authority && ':' !in authority && '/' !in rest) {
            throw IllegalArgumentException("飞牛 ID 需为 6–64 位，单独的主机名请加 https://")
        }
        if (url.host.all { it.isDigit() || it == '.' }) require(ipv4(url.host) != null) { "请检查 IP 地址" }
        val lan = privateLiteral(url.host)
        require(url.isHttps || allowHttp && lan) { "HTTP 仅限内网 IP，请确认允许明文连接" }
        if (explicit || !lan) return url
        val hasPort = !ipv6 && authority.substringAfterLast(']').contains(':')
        if (hasPort && url.port in setOf(5666, 8000, 80)) {
            require(allowHttp) { "此端口通常使用 HTTP，请确认允许明文连接" }
        }
        return url.newBuilder().scheme(if (allowHttp) "http" else "https")
            .port(if (hasPort) url.port else if (allowHttp) 5666 else 5667).build()
    }

    private fun connectUrl(id: String): HttpUrl {
        require(idPattern.matches(id)) { "飞牛 ID 需为 6–64 位字母、数字、短横线或下划线" }
        return HttpUrl.Builder().scheme("https").host("fnos.net").addPathSegment(id)
            .addPathSegments("music/").build()
    }

    fun name(url: HttpUrl) = if (url.host == "fnos.net") url.pathSegments.first() else url.host

    fun canReuse(old: String, input: HttpUrl): Boolean {
        val previous = runCatching { parse(old, allowHttp = true) }.getOrNull() ?: return false
        return base(previous) == base(input)
    }

    fun base(url: HttpUrl): HttpUrl {
        val path = url.encodedPath.trimEnd('/')
        return url.newBuilder().encodedPath(if (path.endsWith("/music")) "$path/" else "$path/music/").build()
    }

    private fun ipv4(host: String): List<Int>? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        return parts.map { part ->
            val n = part.toIntOrNull() ?: return null
            if (n !in 0..255 || n.toString() != part) return null
            n
        }
    }

    private fun privateLiteral(host: String): Boolean {
        if (':' in host) {
            val a = InetAddress.getByName(host) // OkHttp already parsed this IPv6 literal.
            return a.isLoopbackAddress || a.isLinkLocalAddress || (a.address[0].toInt() and 254) == 252
        }
        val o = ipv4(host) ?: return false
        return o[0] in listOf(10, 127) || o[0] == 172 && o[1] in 16..31 ||
            o[0] == 192 && o[1] == 168 || o[0] == 169 && o[1] == 254
    }
}
