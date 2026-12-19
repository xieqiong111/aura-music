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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
internal data class FnDestination(val name: String, val type: String, val id: String, val server: String)

private val home = listOf(FnKind.RECENT_ADDED to "最近添加", FnKind.RECENT_PLAYED to "最近播放",
    FnKind.RANDOM to "随机精选", FnKind.MOST_PLAYED to "常听排行")
private val catalog = listOf(FnKind.ALBUMS to "专辑", FnKind.TRACKS to "全部歌曲", FnKind.ARTISTS to "艺术家",
    FnKind.ALBUM_ARTISTS to "专辑艺术家", FnKind.FOLDERS to "文件夹", FnKind.GENRES to "流派")
private val mine = listOf(FnKind.FAVORITES to "收藏歌曲", FnKind.PLAYLISTS to "我的歌单",
    FnKind.RECENT_PLAYED to "最近播放", FnKind.MOST_PLAYED to "常听排行")
private val searchStart = listOf(FnKind.SEARCH to "搜索曲库")

/** A private-library entry in the existing Prism shell; all playback goes through the upstream queue. */
@Composable
internal fun MainActivity.AuraLibraryPage(
    modifier: Modifier, section: String, destination: FnDestination?,
    consumed: () -> Unit, open: (String) -> Unit,
) {
    val locations = when (section) {
        "fncatalog" -> catalog
        "fnmine" -> mine
        "fnsearch" -> searchStart
        else -> home
    }
    val manage = section == "fnsettings"
    val searching = section == "fnsearch"
    val repo = remember { FnMusic.get(applicationContext) }
    val scope = rememberCoroutineScope()
    val c = LocalPrismColors.current
    var servers by remember { mutableStateOf(emptyList<FnServer>()) }
    var server by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf(false) }
    var cacheSize by remember(server) { mutableIntStateOf(0) }
    LaunchedEffect(server) { val id=server; cacheSize=if(id==null) 0 else withContext(Dispatchers.IO) { runCatching {repo.cacheLimitMiB(id)}.getOrDefault(0) } }
    var audio by remember(section) { mutableStateOf(false) }
    var lastQuery by remember(server) { mutableStateOf("") }
    var history by remember(server, section) {
        val root = if (searching && lastQuery.isNotBlank()) FnLocation(FnKind.SEARCH, "搜索结果", query = lastQuery)
            else FnLocation(locations.first().first, locations.first().second)
        mutableStateOf(listOf(root))
    }
    var search by remember(server) { mutableStateOf("") }
    var form by remember(section) { mutableStateOf(false) }
    var editing by remember(section) { mutableStateOf<FnServer?>(null) }
    var showCache by remember { mutableStateOf(false) }
    val top = remember { FocusAnchor() }
    val activeCategory = remember { FocusAnchor() }
    val toCategory = Modifier.focusProperties {
        if (activeCategory.attached) down = activeCategory.requester
    }
    val add = remember { FocusAnchor() }
    val cache = remember { FocusRequester() }
    val editAnchors = remember(servers.map { it.id }) { servers.associate { it.id to FocusAnchor() } }
    var removeOrigin by remember { mutableStateOf<FocusRequester?>(null) }
    var restore by remember { mutableStateOf<FocusAnchor?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember(section) { mutableStateOf("") }
    var seq by remember { mutableIntStateOf(0) }
    var forceNext by remember { mutableStateOf(false) }
    var target by remember(server, section) { mutableStateOf<Song?>(null) }
    var songOrigin by remember { mutableStateOf<FocusRequester?>(null) }
    var playlistName by remember(section) { mutableStateOf("") }
    var playlistConfirm by remember(section) { mutableStateOf(false) }
    var forget by remember { mutableStateOf<String?>(null) }
    val mutationSeq by repo.mutationVersion.collectAsState()
    var seenMutation by remember { mutableLongStateOf(repo.mutationVersion.value) }
    LaunchedEffect(mutationSeq) {
        if (mutationSeq > seenMutation) {
            seenMutation = mutationSeq
            target = null
            if (server != null && history.last().kind in setOf(FnKind.FAVORITES, FnKind.PLAYLIST_TRACKS,
                    FnKind.PLAYLISTS, FnKind.RECENT_PLAYED, FnKind.MOST_PLAYED)) seq++
        }
    }
    LaunchedEffect(destination, ready, section) {
        val dest = destination ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        if (searching && server != null) {
            search = dest.name
            history = listOf(if (dest.server == server && dest.id.isNotBlank()) {
                FnLocation(if (dest.type == "album") FnKind.ALBUM_TRACKS else FnKind.ARTIST_TRACKS,
                    dest.name, dest.id)
            } else FnLocation(FnKind.SEARCH, dest.name, query = dest.name))
        }
        consumed()
    }
    val loc = history.last()
    var batch by remember(loc,server,seq) { mutableIntStateOf(1) }
    var tracks by remember(loc,server,seq) { mutableStateOf(emptyList<Song>()) }
    var groups by remember(loc,server,seq) { mutableStateOf(emptyList<FnGroup>()) }
    var more by remember(loc,server,seq) { mutableStateOf(false) }
    var loadedBatch by remember(loc, server, seq) { mutableIntStateOf(0) }
    var pageFailed by remember(loc, server, seq) { mutableStateOf(false) }
    var loading by remember(loc, server, seq) { mutableStateOf(true) }
    suspend fun refreshServer() {
        val pair = withContext(Dispatchers.IO) { repo.servers() to repo.activeId }
        // The profile switch already invalidates this page. Do not fetch it again
        // when the corresponding StateFlow emission reaches Compose.
        seenMutation = repo.mutationVersion.value
        servers = pair.first
        server = pair.second
        seq++
    }
    LaunchedEffect(repo) { try { refreshServer() } catch(e:CancellationException){throw e}
        catch(_:Exception){ problem="无法读取加密的服务器资料。请检查 Android 密钥库或重新添加连接。" } finally { ready = true } }
    fun op(block: suspend () -> Unit) { if (busy) return; busy = true; problem = ""
        scope.launch { try { block() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { problem = e.message?.take(120)?.ifBlank { null } ?: "操作失败。请检查连接、账号权限或服务器版本。" } finally { busy = false } } }
    fun navigate(kind: FnKind, name: String, parent: String = "", query: String = "") {
        target = null; problem = ""; playlistConfirm = false; playlistName = ""
        val next = FnLocation(kind, name, parent, query)
        if (next != loc) { history = history + next; restore = top }
    }
    val audioFocus = remember { FocusAnchor() }
    if (audio) { AuraAudioPanel { audio = false; restore = audioFocus }; return }
    if (!ready) return
    val connecting = form || server == null
    fun openLibrary() {
        form = false
        editing = null
        if (manage) open("fnmusic")
        problem = ""
        restore = top
    }
    fun cancelForm() {
        restore = editing?.let { editAnchors[it.id] } ?: add
        editing = null
        form = false
        problem = ""
    }
    BackHandler(enabled = !playerOpen && !connecting && (target != null || playlistConfirm || manage || history.size > 1)) {
        when {
            manage -> open("plugins")
            playlistConfirm -> playlistConfirm = false
            target != null -> target = null
            else -> { history = history.dropLast(1); restore = top }
        }
    }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(server, loc, batch, seq, manage, retry) {
        if (server == null || manage || loadedBatch == batch) return@LaunchedEffect
        if (loc.kind == FnKind.SEARCH && loc.query.isBlank()) {
            loading = false
            return@LaunchedEffect
        }
        val force = forceNext
        forceNext = false
        loading = true
        pageFailed = false
        problem = ""
        val page = batch
        val previousTracks = tracks
        val previousGroups = groups
        try {
            val result = withContext(Dispatchers.IO) {
                val p = repo.browse(loc.kind, page, loc.query, loc.parent, forceRefresh = force)
                FnPage(
                    (previousTracks + p.tracks).distinctBy { it.key },
                    (previousGroups + p.groups).distinctBy { it.next to it.id },
                    p.hasMore,
                )
            }
            tracks = result.tracks
            groups = result.groups
            more = result.hasMore
            loadedBatch = page
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            pageFailed = true
            if (page == 1) problem = "无法读取这一页。请检查飞牛音乐连接、权限或接口支持。"
        } finally {
            loading = false
        }
    }
    fun nextPage() {
        if (more && loadedBatch == batch && !loading) batch++
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(loc, manage, server) { listState.scrollToItem(0) }
    val scrolled by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    BackHandler(enabled = !playerOpen && !connecting && !manage && target == null &&
        !playlistConfirm && history.size == 1 && scrolled) { restore = top }
    LaunchedEffect(restore, connecting, manage) {
        val anchor = restore ?: return@LaunchedEffect
        if (anchor == top && !connecting) listState.scrollToItem(0)
        repeat(6) {
            withFrameNanos { }
            if (anchor.requestIfAttached()) { restore = null; return@LaunchedEffect }
        }
        top.requestIfAttached()
        restore = null
    }
    RestoreFocusAfterDialog(forget != null, removeOrigin, top.requester)
    forget?.let { id ->
        PrismConfirmDialog("移除连接", "只移除这台电视上的登录信息，服务器中的音乐会保留。", "移除",
            onDismiss = { forget = null }, onConfirm = {
                forget = null
                op {
                    withContext(Dispatchers.IO) { repo.remove(id) }
                    refreshServer()
                    restore = top
                }
            }, destructive = true)
    }
    RestoreFocusAfterDialog(showCache, cache, top.requester)
    if (showCache) {
        val limits = listOf(0, 64, 256, 512)
        ChoicePopup(limits, limits.indexOf(cacheSize).coerceAtLeast(0), { if (it == 0) "不缓存" else "$it MiB" },
            { showCache = false }, { value ->
                showCache = false
                server?.let { id ->
                    op { withContext(Dispatchers.IO) { repo.setCacheLimitMiB(id, value) }; cacheSize = value }
                }
            }, icon = { Glyph("album", Modifier.size(18.dp), c.accent) })
    }
    fun selectLocation(item: Pair<FnKind, String>) {
        history = listOf(FnLocation(item.first, item.second))
        target = null
        problem = ""
        playlistConfirm = false
        playlistName = ""
    }
    RestoreFocusAfterDialog(target != null, songOrigin, top.requester)
    target?.let { song ->
        FnSongMenu(repo, song, loc, busy, onDismiss = { target = null },
            enqueue = { next -> enqueueSong(song, next) },
            mutate = { action -> op { withContext(Dispatchers.IO) { action() } } })
    }
    val revealSpec = rememberEdgeBringIntoViewSpec(12.dp)
    @OptIn(ExperimentalFoundationApi::class)
    CompositionLocalProvider(
        LocalBringIntoViewSpec provides revealSpec,
        LocalFocusRevealInScroll provides true,
    ) {
    if (connecting) {
        FnConnectPanel(repo, editing, modifier.focusAnchor(top), server != null, playerOpen, problem,
            onCancel = { cancelForm() }, onAudio = { audio = true }, audioFocus = audioFocus,
            onSaved = { saved ->
                op {
                    refreshServer()
                    if (saved.id == server) openLibrary() else cancelForm()
                }
            })
        return@CompositionLocalProvider
    }
    var filter by remember(loc) { mutableIntStateOf(0) }
    val filters = remember(groups, tracks, loc) {
        if (loc.kind != FnKind.SEARCH) emptyList() else buildList {
            if (tracks.isNotEmpty()) add(null to "歌曲")
            if (groups.any { it.next == FnKind.ALBUM_TRACKS }) add(FnKind.ALBUM_TRACKS to "专辑")
            if (groups.any { it.next == FnKind.ARTIST_TRACKS }) add(FnKind.ARTIST_TRACKS to "艺术家")
            if (groups.any { it.next == FnKind.PLAYLIST_TRACKS }) add(FnKind.PLAYLIST_TRACKS to "歌单")
        }
    }
    val selectedKind = filters.getOrNull(filter)?.first
    val visibleGroups = remember(groups, selectedKind, loc) {
        if (loc.kind == FnKind.SEARCH) groups.filter { it.next == selectedKind } else groups
    }
    val showSongs = selectedKind == null
    val currentKey = queue.getOrNull(queueIndex)?.key
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val root = !manage && !searching && history.size == 1
        val inlinePlay = root && maxWidth >= 760.dp
        val columns = (maxWidth.value / 146).toInt().coerceIn(2, 8)
        val shelves = remember(visibleGroups, columns) { visibleGroups.chunked(columns) }
        LazyColumn(Modifier.fillMaxSize(), state = listState, verticalArrangement = Arrangement.spacedBy(when {
                manage -> 10.dp
                inlinePlay && tracks.isNotEmpty() -> 2.dp
                else -> 5.dp
            }),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!manage && history.size > 1) PrismAction("返回", {
                        history = history.dropLast(1); target = null; playlistConfirm = false; restore = top
                    }, icon = "back")
                    Column(Modifier.weight(1f)) {
                        val name = servers.firstOrNull { it.id == server }?.label ?: "飞牛音乐"
                        Text(if (manage) "音乐服务器" else if (root) name else loc.title, color = c.foreground, fontSize = 22.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!manage) {
                            val count = when {
                                selectedKind != null -> "${visibleGroups.size} 项"
                                tracks.isNotEmpty() -> "已载入 ${tracks.size} 首"
                                groups.isNotEmpty() -> "已载入 ${groups.size} 项"
                                loading -> "正在读取…"
                                else -> ""
                            }
                            val caption = if (root && tracks.isNotEmpty()) "$count  ·  长按歌曲打开菜单"
                                else if (root) count else listOf(name, count).filter { it.isNotBlank() }.joinToString("  ·  ")
                            Text(caption,
                                color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (manage) {
                            PrismAction("返回设置", { open("plugins") }, modifier.focusAnchor(top), icon = "back")
                            PrismAction("添加服务器", {
                                editing = null; form = true; problem = ""
                            }, Modifier.focusAnchor(add), primary = true, icon = "add")
                        } else if (searching) {
                            val submit = {
                                val term = search.trim()
                                if (term.isNotEmpty()) {
                                    val result = FnLocation(FnKind.SEARCH, "搜索结果", query = term)
                                    if (loc == result) { forceNext = true; seq++ }
                                    lastQuery = term
                                    history = listOf(result)
                                }
                            }
                            Input(search, { search = it }, "歌曲、专辑、歌手或歌单",
                                modifier.width((this@BoxWithConstraints.maxWidth * .44f).coerceAtMost(480.dp)).focusAnchor(top).keepFocusVisible(),
                                manualKeyboard = true, onSubmit = submit)
                            PrismAction("搜索", submit, enabled = search.isNotBlank(), icon = "search", primary = true)
                        } else {
                            if (inlinePlay && tracks.isNotEmpty()) {
                                PrismAction(if (more) "播放已载入" else "全部播放", { playCollection(tracks) },
                                    toCategory, primary = true, icon = "play")
                                PrismAction("随机播放", { playCollection(tracks, true) }, toCategory, icon = "shuffle")
                            }
                            PrismAction(if (loc.kind == FnKind.RANDOM) "换一批" else "刷新",
                                { forceNext = true; seq++ }, modifier.focusAnchor(top).then(toCategory), icon = "refresh")
                            PrismAction("音频设置", { audio = true }, Modifier.focusAnchor(audioFocus).then(toCategory), icon = "fader")
                        }
                    }
                }
            }
            if (problem.isNotBlank()) item { Text(problem, color = c.danger, fontSize = 14.sp) }
            if (manage) {
                item { Text("已保存的连接", color = c.muted, fontSize = 15.sp) }
                itemsIndexed(servers, key = { _, s -> s.id }) { _, s ->
                    val edit = editAnchors.getValue(s.id)
                    val remove = remember { FocusRequester() }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        PrismConfigChoice(s.label, listOfNotNull(if (s.id == server) "当前使用" else null,
                            s.username, s.address).joinToString("   ·   "), if (s.id == server) "check" else "album", {
                            op {
                                withContext(Dispatchers.IO) { repo.select(s.id) }
                                refreshServer()
                                openLibrary()
                            }
                        }, Modifier.weight(1f))
                        PrismAction("编辑", { if (!busy) { editing = s; form = true; problem = "" } }, Modifier.focusAnchor(edit))
                        PrismAction("移除", { if (!busy) { removeOrigin = remove; forget = s.id } },
                            Modifier.focusRequester(remove), destructive = true)
                    }
                }
                item { Text("当前服务器的缓存", color = c.muted, fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp)) }
                item { PrismConfigChoice("原始流缓存", if (cacheSize == 0) "不缓存" else "$cacheSize MiB", "album",
                    { if (!busy) showCache = true }, Modifier.fillMaxWidth().focusRequester(cache)) }
                item { PrismAction("清空目录缓存", {
                    op { withContext(Dispatchers.IO) { repo.clearCatalogCache(server) }; seq++ }
                }, icon = "refresh") }
            } else {
                if (root) item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        locations.forEach { item ->
                            val active = loc.kind == item.first
                            PrismAction(item.second, { selectLocation(item) },
                                if (active) Modifier.focusAnchor(activeCategory) else Modifier, active = active)
                        }
                    }
                }
                if (filters.size > 1) item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        filters.forEachIndexed { index, (kind, name) ->
                            val size = if (kind == null) tracks.size else groups.count { it.next == kind }
                            PrismAction("$name  $size", { filter = index }, active = selectedKind == kind)
                        }
                    }
                }
                if (!inlinePlay && tracks.isNotEmpty() && showSongs) item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val fullCollectionLabel = when (loc.kind) {
                            FnKind.ALBUM_TRACKS -> "播放整张专辑"
                            FnKind.PLAYLIST_TRACKS -> "播放完整歌单"
                            FnKind.ARTIST_TRACKS, FnKind.GENRE_TRACKS -> "播放全部分类"
                            else -> null
                        }
                        if (fullCollectionLabel != null) {
                            PrismAction(if (busy) "读取中…" else fullCollectionLabel, {
                                op {
                                    val all = repo.collectAllTracks(loc.kind, loc.parent, loc.query)
                                    if (all.isNotEmpty()) playCollection(all, false)
                                }
                            }, enabled = !busy, primary = true)
                            PrismAction("随机全部", {
                                op {
                                    val all = repo.collectAllTracks(loc.kind, loc.parent, loc.query)
                                    if (all.isNotEmpty()) playCollection(all, true)
                                }
                            }, enabled = !busy)
                        }
                        PrismAction(if (more || fullCollectionLabel != null) "播放已载入" else "全部播放",
                            { playCollection(tracks) }, icon = "play", primary = fullCollectionLabel == null)
                        if (fullCollectionLabel == null) PrismAction("随机播放",{playCollection(tracks,true)},icon="shuffle")
                        Text("长按歌曲打开菜单", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                }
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
                itemsIndexed(shelves, key = { _, row -> "g:" + row.first().next.name + ":" + row.first().id },
                    contentType = { _, _ -> "shelf" }) { index, row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { g ->
                            val artist = g.next == FnKind.ARTIST_TRACKS || g.next == FnKind.ALBUM_ARTIST_TRACKS
                            PrismSheetCard(g.name, g.artwork, when (g.next) {
                                FnKind.ALBUM_TRACKS -> "专辑"
                                FnKind.ARTIST_TRACKS, FnKind.ALBUM_ARTIST_TRACKS -> "艺术家"
                                FnKind.PLAYLIST_TRACKS -> "歌单"
                                FnKind.FOLDER_CONTENT -> "文件夹"
                                else -> "流派"
                            }, Modifier.weight(1f).keepFocusVisible().onFocusChanged {
                                if (it.isFocused && !pageFailed && index == shelves.lastIndex) nextPage()
                            }, portrait = artist) { navigate(g.next, g.name, g.id) }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (showSongs) itemsIndexed(tracks, key = { _, song -> "s:" + song.key }, contentType = { _, _ -> "track" }) { i, song ->
                    val origin = remember { FocusRequester() }
                    PrismTrackRow(song, i, { playQueue(tracks, i) },
                        modifier = Modifier.focusRequester(origin).keepFocusVisible(),
                        favorite = remember(song, mutationSeq) { repo.isFavorite(song) }, highlight = loc.query, current = song.key == currentKey, showSource = false,
                        qualityTag = remember(song) { song.data.optJSONObject("fnSource")?.let { source ->
                            val bits = source.optInt("bitDepth")
                            val rate = source.optInt("sampleRate")
                            when {
                                bits > 0 && rate > 0 -> {
                                    val khz = if (rate % 1000 == 0) (rate / 1000).toString() else (rate / 1000.0).toString()
                                    "${bits}bit · ${khz}kHz"
                                }
                                else -> source.optString("format").uppercase().take(6).ifBlank { null }
                            }
                        } },
                        onFocus = { if (!pageFailed && i >= tracks.size - 5) nextPage() },
                        onLongPress = { songOrigin = origin; target = song })
                }
                if (loading && loadedBatch > 0) item { Text("正在读取下一页…", color = c.muted) }
                else if (!loading && tracks.isEmpty() && groups.isEmpty() && problem.isBlank())
                    item {
                        Text(when {
                            loc.kind == FnKind.SEARCH && loc.query.isBlank() -> "输入关键词，在当前服务器中查找音乐。"
                            loc.kind == FnKind.SEARCH -> "没找到相关音乐，换个关键词试试。"
                            loc.kind == FnKind.FAVORITES -> "长按歌曲选择收藏，或在播放页按爱心。"
                            loc.kind == FnKind.PLAYLISTS -> "先创建歌单，再长按歌曲添加。"
                            else -> "这里暂时没有内容。"
                        }, color = c.muted, modifier = Modifier.padding(vertical = 16.dp))
                    }
                if (!loading && (more || pageFailed)) item {
                    PrismAction(if (pageFailed) "读取失败，重试" else "加载下一页", {
                        if (pageFailed) retry++ else nextPage()
                    })
                }
            }
        }
    }
    }
}

