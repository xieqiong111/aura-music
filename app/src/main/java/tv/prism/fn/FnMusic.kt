package tv.prism.fn

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import tv.prism.library.Song
import tv.prism.sources.Plugin
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class FnServer(val id:String,val label:String,val address:String)
enum class FnKind { TRACKS, ALBUMS, ARTISTS, ALBUM_ARTISTS, PLAYLISTS, FOLDERS, GENRES, FAVORITES, RECENT_ADDED, RECENT_PLAYED, MOST_PLAYED, SEARCH, RANDOM, ALBUM_TRACKS, ARTIST_TRACKS, PLAYLIST_TRACKS, FOLDER_CONTENT, GENRE_TRACKS, ALBUM_ARTIST_TRACKS }
data class FnGroup(val id:String,val name:String,val next:FnKind,val artwork:String="")
data class FnPage(val tracks:List<Song> = emptyList(), val groups:List<FnGroup> = emptyList(),val hasMore:Boolean=false)

class FnMusic private constructor(context:Context) {
    private val app=context.applicationContext
    private val vault=FnVault(app)
    init { Thread({runCatching {
            val limits=vault.access { root-> root.keys().asSequence().mapNotNull { key-> root.optJSONObject(key)?.let {key to it.optInt("cacheMiB",0)} }.toMap() }
            FnCaches.cleanOrphans(app,limits)
        }}, "aura-fn-cache-sweep").start() }
    fun cacheLimitMiB(serverId:String):Int = vault.access { it.optJSONObject(serverId)?.optInt("cacheMiB",0) ?: 0 }
    fun setCacheLimitMiB(serverId:String,value:Int) {
        require(value in listOf(0,64,256,512));vault.access(true) {it.getJSONObject(serverId).put("cacheMiB",value)}
        if(value==0) Thread({runCatching {FnCaches.purge(app,serverId)}},"aura-fn-cache-purge").start()
    }
    private val wire=FnWire()
    private val sessions=ConcurrentHashMap<String,Any>()
    private fun snapshot(id:String):JSONObject=vault.access { it.optJSONObject(id) ?: throw IOException("服务器已移除") }
    val activeId:String? get()=vault.access { it.optString("active").ifEmpty { null } }
    fun servers():List<FnServer> = vault.access { s->s.keys().asSequence().mapNotNull { id->s.optJSONObject(id)?.let { FnServer(id,it.getString("label"),it.getString("input")) } }.sortedBy { it.label }.toList() }
    fun select(id:String) { vault.access(true) { require(it.has(id) && it.optJSONObject(id)!=null); it.put("active",id) } }
    fun remove(id:String) { vault.access(true) { it.remove(id); if(it.optString("active")==id) { it.remove("active"); it.keys().asSequence().firstOrNull { k->it.optJSONObject(k)!=null }?.let { next->it.put("active",next) } } }; sessions.remove(id);Thread({runCatching {FnCaches.purge(app,id)}},"aura-fn-cache-remove").start() }
    private fun login(s:JSONObject) {
        val data=JSONObject().put("username",s.getString("username")).put("password",s.getString("digest")).put("deviceId",s.getString("device"))
        val url=wire.api(s.getString("base").toHttpUrl(),"user/password-login")
        val response=wire.json(wire.request(url,data,relay=s.optBoolean("relay")))
        val token=response.optString("userToken")
        if(token.isBlank() || token.length>65536) throw IOException("登录未返回有效会话")
        s.put("token",token)
    }
    suspend fun connect(label:String,address:String,username:String,password:String,allowPrivateHttp:Boolean=false):FnServer = withContext(Dispatchers.IO) {
        require(username.trim().isNotEmpty() && username.length<=512 && password.isNotEmpty() && password.length<=4096)
        val input=wire.input(address,allowPrivateHttp)
        val (base,mode)=wire.endpoint(input)
        val id=UUID.randomUUID().toString()
        val saved=JSONObject().put("label",label.trim().take(100).ifEmpty { input.host }).put("input",input.toString())
            .put("username",username.trim()).put("digest",password.sha256()).put("device",UUID.randomUUID().toString().replace("-",""))
            .put("base",base.toString()).put("relay",mode)
        login(saved)
        wire.json(wire.request(wire.api(base,"user/me"),token=saved.getString("token"),relay=mode))
        vault.access(true) { it.put(id,saved).put("active",id) }
        FnServer(id,saved.getString("label"),input.toString())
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
        return try { once() } catch(e:FnUnauthorized) { s=recover(id,s.getString("token")); if(body!=null) throw IOException("会话已恢复；为防重复操作，请手动重试"); once() }
    }
    internal fun openResource(id:String,item:String,cover:Boolean,range:String?=null):Response {
        require(item.isNotBlank() && item.length<=2048); var s=snapshot(id)
        val path=if(cover) "static/cover" else "track/stream"
        val p=if(cover) mapOf("coverId" to item,"size" to "512") else mapOf("guid" to item)
        fun once():Response {
            val base=s.getString("base").toHttpUrl();val token=s.getString("token");val relay=s.optBoolean("relay")
            val request=wire.request(wire.api(base,path,p),token=token,relay=relay,range=range)
            return if(cover) wire.raw(request) else wire.media(request,base,token,relay,range)
        }
        val r=once()
        if(r.code!=401) return r
        r.close(); s=recover(id,s.getString("token")); return once()
    }
    suspend fun browse(kind:FnKind,page:Int=1,query:String="",parent:String=""):FnPage = withContext(Dispatchers.IO) {
        val id=activeId ?: throw IOException("请先连接飞牛音乐"); require(page in 1..100000 && query.length<=512 && parent.length<=4096)
        browsePage(id,kind,page,query,parent)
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
    // Parent calls on source resolution, not for every browse row. Optional metadata cannot block playback on failure.
    internal suspend fun prepare(song:Song):JSONObject {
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
        return mediaSource(song)
    }
    suspend fun favorite(song:Song,enabled:Boolean):Unit = withContext(Dispatchers.IO) {
        val (id,guid)=origin(song); api(id,if(enabled) "favorite-track/create" else "favorite-track/delete",body=JSONObject().put("trackGUID",guid)); Unit
    }
    suspend fun createPlaylist(name:String) = playlistEdit("create",name=name)
    suspend fun renamePlaylist(id:String,name:String) = playlistEdit("edit",id,name)
    suspend fun deletePlaylist(id:String) = playlistEdit("delete",id)
    private suspend fun playlistEdit(action:String,playlist:String="",name:String=""):Unit = withContext(Dispatchers.IO) {
        val server=activeId ?: throw IOException("未连接"); val body=JSONObject()
        if(action!="create") { require(playlist.isNotBlank()); body.put("guid",playlist) }
        if(action!="delete") { require(name.trim().isNotEmpty() && name.length<=255); body.put("name",name.trim()) }
        api(server,"playlist/$action",body=body); Unit
    }
    suspend fun playlistTrack(id:String,song:Song,add:Boolean):Unit = withContext(Dispatchers.IO) {
        val (server,guid)=origin(song); require(id.isNotBlank() && server==activeId) { "歌曲与歌单服务器不同" }
        api(server,if(add) "playlist/add-track" else "playlist/remove-track",body=JSONObject().put("guid",id).put("trackGUIDs",JSONArray().put(guid))); Unit
    }
    suspend fun reportPlayed(song:Song):Unit=withContext(Dispatchers.IO) {
        val (id,guid)=origin(song)
        val event=JSONObject().put("eventType","track_play").put("occurredAt",System.currentTimeMillis()).put("payload",JSONObject().put("trackGUID",guid))
        api(id,"event/report",body=JSONObject().put("events",JSONArray().put(event))); Unit
    }
    companion object {
        const val ID="aura-fnmusic"
        internal const val HOST="aura-fnmusic.invalid"
        @Volatile private var instance:FnMusic?=null
        fun get(context:Context):FnMusic=instance ?: synchronized(this) { instance ?: FnMusic(context).also { instance=it } }
        val plugin:Plugin get()=Plugin(ID,"","",JSONObject().put("platform","飞牛音乐").put("name","飞牛音乐").put("version","1.0.0").put("media",true).put("lyric",true).put("metadataSchema",999).put("search",true).put("albumInfo",true).put("artistWorks",true).put("sheetInfo",true).put("supportedSearchType",JSONArray(listOf("music","album","artist","playlist"))),JSONObject())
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
