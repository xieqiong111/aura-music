package tv.prism.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.prism.ui.widgets.FocusAnchor
import tv.prism.library.MusicPlaylist
import tv.prism.library.Song
import tv.prism.library.SavedSubject
import tv.prism.ui.LibraryViewModel
import tv.prism.ui.LocalDeviceProfile
import tv.prism.ui.requestKeyboardModeIfRemote
import tv.prism.library.LibraryState
import tv.prism.ui.widgets.requestIfAttached
import tv.prism.ui.widgets.requestAfterScroll
import tv.prism.ui.widgets.LocalPrismColors
import tv.prism.ui.widgets.LocalListScrolling
import tv.prism.ui.widgets.upTo
import tv.prism.ui.widgets.PrismPageHead
import tv.prism.ui.widgets.PrismAction
import tv.prism.ui.widgets.focusAnchor
import tv.prism.ui.widgets.PrismLibraryTab
import tv.prism.ui.widgets.PlatformIcon
import tv.prism.sources.AccountFeedType
import tv.prism.sources.AccountPlaylistItem
import tv.prism.sources.MusicPlatform
import tv.prism.sources.Plugin
import tv.prism.sources.PluginAccountInfo
import tv.prism.sources.Plugins
import tv.prism.ui.widgets.PrismTrackHeader
import tv.prism.ui.widgets.PrismEmptyState
import tv.prism.ui.widgets.PrismTrackRow
import tv.prism.catalog.matchesSearchHistory
import tv.prism.ui.widgets.Input
import tv.prism.ui.widgets.PhoneFillButton
import tv.prism.ui.widgets.uniqueComposeKeys

internal data class LibraryPageFocus(
    val nav: FocusRequester,
    val mini: FocusRequester,
    val content: FocusAnchor,
    val header: FocusAnchor,
    val back: FocusAnchor,
    val empty: FocusAnchor,
    val playAll: FocusAnchor,
    val importPlaylist: FocusAnchor,
    val batchConfirm: FocusAnchor,
    val tabs: Map<String, FocusAnchor>,
    val playlists: LazyListState,
    val songs: LazyListState,
    val subjects: LazyListState,
    val cloud: LazyListState,
    val detailFor: (String) -> FocusRequester,
    val trackFor: (String) -> FocusRequester,
    val onFocused: (FocusRequester) -> Unit,
    val onCloudFocusRow: (FocusRequester, Int) -> Unit = { _, _ -> },
    val registerPlaylist: (MusicPlaylist, FocusRequester) -> Unit,
    val registerTrack: (Song, FocusRequester) -> Unit,
    val canAutoFocus: () -> Boolean = { true },
    val playerOpen: Boolean = false,
    val onAutoFocusDone: () -> Unit = {},
)

