package tv.prism.sources

import android.content.Context
import android.util.AtomicFile
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.NonCancellable
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.WeakHashMap
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import tv.prism.catalog.PluginCapabilities
import tv.prism.library.backupArray
import tv.prism.library.backupObject
import tv.prism.library.readBackupFile
import tv.prism.library.replaceBackupFile
import tv.prism.library.Song
import tv.prism.updates.GitHubProxy
import tv.prism.updates.GitHubProxyConfig
import tv.prism.updates.GitHubProxyStore
import tv.prism.updates.compareVersions
import tv.prism.playback.MediaCacheTtl
import tv.prism.playback.MediaSourceCache
import tv.prism.playback.requireSupportedAudioEncryption
import tv.prism.playback.resolveMediaSourceCacheTtl
import tv.prism.playback.VideoSource
import tv.prism.playback.videoSource
import tv.prism.playback.pluginVideoQualities
import tv.prism.playback.videoQualityRank

/** The original JSON song object and plugin code are kept intact for later plugin calls. */
data class Plugin(
    val id: String, val url: String, val source: String, val metadata: JSONObject, val variables: JSONObject,
    val enabled: Boolean = true,
    /* Which subscription produced this plugin. Empty means it was imported from a local file
       and can be deleted outright; a subscription-owned plugin is only disabled, because
       deleting it would just come back on the next sync. */
    val origin: String = "",
) {
    val capabilities get() = PluginCapabilities(metadata)
    /** MusicFree 1.0 renamed search type `'sheet'` to `'playlist'`; treat both as equivalent. */
    fun supportsSearchType(type: String): Boolean {
        val supported = metadata.optJSONArray("supportedSearchType") ?: return true
        val isPlaylist = type == "sheet" || type == "playlist"
        return (0 until supported.length()).any { i ->
            val declared = supported.optString(i)
            if (isPlaylist) declared == "sheet" || declared == "playlist" else declared == type
        }
    }
    // origin == url is a standalone online JS; a different origin is its JSON subscription.
    val subscriptionManaged get() = origin.isNotBlank() && origin != url
    fun song(data: JSONObject) = Song(id, data, displayName)
    val updateUrl: String get() {
        val declared = metadata.optString("srcUrl").ifBlank { url }
        return runCatching {
            if (url.isBlank()) declared.toHttpUrl().toString()
            else url.toHttpUrl().resolve(declared)?.toString().orEmpty()
        }.getOrDefault("")
    }
    /** Subscription-managed plugins update from their subscription channel URL first (falling back
        to plugin-declared srcUrl); standalone plugins follow MusicFree srcUrl first. */
    internal fun updateCandidates(): List<String> =
        (if (subscriptionManaged) listOf(url, updateUrl) else listOf(updateUrl, url))
            .filter { it.isNotBlank() }
            .distinct()
    val name get() = metadata.optString("platform", "未知插件")
    val platform get() = SourcePlatforms.get(id) ?: MusicPlatform.identify(name, metadata.optString("name"), url)
    /* Plugins name themselves inconsistently ("QQ_music", "qqmusic", "QQ音乐"). The platform is
       the identity users recognise; anything unknown is at least made readable. */
    val displayName: String get() {
        val detected = platform
        if (detected != MusicPlatform.OTHER && detected != MusicPlatform.AGGREGATE) return detected.label
        val title = if (detected == MusicPlatform.AGGREGATE) metadata.optString("name").ifBlank { name } else name
        return title.replace('_', ' ').replace('-', ' ').replace(Regex("\\s+"), " ").trim().ifBlank { "未命名音源" }
    }
}

/* Mask potentially sensitive configuration fields in the TV and phone interfaces. */
private val credentialSubstrings = listOf(
    "password", "passwd", "cookie", "token", "secret", "sessdata",
    "session", "authst", "keyst", "musickey", "api_key", "apikey", "cardkey",
)
private val shortCkPattern = Regex("(^|[_-])ck($|[_-])", RegexOption.IGNORE_CASE)
fun isCredentialKey(key: String): Boolean =
    credentialSubstrings.any { key.contains(it, ignoreCase = true) } ||
        shortCkPattern.containsMatchIn(key) ||
        key.endsWith("Ck")
data class PluginsState(
    val plugins: List<Plugin> = emptyList(),
    val subscriptions: List<String> = emptyList(),
    val error: String? = null,
    /* address → id of a removed source. Favorites and history are keyed by plugin id, so
       re-importing the same address reuses the old id and those entries attach again. */
    val removed: Map<String, String> = emptyMap(),
    val subscriptionDescriptions: Map<String, String> = emptyMap(),
)
/** A confirmation binds the exact code and the installed revision, never a re-download. */
data class PluginReplacement(val candidates: List<Plugin>, val incoming: Plugin) {
    fun replacementBlocker(target: Plugin): String? = when {
        target.subscriptionManaged -> "此音源由订阅管理，请通过原订阅更新"
        (compareVersions(incoming.metadata.optString("version"), target.metadata.optString("version")) ?: 0) < 0 -> "已安装版本较新，不能降级覆盖"
        else -> null
    }
}
data class SyncResult(val message: String, val failed: Boolean = false, val replacements: List<PluginReplacement> = emptyList())

/** (done, total, label) for a long sync: the screen says "正在更新 3/6：酷狗音乐" with it. */
typealias Progress = (done: Int, total: Int, label: String) -> Unit

internal data class MediaSourceResolution(val source: JSONObject?, val fromCache: Boolean)

