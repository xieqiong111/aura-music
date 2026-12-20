package tv.prism.fn

import org.json.JSONObject
import tv.prism.library.Song
import java.io.IOException

private const val SIZE=60
internal fun fnSong(server:String,row:JSONObject):Song? {
    val item=row.optJSONObject("track") ?: row
    val guid=item.s("guid").ifEmpty { return null }
    if(item.optBoolean("isAdminDeleted") || item.optInt("accessStatus", 0) != 0) return null
    val spec=item.optJSONObject("audioSpec") ?: JSONObject()
    val album=item.optJSONObject("album") ?: JSONObject()
    val artists=item.optJSONArray("artists").objects()
    val cover=item.s("coverId").ifEmpty { album.s("coverId") }
    val data=JSONObject().put("id","$server:$guid").put("fnServer",server).put("fnGuid",guid).put("platform","飞牛音乐")
        .put("title",item.s("title")).put("artist",artists.joinToString(" / ") { it.s("name") })
        .put("artistId",artists.firstOrNull()?.s("guid").orEmpty()).put("album",album.s("name")).put("albumId",album.s("guid"))
        .put("duration",item.optDouble("duration",spec.optDouble("duration",0.0)).let { if(it.isFinite()) it/1000.0 else 0.0 })
        .put("artwork",if(cover.isBlank()) "" else FnMusic.link("cover",server,cover))
        .put("fnFavorite",item.optBoolean("isFavorite"))
    for(k in listOf("trackNo","discNo","year")) if(!item.isNull(k)) data.put(k,item.get(k))
    val playCount = listOf("playCount", "play_count", "playTimes", "play_times", "count", "playedCount")
        .firstNotNullOfOrNull { key ->
            val fromRow = if (!row.isNull(key)) row.optInt(key, -1) else -1
            if (fromRow >= 0) fromRow else if (!item.isNull(key)) item.optInt(key, -1).takeIf { it >= 0 } else null
        }
    if (playCount != null) data.put("playCount", playCount)
    val known=JSONObject()
    for(k in listOf("format","codec","size","sampleRate","bitDepth","channel","bitrate")) if(!spec.isNull(k)) known.put(k,spec.opt(k))
    data.put("fnSource",known)
    return Song(FnMusic.ID,data,"飞牛音乐")
}
internal fun FnMusic.browsePage(server:String,kind:FnKind,page:Int,query:String,parent:String):FnPage {
    fun read(path:String,vararg params:Pair<String,String>,paged:Boolean=true):JSONObject {
        val p=linkedMapOf<String,String>(); if(paged) { p["page"]=page.toString();p["size"]=SIZE.toString() }
        p.putAll(params.toMap()); return api(server,path,p)
    }
    fun more(data:JSONObject,n:Int):Boolean=if(data.has("total")) page.toLong()*SIZE<data.optLong("total") else n>=SIZE
    fun tracks(data:JSONObject):FnPage {
        val rows=data.optJSONArray("list").objects();return FnPage(tracks=rows.mapNotNull { fnSong(server,it) },hasMore=more(data,rows.size))
    }
    fun group(item:JSONObject,next:FnKind,byPath:Boolean=false):FnGroup? {
        val key=item.s(if(byPath) "path" else "guid").ifEmpty { return null }
        return FnGroup(key,item.s("name").ifEmpty { key.substringAfterLast('/') },next,item.s("coverId").let { if(it.isBlank()) "" else FnMusic.link("cover",server,it) })
    }
    fun groups(data:JSONObject,next:FnKind,byPath:Boolean=false,paged:Boolean=true):FnPage {
        val rows=data.optJSONArray("list").objects();return FnPage(groups=rows.mapNotNull { group(it,next,byPath) },hasMore=paged && more(data,rows.size))
    }
    return when(kind) {
        FnKind.TRACKS->tracks(read("track/list"))
        FnKind.RECENT_ADDED->tracks(read("track/list","sort" to "createdAt,desc"))
        FnKind.FAVORITES->tracks(read("favorite-track/list")).also { it.tracks.forEach { s->s.data.put("fnFavorite",true) } }
        FnKind.RECENT_PLAYED->tracks(read("play-history/list"))
        FnKind.MOST_PLAYED->{
            val songs = linkedMapOf<String, Song>()
            val explicitCounts = HashMap<String, Int>()
            val freqCounts = HashMap<String, Int>()
            val firstSeenOrder = HashMap<String, Int>()
            var seenIndex = 0
            var pageSize = 100
            val maxPages = 20
            var i = 1
            while (i <= maxPages) {
                val data = try {
                    api(server, "play-history/list", mapOf("page" to i.toString(), "size" to pageSize.toString()))
                } catch (e: IOException) {
                    if (i == 1 && pageSize == 100) {
                        pageSize = 60
                        continue
                    }
                    throw e
                }
                val rows = data.optJSONArray("list").objects()
                if (rows.isEmpty()) break
                for (row in rows) {
                    val song = fnSong(server, row) ?: continue
                    val guid = song.data.s("fnGuid")
                    if (guid.isEmpty()) continue
                    if (guid !in firstSeenOrder) firstSeenOrder[guid] = seenIndex++
                    freqCounts[guid] = (freqCounts[guid] ?: 0) + 1
                    val rawCount = if (song.data.has("playCount")) song.data.optInt("playCount", -1) else -1
                    if (rawCount >= 0) {
                        val prev = explicitCounts[guid] ?: -1
                        if (rawCount > prev) explicitCounts[guid] = rawCount
                    }
                    val existing = songs[guid]
                    if (existing == null || rawCount > existing.data.optInt("playCount", -1)) {
                        songs[guid] = song
                    }
                }
                if ((data.has("total") && i.toLong() * pageSize >= data.optLong("total")) ||
                    (!data.has("total") && rows.size < pageSize)
                ) break
                i++
            }
            if (songs.isEmpty()) return FnPage()
            val hasPositiveExplicit = explicitCounts.values.any { it > 0 }
            val ranked = songs.entries.map { (guid, song) ->
                val count = if (hasPositiveExplicit) {
                    explicitCounts[guid] ?: freqCounts[guid] ?: 0
                } else {
                    freqCounts[guid] ?: 0
                }
                song.data.put("playCount", count)
                Triple(song, count, firstSeenOrder[guid] ?: Int.MAX_VALUE)
            }.sortedWith(compareByDescending<Triple<Song, Int, Int>> { it.second }.thenBy { it.third })
                .map { it.first }
            FnPage(tracks = ranked.drop((page - 1) * SIZE).take(SIZE), hasMore = page * SIZE < ranked.size)
        }
        FnKind.ALBUMS->groups(read("album/list"),FnKind.ALBUM_TRACKS)
        FnKind.ARTISTS->groups(read("artist/list"),FnKind.ARTIST_TRACKS)
        FnKind.ALBUM_ARTISTS->{
            val d=read("album/list");val rows=d.optJSONArray("list").objects()
            FnPage(groups=rows.flatMap { it.optJSONArray("artists").objects() }.mapNotNull { group(it,FnKind.ALBUM_ARTIST_TRACKS) }.distinctBy { it.id },hasMore=more(d,rows.size))
        }
        // On this private API the documented artist relation returns albums. Keep editions by GUID, not album titles.
        FnKind.ALBUM_ARTIST_TRACKS->groups(read("album/artist-detail/list","artistGUID" to parent),FnKind.ALBUM_TRACKS)
        FnKind.GENRES->groups(read("genre/list"),FnKind.GENRE_TRACKS)
        FnKind.GENRE_TRACKS->tracks(read("track/genre-detail/list","genreGUID" to parent))
        FnKind.PLAYLISTS->groups(read("playlist/list",paged=false),FnKind.PLAYLIST_TRACKS,paged=false)
        FnKind.FOLDERS->groups(read("shared-library/list",paged=false),FnKind.FOLDER_CONTENT,true,false)
        FnKind.FOLDER_CONTENT->{
            require(parent.isNotEmpty()); val folder=read("folder-view/list","parentPath" to parent,"sort" to "title,asc",paged=false).optJSONObject("folder") ?: throw IOException("此版本未返回文件夹内容")
            FnPage(folder.optJSONArray("tracks").objects().mapNotNull { fnSong(server,it) },folder.optJSONArray("folders").objects().mapNotNull { group(it,FnKind.FOLDER_CONTENT,true) })
        }
        FnKind.PLAYLIST_TRACKS->tracks(read("track/playlist-detail/list","playlistGUID" to parent))
        FnKind.ARTIST_TRACKS->tracks(read("track/artist-detail/list","artistGUID" to parent))
        FnKind.ALBUM_TRACKS->tracks(read("track/album-detail/list","albumGUID" to parent))
        FnKind.SEARCH->{
            if(query.isBlank()) return FnPage()
            val t=tracks(read("search/track","q" to query))
            val sections=listOf("album" to FnKind.ALBUM_TRACKS,"artist" to FnKind.ARTIST_TRACKS,"playlist" to FnKind.PLAYLIST_TRACKS).map { (name,dest)->groups(read("search/$name","q" to query),dest) }
            FnPage(t.tracks,sections.flatMap { it.groups },t.hasMore||sections.any { it.hasMore })
        }
        FnKind.RANDOM->{
            val data=read("track/roam-start","deviceId" to java.util.UUID.randomUUID().toString().replace("-",""),paged=false)
            FnPage(tracks=listOfNotNull(data.optJSONObject("current"),data.optJSONObject("next")).mapNotNull { fnSong(server,it) }.distinctBy { it.key })
        }
    }
}