internal data class LibraryPageActions(
    val playSong: (Song) -> Unit,
    val playAll: (List<Song>) -> Unit,
    val openSubject: (SavedSubject) -> Unit,
    val openPlaylist: (String) -> Unit,
    val closePlaylist: () -> Unit,
    val importPlaylist: (FocusRequester) -> Unit,
    val fillOnPhone: (field: String, query: String, onReturn: () -> Unit, onQuery: (String) -> Unit) -> Unit,
    val discover: () -> Unit,
    val enterManage: () -> Unit,
    val exitManage: () -> Unit,
    val onBack: () -> Unit,
    val confirmSelection: () -> Unit,
    val showListMenu: (FocusRequester) -> Unit,
    val showTrackMenu: (Song, String) -> Unit,
    val showSubjectMenu: (SavedSubject, FocusRequester) -> Unit,
    val showPlaylistMenu: (MusicPlaylist, FocusRequester) -> Unit,
    val onOpenCloudLogin: () -> Unit = {},
    val onOpenCloudSourceConfig: (Plugin) -> Unit = {},
    val onOpenCloudFeed: (Plugin, AccountFeedType, String) -> Unit = { _, _, _ -> },
    val onOpenCloudPlaylist: (Plugin, AccountPlaylistItem, String) -> Unit = { _, _, _ -> },
    val onCloudPlaylistMenu: (Plugin, AccountPlaylistItem, FocusRequester) -> Unit = { _, _, _ -> },
)

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun LibraryPage(
    libraryViewModel: LibraryViewModel,
    libraryState: LibraryState,
    plugins: Plugins,
    readyCloudPlugins: List<Plugin>,
    needsLoginCloudPlugins: List<Plugin>,
    accountInfos: Map<String, PluginAccountInfo>,
    currentSongKey: String?,
    mvCapableIds: Set<String>,
    focus: LibraryPageFocus,
    actions: LibraryPageActions,
    gridColumns: Int = 6,
    cloudColumns: Int = gridColumns,
) {
    val ui by libraryViewModel.state.collectAsState()
    val selectedList = ui.list
    val libraryManage = ui.managing
    val librarySelected = ui.selected
    val showCloudTab = readyCloudPlugins.isNotEmpty()
    val showCloudLoginHint = readyCloudPlugins.isEmpty() && needsLoginCloudPlugins.isNotEmpty()
    val showingCloud = selectedList == "cloud" && showCloudTab
    val selectedCloudPlugin =
        if (showCloudTab)
            readyCloudPlugins.firstOrNull { it.id == ui.cloudSourceId } ?: readyCloudPlugins.first()
        else null
    val showingPlaylists = selectedList == "playlists"
    val isPlaylistDetail = selectedList.startsWith("playlist:")
    val selectedPlaylist =
        if (isPlaylistDetail)
            libraryState.playlists.firstOrNull { "playlist:${it.id}" == selectedList }
        else null
    val libraryTabKey =
        when {
            isPlaylistDetail -> "playlists"
            selectedList == "cloud" && !showCloudTab -> "playlists"
            else -> selectedList
        }
    val deviceProfile = LocalDeviceProfile.current
    val currentGridCols by rememberUpdatedState(gridColumns)
    val windowInfo = LocalWindowInfo.current
    val windowFocused = windowInfo.isWindowFocused
    val inputMode = LocalInputModeManager.current
    fun shouldAutoFocus(): Boolean =
        focus.canAutoFocus() && (!deviceProfile.touchFirst || inputMode.inputMode != InputMode.Touch)
    LaunchedEffect(selectedList, showCloudTab) {
        if (selectedList == "cloud" && !showCloudTab) {
            libraryViewModel.open("playlists")
            if (shouldAutoFocus() && windowInfo.isWindowFocused) {
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                repeat(4) {
                    withFrameNanos {}
                    if (!shouldAutoFocus() || !windowInfo.isWindowFocused) return@LaunchedEffect
                    if (focus.tabs["playlists"].requestIfAttached()) return@LaunchedEffect
                }
            }
        }
    }
    LaunchedEffect(selectedCloudPlugin?.id, showingCloud) {
        val resolvedId = selectedCloudPlugin?.id ?: return@LaunchedEffect
        if (showingCloud && ui.cloudSourceId != resolvedId) {
            libraryViewModel.selectCloudSource(resolvedId)
        }
    }
    LaunchedEffect(ui.openingPlaylist, selectedPlaylist?.id, windowFocused) {
        val id = ui.openingPlaylist ?: return@LaunchedEffect
        val playlist = selectedPlaylist
        if (playlist?.id != id) {
            if (libraryState.playlists.none { it.id == id }) libraryViewModel.finishPlaylistOpen(id)
            return@LaunchedEffect
        }
        if (!windowFocused) return@LaunchedEffect
        if (shouldAutoFocus()) {
            val attempts = if (playlist.songs.isEmpty()) 1 else 4
            repeat(attempts) {
                withFrameNanos {}
                if (!windowInfo.isWindowFocused) return@LaunchedEffect
                if (!shouldAutoFocus()) {
                    libraryViewModel.finishPlaylistOpen(id)
                    focus.onAutoFocusDone()
                    return@LaunchedEffect
                }
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                if (focus.content.requestIfAttached()) {
                    libraryViewModel.finishPlaylistOpen(id)
                    focus.onAutoFocusDone()
                    return@LaunchedEffect
                }
            }
            if (windowInfo.isWindowFocused && shouldAutoFocus()) {
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                focus.back.requestIfAttached()
            }
        }
        libraryViewModel.finishPlaylistOpen(id)
        focus.onAutoFocusDone()
    }
    LaunchedEffect(ui.returningPlaylist, windowFocused) {
        val id = ui.returningPlaylist ?: return@LaunchedEffect
        if (!windowFocused) return@LaunchedEffect
        val cols = currentGridCols.coerceAtLeast(1)
        val index = libraryState.playlists.indexOfFirst { it.id == id }
        if (shouldAutoFocus()) {
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            withFrameNanos {}
            if (!windowInfo.isWindowFocused) return@LaunchedEffect
            if (shouldAutoFocus()) {
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                val restored =
                    index >= 0 &&
                        focus.detailFor("playlist:$id").requestAfterScroll {
                            focus.playlists.scrollToItem(index / cols)
                        }
                if (!restored) focus.tabs["playlists"].requestIfAttached()
            }
        } else if (index >= 0) {
            withFrameNanos {}
            runCatching { focus.playlists.scrollToItem(index / cols) }
        }
        libraryViewModel.finishPlaylistReturn(id)
        focus.onAutoFocusDone()
    }
    LaunchedEffect(ui.returningCloudFocus, showingCloud, selectedCloudPlugin?.id, windowFocused) {
        val key = ui.returningCloudFocus ?: return@LaunchedEffect
        if (!showingCloud) {
            libraryViewModel.finishCloudFocusReturn()
            focus.onAutoFocusDone()
            return@LaunchedEffect
        }
        if (!windowFocused) return@LaunchedEffect
        if (shouldAutoFocus()) {
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            repeat(2) { withFrameNanos {} }
            if (!windowInfo.isWindowFocused) return@LaunchedEffect
            if (shouldAutoFocus()) {
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                val restored = focus.detailFor(key).requestAfterScroll {
                    if (key.startsWith("library-cloud-card:")) focus.cloud.scrollToItem(0)
                }
                if (!restored && !focus.content.requestIfAttached()) {
                    focus.tabs["cloud"].requestIfAttached()
                }
            }
        }
        libraryViewModel.finishCloudFocusReturn()
        focus.onAutoFocusDone()
    }
    val c = LocalPrismColors.current
    val scrollingList =
        when (selectedList) {
            "artists",
            "albums" -> focus.subjects
            "playlists" -> focus.playlists
            "cloud" -> focus.cloud
            else -> focus.songs
        }
    var findingSong by remember(selectedList) { mutableStateOf(false) }
    var query by remember(selectedList) { mutableStateOf("") }
    val filterButton = remember { FocusAnchor() }
    val filterInput = remember { FocusAnchor() }
    fun closeFilter() {
        if (!deviceProfile.touchFirst || inputMode.inputMode != InputMode.Touch) {
            filterButton.requestIfAttached()
        }
        findingSong = false
        query = ""
    }
    LaunchedEffect(libraryManage) {
        if (libraryManage) {
            findingSong = false
            query = ""
        }
    }
    CompositionLocalProvider(LocalListScrolling provides { scrollingList.isScrollInProgress }) {
        val backKey = Modifier.onPreviewKeyEvent { event ->
            if (event.key != Key.Back || (!findingSong && selectedPlaylist == null)) return@onPreviewKeyEvent false
            if (event.type == KeyEventType.KeyUp && !event.nativeKeyEvent.isCanceled) {
                if (findingSong) closeFilter() else actions.onBack()
            }
            true
        }
        Column(Modifier.fillMaxSize().then(backKey)) {
            // Each tab owns one kind of collection; album favorites are saved album entities.
            val showingSubjects = selectedList in setOf("artists", "albums")
            val subjectKind = if (selectedList == "artists") "artist" else "album"
            val visibleSubjects = libraryState.subjects.filter { it.kind == subjectKind }
            val savedSheets = libraryState.subjects.filter { it.kind == "sheet" }
            val songs =
                when {
                    showingSubjects -> emptyList()
                    selectedList == "recent" -> libraryState.recent
                    selectedPlaylist != null -> selectedPlaylist.songs
                    else -> libraryState.favorites
                }
            val listName =
                when {
                    selectedList == "recent" -> "最近播放"
                    selectedList == "artists" -> "收藏的歌手"
                    selectedList == "albums" -> "收藏的专辑"
                    selectedPlaylist != null -> selectedPlaylist.name
                    showingPlaylists -> "我的歌单"
                    else -> "收藏的歌曲"
                }
            val canFind = !libraryManage && !showingCloud && when {
                showingSubjects -> visibleSubjects.isNotEmpty()
                showingPlaylists -> libraryState.playlists.isNotEmpty() || savedSheets.isNotEmpty()
                else -> songs.isNotEmpty()
            }
            val filterActive = findingSong && canFind
            val term = if (filterActive) query.trim() else ""
            val findLabel = when {
                showingPlaylists -> "查找歌单"
                showingSubjects && subjectKind == "artist" -> "查找歌手"
                showingSubjects -> "查找专辑"
                else -> "查找歌曲"
            }
            val matches = filteredLibraryItems(songs, term.takeUnless { showingSubjects || showingPlaylists }.orEmpty()) { song, query ->
                matchesSearchHistory(song.title, query) || matchesSearchHistory(song.artist, query)
            }
            val subjectMatches = filteredLibraryItems(visibleSubjects, term.takeIf { showingSubjects }.orEmpty()) { subject, query ->
                matchesSearchHistory(subject.title, query)
            }
            val playlistTerm = term.takeIf { showingPlaylists }.orEmpty()
            val playlistMatches = filteredLibraryItems(libraryState.playlists, playlistTerm) { playlist, query ->
                matchesSearchHistory(playlist.name, query)
            }
            val sheetMatches = filteredLibraryItems(savedSheets, playlistTerm) { sheet, query ->
                matchesSearchHistory(sheet.title, query)
            }
            LaunchedEffect(filterActive) {
                if (filterActive) {
                    repeat(4) {
                        withFrameNanos {}
                        if (filterInput.requestIfAttached()) return@LaunchedEffect
                    }
                }
            }
            LaunchedEffect(term) {
                if (filterActive) scrollingList.scrollToItem(0)
            }
            val manageTargets =
                when {
                    showingCloud -> emptyList()
                    showingSubjects -> visibleSubjects.map { it.key }
                    showingPlaylists -> libraryState.playlists.map { it.id }
                    else -> songs.map { it.key }
                }
            val allChosen =
                manageTargets.isNotEmpty() && manageTargets.all { it in librarySelected }
            val headerEdges =
                Modifier.focusProperties {
                    if (selectedPlaylist != null) upTo(focus.back) else up = focus.nav
                    when {
                        focus.content.attached -> down = focus.content.requester
                        focus.empty.attached -> down = focus.empty.requester
                        else -> down = focus.mini
                    }
                }
            val batchVerb =
                when {
                    selectedList == "recent" -> "删除记录"
                    showingSubjects -> "移除收藏"
                    showingPlaylists -> "删除歌单"
                    selectedPlaylist != null -> "移出歌单"
                    else -> "取消收藏"
                }
            val batchUnit =
                when {
                    selectedList == "recent" -> "条"
                    showingSubjects || showingPlaylists -> "个"
                    else -> "首"
                }
            if (selectedPlaylist != null) {
                PrismPageHead("歌单详情") {
                    PrismAction(
                        "返回歌单",
                        { actions.closePlaylist() },
                        Modifier.focusAnchor(focus.back).focusProperties { up = focus.nav },
                    )
                }
            }
            val belowTabs =
                Modifier.focusProperties {
                    up = focus.nav
                    when {
                        focus.content.attached -> down = focus.content.requester
                        focus.empty.attached -> down = focus.empty.requester
                        focus.header.attached -> down = focus.header.requester
                        else -> down = focus.mini
                    }
                }
            /* The empty-collection exit keeps the same spot and padding
            across the five tabs; Up returns to the active tab. */
            val emptyActionEdges =
                Modifier.focusAnchor(focus.empty).focusProperties {
                    val tab = focus.tabs.getValue(libraryTabKey)
                    if (tab.attached) up = tab.requester
                    down = focus.mini
                }
            if (selectedPlaylist == null) {
                // Each category shows only its applicable actions; OK on a tab
                // enters the first available action.
                val canPlayAll = !showingCloud && !showingSubjects && !showingPlaylists && songs.isNotEmpty()
                val canImport = showingPlaylists
                val canManage = !showingCloud && manageTargets.isNotEmpty()
                val cloudRefreshFocus = remember { FocusAnchor() }
                val cloudSettingsFocus = remember { FocusRequester() }
                val cloudLoginFocus = remember { FocusAnchor() }
                val firstAction =
                    when {
                        showingCloud -> cloudRefreshFocus
                        libraryManage -> focus.header
                        canPlayAll -> focus.playAll
                        canFind -> filterButton
                        canImport -> focus.importPlaylist
                        canManage -> focus.header
                        else -> null
                    }
                /* Tabs and actions share one row: browse left, act right.
                ←/→ walk this row, ↓ enters the list, and the first row's
                ↑ returns to the active tab. */
                val collectionTabs =
                    listOf(
                        Triple("favorites", "歌曲", libraryState.favorites.size),
                        Triple(
                            "albums",
                            "专辑",
                            libraryState.subjects.count { it.kind == "album" },
                        ),
                        Triple(
                            "artists",
                            "歌手",
                            libraryState.subjects.count { it.kind == "artist" },
                        ),
                        Triple(
                            "playlists",
                            "歌单",
                            libraryState.playlists.size + savedSheets.size,
                        ),
                    )
                val recentTab = Triple("recent", "最近", libraryState.recent.size)
                val cloudTab = Triple("cloud", "云端", 0)
                val tabs = buildList {
                    addAll(collectionTabs)
                    add(recentTab)
                    if (showCloudTab) add(cloudTab)
                }
                val tabModifier: (String) -> Modifier = { id ->
                    Modifier.focusAnchor(focus.tabs.getValue(id))
                        .then(belowTabs)
                        .semantics { selected = selectedList == id }
                        .focusProperties {
                            val index = tabs.indexOfFirst { it.first == id }
                            left =
                                tabs.getOrNull(index - 1)?.let {
                                    focus.tabs.getValue(it.first).requester
                                } ?: FocusRequester.Cancel
                            right =
                                tabs.getOrNull(index + 1)?.let {
                                    focus.tabs.getValue(it.first).requester
                                }
                                    ?: firstAction?.takeIf { it.attached }?.requester
                                    ?: FocusRequester.Cancel
                        }
                        .onFocusChanged {
                            if (
                                it.isFocused &&
                                    inputMode.inputMode == InputMode.Keyboard &&
                                    libraryViewModel.state.value.returningPlaylist == null &&
                                    libraryViewModel.state.value.returningCloudFocus == null
                            )
                                libraryViewModel.open(id)
                        }
                }
                val tabLongPress: (String) -> (() -> Unit)? = { id ->
                    if (libraryManage || id == "cloud") null
                    else {
                        {
                            /* No menu when all three actions are unavailable —
                            an empty menu is worse than no response. */
                            val anyAction =
                                songs.isNotEmpty() ||
                                    showingPlaylists ||
                                    manageTargets.isNotEmpty()
                            if (anyAction) {
                                actions.showListMenu(focus.tabs.getValue(id).requester)
                            }
                        }
                    }
                }
                val renderTabs: @Composable RowScope.() -> Unit = {
                    collectionTabs.forEach { (id, label, count) ->
                        PrismLibraryTab(
                            label,
                            count,
                            selectedList == id,
                            {
                                if (selectedList != id) libraryViewModel.open(id)
                                else if (
                                    !firstAction.requestIfAttached() &&
                                        !focus.content.requestIfAttached()
                                ) {
                                    focus.empty.requestIfAttached()
                                }
                            },
                            modifier = tabModifier(id),
                            onLongPress = tabLongPress(id),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Box(
                        Modifier.padding(horizontal = 8.dp)
                            .width(1.dp)
                            .height(18.dp)
                            .background(c.foreground.copy(alpha = .14f))
                    )
                    PrismLibraryTab(
                        recentTab.second,
                        recentTab.third,
                        selectedList == recentTab.first,
                        {
                            if (selectedList != recentTab.first)
                                libraryViewModel.open(recentTab.first)
                            else if (
                                !firstAction.requestIfAttached() &&
                                    !focus.content.requestIfAttached()
                            ) {
                                focus.empty.requestIfAttached()
                            }
                        },
                        modifier = tabModifier(recentTab.first),
                        onLongPress = tabLongPress(recentTab.first),
                    )
                    if (showCloudTab) {
                        Box(
                            Modifier.padding(horizontal = 8.dp)
                                .width(1.dp)
                                .height(18.dp)
                                .background(c.foreground.copy(alpha = .14f))
                        )
                        PrismLibraryTab(
                            cloudTab.second,
                            cloudTab.third,
                            selectedList == cloudTab.first,
                            {
                                if (selectedList != cloudTab.first)
                                    libraryViewModel.open(cloudTab.first)
                                else if (!focus.content.requestIfAttached()) {
                                    firstAction.requestIfAttached()
                                }
                            },
                            modifier = tabModifier(cloudTab.first),
                            onLongPress = tabLongPress(cloudTab.first),
                        )
                    }
                }
                val renderActions: @Composable (Boolean) -> Unit = { inlineGap ->
                    if (showingCloud) {
                        PrismAction(
                            "刷新",
                            { libraryViewModel.bumpCloudRefresh() },
                            Modifier.focusAnchor(cloudRefreshFocus)
                                .then(headerEdges)
                                .focusProperties {
                                    left = focus.tabs.getValue("cloud").requester
                                    right = cloudSettingsFocus
                                },
                            icon = "refresh",
                        )
                        if (inlineGap) Spacer(Modifier.width(8.dp))
                        PrismAction(
                            "账号设置",
                            { selectedCloudPlugin?.let(actions.onOpenCloudSourceConfig) },
                            Modifier.focusRequester(cloudSettingsFocus)
                                .then(headerEdges)
                                .focusProperties {
                                    left = cloudRefreshFocus.requester
                                },
                            icon = "settings",
                        )
                    } else if (libraryManage) {
                        PrismAction(
                            if (allChosen) "取消全选" else "全选",
                            {
                                libraryViewModel.select(
                                    if (allChosen) emptySet() else manageTargets.toSet()
                                )
                            },
                            headerEdges,
                        )
                        if (inlineGap) Spacer(Modifier.width(8.dp))
                        PrismAction(
                            if (librarySelected.isNotEmpty())
                                "$batchVerb ${librarySelected.size} $batchUnit"
                            else batchVerb,
                            { actions.confirmSelection() },
                            modifier = Modifier.focusAnchor(focus.batchConfirm).then(headerEdges),
                            primary = librarySelected.isNotEmpty(),
                            enabled = librarySelected.isNotEmpty(),
                        )
                        if (inlineGap) Spacer(Modifier.width(8.dp))
                        PrismAction(
                            "退出管理",
                            { actions.exitManage() },
                            Modifier.focusAnchor(focus.header).then(headerEdges),
                        )
                    } else {
                        // Only the actions this category supports are shown;
                        // in empty lists they stay in place, disabled.
                        if (!showingSubjects && !showingPlaylists) {
                            PrismAction(
                                "播放全部",
                                { actions.playAll(songs) },
                                headerEdges
                                    .focusAnchor(focus.playAll)
                                    .then(
                                        if (firstAction === focus.playAll)
                                            Modifier.focusProperties {
                                                left = focus.tabs.getValue(libraryTabKey).requester
                                            }
                                        else Modifier
                                    ),
                                primary = canPlayAll,
                                enabled = canPlayAll,
                                icon = "play",
                            )
                            if (inlineGap) Spacer(Modifier.width(8.dp))
                        }
                        if (canFind) {
                            PrismAction(
                                if (filterActive) "收起查找" else findLabel,
                                { if (filterActive) closeFilter() else findingSong = true },
                                Modifier.focusAnchor(filterButton)
                                    .focusProperties {
                                        if (filterInput.attached) down = filterInput.requester
                                        if (firstAction === filterButton) left = focus.tabs.getValue(libraryTabKey).requester
                                    }
                                    .then(headerEdges),
                                icon = if (filterActive) "close" else "search",
                            )
                            if (inlineGap) Spacer(Modifier.width(8.dp))
                        }
                        if (showingPlaylists) {
                            PrismAction(
                                "导入歌单",
                                { actions.importPlaylist(focus.importPlaylist.requester) },
                                headerEdges
                                    .focusAnchor(focus.importPlaylist)
                                    .focusProperties {
                                        if (firstAction === focus.importPlaylist) {
                                            left = focus.tabs.getValue(libraryTabKey).requester
                                        }
                                        if (showCloudLoginHint && cloudLoginFocus.attached) {
                                            right = cloudLoginFocus.requester
                                        }
                                    },
                                enabled = canImport,
                                icon = "import",
                            )
                            if (inlineGap) Spacer(Modifier.width(8.dp))
                        }
                        if (showingPlaylists && showCloudLoginHint) {
                            PrismAction(
                                "登录同步云端",
                                actions.onOpenCloudLogin,
                                headerEdges
                                    .focusAnchor(cloudLoginFocus)
                                    .focusProperties {
                                        left = focus.importPlaylist.requester
                                        if (canManage && focus.header.attached) {
                                            right = focus.header.requester
                                        }
                                    },
                                icon = "qr",
                            )
                            if (inlineGap) Spacer(Modifier.width(8.dp))
                        }
                        PrismAction(
                            "管理",
                            { actions.enterManage() },
                            Modifier.focusAnchor(focus.header)
                                .then(headerEdges)
                                .then(
                                    when {
                                        showingPlaylists && showCloudLoginHint && cloudLoginFocus.attached ->
                                            Modifier.focusProperties { left = cloudLoginFocus.requester }
                                        firstAction === focus.header ->
                                            Modifier.focusProperties {
                                                left = focus.tabs.getValue(libraryTabKey).requester
                                            }
                                        else -> Modifier
                                    }
                                ),
                            enabled = canManage,
                            icon = "checklist",
                        )
                    }
                }
                @OptIn(ExperimentalLayoutApi::class)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 820.dp) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            renderTabs()
                            Spacer(Modifier.weight(1f))
                            renderActions(true)
                        }
                    } else {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                content = renderTabs,
                            )
                            FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                renderActions(false)
                            }
                        }
                    }
                }
                Text(
                    when {
                        libraryManage -> "确定键选择条目 · 返回键退出管理"
                        showingCloud -> "左右切换分类 · 确定键进入推荐或打开歌单 · 长按收藏歌单"
                        else -> "左右切换分类 · 确定键进入右侧操作 · 长按打开菜单"
                    },
                    color = c.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 6.dp),
                )
            }
            /* 歌单详情没有 tab 行，列表名和条目数留在这条标题里；
            tab 页的列表名与条数已经写在 tab 上，这里不再重复。 */
            if (selectedPlaylist != null) {
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PlatformIcon(MusicPlatform.CUSTOM, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    if (libraryManage) {
                        Text(
                            "管理",
                            color = c.accent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (librarySelected.isEmpty()) "选中条目后再处理"
                            else "已选 ${librarySelected.size} / ${manageTargets.size} $batchUnit",
                            color = c.muted,
                            fontSize = 11.sp,
                        )
                    } else {
                        Text(
                            listName,
                            color = c.foreground,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 320.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                showingSubjects -> "${visibleSubjects.size} 个"
                                showingPlaylists ->
                                    "${libraryState.playlists.size + savedSheets.size} 个"
                                else -> "${songs.size} 首"
                            },
                            color = c.muted,
                            fontSize = 11.sp,
                        )
                        /* Every row and card on this page answers a long hold (or the
                        MENU key) with its own menu; the hint earns its place only
                        when there is something to point at. */
                        if (manageTargets.isNotEmpty()) {
                            Spacer(Modifier.width(14.dp))
                            Text("长按确定键打开菜单", color = c.muted, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (libraryManage) {
                        PrismAction(
                            if (allChosen) "取消全选" else "全选",
                            {
                                libraryViewModel.select(
                                    if (allChosen) emptySet() else manageTargets.toSet()
                                )
                            },
                            headerEdges,
                        )
                        Spacer(Modifier.width(8.dp))
                        PrismAction(
                            if (librarySelected.isNotEmpty())
                                "$batchVerb ${librarySelected.size} $batchUnit"
                            else batchVerb,
                            { actions.confirmSelection() },
                            modifier = Modifier.focusAnchor(focus.batchConfirm).then(headerEdges),
                            primary = librarySelected.isNotEmpty(),
                            enabled = librarySelected.isNotEmpty(),
                        )
                        Spacer(Modifier.width(8.dp))
                        PrismAction(
                            "退出管理",
                            { actions.exitManage() },
                            Modifier.focusAnchor(focus.header).then(headerEdges),
                        )
                    } else {
                        val detailCanAct = manageTargets.isNotEmpty()
                        PrismAction(
                            "播放全部",
                            { actions.playAll(songs) },
                            headerEdges.then(
                                if (detailCanAct)
                                    Modifier.focusAnchor(focus.header).focusProperties {
                                        left = focus.back.requester
                                    }
                                else Modifier
                            ),
                            primary = true,
                            enabled = detailCanAct,
                            icon = "play",
                        )
                        Spacer(Modifier.width(8.dp))
                        if (canFind) {
                            PrismAction(
                                if (filterActive) "收起查找" else findLabel,
                                { if (filterActive) closeFilter() else findingSong = true },
                                Modifier.focusAnchor(filterButton)
                                    .focusProperties { if (filterInput.attached) down = filterInput.requester }
                                    .then(headerEdges),
                                icon = if (filterActive) "close" else "search",
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        PrismAction(
                            "管理",
                            { actions.enterManage() },
                            headerEdges,
                            enabled = detailCanAct,
                            icon = "checklist",
                        )
                        if (!detailCanAct) {
                            Spacer(Modifier.width(8.dp))
                            PrismAction(
                                "返回歌单",
                                { actions.closePlaylist() },
                                Modifier.focusAnchor(focus.header).then(headerEdges),
                            )
                        }
                    }
                }
            }
            if (filterActive) {
                val field = when {
                    showingPlaylists -> "输入歌单名"
                    showingSubjects && subjectKind == "artist" -> "输入歌手名"
                    showingSubjects -> "输入专辑名"
                    else -> "输入歌名或歌手"
                }
                LibraryFilterField(
                    query, { query = it }, field, filterInput, filterButton.requester, focus.content,
                    focus.mini, actions.fillOnPhone,
                )
            }
            if (showingCloud && selectedCloudPlugin != null) {
                LibraryCloudPanel(
                    readyPlugins = readyCloudPlugins,
                    selectedPlugin = selectedCloudPlugin,
                    accountInfos = accountInfos,
                    plugins = plugins,
                    refreshNonce = ui.cloudRefreshNonce,
                    listState = focus.cloud,
                    entryFocus = focus.content,
                    tabFocus = focus.tabs.getValue("cloud"),
                    miniFocus = focus.mini,
                    detailFocus = focus.detailFor,
                    onFocused = focus.onFocused,
                    onFocusRow = focus.onCloudFocusRow,
                    onSelectSource = libraryViewModel::selectCloudSource,
                    onOpenFeed = actions.onOpenCloudFeed,
                    onOpenPlaylist = actions.onOpenCloudPlaylist,
                    onPlaylistMenu = actions.onCloudPlaylistMenu,
                    onOpenSourceConfig = actions.onOpenCloudSourceConfig,
                    canAutoFocus = focus.canAutoFocus,
                    playerOpen = focus.playerOpen,
                    gridColumns = cloudColumns,
                )
            } else if (showingSubjects || showingPlaylists) {
                LibraryCollections(
                    subjectKind = subjectKind.takeIf { showingSubjects },
                    visibleSubjects = subjectMatches.orEmpty(),
                    filterInput = filterInput.takeIf { filterActive },
                    filterMessage = if (filterActive) {
                        when {
                            showingPlaylists && (playlistMatches == null || sheetMatches == null) -> "正在查找…"
                            showingPlaylists -> "没有匹配的歌单"
                            subjectMatches == null -> "正在查找…"
                            subjectKind == "artist" -> "没有匹配的歌手"
                            else -> "没有匹配的专辑"
                        }
                    } else null,
                    playlists = playlistMatches.orEmpty(),
                    savedSheets = sheetMatches.orEmpty(),
                    managing = libraryManage,
                    selectedKeys = librarySelected,
                    listState = if (showingSubjects) focus.subjects else focus.playlists,
                    libraryContentFocus = focus.content,
                    libraryHeaderFocus = focus.header,
                    tab = focus.tabs.getValue(libraryTabKey),
                    miniFocus = focus.mini,
                    emptyActionEdges = emptyActionEdges,
                    detailFocus = focus.detailFor,
                    onFocus = focus.onFocused,
                    registerPlaylist = focus.registerPlaylist,
                    onDiscover = actions.discover,
                    onImport = { actions.importPlaylist(focus.empty.requester) },
                    onPickSubject = { subject ->
                        if (libraryManage) libraryViewModel.toggle(subject.key)
                        else actions.openSubject(subject)
                    },
                    onSubjectMenu = actions.showSubjectMenu,
                    onPickPlaylist = {
                        if (libraryManage) libraryViewModel.toggle(it.id)
                        else actions.openPlaylist(it.id)
                    },
                    onPlaylistMenu = actions.showPlaylistMenu,
                    gridColumns = gridColumns,
                )
            } else {
                val favoriteKeys = remember(libraryState.favorites) {
                    libraryState.favorites.mapTo(HashSet()) { it.key }
                }
                LibraryTrackList(
                    songs = matches.orEmpty(),
                    highlight = term,
                    filterInput = filterInput.takeIf { filterActive },
                    managing = libraryManage,
                    selectedKeys = librarySelected,
                    currentSongKey = currentSongKey,
                    mvCapableIds = mvCapableIds,
                    favoriteKeys = if (selectedList == "favorites") emptySet() else favoriteKeys,
                    emptyMessage =
                        when {
                            matches == null -> "正在查找歌曲…"
                            filterActive -> "没有匹配的歌曲"
                            selectedPlaylist != null -> "这个歌单里还没有歌"
                            selectedList == "favorites" -> "播放时按收藏，歌曲会出现在这里"
                            else -> "播过的歌会自动记在这里"
                        },
                    emptyAction = if (selectedPlaylist == null && !filterActive) actions.discover else null,
                    emptyActionEdges = emptyActionEdges,
                    listState = focus.songs,
                    entry = focus.content,
                    tab =
                        focus.tabs.getValue(libraryTabKey).takeIf {
                            selectedPlaylist == null && !libraryManage
                        },
                    header = focus.header,
                    miniFocus = focus.mini,
                    trackFocus = focus.trackFor,
                    onFocus = focus.onFocused,
                    registerTrack = focus.registerTrack,
                    onPick = {
                        if (libraryManage) libraryViewModel.toggle(it.key) else actions.playSong(it)
                    },
                    onMenu = { actions.showTrackMenu(it, selectedList) },
                )
            }
        }
    }
}

@Composable
internal fun ColumnScope.LibraryTrackList(
    songs: List<Song>,
    highlight: String,
    filterInput: FocusAnchor?,
    managing: Boolean,
    selectedKeys: Set<String>,
    currentSongKey: String?,
    mvCapableIds: Set<String>,
    favoriteKeys: Set<String> = emptySet(),
    emptyMessage: String,
    emptyAction: (() -> Unit)?,
    emptyActionEdges: Modifier,
    listState: LazyListState,
    entry: FocusAnchor,
    tab: FocusAnchor?,
    header: FocusAnchor,
    miniFocus: FocusRequester,
    trackFocus: (String) -> FocusRequester,
    onFocus: (FocusRequester) -> Unit,
    registerTrack: (Song, FocusRequester) -> Unit,
    onPick: (Song) -> Unit,
    onMenu: (Song) -> Unit,
) {
    val c = LocalPrismColors.current
    Spacer(Modifier.height(8.dp))
    PrismTrackHeader(managing = managing)
    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = .5f)))
    if (songs.isEmpty()) {
        PrismEmptyState(
            emptyMessage,
            if (emptyAction != null) "去发现" else null,
            { emptyAction?.invoke() },
            emptyActionEdges,
            centered = true,
        )
    } else {
        val rowKeys = remember(songs) { uniqueComposeKeys(songs) { it.key } }
        LazyColumn(
            Modifier.weight(1f).padding(top = 4.dp, bottom = 10.dp),
            state = listState,
            contentPadding = PaddingValues(vertical = 6.dp),
        ) {
            itemsIndexed(songs, key = { index, _ -> rowKeys[index] }) { index, song ->
                val rowFocus = if (index == 0) entry.requester else trackFocus(song.key)
                registerTrack(song, rowFocus)
                val rowMenu: (() -> Unit)? = if (managing) null else { -> onMenu(song) }
                PrismTrackRow(
                    song,
                    index,
                    { onPick(song) },
                    modifier =
                        (if (index == 0)
                                Modifier.focusAnchor(entry).focusProperties {
                                    left = miniFocus
                                    if (index == songs.lastIndex) down = miniFocus
                                    when {
                                        filterInput != null -> upTo(filterInput)
                                        tab != null -> upTo(tab)
                                        else -> upTo(header)
                                    }
                                }
                            else Modifier.focusRequester(rowFocus).focusProperties {
                                left = miniFocus
                                if (index == songs.lastIndex) down = miniFocus
                            })
                            /* 迷你条按上回到离开时的那一行，而不是页首 tab。 */
                            .onFocusChanged { if (it.isFocused) onFocus(rowFocus) },
                    current = currentSongKey == song.key,
                    showMv = song.pluginId in mvCapableIds,
                    favorite = song.key in favoriteKeys,
                    onLongPress = rowMenu,
                    selected = if (managing) song.key in selectedKeys else null,
                    highlight = highlight,
                )
            }
        }
    }
}

