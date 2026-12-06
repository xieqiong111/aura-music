package tv.prism.remote

import android.content.Context
import android.os.Bundle
import android.util.Base64
import androidx.media3.session.MediaController
import androidx.media3.session.SessionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tv.prism.audio.signal.AuraCommands
import tv.prism.fn.FnKind
import tv.prism.fn.FnMusic
import tv.prism.library.Song
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Exists only for an owner QR session. One token authorizes a trusted LAN phone, not a NAS login.
 * All output from the private source uses a metadata allow-list; paths, credentials and stream URLs never serialize.
 * Short-lived page handles refer to objects fetched by the TV, not arbitrary IDs provided by a browser.
 */
internal class AuraPhone(
    private val context: Context,
    private val player: () -> MediaController?,
    private val owner: () -> Boolean,
    private val play: (List<Song>) -> Unit,
    private val enqueue: (Song) -> Unit,
) {
    private class Ref(
        val client: String, val server: String, val kind: FnKind, val parent: String,
        val query: String, val page: Int, val songs: List<Song>, val groups: List<Pair<String,FnKind>>,
    )
    private val refs = LinkedHashMap<String,Ref>()
    private fun fail(reason:String) = JSONObject().put("ok",false).put("error",reason).toString()
    private fun ok() = JSONObject().put("ok",true)
    private fun entitled() { check(owner()) }
    private val rootKinds = setOf("TRACKS","ALBUMS","ARTISTS","ALBUM_ARTISTS","FOLDERS","GENRES","PLAYLISTS","FAVORITES","RECENT_ADDED","RECENT_PLAYED","MOST_PLAYED","SEARCH","RANDOM")

    suspend fun execute(client:String, text:String):String {
        if (!owner()) return fail("聚会模式或恢复期间不能管理电视")
        if (text.length > 720_000) return fail("输入过长")
        return try {
            val b = JSONObject(text)
            when(val op=b.getString("op")) {
                "audio" -> audioSnapshot()
                "configure" -> configure(b)
                "fir" -> uploadIr(b)
                "volume" -> {
                    val step=b.getInt("step")
                    require(step == -1 || step == 1)
                    val p=player() ?: return fail("播放服务未连接")
                    val v=(p.volume + step*0.05f).coerceIn(0f,1f)
                    p.volume=v
                    ok().put("volume", (v*100).toInt()).toString()
                }
                "browse","open","page","play","queue","playPage","playAlbum","playPlaylist","favorite","createPlaylist",
                "renamePlaylist","deletePlaylist","addToPlaylist","removeFromPlaylist" -> library(client,op,b)
                else -> fail("未知操作")
            }
        } catch(cancel:CancellationException){throw cancel}
        catch(_:Exception){fail("操作未完成。请检查电视连接、服务器权限、输入或重新刷新列表。")}
    }

    private suspend fun call(config:Boolean, args:Bundle=Bundle()):SessionResult {
        entitled()
        val c=player() ?: error("offline")
        val future=c.sendCustomCommand(if(config) AuraCommands.configure else AuraCommands.snapshot,args)
        return withContext(Dispatchers.IO){ future.get(8,TimeUnit.SECONDS) }
    }
    private suspend fun audioSnapshot():String {
        val r=call(false)
        if(r.resultCode!=SessionResult.RESULT_SUCCESS) return fail("播放服务不支持或已断开")
        val e=r.extras
        // Never return arbitrary Bundle values from a process across the LAN.
        return ok().put("text",e.getString("text").orEmpty().take(8000))
            .put("mode",e.getString("mode").orEmpty().take(16))
            .put("replayMode",e.getString("replayMode").orEmpty().take(16))
            .put("rate",e.getInt("dspRate")).put("volume",((player()?.volume?:0f)*100).toInt())
            .put("routeCapabilities", e.getString("routeCapabilities").orEmpty().take(1000))
            .put("dspFloatActive", e.getBoolean("dspFloatActive"))
            .put("presetApo",e.getString("presetApo").orEmpty().take(20000)).toString()
    }
    private suspend fun configure(b:JSONObject):String {
        val mode=b.getString("mode")
        require(mode in listOf("PURE","DSP","SURROUND"))
        val extras=Bundle().apply {
            putString("mode",mode)
            if(b.has("eq")) {
                require(mode=="DSP"); val s=b.getString("eq"); require(s.length in 2..20000)
                putString(if(s.trimStart().startsWith("{")) "presetJson" else "presetApo", s)
            }
            if(b.has("replayMode")){ require(mode=="DSP"); val s=b.getString("replayMode"); require(s in listOf("OFF","TRACK","ALBUM")); putString("replayMode",s) }
            if(b.optBoolean("disableFir")){require(mode=="DSP");putString("firSha256","")}
        }
        return configResult(extras)
    }
    private suspend fun configResult(extras:Bundle):String {
        val r=call(true,extras)
        return if(r.resultCode==SessionResult.RESULT_SUCCESS) ok().toString()
        else fail("播放服务未接受设置：请检查模式、滤波器或脉冲响应格式")
    }

    private suspend fun uploadIr(b:JSONObject):String {
        require(b.getString("mode")=="DSP")
        val value=b.getString("wav");require(value.length in 60..699052 && value.length%4==0)
        val gain=b.optDouble("gain",0.0);require(gain.isFinite()&&gain in -30.0..12.0)
        val trim=b.optInt("trim",0);require(trim in 0..65536)
        val file = withContext(Dispatchers.IO) {
            val bytes=Base64.decode(value,Base64.NO_WRAP)
            require(bytes.size in 44..524288 && String(bytes,0,4,Charsets.US_ASCII)=="RIFF" && String(bytes,8,4,Charsets.US_ASCII)=="WAVE")
            // Full format validation, not a filename or a four-byte magic check.
            tv.prism.audio.dsp.WavImpulse.read(bytes)
            val name=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
            synchronized(irLock) {
                val dir=File(context.filesDir,"aura-ir")
                check(dir.isDirectory || dir.mkdirs())
                val out=File(dir,"$name.wav")
                if(!out.exists()) {
                    val files=dir.listFiles() ?: error("unreadable")
                    require(files.size<32 && files.sumOf{it.length()}+bytes.size<=8L*1024*1024)
                    val tmp=File.createTempFile("upload-",".tmp",dir)
                    try {tmp.outputStream().use{it.write(bytes);it.fd.sync()};check(tmp.renameTo(out))} finally {tmp.delete()}
                }
            }
            name
        }
        entitled()
        return configResult(Bundle().apply{putString("mode","DSP");putString("firSha256",file);putDouble("firGainDb",gain);putInt("firTrimFrames",trim)})
    }

    private suspend fun library(client:String,op:String,b:JSONObject):String {
        val api=FnMusic.get(context)
        val server=api.activeId?:return fail("先在电视上登录飞牛音乐")
        fun stillCurrent(){ entitled();check(api.activeId==server) }
        fun ref(key:String="ref"):Ref {
            val r=refs[b.getString(key)] ?: error("expired")
            require(r.server==server && r.client==client); return r
        }
        if(op in listOf("browse","open","page")){
            var parent=""
            var query=""
            var page=1
            val kind=when(op) {
                "browse" -> {
                    val type=b.getString("kind");require(type in rootKinds)
                    query=b.optString("query").trim();require(query.length<=128 && (type!="SEARCH"||query.isNotBlank()))
                    FnKind.valueOf(type)
                }
                "open" -> ref().groups[b.getInt("index")].let{parent=it.first;it.second}
                else -> ref().let{ val step=b.getInt("step");require(step in -1..1);page=it.page+step;require(page in 1..10000);query=it.query;parent=it.parent;it.kind }
            }
            val forceRefresh = b.optBoolean("refresh", false)
            val pageData=api.browse(kind,page,query,parent,forceRefresh)
            stillCurrent()
            val songs=pageData.tracks.take(200);val groups=pageData.groups.take(200)
            val key=UUID.randomUUID().toString()
            refs[key]=Ref(client,server,kind,parent,query,page,songs,groups.map{it.id to it.next})
            while(refs.size>24) refs.entries.iterator().let{it.next();it.remove()}
            return ok().put("ref",key).put("kind",kind.name).put("page",page).put("more",pageData.hasMore)
                .put("groups",JSONArray(groups.map{it.name.take(240)}))
                .put("songs",JSONArray(songs.map{JSONObject().put("title",it.title.take(240)).put("artist",it.artist.take(180)).put("album",it.album.take(180)).put("fav",api.isFavorite(it))})).toString()
        }
        if(op=="createPlaylist"){val name=b.getString("name").trim();require(name.length in 1..128);api.createPlaylist(name);return ok().toString()}
        val r=ref()
        when(op){
            "play" -> play(listOf(r.songs[b.getInt("index")]))
            "queue" -> enqueue(r.songs[b.getInt("index")])
            "playPage" -> {require(r.songs.isNotEmpty());play(r.songs)}
            "playAlbum","playPlaylist" -> {
                require(r.kind in setOf(FnKind.ALBUM_TRACKS, FnKind.PLAYLIST_TRACKS, FnKind.ARTIST_TRACKS, FnKind.GENRE_TRACKS))
                val songs = api.collectAllTracks(r.kind, r.parent, r.query)
                stillCurrent()
                require(songs.isNotEmpty());play(songs)
            }
            "favorite" -> {
                val enabled = b.getBoolean("enabled")
                api.favorite(r.songs[b.getInt("index")], enabled)
                return ok().put("fav", enabled).toString()
            }
            "renamePlaylist","deletePlaylist" -> {
                require(r.kind==FnKind.PLAYLISTS);val (id,next)=r.groups[b.getInt("index")];require(next==FnKind.PLAYLIST_TRACKS)
                if(op=="renamePlaylist"){val name=b.getString("name").trim();require(name.length in 1..128);api.renamePlaylist(id,name)}
                else {require(b.optBoolean("confirm"));api.deletePlaylist(id)}
            }
            "addToPlaylist" -> {
                val p=ref("playlistRef");require(p.kind==FnKind.PLAYLISTS)
                val (id,next)=p.groups[b.getInt("playlistIndex")];require(next==FnKind.PLAYLIST_TRACKS);api.playlistTrack(id,r.songs[b.getInt("index")],true)
            }
            "removeFromPlaylist" -> {require(r.kind==FnKind.PLAYLIST_TRACKS && b.optBoolean("confirm"));api.playlistTrack(r.parent,r.songs[b.getInt("index")],false)}
        }
        return ok().toString()
    }

    private companion object { val irLock=Any() }
}
