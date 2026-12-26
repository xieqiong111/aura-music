package music.aura.remote

object RemoteReconnectPolicy {
    fun candidateUrlsFor(last: ParsedRemoteUrl, discovered: List<DiscoveredTv>): List<ParsedRemoteUrl> {
        val seen = LinkedHashSet<String>()
        val result = ArrayList<ParsedRemoteUrl>(discovered.size + 1)
        if (seen.add(last.baseUrl)) {
            result.add(last)
        }
        val scheme = if (last.baseUrl.startsWith("https://")) "https" else "http"
        for (tv in discovered) {
            val candidate = RemoteUrlParser.parse("$scheme://${tv.host}:${tv.port}/${last.token}") ?: continue
            if (seen.add(candidate.baseUrl)) {
                result.add(candidate)
            }
        }
        return result
    }
}
