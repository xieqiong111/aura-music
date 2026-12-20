package music.aura.remote

import java.net.URI

data class ParsedRemoteUrl(
    val fullUrl: String,
    val baseUrl: String,
    val host: String,
    val port: Int,
    val token: String,
    val stateUrl: String,
)

object RemoteUrlParser {
    private val HEX_TOKEN = Regex("^[0-9a-fA-F]{16,128}$")

    fun parse(raw: String): ParsedRemoteUrl? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 512) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!isLanHost(host)) return null
        val port = uri.port
        if (port !in 1..65535) return null
        val path = uri.rawPath.orEmpty().trim('/')
        val segment = path.substringBefore('/')
        if (!HEX_TOKEN.matches(segment)) return null
        val baseUrl = "$scheme://$host:$port/$segment"
        val fragment = uri.rawFragment?.takeIf { it.isNotBlank() }?.let { "#$it" }.orEmpty()
        return ParsedRemoteUrl(
            fullUrl = "$baseUrl$fragment",
            baseUrl = baseUrl,
            host = host,
            port = port,
            token = segment,
            stateUrl = "$baseUrl/state",
        )
    }

    internal fun isLanHost(host: String): Boolean {
        val h = host.lowercase()
        if (h == "localhost" || h == "127.0.0.1" || h.endsWith(".local")) return true
        val parts = h.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            return a == 10 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31) ||
                (a == 169 && b == 254) ||
                (a == 100 && b in 64..127)
        }
        return false
    }
}