@Composable
private fun LibraryFilterField(
    query: String,
    onQuery: (String) -> Unit,
    field: String,
    input: FocusAnchor,
    button: FocusRequester,
    results: FocusAnchor,
    mini: FocusRequester,
    fillOnPhone: (field: String, query: String, onReturn: () -> Unit, onQuery: (String) -> Unit) -> Unit,
) {
    val phone = remember { FocusAnchor() }
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Input(
            query, onQuery,
            if (android.os.Build.VERSION.SDK_INT >= 29) "${field}或拼音首字母" else field,
            Modifier.weight(1f).focusAnchor(input).focusProperties {
                up = button
                down = if (results.attached) results.requester else mini
                if (phone.attached) right = phone.requester
            },
            manualKeyboard = true,
            downTarget = results,
            onSubmit = { if (!results.requestIfAttached()) mini.requestFocus() },
        )
        PhoneFillButton(
            "手机代填查找关键词",
            {
                fillOnPhone(field, query, {
                    scope.launch {
                        repeat(2) { withFrameNanos {} }
                        phone.requestIfAttached()
                    }
                }, onQuery)
            },
            Modifier.focusAnchor(phone).focusProperties {
                if (input.attached) left = input.requester
                up = button
                down = if (results.attached) results.requester else mini
            },
        )
    }
}

@Composable
private fun <T> filteredLibraryItems(
    items: List<T>,
    term: String,
    matches: (T, String) -> Boolean,
): List<T>? = key(items, term) {
    produceState<List<T>?>(if (term.isEmpty()) items else null) {
        if (term.isNotEmpty()) {
            value = withContext(Dispatchers.Default) {
                items.filter {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    matches(it, term)
                }
            }
        }
    }.value
}
