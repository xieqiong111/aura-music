package tv.prism.fn

/**
 * Per-server bounded LRU + TTL cache for parsed [FnPage] browse results.
 * Never stores NAS credentials, tokens, cookies, or media URLs, and always skips [FnKind.RANDOM].
 */
internal class FnMetadataCache(
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val maxPagesPerServer: Int = DEFAULT_MAX_PAGES_PER_SERVER,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    private data class Key(val kind: FnKind, val page: Int, val query: String, val parent: String)
    private data class Entry(val page: FnPage, val cachedAtMs: Long)

    private val servers = LinkedHashMap<String, LinkedHashMap<Key, Entry>>()

    private fun newServerMap(): LinkedHashMap<Key, Entry> =
        object : LinkedHashMap<Key, Entry>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>?): Boolean =
                size > maxPagesPerServer
        }

    @Synchronized
    fun get(serverId: String, kind: FnKind, page: Int, query: String, parent: String): FnPage? {
        if (kind == FnKind.RANDOM || ttlMs <= 0L) return null
        val map = servers[serverId] ?: return null
        val key = Key(kind, page, query, parent)
        val entry = map[key] ?: return null
        if (clockMs() - entry.cachedAtMs >= ttlMs) {
            map.remove(key)
            return null
        }
        return entry.page
    }

    @Synchronized
    fun put(serverId: String, kind: FnKind, page: Int, query: String, parent: String, result: FnPage) {
        if (kind == FnKind.RANDOM || ttlMs <= 0L || maxPagesPerServer <= 0) return
        val map = servers.getOrPut(serverId) { newServerMap() }
        map[Key(kind, page, query, parent)] = Entry(result, clockMs())
    }

    @Synchronized
    fun invalidateServer(serverId: String) {
        servers.remove(serverId)
    }

    @Synchronized
    fun invalidateKinds(serverId: String, vararg kinds: FnKind) {
        val map = servers[serverId] ?: return
        val target = kinds.toSet()
        val iterator = map.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().key.kind in target) iterator.remove()
        }
    }

    @Synchronized
    fun clearAll() {
        servers.clear()
    }

    @Synchronized
    fun entryCount(serverId: String? = null): Int =
        if (serverId == null) servers.values.sumOf { it.size } else (servers[serverId]?.size ?: 0)

    companion object {
        const val DEFAULT_TTL_MS = 5L * 60L * 1000L
        const val DEFAULT_MAX_PAGES_PER_SERVER = 128
    }
}