@Composable
private fun FnSongMenu(
    repo: FnMusic, song: Song, loc: FnLocation, busy: Boolean, onDismiss: () -> Unit,
    enqueue: (Boolean) -> Unit, mutate: (suspend () -> Unit) -> Unit,
) {
    var picking by remember(song.key) { mutableStateOf(false) }
    var notice by remember(song.key) { mutableStateOf("") }
    var lists by remember(song.key) { mutableStateOf(emptyList<FnGroup>()) }
    LaunchedEffect(picking) {
        if (!picking) return@LaunchedEffect
        notice = "正在读取歌单…"
        try {
            lists = repo.browse(FnKind.PLAYLISTS).groups
            if (lists.isEmpty()) notice = "请先在歌单页创建歌单"
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            notice = "歌单读取失败，请重试"
        } finally {
            picking = false
        }
    }
    if (lists.isNotEmpty()) {
        ChoicePopup(lists, 0, { it.name }, onDismiss, { list ->
            onDismiss()
            mutate { repo.playlistTrack(list.id, song, true) }
        }, icon = { Glyph("list", Modifier.size(18.dp), LocalPrismColors.current.accent) })
        return
    }
    val saved = repo.isFavorite(song)
    PrismActionMenu(song.title, song.artist, song, onDismiss = onDismiss, notice = notice, actions = buildList {
        add(PrismMenuAction("下一首播放", "queueNext") { onDismiss(); enqueue(true) })
        add(PrismMenuAction("添加到播放队列", "queueAdd") { onDismiss(); enqueue(false) })
        add(PrismMenuAction(if (saved) "取消收藏" else "收藏歌曲", if (saved) "heartFilled" else "heart",
            active = saved, enabled = !busy) { onDismiss(); mutate { repo.favorite(song, !saved) } })
        add(PrismMenuAction("添加到歌单", "list", navigates = true, keepOpen = true,
            enabled = !busy) { picking = true })
        if (loc.kind == FnKind.PLAYLIST_TRACKS) {
            add(PrismMenuAction("从歌单移除", "delete", destructive = true, enabled = !busy) {
                onDismiss()
                mutate { repo.playlistTrack(loc.parent, song, false) }
            })
        }
    })
}
