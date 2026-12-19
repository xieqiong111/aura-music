package tv.prism.fn

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import tv.prism.library.Song
import tv.prism.sources.Plugin
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class FnServer(val id:String,val label:String,val address:String,val username:String="")
enum class FnKind { TRACKS, ALBUMS, ARTISTS, ALBUM_ARTISTS, PLAYLISTS, FOLDERS, GENRES, FAVORITES, RECENT_ADDED, RECENT_PLAYED, MOST_PLAYED, SEARCH, RANDOM, ALBUM_TRACKS, ARTIST_TRACKS, PLAYLIST_TRACKS, FOLDER_CONTENT, GENRE_TRACKS, ALBUM_ARTIST_TRACKS }
data class FnGroup(val id:String,val name:String,val next:FnKind,val artwork:String="")
data class FnPage(val tracks:List<Song> = emptyList(), val groups:List<FnGroup> = emptyList(),val hasMore:Boolean=false)

class FnMusic private constructor(
    private val vault: FnProfileStore,
    private val wire: FnWire = FnWire(),
    private val metadataCache: FnMetadataCache = FnMetadataCache(),
    private val onPurgeCache: (String) -> Unit = {},
    private val onCleanOrphans: ((Map<String, Int>) -> Unit)? = null
) {
    internal constructor(
        store: FnProfileStore,
        wire: FnWire = FnWire(),
        metadataCache: FnMetadataCache = FnMetadataCache(),
        onPurgeCache: (String) -> Unit = {}
    ) : this(store, wire, metadataCache, onPurgeCache, null)

    init {
        val cleaner = onCleanOrphans
        if (cleaner != null) {
            Thread({
                runCatching {
                    val limits = vault.access { root ->
                        root.keys().asSequence().mapNotNull { key ->
                            root.optJSONObject(key)?.let { key to it.optInt("cacheMiB", 0) }
                        }.toMap()
                    }
                    cleaner(limits)
                }
            }, "aura-fn-cache-sweep").start()
        }
    }
    fun cacheLimitMiB(serverId:String):Int = vault.access { it.optJSONObject(serverId)?.optInt("cacheMiB",0) ?: 0 }
    fun setCacheLimitMiB(serverId:String,value:Int) {
        require(value in listOf(0,64,256,512));vault.access(true) {it.getJSONObject(serverId).put("cacheMiB",value)}
        if(value==0) Thread({onPurgeCache(serverId)},"aura-fn-cache-purge").start()
    }
    private val sessions=ConcurrentHashMap<String,Any>()
    private val favoriteOverrides=ConcurrentHashMap<String,Boolean>()
    private val _mutationVersion=MutableStateFlow(0L)
    val mutationVersion:StateFlow<Long> = _mutationVersion.asStateFlow()
    private fun bumpMutation() { _mutationVersion.value = _mutationVersion.value + 1L }
    private fun snapshot(id:String):JSONObject=vault.access { it.optJSONObject(id) ?: throw IOException("服务器已移除") }
    val activeId:String? get()=vault.access { it.optString("active").ifEmpty { null } }
    fun servers():List<FnServer> = vault.access { s->s.keys().asSequence().mapNotNull { id->s.optJSONObject(id)?.let { FnServer(id,it.getString("label"),it.getString("input"),it.optString("username")) } }.sortedBy { it.label }.toList() }
    fun select(id:String) { vault.access(true) { require(it.has(id) && it.optJSONObject(id)!=null); it.put("active",id) }; bumpMutation() }
    fun remove(id:String) {
        vault.access(true) {
            it.remove(id)
            if(it.optString("active")==id) {
                it.remove("active")
                it.keys().asSequence().firstOrNull { k->it.optJSONObject(k)!=null }?.let { next->it.put("active",next) }
            }
        }
        sessions.remove(id)
        metadataCache.invalidateServer(id)
        bumpMutation()
        Thread({onPurgeCache(id)},"aura-fn-cache-remove").start()
    }
    private fun login(s:JSONObject) {
        val data=JSONObject().put("username",s.getString("username")).put("password",s.getString("digest")).put("deviceId",s.getString("device"))
        val url=wire.api(s.getString("base").toHttpUrl(),"user/password-login")
        val response=wire.json(wire.request(url,data,relay=s.optBoolean("relay")))
        val token=response.optString("userToken")
        if(token.isBlank() || token.length>65536) throw IOException("登录未返回有效会话")
        s.put("token",token)
    }
    internal class Connection(val input: HttpUrl, val base: HttpUrl, val relay: Boolean)

    private fun resolve(input: HttpUrl): Connection {
        val (base, relay) = wire.endpoint(input)
        return Connection(input, base, relay)
    }

    internal suspend fun discover(address: String, allowPrivateHttp: Boolean): Connection =
        withContext(Dispatchers.IO) {
            val connection = resolve(wire.input(address, allowPrivateHttp))
            // FN Connect activation has already verified the music page.
            if (connection.input.host != "fnos.net") wire.probe(connection.base)
            connection
        }

    suspend fun connect(
        label: String, address: String, username: String, password: String, allowPrivateHttp: Boolean = false
    ): FnServer = withContext(Dispatchers.IO) {
        saveConnection(resolve(wire.input(address, allowPrivateHttp)), null, label, username, password)
    }

    suspend fun updateServer(
        id: String, label: String, address: String, username: String,
        password: String? = null, allowPrivateHttp: Boolean = false
    ): FnServer = withContext(Dispatchers.IO) {
        saveConnection(resolve(wire.input(address, allowPrivateHttp)), id, label, username, password)
    }

    // Use the exact route shown to the user. Never forward an old digest to a different destination.
    internal suspend fun saveConnection(
        connection: Connection, editId: String?, label: String, username: String, password: String?
    ): FnServer = withContext(Dispatchers.IO) {
        require(username.isNotBlank() && username.length <= 512 && password.orEmpty().length <= 4096) {
            "请检查飞牛音乐账号和密码的长度"
        }
        val existing = editId?.let(::snapshot)
        val input = connection.input
        val digest = if (!password.isNullOrEmpty()) password.sha256() else {
            require(existing != null && FnAddress.canReuse(existing.getString("input"), input)) {
                "更换服务器后请重新输入密码"
            }
            existing.getString("digest")
        }
        val id = editId ?: UUID.randomUUID().toString()
        val saved = JSONObject()
            .put("label", label.trim().take(100).ifEmpty { FnAddress.name(input) })
            .put("input", input.toString()).put("username", username.trim()).put("digest", digest)
            .put("device", existing?.optString("device").orEmpty().ifBlank { UUID.randomUUID().toString().replace("-", "") })
            .put("base", connection.base.toString()).put("relay", connection.relay)
            .put("cacheMiB", existing?.optInt("cacheMiB", 0) ?: 0)
        login(saved)
        wire.json(wire.request(wire.api(connection.base, "user/me"), token = saved.getString("token"), relay = connection.relay))
        vault.access(true) { all ->
            if (editId != null && all.optJSONObject(id) == null) throw IOException("服务器已移除")
            all.put(id, saved)
            if (editId == null) all.put("active", id)
        }
        metadataCache.invalidateServer(id)
        bumpMutation()
        FnServer(id, saved.getString("label"), input.toString(), saved.getString("username"))
    }
    // Rotate by authenticated re-login (no documented refresh-token endpoint). Never replay a mutation.
    private fun recover(id:String,old:String):JSONObject = synchronized(sessions.getOrPut(id){Any()}) {
        val s=snapshot(id)
        if(s.optString("token")==old) {
            val input=s.getString("input").toHttpUrl()
            val (base,relay)=wire.endpoint(input)
            s.put("base",base.toString()).put("relay",relay); login(s)
            vault.access(true) { all -> if(all.optJSONObject(id)==null) throw IOException("服务器已移除"); all.put(id,s) }
        }; s
    }
    internal fun api(id:String,path:String,p:Map<String,String> = emptyMap(),body:JSONObject?=null):JSONObject {
        var s=snapshot(id)
        fun once()=wire.json(wire.request(wire.api(s.getString("base").toHttpUrl(),path,p),body,s.getString("token"),s.optBoolean("relay")))
        fun readOnce()=wire.readWithRetry { once() }
        return try {
            if (body == null) readOnce() else once()
        } catch(e:FnUnauthorized) {
            s=recover(id,s.getString("token"))
            if(body!=null) throw IOException("会话已恢复；为防重复操作，请手动重试")
            readOnce()
        } catch (e: IOException) {
            if (body == null && wire.isTransientFailure(e) && s.getString("input").toHttpUrl().host == "fnos.net") {
                s = recover(id, s.getString("token"))
                readOnce()
            } else {
                throw e
            }
        }
    }
    internal fun openResource(id:String,item:String,cover:Boolean,range:String?=null,largeCover:Boolean=false):Response {
        require(item.isNotBlank() && item.length<=2048); var s=snapshot(id)
        val path=if(cover) "static/cover" else "track/stream"
        val p=if(cover) mapOf("coverId" to item, "size" to if (largeCover) "1024" else "512") else mapOf("guid" to item)
        fun once():Response {
            val base=s.getString("base").toHttpUrl();val token=s.getString("token");val relay=s.optBoolean("relay")
            val request=wire.request(wire.api(base,path,p),token=token,relay=relay,range=range)
            return if(cover) wire.raw(request) else wire.media(request,base,token,relay,range)
        }
        val r = try {
            once()
        } catch (e: IOException) {
            if (s.getString("input").toHttpUrl().host == "fnos.net") {
                s = recover(id, s.getString("token"))
                return once()
            }
            throw e
        }
        if(r.code != 401 && r.code !in setOf(502, 503, 504)) return r
        r.close(); s=recover(id,s.getString("token")); return once()
    }
    suspend fun roamBatch(count: Int = 12, excludeKeys: Set<String> = emptySet()): List<Song> = withContext(Dispatchers.IO) {
        val id = activeId ?: throw IOException("请先连接飞牛音乐")
        val tracks = roamBatchSync(id, count.coerceIn(2, 30), excludeKeys)
        tracks.forEach { song ->
            favoriteOverrides[favoriteKey(song)]?.let { song.data.put("fnFavorite", it) }
        }
        tracks
    }
    suspend fun browse(kind:FnKind,page:Int=1,query:String="",parent:String="",forceRefresh:Boolean=false):FnPage = withContext(Dispatchers.IO) {
        val id=activeId ?: throw IOException("请先连接飞牛音乐"); require(page in 1..100000 && query.length<=512 && parent.length<=4096)
        val result = if (!forceRefresh) {
            metadataCache.get(id, kind, page, query, parent) ?: browsePage(id, kind, page, query, parent).also {
                metadataCache.put(id, kind, page, query, parent, it)
            }
        } else {
            browsePage(id, kind, page, query, parent).also {
                metadataCache.put(id, kind, page, query, parent, it)
            }
        }
        applyFavoriteOverrides(result)
    }
    private fun applyFavoriteOverrides(page: FnPage): FnPage {
        page.tracks.forEach { song ->
            val key = favoriteKey(song)
            favoriteOverrides[key]?.let { song.data.put("fnFavorite", it) }
        }
        return page
    }
    private fun favoriteKey(song: Song): String = "${song.data.s("fnServer")}:${song.data.s("fnGuid")}"
    fun isFavorite(song: Song): Boolean {
        val key = favoriteKey(song)
        return favoriteOverrides[key] ?: song.data.optBoolean("fnFavorite")
    }
    fun clearCatalogCache(serverId: String? = activeId) {
        if (serverId.isNullOrBlank()) metadataCache.clearAll() else metadataCache.invalidateServer(serverId)
        bumpMutation()
    }
    fun metadataCacheEntries(serverId: String? = activeId): Int = metadataCache.entryCount(serverId)
    suspend fun collectAllTracks(
        kind: FnKind,
        parent: String = "",
        query: String = "",
        forceRefresh: Boolean = false,
        onProgress: ((loadedPages: Int, loadedTracks: Int) -> Unit)? = null
    ): List<Song> = withContext(Dispatchers.IO) {
        require(kind in COLLECTABLE_TRACK_KINDS) { "此分类不支持整批收集曲目" }
        val collected = linkedMapOf<String, Song>()
        var page = 1
        while (page <= MAX_COLLECT_PAGES) {
            val pageResult = browse(kind, page, query, parent, forceRefresh)
            if (pageResult.tracks.isEmpty() && pageResult.hasMore) {
                throw IOException("分页数据异常：更多页标志为真但本页无曲目")
            }
            for (song in pageResult.tracks) {
                collected[song.key] = song
                if (collected.size > MAX_COLLECT_TRACKS) {
                    throw IOException("曲目总数超过 $MAX_COLLECT_TRACKS 首上限，请分页浏览")
                }
            }
            onProgress?.invoke(page, collected.size)
            if (!pageResult.hasMore) return@withContext collected.values.toList()
            page++
        }
        throw IOException("曲目总数超过 $MAX_COLLECT_PAGES 页上限，请分页浏览")
    }
    internal suspend fun lyricParts(song:Song):FnLyric? = withContext(Dispatchers.IO) {
        val (id,guid)=origin(song)
        val d=api(id,"lyric/list",mapOf("trackGUID" to guid)); val all=d.optJSONArray("list").objects()
        val chosen=all.firstOrNull { it.s("guid")==d.s("preferred") && it.s("content").isNotBlank() } ?: all.firstOrNull { it.s("content").isNotBlank() }
        chosen?.let {
            val offset=it.optLong("offset").coerceIn(-3600000,3600000)
            fun shift(txt:String):String {
                if(offset==0L || txt.isBlank() || txt.trimStart().startsWith("<")) return txt
                val tag=Regex("\\[offset:([+-]?\\d+)]",RegexOption.IGNORE_CASE)
                val old=tag.find(txt)?.groupValues?.get(1)?.toLongOrNull()?.coerceIn(-3600000,3600000) ?:0L
                return "[offset:${old+offset}]\n"+tag.replace(txt,"")
            }
            FnLyric(shift(it.s("content")),shift(it.s("translation").ifBlank { it.s("translationContent") }),shift(it.s("romanization")))
        }
    }
    suspend fun lyrics(song:Song):String?=lyricParts(song)?.text
    // Catalog details are optional. Only query them after the current stream is ready.
    internal suspend fun enrichSourceSpec(song:Song) {
        val (server,guid)=origin(song)
        if((song.data.optJSONObject("fnSource")?.length() ?: 0)==0 && !song.data.optBoolean("fnSpecChecked")) {
            val meta=try {withContext(Dispatchers.IO){api(server,"track/metadata",mapOf("guid" to guid))}} catch(e:kotlinx.coroutines.CancellationException){throw e} catch(_:IOException){null}
            val spec=meta?.optJSONObject("audioSpec") ?: meta?.optJSONObject("track")?.optJSONObject("audioSpec")
            if(spec!=null) {
                val src=JSONObject()
                for(k in listOf("format","codec","size","sampleRate","bitDepth","channel","bitrate")) if(!spec.isNull(k))src.put(k,spec.opt(k))
                song.data.put("fnSource",src)
            }
            song.data.put("fnSpecChecked",true)
        }
    }
    suspend fun favorite(song:Song,enabled:Boolean):Unit = withContext(Dispatchers.IO) {
        val (id,guid)=origin(song); api(id,if(enabled) "favorite-track/create" else "favorite-track/delete",body=JSONObject().put("trackGUID",guid))
        favoriteOverrides["$id:$guid"] = enabled
        song.data.put("fnFavorite", enabled)
        metadataCache.invalidateKinds(id, FnKind.FAVORITES)
        bumpMutation()
        Unit
    }
    suspend fun createPlaylist(name:String) = playlistEdit("create",name=name)
    suspend fun renamePlaylist(id:String,name:String) = playlistEdit("edit",id,name)
    suspend fun deletePlaylist(id:String) = playlistEdit("delete",id)
    private suspend fun playlistEdit(action:String,playlist:String="",name:String=""):Unit = withContext(Dispatchers.IO) {
        val server=activeId ?: throw IOException("未连接"); val body=JSONObject()
        if(action!="create") { require(playlist.isNotBlank()); body.put("guid",playlist) }
        if(action!="delete") { require(name.trim().isNotEmpty() && name.length<=255); body.put("name",name.trim()) }
        api(server,"playlist/$action",body=body)
        metadataCache.invalidateKinds(server, FnKind.PLAYLISTS, FnKind.PLAYLIST_TRACKS)
        bumpMutation()
        Unit
    }
    suspend fun playlistTrack(id:String,song:Song,add:Boolean):Unit = withContext(Dispatchers.IO) {
        val (server,guid)=origin(song); require(id.isNotBlank() && server==activeId) { "歌曲与歌单服务器不同" }
        api(server,if(add) "playlist/add-track" else "playlist/remove-track",body=JSONObject().put("guid",id).put("trackGUIDs",JSONArray().put(guid)))
        metadataCache.invalidateKinds(server, FnKind.PLAYLIST_TRACKS)
        bumpMutation()
        Unit
    }
    suspend fun reportPlayed(song:Song):Unit=withContext(Dispatchers.IO) {
        val (id,guid)=origin(song)
        val event=JSONObject().put("eventType","track_play").put("occurredAt",System.currentTimeMillis()).put("payload",JSONObject().put("trackGUID",guid))
        api(id,"event/report",body=JSONObject().put("events",JSONArray().put(event)))
        metadataCache.invalidateKinds(id, FnKind.RECENT_PLAYED, FnKind.MOST_PLAYED)
        Unit
    }
    companion object {
        const val ID="aura-fnmusic"
        internal const val HOST="aura-fnmusic.invalid"
        const val MAX_COLLECT_PAGES = 50
        const val MAX_COLLECT_TRACKS = 3000
        private val COLLECTABLE_TRACK_KINDS = setOf(
            FnKind.TRACKS,
            FnKind.RECENT_ADDED,
            FnKind.FAVORITES,
            FnKind.RECENT_PLAYED,
            FnKind.MOST_PLAYED,
            FnKind.PLAYLIST_TRACKS,
            FnKind.ARTIST_TRACKS,
            FnKind.ALBUM_TRACKS,
            FnKind.GENRE_TRACKS
        )
        @Volatile private var instance:FnMusic?=null
        fun get(context:Context):FnMusic=instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { app ->
                FnMusic(
                    vault = FnVault(app),
                    onPurgeCache = { id -> runCatching { FnCaches.purge(app, id) } },
                    onCleanOrphans = { limits -> runCatching { FnCaches.cleanOrphans(app, limits) } }
                )
            }.also { instance = it }
        }
        val plugin:Plugin get()=Plugin(ID,"","",JSONObject().put("platform","飞牛音乐").put("name","飞牛音乐").put("version","1.0.0").put("media",true).put("lyric",true).put("metadataSchema",999).put("search",true).put("albumInfo",true).put("artistWorks",true).put("sheetInfo",true).put("supportedSearchType",JSONArray(listOf("music","album","artist","playlist"))),JSONObject())
        // A distinct Coil URL keeps a thumbnail from satisfying a large sleeve request.
        internal fun largeCoverUrl(url: String): String? {
            if (!url.startsWith("https://$HOST/cover/") || '?' in url || '#' in url) return null
            return "$url?size=1024"
        }
        internal fun link(type:String,id:String,guid:String):String = "https://$HOST/".toHttpUrl().newBuilder().addPathSegment(type).addPathSegment(id).addPathSegment(guid).build().toString()
        internal fun origin(song:Song):Pair<String,String> {
            val s=song.data; require(song.pluginId==ID && s.s("fnServer").isNotEmpty() && s.s("fnGuid").isNotEmpty())
            return s.s("fnServer") to s.s("fnGuid")
        }
        fun mediaSource(song:Song):JSONObject { val (id,guid)=origin(song); return JSONObject().put("url",link("audio",id,guid)).put("maxAge",0) }
    }
}
internal data class FnLyric(val text:String,val translation:String,val romanization:String)
internal fun JSONObject.s(key:String):String = (opt(key) as? String).orEmpty()
internal fun JSONArray?.objects():List<JSONObject> = if(this==null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
