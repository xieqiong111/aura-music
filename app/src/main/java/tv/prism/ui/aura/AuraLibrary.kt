package tv.prism.ui.aura

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.prism.MainActivity
import tv.prism.fn.*
import tv.prism.library.Song
import tv.prism.ui.widgets.*

private data class FnLocation(val kind: FnKind, val title: String, val parent: String = "", val query: String = "")
private val locations = listOf(FnKind.TRACKS to "全部歌曲", FnKind.ALBUMS to "专辑", FnKind.ARTISTS to "艺术家",
    FnKind.ALBUM_ARTISTS to "专辑艺术家", FnKind.FOLDERS to "音乐文件夹", FnKind.GENRES to "音乐流派",
    FnKind.FAVORITES to "收藏", FnKind.PLAYLISTS to "歌单", FnKind.RECENT_ADDED to "最近添加",
    FnKind.RECENT_PLAYED to "最近播放", FnKind.MOST_PLAYED to "播放次数", FnKind.RANDOM to "随机精选")

/** A private-library entry in the existing Prism shell; all playback goes through the upstream queue. */
@Composable
internal fun MainActivity.AuraLibraryPage(entry: Modifier) {
    val repo = remember { FnMusic.get(applicationContext) }
    val scope = rememberCoroutineScope()
    val c = LocalPrismColors.current
    var servers by remember { mutableStateOf(emptyList<FnServer>()) }
    var server by remember { mutableStateOf<String?>(null) }
    var manage by remember { mutableStateOf(server == null) }
    var cacheSize by remember(server) { mutableIntStateOf(0) }
    LaunchedEffect(server) { val id=server; cacheSize=if(id==null) 0 else withContext(Dispatchers.IO) { runCatching {repo.cacheLimitMiB(id)}.getOrDefault(0) } }
    var audio by remember { mutableStateOf(false) }
    var history by remember(server) { mutableStateOf(listOf(FnLocation(FnKind.TRACKS,"全部歌曲"))) }
    var search by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    // Passwords are never saved in a Bundle or retained outside this connection form.
    var pass by remember { mutableStateOf("") }
    var http by remember { mutableStateOf(false) }
    var editingServerId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    var seq by remember { mutableIntStateOf(0) }
    var forceNext by remember { mutableStateOf(false) }
    var target by remember(server) { mutableStateOf<Song?>(null) }
    var playlistName by remember { mutableStateOf("") }
    var playlistConfirm by remember { mutableStateOf(false) }
    var forget by remember { mutableStateOf<String?>(null) }
    val mutationSeq by repo.mutationVersion.collectAsState()
    LaunchedEffect(mutationSeq) {
        if (mutationSeq > 0L) {
            target = null
            if (!manage && server != null) seq++
        }
    }
    val loc = history.last()
    var batch by remember(loc,server,seq) { mutableIntStateOf(1) }
    var tracks by remember(loc,server,seq) { mutableStateOf(emptyList<Song>()) }
    var groups by remember(loc,server,seq) { mutableStateOf(emptyList<FnGroup>()) }
    var more by remember(loc,server,seq) { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    suspend fun refreshServer() { val pair=withContext(Dispatchers.IO){repo.servers() to repo.activeId}
        servers=pair.first;server=pair.second;seq++ }
    LaunchedEffect(repo) { try { refreshServer(); manage = server == null } catch(e:CancellationException){throw e}
        catch(_:Exception){ problem="无法读取加密的服务器资料。请检查 Android 密钥库或重新添加连接。" } }
    fun op(block: suspend () -> Unit) { if (busy) return; busy = true; problem = ""
        scope.launch { try { block() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { problem = e.message?.take(120)?.ifBlank { null } ?: "操作失败。请检查连接、账号权限或服务器版本。" } finally { busy = false } } }
    fun navigate(kind: FnKind, name: String, parent: String = "", query: String = "") {
        target = null; problem = ""; playlistConfirm = false; playlistName = ""
        history = history + FnLocation(kind, name, parent, query)
    }
    if (audio) { AuraAudioPanel { audio = false }; return }
    BackHandler(enabled = !playerOpen && (target != null || forget != null || playlistConfirm || (manage && server != null) || history.size > 1)) {
        when { forget != null -> forget = null; playlistConfirm -> playlistConfirm = false; target != null -> target = null
            manage -> { manage = false; editingServerId = null; pass = "" }; else -> history = history.dropLast(1) }
    }
    LaunchedEffect(server, loc, batch, seq, manage) {
        if (server == null || manage) { loading = false; return@LaunchedEffect }
        val force = forceNext; forceNext = false
        loading = true; problem = ""
        try { val p = withContext(Dispatchers.IO) { repo.browse(loc.kind, batch, loc.query, loc.parent, forceRefresh = force) }
            tracks = (if (batch == 1) p.tracks else tracks + p.tracks).distinctBy { it.key }
            groups = (if (batch == 1) p.groups else groups + p.groups).distinctBy { it.next to it.id }
            more = p.hasMore
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { more = false; problem = "无法读取这一页。请检查飞牛音乐连接、权限或接口支持。" }
        finally { loading = false }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(loc,manage,server) { listState.scrollToItem(0) }
    val revealSpec = rememberEdgeBringIntoViewSpec(12.dp)
    @OptIn(ExperimentalFoundationApi::class)
    CompositionLocalProvider(
        LocalBringIntoViewSpec provides revealSpec,
        LocalFocusRevealInScroll provides true,
    ) {
    LazyColumn(Modifier.fillMaxSize(),state=listState,verticalArrangement=Arrangement.spacedBy(8.dp),
        contentPadding=PaddingValues(bottom=26.dp)) {
        item { PrismPageHead("飞牛音乐") }
        item { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            PrismAction(if (manage && server != null) "返回曲库" else "音乐服务器", {
                manage = !manage || server == null; editingServerId = null; pass = ""; problem = ""
            },entry)
            PrismAction("音频链路 · DSP", { audio = true })
            if (!manage && server != null) PrismAction("刷新（清缓存）", { forceNext = true; seq++ })
            if(manage && server != null) PrismAction("清空目录缓存", {
                op { withContext(Dispatchers.IO) { repo.clearCatalogCache(server) } }
            }, enabled = !busy)
            if(manage && server != null) PrismAction("原始流缓存："+(if(cacheSize==0) "关闭" else "${cacheSize} MiB"), {
                val id=server ?: return@PrismAction; val limits=listOf(0,64,256,512); val value=limits[(limits.indexOf(cacheSize)+1)%limits.size]
                op { withContext(Dispatchers.IO){ repo.setCacheLimitMiB(id,value) }; cacheSize=value }
            },enabled=!busy)
        } }
        if (problem.isNotBlank()) item { Text(problem,color=c.danger,fontSize=14.sp) }
        if (manage || server == null) {
            item { Text("服务器连接",color=c.foreground,fontSize=19.sp) }
            itemsIndexed(servers) { _,s -> Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                PrismAction((if(s.id==server) "● " else "")+s.label,{ op {
                    withContext(Dispatchers.IO){ repo.select(s.id) }; refreshServer(); editingServerId = null; manage=false; pass=""
                } },enabled=!busy)
                PrismAction("编辑",{
                    editingServerId = s.id; label = s.label; address = s.address; user = s.username
                    http = s.address.startsWith("http://", ignoreCase = true); pass = ""; problem = ""
                }, enabled = !busy)
                PrismAction("移除此连接",{forget=s.id},enabled=!busy)
            } }
            if (forget != null) item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                PrismAction("确认移除本机连接",{ val id=forget!!; forget=null; if (editingServerId == id) editingServerId = null; op {
                    withContext(Dispatchers.IO){ repo.remove(id) }; refreshServer()
                } },destructive=true); PrismAction("取消",{forget=null})
            } }
            item { Text(
                if (editingServerId != null) "编辑服务器连接 · 密码留空则保留原密码，校验通过后覆盖。"
                else "添加服务器 · 优先使用 HTTPS，不会写入账号日志。",
                color=c.muted,fontSize=15.sp
            ) }
            item { Input(label,{label=it},"连接名称", Modifier.fillMaxWidth(.72f)) }
            item { Input(address,{address=it},"音乐服务地址，例如 https://nas.example.com", Modifier.fillMaxWidth(.72f),keyboardType=KeyboardType.Uri) }
            item { Input(user,{user=it},"飞牛音乐账号", Modifier.fillMaxWidth(.72f)) }
            item { Input(pass,{pass=it},if (editingServerId != null) "密码（留空不修改）" else "密码", Modifier.fillMaxWidth(.72f),secret=true,keyboardType=KeyboardType.Password) }
            item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                PrismAction(if(http) "局域网明文 HTTP：已允许" else "局域网明文 HTTP：禁用",{ http=!http },enabled=!busy)
                if (editingServerId != null) PrismAction("取消编辑", {
                    editingServerId = null; label = ""; address = ""; user = ""; pass = ""; http = false
                }, enabled = !busy)
                PrismAction(
                    if(busy) "正在连接…" else if (editingServerId != null) "保存并校验连接" else "登录并打开曲库",
                    {
                        val credential = pass; pass = ""
                        val targetEditId = editingServerId
                        op {
                            withContext(Dispatchers.IO) {
                                if (targetEditId != null) {
                                    repo.updateServer(targetEditId, label.trim().ifBlank { "飞牛音乐" }, address.trim(), user.trim(), credential.ifEmpty { null }, http)
                                } else {
                                    repo.connect(label.trim().ifBlank { "飞牛音乐" }, address.trim(), user.trim(), credential, http)
                                }
                            }
                            editingServerId = null
                            refreshServer(); manage = false
                        }
                    },
                    enabled = !busy && address.isNotBlank() && user.isNotBlank() && (editingServerId != null || pass.isNotBlank()),
                    primary = true
                )
            } }
        } else {
            item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                locations.forEach { (kind,title) -> PrismAction(title,{ history=listOf(FnLocation(kind,title)); target=null; problem=""; playlistConfirm=false },active=loc.kind==kind) }
            } }
            item { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                val submit = { if(search.isNotBlank()) navigate(FnKind.SEARCH,"搜索："+search,query=search.trim()) }
                Input(search,{ search=it },"搜索私有音乐库",Modifier.weight(1f),onSubmit=submit)
                PrismAction("搜索",submit,enabled=search.isNotBlank())
            } }
            item { Text(loc.title+"  ·  "+(servers.firstOrNull{it.id==server}?.label ?: "飞牛音乐"),color=c.foreground,fontSize=18.sp) }
            if(history.size>1) item { PrismAction("返回上一级",{history=history.dropLast(1); target=null; playlistConfirm=false}) }
            if(tracks.isNotEmpty()) item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                val fullCollectionLabel = when (loc.kind) {
                    FnKind.ALBUM_TRACKS -> "播放整张专辑"
                    FnKind.PLAYLIST_TRACKS -> "播放完整歌单"
                    FnKind.ARTIST_TRACKS, FnKind.GENRE_TRACKS -> "播放全部分类"
                    else -> null
                }
                if (fullCollectionLabel != null) {
                    PrismAction(if (busy) "正在拉取全部曲目…" else fullCollectionLabel, {
                        op {
                            val all = repo.collectAllTracks(loc.kind, loc.parent, loc.query)
                            if (all.isNotEmpty()) playCollection(all, false)
                        }
                    }, enabled = !busy, primary = true)
                    PrismAction("随机播放全量", {
                        op {
                            val all = repo.collectAllTracks(loc.kind, loc.parent, loc.query)
                            if (all.isNotEmpty()) playCollection(all, true)
                        }
                    }, enabled = !busy)
                }
                PrismAction("连续播放已载入歌曲",{playCollection(tracks)})
                if (fullCollectionLabel == null) PrismAction("随机播放",{playCollection(tracks,true)})
            } }
            if(loc.kind==FnKind.PLAYLISTS || loc.kind==FnKind.PLAYLIST_TRACKS) item {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Input(playlistName,{playlistName=it},"歌单名称",Modifier.width(220.dp))
                    PrismAction(if(loc.kind==FnKind.PLAYLISTS) "创建歌单" else "重命名",{op{
                        withContext(Dispatchers.IO){if(loc.kind==FnKind.PLAYLISTS) repo.createPlaylist(playlistName.trim()) else repo.renamePlaylist(loc.parent,playlistName.trim())}
                        playlistName="";seq++
                    }},enabled=!busy && playlistName.isNotBlank())
                    if(loc.kind==FnKind.PLAYLIST_TRACKS) PrismAction(if(playlistConfirm) "确认删除歌单" else "删除歌单",{
                        if(!playlistConfirm) playlistConfirm=true else op {
                            withContext(Dispatchers.IO){repo.deletePlaylist(loc.parent)};playlistConfirm=false;history=history.dropLast(1);seq++
                        }},enabled=!busy,destructive=true)
                }
            }
            target?.let { song -> item { Column(verticalArrangement=Arrangement.spacedBy(5.dp)) {
                val isFav = repo.isFavorite(song)
                Text(song.title,color=c.foreground);Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    PrismAction(if (isFav) "取消收藏" else "收藏", {
                        op { withContext(Dispatchers.IO) { repo.favorite(song, !isFav) }; target = null }
                    }, enabled = !busy)
                    if(loc.kind==FnKind.PLAYLIST_TRACKS) PrismAction("从歌单移除",{op {
                        withContext(Dispatchers.IO){repo.playlistTrack(loc.parent,song,false)};target=null
                    }},enabled=!busy)
                    PrismAction("关闭",{target=null})
                }
                var playlists by remember(song) {mutableStateOf(emptyList<FnGroup>())}
                LaunchedEffect(song){ try {playlists=withContext(Dispatchers.IO){repo.browse(FnKind.PLAYLISTS).groups}} catch(e:CancellationException){throw e}catch(_:Exception){} }
                if(playlists.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    playlists.forEach{ p->PrismAction("加入："+p.name,{op{
                        withContext(Dispatchers.IO){repo.playlistTrack(p.id,song,true)}; target=null
                    }},enabled=!busy)}
                }
            } } }
            itemsIndexed(groups,key={_,g->"g:"+g.next.name+":"+g.id}){_,g->PrismAction(g.name,{navigate(g.next,g.name,g.id)},Modifier.fillMaxWidth())}
            itemsIndexed(tracks,key={_,song->"s:"+song.key}) { i,song -> PrismTrackRow(song,i,{playQueue(tracks,i)},
                onLongPress={target=song; scope.launch{listState.scrollToItem(0)}}) }
            if(loading) item {Text("正在读取…",color=c.muted)}
            else if(tracks.isEmpty() && groups.isEmpty() && problem.isBlank()) item{Text("这一页没有内容。",color=c.muted)}
            if(more && !loading) item {PrismAction("加载下一页",{ batch++ })}
        }
    }
    }
}