class Plugins(private val context: Context, val client: PluginClient) {
    private val mutex = Mutex()
    private val updateMutex = Mutex()
    private val file = AtomicFile(File(context.filesDir, "plugins.json"))
    private val mediaCache = MediaSourceCache(File(context.cacheDir, "media-sources"))
    internal val accountFeeds = AccountFeedStore()
    internal var mediaCacheClock: () -> Long = System::currentTimeMillis
    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build() }
    private fun withNative(state: PluginsState) = state.copy(plugins = listOf(tv.prism.fn.FnMusic.plugin) + state.plugins.filterNot { it.id == tv.prism.fn.FnMusic.ID })
    private val mutable = MutableStateFlow(withNative(read()))
    val state: StateFlow<PluginsState> = mutable
    /* Tier refreshes outlive the screen or task that saved the configuration; one job per plugin, latest wins. */
    private val tierScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tierJobs = mutableMapOf<String, Job>()
    private var schemaRefreshJob: Job? = null

    init {
        scheduleStaleMetadataRefresh(mutable.value.plugins)
    }

    private fun read(): PluginsState = try {
        readBackupFile(file)?.let { parse(JSONObject(it.toString(Charsets.UTF_8))) } ?: PluginsState()
    } catch (e: Exception) { PluginsState(error = "插件数据读取失败，已停止写入：${e.message}") }

    private fun parse(root: JSONObject): PluginsState {
        val arr = root.backupArray("plugins")
        val plugins = (0 until arr.length()).map { i ->
            val p = arr.getJSONObject(i)
            Plugin(p.getString("id"), p.optString("url"), p.getString("source"), p.getJSONObject("metadata"), p.backupObject("variables"),
                p.optBoolean("enabled", true), p.optString("origin"))
        }
        val subscriptions = root.backupArray("subscriptions")
        val removed = root.backupObject("removed").let { obj ->
            obj.keys().asSequence().associateWith { obj.getString(it) }
        }
        val urls = (0 until subscriptions.length()).map { subscriptions.getString(it) }
        val descriptions = root.backupObject("subscriptionDescriptions")
        return PluginsState(plugins, urls, removed = removed, subscriptionDescriptions = urls.mapNotNull { url ->
            (descriptions.opt(url) as? String)?.trim()?.take(1024)?.takeIf { it.isNotBlank() }?.let { url to it }
        }.toMap())
    }

    private fun write(state: PluginsState) {
        check(mutable.value.error == null) { mutable.value.error ?: "数据读取失败" }
        val plugins = JSONArray()
        state.plugins.filterNot { it.id == tv.prism.fn.FnMusic.ID }.forEach { p -> plugins.put(JSONObject().put("id", p.id).put("url", p.url).put("source", p.source).put("metadata", p.metadata).put("variables", p.variables)
            .put("enabled", p.enabled).put("origin", p.origin)) }
        val removed = JSONObject().apply { state.removed.forEach { (url, id) -> put(url, id) } }
        val root = JSONObject().put("plugins", plugins).put("subscriptions", JSONArray(state.subscriptions)).put("removed", removed)
            .put("subscriptionDescriptions", JSONObject(state.subscriptionDescriptions))
        val stream = file.startWrite()
        try { stream.write(root.toString().toByteArray(Charsets.UTF_8)); file.finishWrite(stream) }
        catch (e: Exception) { file.failWrite(stream); throw e }
        mutable.value = withNative(state)
    }

    /* 备份保留插件源码、配置变量和订阅地址；恢复时整份替换，不做合并。 */
    fun backupRoot(): JSONObject {
        val state = mutable.value
        val plugins = JSONArray()
        state.plugins.filterNot { it.id == tv.prism.fn.FnMusic.ID }.forEach { p -> plugins.put(JSONObject().put("id", p.id).put("url", p.url).put("source", p.source)
            .put("metadata", p.metadata).put("variables", p.variables).put("enabled", p.enabled).put("origin", p.origin)) }
        val removed = JSONObject().apply { state.removed.forEach { (url, id) -> put(url, id) } }
        return JSONObject().put("plugins", plugins).put("subscriptions", JSONArray(state.subscriptions)).put("removed", removed)
            .put("subscriptionDescriptions", JSONObject(state.subscriptionDescriptions))
    }

    internal fun parseBackup(root: JSONObject): PluginsState {
        root.getJSONArray("plugins")
        return parse(root)
    }

    internal suspend fun restoreBackup(root: JSONObject, next: PluginsState, afterWrite: suspend () -> Unit) = mutex.withLock {
        replaceBackupFile(file, root, afterWrite)
        mutable.value = withNative(next)
        clearAllAccountFeeds()
        scheduleStaleMetadataRefresh(next.plugins)
    }

    suspend fun importSource(source: String, url: String = "", origin: String = ""): SyncResult =
        updateMutex.withLock { storeSource(source, url, origin) }

    private suspend fun storeSource(
        rawSource: String,
        url: String,
        origin: String,
        replacingId: String? = null,
        manifestUrls: Set<String>? = null,
        precomputedMetadata: JSONObject? = null,
    ): SyncResult {
        val source = rawSource.removePrefix("\uFEFF")
        require(source.isNotBlank()) { "插件文件为空" }
        require(source.toByteArray(Charsets.UTF_8).size <= MAX_SCRIPT) { "插件文件过大（单个上限 ${MAX_SCRIPT / 1024} KiB）" }
        val installed = state.value.plugins
        val targets = if (replacingId != null) installed.filter { it.id == replacingId }
            else installed.filter { url.isNotBlank() && (it.url == url || it.updateUrl == url) }
        require(targets.size <= 1) { "多个音源使用同一更新地址，无法确定更新对象" }
        val previous = targets.singleOrNull()
        check(replacingId == null || previous != null) { "音源已移除，已取消更新" }
        // A selected update belongs to its UUID; another independent instance must not swallow it.
        // If a subscription moved an unchanged script to a new versioned URL, let it update the URL below.
        val duplicate = if (previous != null) previous.takeIf { it.source.removePrefix("\uFEFF") == source }
            else installed.firstOrNull {
                it.source.removePrefix("\uFEFF") == source &&
                    !(origin.isNotBlank() && origin != url && manifestUrls != null && it.origin == origin && it.url !in manifestUrls)
            }
        duplicate?.let { return SyncResult("插件已安装：${it.displayName}") }
        // Initial inspection before installation runs with empty variables and no Cookie identity.
        val metadata = precomputedMetadata ?: describeSource(source, url)
        val incoming = Plugin(UUID.randomUUID().toString(), url, source, metadata, JSONObject(), origin = origin)
        return mutex.withLock {
            val state = mutable.value
            check(state.error == null) { state.error ?: "插件数据读取失败" }
            val migratedFromSameSubscription = previous == null && incoming.subscriptionManaged && manifestUrls != null
            val old = if (previous != null) {
                state.plugins.firstOrNull { it.id == previous.id }.also { checkRevision(previous, it) }
            } else if (migratedFromSameSubscription) {
                state.plugins.singleOrNull {
                    it.origin == origin && it.name == incoming.name && it.url !in manifestUrls!!
                }
            } else null
            val existing = if (old != null) old.takeIf { it.source.removePrefix("\uFEFF") == source && it.url == url }
                else state.plugins.firstOrNull { it.source.removePrefix("\uFEFF") == source }
            existing?.let { return@withLock SyncResult("插件已安装：${it.displayName}") }
            val named = if (old == null) state.plugins.filter { it.name == incoming.name } else emptyList()
            check(old == null || old.name == incoming.name || state.plugins.none { it.id != old.id && it.name == incoming.name }) {
                "插件名称与另一个已安装音源冲突，已保留原插件"
            }
            if (old == null && named.isNotEmpty()) {
                SyncResult("发现同名音源「${incoming.displayName}」，请选择覆盖或并存安装", replacements = listOf(PluginReplacement(named, incoming)))
            } else {
                checkVersion(incoming, old)
                val identified = if (old == null) incoming.copy(id = state.removed[url] ?: incoming.id) else incoming
                savePlugin(state, identified, old, adoptRemoteChannel = migratedFromSameSubscription && old != null)
            }
        }
    }

    suspend fun confirmReplacement(replacement: PluginReplacement, targetId: String = replacement.candidates.single().id): SyncResult = updateMutex.withLock {
        mutex.withLock {
            val state = mutable.value
            val expected = replacement.candidates.firstOrNull { it.id == targetId } ?: error("请选择已有音源作为替换对象")
            val current = state.plugins.firstOrNull { it.id == targetId } ?: error("音源已移除，请重新导入")
            checkRevision(expected, current)
            replacement.replacementBlocker(current)?.let { error(it) }
            savePlugin(state, replacement.incoming, current, adoptRemoteChannel = true)
        }
    }

    suspend fun installIndependent(replacement: PluginReplacement): SyncResult = updateMutex.withLock {
        mutex.withLock install@{
            val state = mutable.value
            state.plugins.firstOrNull { it.source.removePrefix("\uFEFF") == replacement.incoming.source }?.let {
                return@install SyncResult("插件已安装：${it.displayName}")
            }
            // A separate install must never revive a removed UUID and its old Cookie namespace.
            savePlugin(state, replacement.incoming.copy(id = UUID.randomUUID().toString()), null)
        }
    }

    private fun checkRevision(expected: Plugin, current: Plugin?) {
        check(current != null && current.source == expected.source && current.url == expected.url && current.origin == expected.origin) {
            "音源已移除或更新，请重新导入"
        }
    }

    private fun checkVersion(incoming: Plugin, previous: Plugin?) {
        if (previous != null) require((compareVersions(incoming.metadata.optString("version"), previous.metadata.optString("version")) ?: 0) >= 0) {
            "插件版本低于已安装版本，已保留 ${previous.metadata.optString("version")}"
        }
    }

    private suspend fun describeSource(source: String, url: String): JSONObject {
        val metadata = client.call(source, JSONObject(), "describe") as? JSONObject ?: error("插件格式无效")
        if (url.isNotBlank() && metadata.optString("srcUrl").isNotBlank()) {
            url.toHttpUrl().resolve(metadata.optString("srcUrl"))?.let { metadata.put("srcUrl", it.toString()) }
        }
        return metadata
    }

    private fun mergeTierMetadata(base: JSONObject, refreshed: JSONObject): JSONObject {
        val merged = JSONObject(base.toString())
        for (key in TIER_METADATA_KEYS) {
            if (refreshed.has(key)) merged.put(key, refreshed.get(key))
            else merged.remove(key)
        }
        return merged
    }

    private fun sameTierMetadata(a: JSONObject, b: JSONObject): Boolean =
        TIER_METADATA_KEYS.all { key -> a.opt(key)?.toString() == b.opt(key)?.toString() }

    private fun mergeSchemaMetadata(base: JSONObject, refreshed: JSONObject): JSONObject {
        val merged = JSONObject(base.toString())
        for (key in SCHEMA_METADATA_KEYS) {
            if (refreshed.has(key) && !refreshed.isNull(key)) merged.put(key, refreshed.get(key))
            else merged.remove(key)
        }
        return merged
    }

    private fun sameSchemaMetadata(a: JSONObject, b: JSONObject): Boolean =
        SCHEMA_METADATA_KEYS.all { key -> a.opt(key)?.toString() == b.opt(key)?.toString() }

    /**
     * Re-describes persisted plugins whose metadata was captured by an older runtime schema
     * (e.g. before MusicFree 1.0 `playlist` capability detection). Runs anonymously with empty
     * variables and merges only schema/capability/searchType/hints fields so identity (`platform`,
     * `version`, `srcUrl`) and variable-dependent quality ladders are never clobbered.
     */
    private fun scheduleStaleMetadataRefresh(plugins: List<Plugin>) {
        if (mutable.value.error != null) return
        val stale = plugins.filter {
            it.source.isNotBlank() && it.metadata.optInt("metadataSchema", 0) < CURRENT_METADATA_SCHEMA
        }
        synchronized(tierJobs) {
            schemaRefreshJob?.cancel()
            if (stale.isEmpty()) {
                schemaRefreshJob = null
                return
            }
            val job = tierScope.launch(start = CoroutineStart.LAZY) { refreshStaleMetadata(stale) }
            schemaRefreshJob = job
            job.invokeOnCompletion { synchronized(tierJobs) { if (schemaRefreshJob === job) schemaRefreshJob = null } }
            job.start()
        }
    }

    private suspend fun refreshStaleMetadata(stale: List<Plugin>) {
        for (plugin in stale) {
            val snapshot = mutable.value.plugins.firstOrNull { it.id == plugin.id } ?: continue
            if (snapshot.source != plugin.source || snapshot.metadata.optInt("metadataSchema", 0) >= CURRENT_METADATA_SCHEMA) continue
            val refreshed = withTimeoutOrNull(TIER_REFRESH_BUDGET_MS) {
                runCatching {
                    client.call(plugin.source, JSONObject(), "describe", timeoutMs = TIER_REFRESH_BUDGET_MS) as? JSONObject
                }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            } ?: continue
            mutex.withLock {
                val state = mutable.value
                if (state.error != null) return@withLock
                val current = state.plugins.firstOrNull { it.id == plugin.id } ?: return@withLock
                if (current.source != plugin.source || current.metadata.optInt("metadataSchema", 0) >= CURRENT_METADATA_SCHEMA) return@withLock
                val merged = mergeSchemaMetadata(current.metadata, refreshed)
                if (sameSchemaMetadata(current.metadata, merged)) return@withLock
                withContext(Dispatchers.IO) {
                    write(state.copy(plugins = state.plugins.map { if (it.id == plugin.id) it.copy(metadata = merged) else it }))
                }
            }
        }
    }

    /**
     * Some plugins declare quality ladders from their saved variables (e.g. a Bilibili Cookie unlocks
     * 1080P/4K and Hi-Res), so the ladder captured at install time goes stale after login or logout.
     * Re-evaluate only those tier fields in the background with the saved variables; identity fields
     * such as `platform` and `version` stay as accepted. The caller never waits: a slow worker must
     * not hold the content-task lock or the configuration screen.
     */
    private fun scheduleTierRefresh(plugin: Plugin) {
        val source = plugin.source
        val variables = JSONObject(plugin.variables.toString())
        synchronized(tierJobs) {
            tierJobs.remove(plugin.id)?.cancel()
            val job = tierScope.launch(start = CoroutineStart.LAZY) { refreshTiers(plugin.id, source, variables) }
            tierJobs[plugin.id] = job
            job.invokeOnCompletion { synchronized(tierJobs) { if (tierJobs[plugin.id] === job) tierJobs.remove(plugin.id) } }
            job.start()
        }
    }

    /** Lets tests wait for pending ladder and metadata-schema refreshes to settle. */
    internal suspend fun awaitTierRefresh() {
        val jobs = synchronized(tierJobs) { tierJobs.values.toList() + listOfNotNull(schemaRefreshJob) }
        jobs.joinAll()
    }

    /** Lets tests wait specifically for pending stale metadata-schema refreshes to settle. */
    internal suspend fun awaitMetadataRefresh() {
        synchronized(tierJobs) { schemaRefreshJob }?.join()
    }

    private suspend fun refreshTiers(pluginId: String, expectedSource: String, expectedVariables: JSONObject) {
        val expectedVarText = expectedVariables.toString()
        val refreshed = withTimeoutOrNull(TIER_REFRESH_BUDGET_MS) {
            runCatching {
                client.call(expectedSource, expectedVariables, "describe", timeoutMs = TIER_REFRESH_BUDGET_MS) as? JSONObject
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        } ?: return
        mutex.withLock {
            val state = mutable.value
            val current = state.plugins.firstOrNull { it.id == pluginId } ?: return@withLock
            // A newer save or update owns the next refresh; never apply a ladder computed for older inputs.
            if (current.source != expectedSource || current.variables.toString() != expectedVarText) return@withLock
            val merged = mergeTierMetadata(current.metadata, refreshed)
            if (sameTierMetadata(current.metadata, merged)) return@withLock
            withContext(Dispatchers.IO) {
                write(state.copy(plugins = state.plugins.map { if (it.id == pluginId) it.copy(metadata = merged) else it }))
            }
        }
    }

    /** Caller holds mutex. File replacement retains the installed online channel, if any. */
    private suspend fun savePlugin(
        state: PluginsState,
        incoming: Plugin,
        previous: Plugin?,
        adoptRemoteChannel: Boolean = false,
    ): SyncResult {
        val keepChannel = previous != null && (!adoptRemoteChannel || incoming.url.isBlank())
        val variables = previous?.variables ?: JSONObject()
        val plugin = incoming.copy(
            id = previous?.id ?: incoming.id,
            url = if (keepChannel) previous!!.url.ifBlank { incoming.url } else incoming.url,
            origin = if (keepChannel) previous!!.origin.ifBlank { incoming.origin } else incoming.origin,
            variables = variables,
            enabled = previous?.enabled ?: true,
        )
        val updated = if (previous == null) state.plugins + plugin else state.plugins.map { if (it.id == previous.id) plugin else it }
        // A different remote import switches channel only after confirmation; an obsolete single-URL
        // subscription must not later try to reinstall the old channel. Shared manifests stay intact.
        val obsolete = previous?.origin?.takeIf { it == previous.url && it != plugin.origin && updated.none { p -> p.origin == it } }
        val subscriptions = (state.subscriptions.filterNot { it == obsolete } + listOf(plugin.origin).filter { it.isNotBlank() }).distinct()
        withContext(Dispatchers.IO) { write(state.copy(plugins = updated, subscriptions = subscriptions, removed = state.removed - plugin.url,
            subscriptionDescriptions = state.subscriptionDescriptions.filterKeys { it in subscriptions })) }
        if (previous != null) clearAccountFeeds(plugin.id)
        // The new script was described anonymously; a configured plugin needs its own ladder again.
        if (variables.length() > 0) scheduleTierRefresh(plugin)
        return SyncResult("已${if (previous == null) "导入" else "更新"}插件：${plugin.displayName}")
    }

    /** Progress is (done, total, label) — "更新第 3 个，共 6 个，名字是酷狗音乐". */
    suspend fun importUrl(url: String, onProgress: Progress? = null): SyncResult = updateMutex.withLock {
        val normalized = normalizeUrl(url)
        val raw = download(normalized, MAX_SCRIPT)
        if (raw.trimStart().startsWith("{")) {
            require(raw.toByteArray(Charsets.UTF_8).size <= MAX_MANIFEST) { "订阅文件过大（上限 ${MAX_MANIFEST / 1024} KiB）" }
            val manifest = JSONObject(raw)
            val list = manifest.optJSONArray("plugins") ?: error("订阅文件缺少 plugins 列表")
            require(list.length() in 1..200) { "订阅应包含 1 至 200 个插件" }
            val base = normalized.toHttpUrl()
            val urls = (0 until list.length()).map { i ->
                val link = list.getJSONObject(i).getString("url")
                base.resolve(link)?.toString() ?: error("无效的插件地址")
            }.distinct()
            // Keep the explicitly added subscription even if every child is temporarily unavailable.
            mutex.withLock {
                val state = mutable.value
                // desc is optional display metadata, never the subscription's identity.
                val description = (manifest.opt("desc") as? String)?.trim()?.take(1024).orEmpty()
                val descriptions = state.subscriptionDescriptions - normalized +
                    if (description.isNotBlank()) mapOf(normalized to description) else emptyMap()
                withContext(Dispatchers.IO) { write(state.copy(subscriptions = (state.subscriptions + normalized).distinct(), subscriptionDescriptions = descriptions)) }
            }
            return@withLock syncUrls(urls, normalized, onProgress)
        }
        storeSource(raw, normalized, normalized)
    }

    suspend fun syncAll(onProgress: Progress? = null): SyncResult {
        val subscriptions = state.value.subscriptions
        if (subscriptions.isEmpty()) return SyncResult("没有订阅")
        val results = mutableListOf<String>()
        val replacements = mutableListOf<PluginReplacement>()
        var failed = false
        var overflow = false
        var pendingBytes = 0
        for ((index, url) in subscriptions.withIndex()) {
            onProgress?.invoke(index + 1, subscriptions.size, subscriptionLabel(url))
            val result = try {
                val direct = state.value.plugins.firstOrNull { it.origin == url && it.url == url }
                if (direct != null && direct.updateUrl != url) refresh(direct.id) else importUrl(url)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { SyncResult("${url.take(70)}：${e.message}", true) }
            results += result.message
            failed = failed || result.failed
            for (replacement in result.replacements) {
                val size = replacement.incoming.source.toByteArray(Charsets.UTF_8).size
                if (pendingBytes + size > MAX_PENDING_SCRIPTS) { failed = true; overflow = true; continue }
                pendingBytes += size
                replacements += replacement
            }
        }
        return SyncResult(results.joinToString("；") + if (overflow) "；待确认文件过多，请分批导入" else "", failed, replacements)
    }

    /* Follow the plugin's update channel while retaining install identity and configuration. */
    suspend fun refresh(id: String): SyncResult = updateMutex.withLock {
        val plugin = state.value.plugins.firstOrNull { it.id == id } ?: error("音源不存在")
        val candidates = plugin.updateCandidates()
        require(candidates.isNotEmpty()) { "该音源没有更新地址" }
        val currentSource = plugin.source.removePrefix("\uFEFF")
        val (source, metadata) = downloadWithFallback(candidates, MAX_SCRIPT, plugin.url, currentSource)
        if (source == currentSource) SyncResult("已是最新版本：${plugin.displayName}")
        else storeSource(source, plugin.url, plugin.origin, plugin.id, precomputedMetadata = metadata)
    }

    private suspend fun downloadWithFallback(
        candidates: List<String>,
        limit: Int,
        resolveBaseUrl: String,
        currentSource: String? = null,
    ): Pair<String, JSONObject?> {
        require(candidates.isNotEmpty()) { "该音源没有更新地址" }
        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                val raw = download(normalizeUrl(candidate), limit)
                val trimmed = raw.trim()
                require(trimmed.isNotEmpty()) { "插件文件为空" }
                /* Mirrors/proxies occasionally answer HTTP 200 with an HTML challenge/error page
                   or JSON object/array error payload; fast-reject before spinning up WebView. */
                require(!trimmed.startsWith("<")) { "返回的不是有效的插件脚本" }
                if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                    require(runCatching { JSONObject(trimmed) }.isFailure) { "返回的不是有效的插件脚本" }
                }
                if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                    require(runCatching { JSONArray(trimmed) }.isFailure) { "返回的不是有效的插件脚本" }
                }
                if (currentSource != null && raw == currentSource) return raw to null
                /* When fallback URLs remain, validate the script via describeSource inside the loop
                   so truncated/corrupted HTTP 200 responses still fall back to the next candidate. */
                val metadata = if (candidates.size > 1) describeSource(raw, resolveBaseUrl) else null
                return raw to metadata
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("下载失败")
    }

    internal suspend fun mediaSourceResult(
        plugin: Plugin,
        song: Song,
        quality: String,
        refresh: Boolean = false,
    ): MediaSourceResolution {
        if (plugin.id == tv.prism.fn.FnMusic.ID) return MediaSourceResolution(tv.prism.fn.FnMusic.mediaSource(song), false)
        val cacheRevision = mediaCache.revision(plugin.id)
        if (!refresh) {
            mediaCache.read(plugin, song, quality, mediaCacheClock())?.let { cached ->
                requireSupportedAudioEncryption(cached)
                return MediaSourceResolution(cached, fromCache = true)
            }
        }
        val result = client.call(plugin.source, plugin.variables, "getMediaSource", JSONArray().put(song.data).put(quality), plugin.id) as? JSONObject
        result?.let(::requireSupportedAudioEncryption)
        // Playback keys are session data, never persistent URL-cache entries.
        val hasPlaybackKey = !(result?.opt("ekey") as? String).isNullOrBlank() || !(result?.opt("cek") as? String).isNullOrBlank()
        try {
            if (result != null && !hasPlaybackKey && result.optString("url").isNotBlank()) {
                when (val ttl = resolveMediaSourceCacheTtl(result)) {
                    MediaCacheTtl.NoStore -> mediaCache.remove(plugin, song, quality)
                    MediaCacheTtl.Permanent -> mediaCache.write(plugin, song, quality, result, cacheRevision, expiresAtMs = -1L)
                    is MediaCacheTtl.Finite -> {
                        val now = mediaCacheClock()
                        val expiresAt = if (ttl.ttlMs >= Long.MAX_VALUE - now) Long.MAX_VALUE else now + ttl.ttlMs
                        mediaCache.write(plugin, song, quality, result, cacheRevision, expiresAtMs = expiresAt)
                    }
                }
            } else if (refresh || hasPlaybackKey) {
                mediaCache.remove(plugin, song, quality)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            /* A cache failure must not prevent a resolved stream playing. */
        }
        return MediaSourceResolution(result, fromCache = false)
    }

    suspend fun mediaSource(plugin: Plugin, song: Song, quality: String, refresh: Boolean = false): JSONObject? =
        mediaSourceResult(plugin, song, quality, refresh).source

    /** [selectedQuality] is a key offered for this MV. [preferredQuality] may come from another source. */
    suspend fun resolveVideo(
        song: Song,
        preferredQuality: String? = null,
        selectedQuality: String? = null,
    ): VideoSource? {
        val plugin = state.value.plugins.firstOrNull { it.id == song.pluginId && it.enabled } ?: return null
        if (!song.hasMv || !plugin.capabilities.has("mvSource")) return null
        val declared = pluginVideoQualities(plugin.metadata)
        val wanted = preferredQuality?.trim().orEmpty()
        val targetKey = selectedQuality?.takeIf { it.isNotBlank() } ?: when {
            wanted.isNotBlank() && declared.isNotEmpty() -> {
                val wantedRank = videoQualityRank(wanted)
                declared.firstOrNull { it.key.equals(wanted, ignoreCase = true) }?.key
                    ?: declared.lastOrNull { (if (it.height > 0) it.height else videoQualityRank(it.key)) <= wantedRank }?.key
                    ?: declared.firstOrNull()?.key
                    ?: wanted
            }
            wanted.isNotBlank() -> wanted
            else -> declared.lastOrNull()?.key.orEmpty()
        }
        val raw = if (targetKey.isNotBlank()) {
            runCatching {
                client.call(plugin.source, plugin.variables, "getMvSource", JSONArray().put(song.data).put(targetKey), plugin.id)
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                ?: client.call(plugin.source, plugin.variables, "getMvSource", JSONArray().put(song.data), plugin.id)
        } else {
            client.call(plugin.source, plugin.variables, "getMvSource", JSONArray().put(song.data), plugin.id)
        }
        return videoSource(raw, declared, targetKey)
    }

    /** A progress label should read like a name: the installed plugin's, or the file name minus its version. */
    private fun progressLabel(url: String): String =
        state.value.plugins.firstOrNull { it.url == url }?.displayName
            ?: url.substringAfterLast('/').ifBlank { url }.removeSuffix(".js").substringBefore(".plugin.v")

    internal fun subscriptionLabel(url: String): String =
        state.value.subscriptionDescriptions[url]?.takeIf { it.isNotBlank() }
            ?: state.value.plugins.firstOrNull { it.origin == url && it.url == url }?.displayName
            ?: url.substringAfter("://").substringBefore('/').ifBlank { url }

    private suspend fun syncUrls(urls: List<String>, origin: String, onProgress: Progress? = null): SyncResult {
        var ok = 0
        val errors = mutableListOf<String>()
        val replacements = mutableListOf<PluginReplacement>()
        var pendingBytes = 0
        val manifestSet = urls.toSet()
        val completed = AtomicInteger(0)
        // Download and apply in small batches of 4 so a large manifest (up to 200 scripts × 1 MiB)
        // never retains every downloaded script string in memory at once.
        for (batch in urls.chunked(4)) {
            val downloaded = coroutineScope {
                batch.map { url ->
                    async {
                        val existing = state.value.plugins.firstOrNull { it.url == url }
                        val currentSource = existing?.source?.removePrefix("\uFEFF")
                        val candidates = listOfNotNull(
                            url.takeIf { it.isNotBlank() },
                            existing?.updateUrl?.takeIf { it.isNotBlank() && it != url },
                        )
                        val fetched = try {
                            Result.success(downloadWithFallback(candidates, MAX_SCRIPT, url, currentSource))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                        onProgress?.invoke(completed.incrementAndGet(), urls.size, progressLabel(url))
                        url to fetched
                    }
                }.awaitAll()
            }
            for ((url, fetched) in downloaded) {
                try {
                    val (rawSource, metadata) = fetched.getOrThrow()
                    val current = state.value.plugins.firstOrNull { it.url == url }
                    // Skip expensive WebView describe() + disk write when the script is byte-for-byte unchanged.
                    if (current != null && rawSource == current.source.removePrefix("\uFEFF")) {
                        ok++
                        continue
                    }
                    val result = storeSource(rawSource, url, origin, manifestUrls = manifestSet, precomputedMetadata = metadata)
                    if (result.replacements.isEmpty()) ok++
                    else for (replacement in result.replacements) {
                        val size = replacement.incoming.source.toByteArray(Charsets.UTF_8).size
                        if (pendingBytes + size > MAX_PENDING_SCRIPTS) errors += "待确认文件过多，请分批导入"
                        else { pendingBytes += size; replacements += replacement }
                    }
                }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { errors.add("${url.substringAfterLast('/').take(40)}：${e.message}") }
            }
        }
        val message = "更新成功 $ok/${urls.size}" +
            (if (replacements.isEmpty()) "" else "；${replacements.size} 个同名插件待确认") +
            (if (errors.isEmpty()) "" else "；失败：${errors.joinToString("、")}")
        return SyncResult(message, errors.isNotEmpty(), replacements)
    }

    suspend fun setVariables(id: String, variables: JSONObject) = mutex.withLock {
        val state = mutable.value
        val target = state.plugins.firstOrNull { it.id == id } ?: return@withLock
        withContext(Dispatchers.IO) {
            write(state.copy(plugins = state.plugins.map { if (it.id == id) it.copy(variables = variables) else it }))
        }
        clearAccountFeeds(id)
        // Login, logout and reset all change what the plugin may declare; refresh both directions.
        scheduleTierRefresh(target.copy(variables = variables))
    }
    suspend fun setEnabled(id: String, enabled: Boolean) = setEnabled(listOf(id), enabled)
    /* 整组开关写一次文件：逐个 setEnabled 会把 plugins.json 连写二十遍。 */
    suspend fun setEnabled(ids: Collection<String>, enabled: Boolean) = mutex.withLock {
        val state = mutable.value
        val target = ids.toSet()
        withContext(Dispatchers.IO) { write(state.copy(plugins = state.plugins.map { if (it.id in target) it.copy(enabled = enabled) else it })) }
        if (!enabled) target.forEach(::clearAccountFeeds)
    }

    /** Reset this plugin's saved parameters, cookies and resolved URLs, reporting each failed step. */
    suspend fun resetConfiguration(id: String): List<String> {
        val plugin = state.value.plugins.firstOrNull { it.id == id } ?: return listOf("音源不存在")
        clearAccountFeeds(id)
        val failures = mutableListOf<String>()
        /* Clear saved variables BEFORE resetting cookies/sandboxes so concurrent searches cannot
           read the old credentials and spin up a fresh worker with them during the reset window. */
        runCatching { setVariables(id, JSONObject()) }
            .onFailure {
                if (it is CancellationException) throw it
                failures += "配置未清除：${it.message ?: "未知错误"}"
            }
        /* Cookies live in the plugin process, a different store from plugins.json,
           and fail differently. */
        runCatching { client.call("", JSONObject(), "clearCookies", pluginId = plugin.id) }
            .onFailure {
                if (it is CancellationException) throw it
                failures += "登录信息未清除：${it.message ?: "未知错误"}"
            }
        runCatching { mediaCache.clearFor(id) }
            .onFailure {
                if (it is CancellationException) throw it
                failures += "播放地址缓存未清除：${it.message ?: "未知错误"}"
            }
        clearAccountFeeds(id)
        return failures
    }
    suspend fun remove(id: String) = mutex.withLock {
        val state = mutable.value
        val gone = state.plugins.firstOrNull { it.id == id }
        /* Keep the address → id mapping. The library entries stay, and importing the same
           address again gives the source its old id back. */
        val removed = if (gone != null && gone.url.isNotBlank()) state.removed + (gone.url to gone.id) else state.removed
        withContext(Dispatchers.IO) { write(state.copy(plugins = state.plugins.filterNot { it.id == id }, removed = removed)) }
        clearAccountFeeds(id)
    }
    /* Removing a subscription removes what it installed. Leaving those plugins behind would
       present a source that can never be updated again but looks identical to a live one. */
    suspend fun removeSubscription(url: String) = updateMutex.withLock {
        mutex.withLock {
            val state = mutable.value
            val dropped = state.plugins.filter { it.origin == url || (it.origin.isBlank() && it.url == url) }
            val removed = state.removed + dropped.filter { it.url.isNotBlank() }.associate { it.url to it.id }
            withContext(Dispatchers.IO) {
                write(state.copy(
                    subscriptions = state.subscriptions.filterNot { it == url },
                    subscriptionDescriptions = state.subscriptionDescriptions - url,
                    plugins = state.plugins.filterNot { it.origin == url || (it.origin.isBlank() && it.url == url) },
                    removed = removed,
                ))
            }
            dropped.forEach { clearAccountFeeds(it.id) }
        }
    }

    private suspend fun download(url: String, limit: Int): String = withContext(Dispatchers.IO) {
        try {
            val proxyConfig = if (GitHubProxy.isGitHubUrl(url)) GitHubProxyStore.readConfig(context) else GitHubProxyConfig.Direct
            val requestUrl = GitHubProxy.rewriteUrl(url, proxyConfig)
            val client = GitHubProxy.applyToClient(http, proxyConfig)
            client.newCall(Request.Builder().url(requestUrl).header("User-Agent", "PrismTV/1.0").build()).execute().use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                val body = response.body ?: error("空响应")
                require(body.contentLength() <= limit) { "文件过大（上限 ${limit / 1024} KiB）" }
                val bytes = body.byteStream().use { input ->
                    val output = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
                    while (true) { val n = input.read(buffer); if (n < 0) break; require(output.size() + n <= limit) { "文件过大（上限 ${limit / 1024} KiB）" }; output.write(buffer, 0, n) }
                    output.toByteArray()
                }
                bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
            }
        } catch (e: java.net.SocketTimeoutException) {
            throw java.io.IOException("下载超时，请检查电视网络或更换音源地址", e)
        }
    }
    private fun normalizeUrl(url: String): String {
        val parsed = url.trim().toHttpUrl()
        require(parsed.scheme == "http" || parsed.scheme == "https") { "只支持 HTTP(S)" }
        return parsed.toString()
    }
    companion object {
        /* Third-party MusicFree-format sources run 390–620 KiB each (padao's six-pack
           tops out at ~600 KiB), so the script cap is 1 MiB. */
        const val MAX_SCRIPT = 1024 * 1024
        const val MAX_MANIFEST = 384 * 1024
        const val MAX_PENDING_SCRIPTS = 8 * 1024 * 1024
        internal const val CURRENT_METADATA_SCHEMA = 2
        /* Background only: covers queue wait plus loading a ~600 KiB script on an old TV WebView. */
        private const val TIER_REFRESH_BUDGET_MS = 15_000L
        private val TIER_METADATA_KEYS = listOf("supportedQualities", "supportedVideoQualities")
        private val SCHEMA_METADATA_KEYS = listOf(
            "metadataSchema",
            "capabilities",
            "supportedSearchType",
            "recommendTags",
            "recommendSheets",
            "sheetInfo",
            "albumInfo",
            "artistWorks",
            "topLists",
            "topDetail",
            "search",
            "media",
            "lyric",
            "importSheet",
            "importItem",
            "mvSource",
            "hints",
            "hotSearch",
            "accountInfo",
            "userPlaylists",
            "dailyRecommend",
            "personalRadar",
            "loginQr",
            "loginMethods",
        )
    }
}

object AppPlugins {
    @Volatile private var instance: Plugins? = null
    fun get(context: Context): Plugins = instance ?: synchronized(this) {
        instance ?: Plugins(context.applicationContext, PluginClient(context.applicationContext)).also { instance = it }
    }
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<SubscriptionWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("plugin-subscriptions", ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
class SubscriptionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        if (AppPlugins.get(applicationContext).syncAll().failed) Result.retry() else Result.success()
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.retry() }
}

internal data class PluginPage(val number: Int, val response: JSONObject)

/** Called with an execution slot held: skip empty pages within one call budget,
 * retaining the actual page and detail metadata.
 * At the five-page limit, isEnd remains false so the user can continue explicitly. */
internal suspend fun loadPluginPage(
    firstPage: Int,
    itemsKey: String,
    request: suspend (Int) -> JSONObject,
): PluginPage = withTimeoutOrNull(35_000) {
    val merged = JSONObject()
    var page = firstPage
    repeat(5) { attempt ->
        val response = request(page)
        response.keys().forEach { key -> if (!response.isNull(key)) merged.put(key, response.get(key)) }
        val items = response.optJSONArray(itemsKey) ?: JSONArray()
        val isEnd = response.optBoolean("isEnd", true)
        merged.put(itemsKey, items).put("isEnd", isEnd)
        if (items.length() > 0 || isEnd || attempt == 4) return@withTimeoutOrNull PluginPage(page, merged)
        page++
    }
    error("无法读取插件分页")
} ?: error("插件分页加载超时")

/** Immutable execution copies shared by the app and its private plugin process. */
internal object PluginSources {
    private val mutex = Mutex()
    private val hashes = WeakHashMap<String, String>()
    private val active = mutableMapOf<String, Int>()
    private val hashPattern = Regex("[0-9a-f]{64}")
    private const val MAX_BYTES = 16L * 1024 * 1024
    private const val MAX_FILES = 64
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

    private fun directory(context: Context) = File(context.filesDir, "plugin-sources")

    internal fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    suspend fun acquire(context: Context, source: String): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            val known = hashes[source]
            val bytes = if (known == null) source.toByteArray(Charsets.UTF_8).also {
                require(it.size <= Plugins.MAX_SCRIPT) { "插件文件过大" }
            } else null
            val hash = known ?: digest(checkNotNull(bytes))
            val directory = directory(context)
            check(directory.isDirectory || directory.mkdirs()) { "无法保存插件源码" }
            val file = File(directory, "$hash.js")
            var created = false
            if (!file.isFile) {
                val data = bytes ?: source.toByteArray(Charsets.UTF_8)
                require(data.size <= Plugins.MAX_SCRIPT) { "插件文件过大" }
                val atomic = AtomicFile(file)
                val output = atomic.startWrite()
                try { output.write(data); atomic.finishWrite(output) }
                catch (e: Exception) { atomic.failWrite(output); throw e }
                created = true
            }
            hashes[source] = hash
            val now = System.currentTimeMillis()
            if (now - file.lastModified() > 60 * 60 * 1000) file.setLastModified(now)
            active[hash] = (active[hash] ?: 0) + 1
            if (created) runCatching { prune(directory, now) }
            hash
        }
    }

    suspend fun release(hash: String) = withContext(NonCancellable) {
        mutex.withLock {
            val count = active[hash] ?: return@withLock
            if (count <= 1) active.remove(hash) else active[hash] = count - 1
        }
    }

    // Called on the service's IO executor. A hash is never interpreted as an arbitrary path.
    fun read(context: Context, hash: String): String {
        require(hashPattern.matches(hash)) { "插件源码标识无效" }
        val directory = directory(context).canonicalFile
        val file = File(directory, "$hash.js")
        require(file.canonicalFile == file.absoluteFile) { "插件源码路径无效" }
        val bytes = ByteArrayOutputStream()
        AtomicFile(file).openRead().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(bytes.size() + count <= Plugins.MAX_SCRIPT) { "插件文件过大" }
                bytes.write(buffer, 0, count)
            }
        }
        val data = bytes.toByteArray()
        require(digest(data) == hash) { "插件源码校验失败" }
        return data.toString(Charsets.UTF_8)
    }

    private fun prune(directory: File, now: Long) {
        val files = directory.listFiles().orEmpty().filter {
            it.extension == "js" && hashPattern.matches(it.nameWithoutExtension)
        }.sortedBy { it.lastModified() }
        var bytes = files.sumOf { it.length() }
        var count = files.size
        for (file in files) {
            val hash = file.nameWithoutExtension
            if (hash in active) continue
            if (count <= MAX_FILES && bytes <= MAX_BYTES && now - file.lastModified() <= MAX_AGE_MS) continue
            val size = file.length()
            AtomicFile(file).delete()
            if (!file.exists()) {
                count--; bytes -= size
                hashes.entries.removeAll { it.value == hash }
            }
        }
    }
}

