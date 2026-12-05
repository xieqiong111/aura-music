package tv.prism.fn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Native adapter to PrismAura's paged provider contract. No JavaScript executes in the NAS session. */
internal suspend fun FnMusic.prismCall(method:String,args:JSONArray):Any? = withContext(Dispatchers.IO) {
    val server=activeId ?: return@withContext JSONObject().put("isEnd",true).put("data",JSONArray()).put("musicList",JSONArray())
    val page=args.optInt(1,1).coerceIn(1,100000)
    fun entity(x:JSONObject):JSONObject {
        val id=x.s("guid");return JSONObject().put("id","$server:$id").put("fnGuid",id).put("fnServer",server)
            .put("name",x.s("name")).put("title",x.s("name")).put("platform","飞牛音乐")
            .put("artwork",x.s("coverId").let { if(it.isNotBlank()) FnMusic.link("cover",server,it) else "" })
    }
    fun objects(list:List<JSONObject>)=JSONArray().apply {list.forEach { put(it) }}
    when(method) {
        "search"->{
            val query=args.optString(0).take(512); val kind=when(args.optString(2)) { "album"->"album";"artist"->"artist";"playlist","sheet"->"playlist";else->"track" }
            val d=api(server,"search/$kind",mapOf("q" to query,"page" to page.toString(),"size" to "60"))
            val rows=d.optJSONArray("list").objects()
            val data=if(kind=="track") rows.mapNotNull { fnSong(server,it)?.data } else rows.map(::entity)
            JSONObject().put("data",objects(data)).put("isEnd",if(d.has("total")) page*60>=d.optLong("total") else rows.size<60)
        }
        "getAlbumInfo","getMusicSheetInfo","getPlaylistInfo","getArtistWorks"->{
            val item=args.optJSONObject(0) ?: return@withContext null
            if(item.s("fnServer").isNotBlank() && item.s("fnServer")!=server) return@withContext JSONObject().put("isEnd",true)
            val guid=item.s("fnGuid").ifBlank { item.s("id").substringAfter(':') };require(guid.isNotEmpty())
            val kind=when(method) { "getAlbumInfo"->FnKind.ALBUM_TRACKS;"getArtistWorks"->if(args.optString(2)=="album") FnKind.ALBUM_ARTIST_TRACKS else FnKind.ARTIST_TRACKS;else->FnKind.PLAYLIST_TRACKS }
            val p=browsePage(server,kind,page,"",guid)
            val rows=p.tracks.map { it.data } + p.groups.map { g->JSONObject().put("id","$server:${g.id}").put("fnGuid",g.id).put("fnServer",server).put("title",g.name).put("name",g.name).put("artwork",g.artwork) }
            JSONObject().put(if(method=="getArtistWorks") "data" else "musicList",objects(rows)).put("isEnd",!p.hasMore)
        }
        else->null
    }
}