internal fun FnMusic.roamBatchSync(
    server: String,
    count: Int = 12,
    excludeKeys: Set<String> = emptySet(),
): List<Song> {
    val target = count.coerceIn(1, 30)
    val collected = linkedMapOf<String, Song>()
    val maxRounds = ((target + 1) / 2).coerceIn(1, 5)
    var emptyRounds = 0
    var lastError: IOException? = null
    for (round in 0 until maxRounds) {
        if (collected.size >= target || emptyRounds >= 2) break
        val addedBefore = collected.size
        try {
            val data = api(
                server,
                "track/roam-start",
                mapOf("deviceId" to java.util.UUID.randomUUID().toString().replace("-", "")),
            )
            listOfNotNull(data.optJSONObject("current"), data.optJSONObject("next"))
                .mapNotNull { fnSong(server, it) }
                .forEach { song ->
                    if (song.key !in excludeKeys) if (song.key !in collected) collected[song.key] = song
                }
        } catch (e: IOException) {
            lastError = e
            break
        }
        emptyRounds = if (collected.size == addedBefore) emptyRounds + 1 else 0
    }
    if (collected.size < target) {
        val fallbackPool = mutableListOf<Song>()
        for (kind in listOf(FnKind.RECENT_PLAYED, FnKind.FAVORITES, FnKind.TRACKS)) {
            if (collected.size + fallbackPool.size >= target * 2) break
            runCatching { browsePage(server, kind, 1, "", "").tracks }.getOrNull()?.let { fallbackPool += it }
        }
        fallbackPool.shuffle()
        for (song in fallbackPool) {
            if (collected.size >= target) break
            if (song.key !in excludeKeys) if (song.key !in collected) collected[song.key] = song
        }
        if (collected.isEmpty() && excludeKeys.isNotEmpty()) {
            for (song in fallbackPool) {
                if (collected.size >= target) break
                if (song.key !in collected) collected[song.key] = song
            }
        }
    }
    if (collected.isEmpty() && lastError != null) throw lastError
    return collected.values.toList()
}