internal fun Plugin.requestRevision() = "$id|${source.hashCode()}|$metadata|$variables"

/** Cookies belong to a plugin, not to every script, and are encrypted at rest. */
class PluginCookies(context: Context, private val pluginId: String) : CookieJar {
    private val prefs = context.getSharedPreferences("plugin_cookies", Context.MODE_PRIVATE)
    private var cookies: MutableList<Cookie>? = null
    private var retired = false

    @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (retired) return emptyList()
        val now = System.currentTimeMillis()
        return load().filter { it.expiresAt > now && it.matches(url) }
    }

    @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (retired || cookies.isEmpty()) return
        val all = load()
        for (cookie in cookies) {
            all.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
            if (cookie.expiresAt > System.currentTimeMillis()) all.add(cookie)
        }
        persist(all)
    }

    @Synchronized fun clear() {
        check(prefs.edit().remove(pluginId).commit()) { "无法清除登录状态" }
        cookies = mutableListOf()
    }

    /** Responses from requests started before a reset must not restore the old cookies. */
    @Synchronized fun retire() {
        clear()
        retired = true
    }

    private fun load(): MutableList<Cookie> {
        cookies?.let { return it }
        val encrypted = prefs.getString(pluginId, null)
        val list = if (encrypted == null) mutableListOf() else {
            val bytes = Base64.decode(encrypted, Base64.NO_WRAP)
            require(bytes.size > 12) { "登录状态损坏" }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            val data = JSONArray(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8))
            (0 until data.length()).mapNotNull { index ->
                val item = data.getJSONObject(index)
                val builder = Cookie.Builder().name(item.getString("name")).value(item.getString("value"))
                    .path(item.getString("path")).expiresAt(item.getLong("expires"))
                if (item.getBoolean("hostOnly")) builder.hostOnlyDomain(item.getString("domain"))
                else builder.domain(item.getString("domain"))
                if (item.getBoolean("secure")) builder.secure()
                if (item.getBoolean("httpOnly")) builder.httpOnly()
                builder.build().takeIf { it.expiresAt > System.currentTimeMillis() }
            }.toMutableList()
        }
        return list.also { cookies = it }
    }

    private fun persist(all: List<Cookie>) {
        val data = JSONArray()
        all.forEach { cookie ->
            data.put(JSONObject().put("name", cookie.name).put("value", cookie.value)
                .put("domain", cookie.domain).put("path", cookie.path).put("expires", cookie.expiresAt)
                .put("hostOnly", cookie.hostOnly).put("secure", cookie.secure).put("httpOnly", cookie.httpOnly))
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = Base64.encodeToString(cipher.iv + cipher.doFinal(data.toString().toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        check(prefs.edit().putString(pluginId, encrypted).commit()) { "无法保存登录状态" }
    }

    private fun key(): SecretKey = synchronized(KEY_LOCK) {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return@synchronized it }
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    companion object {
        private const val KEY_ALIAS = "prism.plugin.cookies.v1"
        private val KEY_LOCK = Any()
    }
}
