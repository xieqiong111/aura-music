package tv.prism.ui.search

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.key.key
import kotlinx.coroutines.flow.first
import tv.prism.ui.widgets.AuraVisualTier
import tv.prism.ui.widgets.FocusAnchor
import tv.prism.ui.widgets.LocalFocusRevealInScroll
import tv.prism.ui.widgets.LocalAuraMotion
import tv.prism.ui.widgets.LocalAuraVisualTier
import tv.prism.ui.widgets.rememberEdgeBringIntoViewSpec
import tv.prism.library.Song
import tv.prism.sources.Plugin
import tv.prism.library.SavedSubject
import tv.prism.catalog.SearchEntity
import tv.prism.ui.LocalDeviceProfile
import tv.prism.ui.SearchViewModel
import tv.prism.ui.adaptiveSheetGridColumns
import tv.prism.ui.requestKeyboardModeIfRemote
import tv.prism.sources.Plugins
import tv.prism.library.LibraryState
import tv.prism.catalog.SearchSuggestion
import tv.prism.ui.widgets.LocalPrismColors
import tv.prism.ui.widgets.LocalListScrolling
import tv.prism.ui.widgets.rememberVerticalFocusSearch
import tv.prism.ui.widgets.requestIfAttached
import tv.prism.catalog.SearchSuggestions
import tv.prism.catalog.matchesSearchHistory
import tv.prism.ui.widgets.Input
import tv.prism.ui.widgets.focusAnchor
import tv.prism.ui.widgets.AuraIconButton
import tv.prism.ui.widgets.PhoneFillButton
import tv.prism.ui.widgets.PrismLink
import tv.prism.ui.widgets.PrismEmptyState
import tv.prism.ui.widgets.PrismAction
import tv.prism.ui.widgets.PlatformAction
import tv.prism.ui.widgets.upTo
import tv.prism.ui.widgets.leftTo
import tv.prism.ui.widgets.PrismSearchSuggestionCard
import tv.prism.ui.widgets.PrismSuggestionRow
import tv.prism.ui.widgets.PrismSheetCard
import tv.prism.ui.widgets.prismSheetCaptionHeight
import tv.prism.ui.widgets.keepFocusVisible
import tv.prism.ui.widgets.PrismTrackHeader
import tv.prism.ui.widgets.PrismTrackRow
import tv.prism.ui.widgets.horizontalStripWheelScroll
import tv.prism.ui.widgets.requestAfterScroll
import tv.prism.ui.widgets.uniqueComposeKeys

internal data class SearchPageFocus(
    val nav: FocusRequester,
    val mini: FocusRequester,
    val input: FocusAnchor,
    val source: FocusAnchor,
    val chips: FocusAnchor,
    val results: FocusAnchor,
    val more: FocusAnchor,
    val list: LazyListState,
    val scope: CoroutineScope,
    val memory: MutableState<Triple<FocusRequester, Int, Int>?>,
    val detailFor: (String) -> FocusRequester,
    val trackFor: (String) -> FocusRequester,
    val registerTrack: (Song, FocusRequester) -> Unit,
    val onFocused: (FocusRequester) -> Unit,
)

internal data class SearchPageActions(
    val submit: (query: String, append: Boolean) -> Unit,
    val useMusicType: () -> Unit,
    val changeType: (type: String, focusResults: Boolean) -> Unit,
    val selectSource: (String?) -> Unit,
    val toggleSource: (String?) -> Unit,
    val cancelResultsFocus: () -> Unit,
    val fillOnPhone: (draft: String, onReturn: () -> Unit) -> Unit,
    val clearHistory: (String) -> Unit,
    val openRecentArtist: (Plugin, SavedSubject) -> Unit,
    val addSource: () -> Unit,
    val play: (Song) -> Unit,
    val showTrackMenu: (Song) -> Unit,
    val openEntity: (String, SearchEntity) -> Unit,
    val showEntityMenu: (String, SearchEntity, FocusRequester) -> Unit,
)

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun SearchPage(
    searchViewModel: SearchViewModel,
    plugins: Plugins,
    activePlugins: List<Plugin>,
    pluginSignature: String,
    libraryState: LibraryState,
    searchTypeOptions: List<Pair<String, String>>,
    searchHistory: Map<String, List<String>>,
    recentArtists: List<SavedSubject>,
    hotSearchCache: MutableMap<String, Pair<Long, List<SearchSuggestion>>>,
    busy: Boolean,
    searchRunning: Boolean = false,
    playerOpen: Boolean,
    navBarFocused: Boolean,
    focusSearchResults: Boolean,
    currentSongKey: String?,
    mvCapableIds: Set<String>,
    focus: SearchPageFocus,
    actions: SearchPageActions,
) {
    val actionBlocked = busy && !searchRunning
    val ui by searchViewModel.state.collectAsState()
    val (
        keyword,
        searchFiltersOpen,
        searchTerm,
        results,
        entities,
        hasMore,
        searchType,
        searchSources) =
        ui
    val searchSuggestionsVisible =
        !busy && (keyword.isBlank() || keyword.trim() != searchTerm.trim())
    val pageScope = rememberCoroutineScope()
    val phoneFillFocus = remember { FocusAnchor() }
    val c = LocalPrismColors.current
    val deviceProfile = LocalDeviceProfile.current
    val inputMode = LocalInputModeManager.current
    fun shouldAutoFocus(): Boolean =
        !deviceProfile.touchFirst || inputMode.inputMode != InputMode.Touch
    fun search(query: String, append: Boolean = false) = actions.submit(query, append)
    CompositionLocalProvider(LocalListScrolling provides { focus.list.isScrollInProgress }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = adaptiveSheetGridColumns(maxWidth)
        val currentCols by rememberUpdatedState(cols)
        val suggestionCols = when {
            maxWidth < 460.dp -> 1
            maxWidth < 620.dp -> 2
            else -> 3
        }
        Column(Modifier.fillMaxSize()) {
            val focusScope = focus.scope
            val (searchRowLayout, focusSearchRow) = rememberVerticalFocusSearch()
            val localMusicMatches = remember(libraryState, searchTerm, searchType) {
                val term = searchTerm.trim()
                if (searchType != "music" || term.isEmpty()) emptyList()
                else (libraryState.favorites + libraryState.playlists.flatMap { it.songs } + libraryState.recent)
                    .distinctBy { it.key }
                    .filter { song ->
                        song.title.contains(term, ignoreCase = true) ||
                            song.artist.contains(term, ignoreCase = true) ||
                            song.album.contains(term, ignoreCase = true)
                    }
                    .take(10)
            }
            val favoriteKeys = remember(libraryState.favorites) {
                libraryState.favorites.mapTo(HashSet()) { it.key }
            }
            val displayMusicResults = remember(localMusicMatches, results, searchType) {
                if (searchType != "music" || localMusicMatches.isEmpty()) results
                else {
                    val localKeys = localMusicMatches.mapTo(HashSet()) { it.key }
                    localMusicMatches + results.filterNot { it.key in localKeys }
                }
            }
            val resultMotion = LocalAuraMotion.current
            val currentResultCount =
                if (searchType == "music") displayMusicResults.size else entities.size
            var moreFocused by
                remember(searchTerm, searchType, pluginSignature, searchSources) {
                    mutableStateOf(false)
                }
            var appendFromCount by
                remember(searchTerm, searchType, pluginSignature, searchSources) {
                    mutableIntStateOf(-1)
                }
            var countAtMoreFocus by
                remember(searchTerm, searchType, pluginSignature, searchSources) {
                    mutableIntStateOf(-1)
                }
            var pendingAppendFocusIndex by
                remember(searchTerm, searchType, pluginSignature, searchSources) {
                    mutableIntStateOf(-1)
                }
            val showMore =
                hasMore || moreFocused || appendFromCount >= 0 || pendingAppendFocusIndex >= 0
            suspend fun focusResultAt(rawIndex: Int): Boolean {
                val total = if (searchType == "music") displayMusicResults.size else entities.size
                if (total <= 0) {
                    focus.input.requestIfAttached()
                    return false
                }
                val idx = rawIndex.coerceIn(0, total - 1)
                val rowIdx = if (searchType == "music") idx else idx / currentCols
                fun targetRequester(): FocusRequester =
                    if (searchType == "music") {
                        if (idx == 0) focus.results.requester
                        else focus.trackFor(displayMusicResults[idx].key)
                    } else {
                        val entry = entities[idx]
                        focus.detailFor(searchEntityFocusKey(searchType, entry))
                    }
                return targetRequester().requestAfterScroll { focus.list.scrollToItem(rowIdx) }
            }
            fun focusLastResult() {
                val last = if (searchType == "music") displayMusicResults.lastIndex else entities.lastIndex
                if (last < 0) {
                    focus.input.requestIfAttached()
                    return
                }
                val target =
                    if (searchType == "music") {
                        if (last == 0) focus.results.requester
                        else focus.trackFor(displayMusicResults[last].key)
                    } else
                        entities[last].let {
                            focus.detailFor(searchEntityFocusKey(searchType, it))
                        }
                if (!focusSearchRow(Key.DirectionUp) { target }) {
                    focusScope.launch { focusResultAt(last) }
                }
            }
            // Keep the focused footer until focus has actually transferred to the new or last result.
            LaunchedEffect(appendFromCount, countAtMoreFocus, currentResultCount, busy, hasMore, moreFocused) {
                val baseline =
                    if (appendFromCount >= 0) appendFromCount
                    else if (moreFocused) countAtMoreFocus
                    else -1
                if (baseline >= 0 && currentResultCount > baseline) {
                    pendingAppendFocusIndex = baseline
                    appendFromCount = -1
                    countAtMoreFocus = -1
                } else if (
                    !busy &&
                        ((appendFromCount >= 0 && currentResultCount <= appendFromCount) ||
                            (!hasMore && moreFocused && pendingAppendFocusIndex < 0))
                ) {
                    pendingAppendFocusIndex = (currentResultCount - 1).coerceAtLeast(0)
                    appendFromCount = -1
                    countAtMoreFocus = -1
                }
            }
            LaunchedEffect(pendingAppendFocusIndex, playerOpen) {
                val target = pendingAppendFocusIndex
                if (target < 0 || playerOpen) return@LaunchedEffect
                try {
                    if (shouldAutoFocus()) focusResultAt(target)
                } finally {
                    if (pendingAppendFocusIndex == target) {
                        pendingAppendFocusIndex = -1
                        moreFocused = false
                    }
                }
            }
            val moreEdges =
                Modifier.onFocusChanged {
                        moreFocused = it.isFocused
                        if (it.isFocused) {
                            if (countAtMoreFocus < 0) countAtMoreFocus = currentResultCount
                        } else if (!busy && appendFromCount < 0 && pendingAppendFocusIndex < 0) {
                            countAtMoreFocus = -1
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                            appendFromCount = -1
                            countAtMoreFocus = -1
                            pendingAppendFocusIndex = -1
                            focusScope.coroutineContext.cancelChildren()
                            if (searchType == "music") {
                                focusLastResult()
                                true
                            } else false
                        } else false
                    }
                    .focusProperties { down = focus.mini }
            /* Pressing 搜索 is the end of typing. Leaving the IME up covers half the
            results you just asked for — the same mistake as opening a page and
            covering it with a dialog. */
            val ime = LocalSoftwareKeyboardController.current
            val firstSuggestionFocus = remember { FocusAnchor() }
            val clearHistoryFocus = remember { FocusAnchor() }
            // Source code/configuration and selection own the cache; each type has its own results.
            var hotTerms by
                remember(pluginSignature, searchSources) {
                    mutableStateOf<Map<String, List<SearchSuggestion>>>(emptyMap())
                }
            var hotLoading by remember(pluginSignature, searchSources) { mutableStateOf(false) }
            LaunchedEffect(pluginSignature, searchSources, searchType) {
                if (hotTerms.containsKey(searchType)) {
                    hotLoading = false
                    return@LaunchedEffect
                }
                val type = searchType
                val cacheKey = "${pluginSignature.hashCode()}:${searchSources.sorted()}:$type"
                hotSearchCache[cacheKey]
                    ?.takeIf { System.currentTimeMillis() - it.first in 0 until 10 * 60_000 }
                    ?.let {
                        hotTerms = hotTerms + (type to it.second)
                        hotLoading = false
                        return@LaunchedEffect
                    }
                val providers =
                    activePlugins
                        .filter {
                            it.capabilities.has("hotSearch") &&
                                (searchSources.isEmpty() || it.id in searchSources)
                        }
                hotLoading = providers.isNotEmpty()
                try {
                    val received = mutableMapOf<String, List<SearchSuggestion>>()
                    coroutineScope {
                        providers
                            .map { plugin ->
                                async {
                                    val items =
                                        try {
                                            val result =
                                                withTimeout(8000) {
                                                    plugins.client.call(
                                                        plugin.source,
                                                        plugin.variables,
                                                        "getHotSearch",
                                                        JSONArray().put(type),
                                                        plugin.id,
                                                    )
                                                }
                                                    as? JSONArray ?: JSONArray()
                                            SearchSuggestions.parse(result, plugin.displayName)
                                        } catch (
                                            e: kotlinx.coroutines.TimeoutCancellationException) {
                                            emptyList()
                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            emptyList()
                                        }
                                    received[plugin.id] = items
                                    val lists = providers.mapNotNull { received[it.id] }
                                    val interleaved = buildList {
                                        for (index in 0 until (lists.maxOfOrNull { it.size } ?: 0)) {
                                            for (list in lists) list.getOrNull(index)?.let(::add)
                                        }
                                    }
                                    hotTerms = hotTerms + (type to interleaved)
                                }
                            }
                            .awaitAll()
                    }
                    val terms = hotTerms[type].orEmpty()
                    if (terms.isNotEmpty())
                        hotSearchCache[cacheKey] = System.currentTimeMillis() to terms
                    while (hotSearchCache.size > 16) hotSearchCache.remove(
                        hotSearchCache.keys.first()
                    )
                } finally {
                    hotLoading = false
                }
            }
            val visibleHot = hotTerms[searchType].orEmpty()
            val typeHistory = searchHistory[searchType].orEmpty()
            val libraryTerms =
                remember(libraryState, searchType) {
                    SearchSuggestions.local(searchType, libraryState)
                }
            val localTerms =
                remember(keyword, searchHistory, libraryTerms, searchType) {
                    val history = typeHistory.map { SearchSuggestion(it, badge = "历史") }
                    (history + libraryTerms)
                        .filter { keyword.isBlank() || matchesSearchHistory(it.keyword, keyword) }
                        .distinctBy { it.keyword.lowercase(java.util.Locale.ROOT) }
                        .take(12)
                }
            val availableSuggestions =
                remember(
                    keyword,
                    visibleHot,
                    localTerms,
                    recentArtists,
                    activePlugins,
                    searchSources,
                    searchType,
                ) {
                    val direct =
                        if (searchType == "artist")
                            recentArtists
                                .filter { artist ->
                                    activePlugins.any { it.id == artist.pluginId } &&
                                        (searchSources.isEmpty() ||
                                            artist.pluginId in searchSources) &&
                                        (keyword.isBlank() ||
                                            matchesSearchHistory(artist.title, keyword))
                                }
                                .map {
                                    SearchSuggestion(
                                        it.title,
                                        artwork = it.artwork,
                                        subtitle = it.sourceName,
                                        badge = "最近打开",
                                        artist = it,
                                    )
                                }
                        else emptyList()
                    val hotMatches = SearchSuggestions.matchHot(visibleHot, keyword)
                    val candidates = if (keyword.isBlank()) direct + hotMatches + localTerms
                        else hotMatches + direct + localTerms
                    candidates.distinctBy { it.keyword.lowercase(java.util.Locale.ROOT) }.take(12)
                }
            // Network arrivals must not replace the card currently under the remote.
            var pinnedSuggestions by
                remember(searchType, keyword, pluginSignature, searchSources) {
                    mutableStateOf<List<SearchSuggestion>?>(null)
                }
            val suggestionRows =
                remember(pinnedSuggestions, availableSuggestions) {
                    val pinned = pinnedSuggestions
                    if (pinned == null) availableSuggestions
                    else
                        (pinned +
                            availableSuggestions.filterNot { item ->
                                pinned.any { it.keyword.equals(item.keyword, ignoreCase = true) }
                            })
                            .take(12)
                }
            fun selectSuggestion(item: SearchSuggestion) {
                ime?.hide()
                if (shouldAutoFocus()) focus.input.requestIfAttached()
                val artist = item.artist
                val plugin = activePlugins.firstOrNull { it.id == artist?.pluginId }
                if (artist != null && plugin != null) actions.openRecentArtist(plugin, artist)
                else {
                    searchViewModel.editDraft(item.keyword)
                    if (!busy) search(item.keyword)
                }
            }
            val suggestionsVisible = searchSuggestionsVisible
            /* 下键总要落到真实节点：联想与结果都可能为空，逐个退让到迷你条。 */
            val searchContentFocus =
                when {
                    suggestionsVisible && firstSuggestionFocus.attached -> firstSuggestionFocus
                    focus.results.attached -> focus.results
                    focus.more.attached -> focus.more
                    firstSuggestionFocus.attached -> firstSuggestionFocus
                    else -> focus.results
                }
            val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
            var firstResultFocused by remember { mutableStateOf(false) }
            /* Unmounting the previous page (e.g. HomePage) transiently drops Compose focus onto TopNavigation
               before LazyColumn attaches row 0; allow one-shot reclaim when SearchPage mounted with focusSearchResults. */
            var reclaimNavOnMount by remember { mutableStateOf(focusSearchResults && !navBarFocused) }
            val blockedByNav = navBarFocused && !reclaimNavOnMount
            LaunchedEffect(
                windowFocused,
                focusSearchResults,
                busy,
                displayMusicResults.isNotEmpty(),
                entities.isNotEmpty(),
                hasMore,
                blockedByNav,
                searchFiltersOpen,
            ) {
                if (!windowFocused || !focusSearchResults || blockedByNav || playerOpen || searchFiltersOpen)
                    return@LaunchedEffect
                if (displayMusicResults.isEmpty() && entities.isEmpty() && busy) return@LaunchedEffect
                if (!shouldAutoFocus()) {
                    if (displayMusicResults.isNotEmpty() || entities.isNotEmpty() || hasMore) {
                        focus.list.scrollToItem(0)
                    }
                    reclaimNavOnMount = false
                    actions.cancelResultsFocus()
                    return@LaunchedEffect
                }
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                if (displayMusicResults.isNotEmpty() || entities.isNotEmpty() || hasMore) {
                    focus.list.scrollToItem(0)
                    /* 首条可能同帧还没挂上；确认焦点真落到结果首行后再清标记，失败退回输入框。 */
                    repeat(16) {
                        withFrameNanos {}
                        if (!shouldAutoFocus()) {
                            reclaimNavOnMount = false
                            actions.cancelResultsFocus()
                            return@LaunchedEffect
                        }
                        inputMode.requestKeyboardModeIfRemote(deviceProfile)
                        if (focus.results.requestIfAttached()) {
                            withFrameNanos {}
                            if (firstResultFocused) {
                                reclaimNavOnMount = false
                                actions.cancelResultsFocus()
                                return@LaunchedEffect
                            }
                        }
                    }
                    focus.input.requestIfAttached()
                } else {
                    withFrameNanos {}
                    focus.input.requestIfAttached()
                }
                reclaimNavOnMount = false
                actions.cancelResultsFocus()
            }
            /* Only offer types some enabled source can answer. A type that every
            source ignores would always land on an empty list. */
            LaunchedEffect(searchTypeOptions) {
                if (searchTypeOptions.none { it.first == searchType }) actions.useMusicType()
            }
            /* 输入框下行落到当前激活的 tab 而不是第一个：进入 tab 行本身不切换
            类型，横向移动才实时切换。
            锚点按类型常驻：`searchTypeOptions` 会随启用音源的能力变化，
            若跟着它重建 FocusRequester，旧节点释放后结果行还握着旧值，
            按键时 Compose 会抛「FocusRequester is not initialized」。 */
            val chipAnchors = remember { mutableMapOf<String, FocusAnchor>() }
            fun chipAnchor(type: String): FocusAnchor = chipAnchors.getOrPut(type) { FocusAnchor() }
            fun chipRequester(type: String): FocusRequester? =
                chipAnchor(type).takeIf { it.attached }?.requester
            /* 结果首行锚点随滚动被回收后 down 边消失，几何搜索会把焦点带到
            同排右侧（音源入口）或任意卡片；按 down 时先滚回页首再点名。 */
            fun revealOnDown(target: FocusAnchor): Modifier =
                Modifier.onPreviewKeyEvent { event ->
                    if (
                        event.type == KeyEventType.KeyDown &&
                            event.key == Key.DirectionDown &&
                            !target.attached
                    ) {
                        focusScope.coroutineContext.cancelChildren()
                        focusScope.launch {
                            val reached =
                                target.requester.requestAfterScroll {
                                    if (
                                        !suggestionsVisible &&
                                            (displayMusicResults.isNotEmpty() || entities.isNotEmpty())
                                    )
                                        focus.list.scrollToItem(0)
                                }
                            /* 迷你条是这一屏最后的落点，它总在。 */
                            if (
                                !reached &&
                                    !runCatching {
                                            focus.mini.requestFocus()
                                            true
                                        }
                                        .getOrDefault(false)
                            ) {
                                focus.input.requestIfAttached()
                            }
                        }
                        true
                    } else false
                }
            // Keep the column across rows; the last row exits to the footer or mini player.
            fun stepRows(
                index: Int,
                unit: Int,
                total: Int,
                requester: (Int) -> FocusRequester,
            ): Modifier =
                Modifier.onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val delta =
                        when (event.key) {
                            Key.DirectionUp -> -1
                            Key.DirectionDown -> 1
                            else -> return@onPreviewKeyEvent false
                        }
                    val nextRow = index / unit + delta
                    if (nextRow < 0) return@onPreviewKeyEvent false
                    if (nextRow > (total - 1) / unit) {
                        return@onPreviewKeyEvent focusSearchRow(Key.DirectionDown) {
                            if (unit == 1 && showMore) focus.more.requester else focus.mini
                        }
                    }
                    val next = (nextRow * unit + index % unit).coerceAtMost(total - 1)
                    focusScope.coroutineContext.cancelChildren()
                    if (unit > 1) {
                        if (!runCatching { requester(next).requestFocus() }.getOrDefault(false)) {
                            focusScope.launch {
                                requester(next).requestAfterScroll { focus.list.scrollToItem(nextRow) }
                            }
                        }
                        true
                    } else focusSearchRow(event.key) { requester(next) }
                }
            /* Input first, then the source row. The source is a filter on the
            search, not a separate page — you pick it before you type, because
            switching it afterwards silently changes what you're looking at. */
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Input(
                    keyword,
                    searchViewModel::editDraft,
                    "搜索歌曲、歌手、专辑或歌单",
                    Modifier.weight(1f).focusAnchor(focus.input).focusProperties {
                        /* The list below changes shape, so name the first row
                        explicitly instead of trusting geometry. While a
                        search is still loading there is nothing below yet;
                        letting the geometric search run would drop focus
                        onto the mini player, which is hard to climb back
                        from. Keep the remote in the field until a list
                        exists. */
                        /* 下键直达联想／结果；类型条从内容区按上回去。 */
                        if (searchContentFocus.attached) down = searchContentFocus.requester
                        else chipRequester(searchType)?.let { down = it }
                        up = focus.nav
                    },
                    manualKeyboard = true,
                    onSubmit = { if (!busy && keyword.isNotBlank()) search(keyword) },
                    downTarget =
                        if (searchContentFocus.attached) searchContentFocus
                        else chipAnchor(searchType),
                )
                AuraIconButton(
                    "search",
                    if (busy) "搜索中" else "搜索",
                    {
                        /* Do not clearFocus here: this button already holds focus, and
                        clearing it leaves the whole screen without a focus target.
                        Hiding the IME is enough to get it out of the way. */
                        if (!busy) {
                            ime?.hide()
                            if (keyword.isBlank()) {
                                if (shouldAutoFocus()) focus.input.requestIfAttached()
                            } else search(keyword)
                        }
                    },
                    Modifier.focusProperties {
                            if (searchContentFocus.attached) down = searchContentFocus.requester
                            up = focus.nav
                        }
                        .then(revealOnDown(searchContentFocus)),
                    primary = true,
                )
                PhoneFillButton(
                    "手机代填搜索词",
                    {
                        actions.fillOnPhone(keyword) {
                            pageScope.launch {
                                repeat(2) { withFrameNanos {} }
                                if (shouldAutoFocus() && !phoneFillFocus.requestIfAttached()) focus.input.requestIfAttached()
                            }
                        }
                    },
                    Modifier.focusAnchor(phoneFillFocus).focusProperties {
                        up = focus.nav
                        if (searchContentFocus.attached) down = searchContentFocus.requester
                    }.then(revealOnDown(searchContentFocus)),
                )
            }
            /* Filters are footnotes: source sits at the left edge so pressing Up -> Left
            from song results reaches it in one step, and type pills switch on OK rather than
            focus traversal so crossing 歌手 / 专辑 / 歌单 never fires unwanted searches. */
            val sourceRowState = rememberLazyListState()
            val firstSelectedSourceIndex =
                remember(activePlugins, searchSources) {
                    if (searchSources.isEmpty()) -1
                    else activePlugins.indexOfFirst { it.id in searchSources }
                }
            val filterReturnAnchor =
                if (searchFiltersOpen) focus.chips else chipAnchor(searchType)
            val sourceSummary =
                when {
                    searchSources.isEmpty() -> "全部音源"
                    searchSources.size == 1 ->
                        activePlugins.firstOrNull { it.id in searchSources }?.displayName ?: "音源 1"
                    else -> "音源 ${searchSources.size}"
                }
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tier = LocalAuraVisualTier.current
                val sourceChevDeg by androidx.compose.animation.core.animateFloatAsState(
                    if (searchFiltersOpen) 180f else 0f,
                    androidx.compose.animation.core.tween(
                        if (tier == AuraVisualTier.Lite || !resultMotion) 0 else 200,
                        easing = androidx.compose.animation.core.FastOutSlowInEasing,
                    ),
                    label = "source filter chevron",
                )
                PrismLink(
                    sourceSummary,
                    {
                        /* Opening the row is an invitation to use it, so hand the remote to
                        the chips — but only on the press that opened it. */
                        val open = !searchFiltersOpen
                        searchViewModel.showFilters(open)
                        if (open) actions.cancelResultsFocus()
                        if (open)
                            pageScope.launch {
                                val targetChip = if (firstSelectedSourceIndex >= 0) firstSelectedSourceIndex + 1 else 0
                                repeat(2) { withFrameNanos {} }
                                sourceRowState.scrollToItem(targetChip)
                                withFrameNanos {}
                                if (shouldAutoFocus()) focus.chips.requestIfAttached()
                            }
                    },
                    Modifier.focusAnchor(focus.source)
                        .focusProperties {
                            if (focus.input.attached) up = focus.input.requester
                            left = FocusRequester.Cancel
                            right =
                                searchTypeOptions.firstOrNull()?.let { chipRequester(it.first) }
                                    ?: FocusRequester.Cancel
                            if (searchFiltersOpen && focus.chips.attached)
                                down = focus.chips.requester
                            else if (searchContentFocus.attached)
                                down = searchContentFocus.requester
                        }
                        .then(
                            revealOnDown(
                                if (searchFiltersOpen) focus.chips else searchContentFocus
                            )
                        ),
                    active = searchFiltersOpen || searchSources.isNotEmpty(),
                    trailingIcon = "chev",
                    trailingRotation = sourceChevDeg,
                )
                Box(
                    Modifier.padding(horizontal = 8.dp)
                        .width(1.dp)
                        .height(14.dp)
                        .background(c.foreground.copy(alpha = .14f)),
                )
                Text(
                    "类型",
                    color = c.muted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(end = 6.dp),
                )
                searchTypeOptions.forEachIndexed { index, (type, label) ->
                    PrismLink(
                        label,
                        {
                            if (searchType != type) {
                                if (!actionBlocked) actions.changeType(type, false)
                            } else {
                                val target = if (searchFiltersOpen) focus.chips else searchContentFocus
                                target.requestIfAttached()
                            }
                        },
                        Modifier.focusAnchor(chipAnchor(type))
                            .focusProperties {
                                if (focus.input.attached) up = focus.input.requester
                                left =
                                    if (index == 0) focus.source.requester
                                    else
                                        chipRequester(searchTypeOptions[index - 1].first)
                                            ?: focus.source.requester
                                right =
                                    if (index < searchTypeOptions.lastIndex)
                                        chipRequester(searchTypeOptions[index + 1].first)
                                            ?: FocusRequester.Cancel
                                    else if (clearHistoryFocus.attached) clearHistoryFocus.requester
                                    else FocusRequester.Cancel
                                val target =
                                    if (searchFiltersOpen) focus.chips else searchContentFocus
                                if (target.attached) down = target.requester
                            }
                            .then(
                                revealOnDown(
                                    if (searchFiltersOpen) focus.chips else searchContentFocus
                                )
                            ),
                        active = searchType == type,
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Spacer(Modifier.weight(1f))
                if (searchFiltersOpen && activePlugins.size > 1) {
                    Text(
                        "短按单选 · 长按多选",
                        color = c.muted,
                        fontSize = 11.sp,
                    )
                }
            }
            if (searchFiltersOpen) {
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("音源", color = c.muted, fontSize = 10.sp, modifier = Modifier.width(30.dp))
                    LazyRow(
                        modifier = Modifier.horizontalStripWheelScroll(sourceRowState, pageScope),
                        state = sourceRowState,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        val chipVerticalEdges =
                            Modifier.focusProperties {
                                    if (focus.source.attached) up = focus.source.requester
                                    else if (focus.input.attached) up = focus.input.requester
                                    if (searchContentFocus.attached) down = searchContentFocus.requester
                                }
                                .then(revealOnDown(searchContentFocus))
                        item {
                            PrismAction(
                                "全部音源",
                                { if (!actionBlocked) actions.selectSource(null) },
                                Modifier.then(
                                        if (firstSelectedSourceIndex < 0) Modifier.focusAnchor(focus.chips)
                                        else Modifier
                                    )
                                    .then(chipVerticalEdges)
                                    .focusProperties {
                                        left = FocusRequester.Cancel
                                        if (activePlugins.isEmpty()) right = FocusRequester.Cancel
                                    },
                                trailingIcon = if (searchSources.isEmpty()) "check" else null,
                                active = searchSources.isEmpty(),
                            )
                        }
                        itemsIndexed(activePlugins) { chipIndex, p ->
                            val platform = p.platform
                            val name = p.displayName
                            val isSelected = p.id in searchSources
                            PlatformAction(
                                platform,
                                name,
                                Modifier.then(
                                        if (chipIndex == firstSelectedSourceIndex)
                                            Modifier.focusAnchor(focus.chips)
                                        else Modifier
                                    )
                                    .then(chipVerticalEdges)
                                    .focusProperties {
                                        if (chipIndex == activePlugins.lastIndex)
                                            right = FocusRequester.Cancel
                                    },
                                active = isSelected,
                                onLongPress = { if (!actionBlocked) actions.toggleSource(p.id) },
                            ) {
                                /* Short press switches directly to this source; long press
                                toggles multi-source combinations. Focus stays on the chip. */
                                if (!actionBlocked) actions.selectSource(p.id)
                            }
                        }
                        if (activePlugins.isEmpty()) {
                            item {
                                PrismAction(
                                    "添加音源",
                                    actions.addSource,
                                    chipVerticalEdges.focusProperties { right = FocusRequester.Cancel },
                                )
                            }
                        }
                    }
                }
            }
            if (suggestionsVisible) {
                /* On a remote the suggestions are a list, not a row of chips: Down
                moves into it and OK runs that search. A table header above an
                empty table was noise, so it only exists with real results. */
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (keyword.isNotBlank()) "搜索联想"
                        else if (suggestionRows.any { it.badge == "热搜" })
                            when (searchType) {
                                "artist" -> "热门歌手与最近搜索"
                                "album" -> "热门专辑与最近搜索"
                                "sheet" -> "热门歌单与最近搜索"
                                else -> "热搜与最近"
                            }
                        else
                            when (searchType) {
                                "artist" -> "常听歌手与最近搜索"
                                "album" -> "曲库专辑与最近搜索"
                                "sheet" -> "收藏歌单与最近搜索"
                                else -> "常听与最近"
                            },
                        color = c.foreground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(8.dp))
                    if (hotLoading || suggestionRows.isNotEmpty())
                        Text(
                            if (hotLoading) "正在获取热门内容…"
                            else if (suggestionRows.any { it.artist != null }) "最近打开可直达歌手页"
                            else "确定即搜索",
                            color = c.muted,
                            fontSize = 11.sp,
                        )
                    Spacer(Modifier.weight(1f))
                    if (
                        typeHistory.isNotEmpty() ||
                            (searchType == "artist" && recentArtists.isNotEmpty())
                    ) {
                        /* 联想区是独立焦点组，几何搜索进不去：上下都点名。 */
                        PrismLink(
                            "清空历史",
                            {
                                actions.clearHistory(searchType)
                                pinnedSuggestions = null
                                pageScope.launch {
                                    repeat(2) { withFrameNanos {} }
                                    if (
                                        shouldAutoFocus() &&
                                            !firstSuggestionFocus.requestIfAttached() &&
                                            !chipAnchor(searchType).requestIfAttached()
                                    ) {
                                        focus.input.requestIfAttached()
                                    }
                                }
                            },
                            Modifier.focusAnchor(clearHistoryFocus).focusProperties {
                                upTo(filterReturnAnchor, chipAnchor(searchType), focus.source, focus.input)
                                val lastTypeChip =
                                    searchTypeOptions.lastOrNull()?.first?.let(::chipAnchor)
                                leftTo(lastTypeChip, chipAnchor(searchType), focus.source, focus.input)
                                right = FocusRequester.Cancel
                                if (searchContentFocus.attached) down = searchContentFocus.requester
                            },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (suggestionRows.isEmpty() && hotLoading) {
                    SearchPlaceholder(
                        cards = keyword.isBlank() && searchType != "music",
                        portrait = searchType == "artist",
                        columns = if (keyword.isBlank() && searchType != "music") suggestionCols else 4,
                        rows = if (keyword.isBlank() && searchType != "music") 3 else 5,
                        suggestionCards = keyword.isBlank() && searchType != "music",
                    )
                } else if (suggestionRows.isEmpty())
                    Text(
                        if (keyword.isBlank()) "还没有搜索记录。用遥控器输入，或扫码用手机遥控搜索"
                        else "没有匹配的联想，按搜索键直接搜索「$keyword」",
                        color = c.muted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                else
                    Column(
                        Modifier.weight(1f)
                            .onFocusChanged {
                                pinnedSuggestions =
                                    if (it.hasFocus) pinnedSuggestions ?: availableSuggestions
                                    else null
                            }
                            .focusGroup()
                            .padding(bottom = 10.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (keyword.isBlank() && searchType != "music")
                            suggestionRows.chunked(suggestionCols).forEachIndexed { rowIndex, group ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    group.forEachIndexed { columnIndex, item ->
                                        val suggestionFocus =
                                            remember(
                                                item.keyword,
                                                item.badge,
                                                rowIndex,
                                                columnIndex,
                                            ) {
                                                FocusRequester()
                                            }
                                        PrismSearchSuggestionCard(
                                            item,
                                            searchType,
                                            { selectSuggestion(item) },
                                            Modifier.weight(1f)
                                                .focusRequester(suggestionFocus)
                                                .then(
                                                    if (rowIndex == 0 && columnIndex == 0)
                                                        Modifier.focusAnchor(firstSuggestionFocus)
                                                    else Modifier
                                                )
                                                .focusProperties {
                                                    if (rowIndex == 0)
                                                        upTo(
                                                            filterReturnAnchor,
                                                            clearHistoryFocus,
                                                            focus.source,
                                                            focus.input,
                                                        )
                                                    if (rowIndex == 0 && columnIndex == group.lastIndex && clearHistoryFocus.attached)
                                                        right = clearHistoryFocus.requester
                                                    if (rowIndex == suggestionRows.lastIndex / suggestionCols)
                                                        down = focus.mini
                                                }
                                                .onFocusChanged {
                                                    if (it.isFocused)
                                                        focus.onFocused(suggestionFocus)
                                                },
                                        )
                                    }
                                    repeat(suggestionCols - group.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        else
                            suggestionRows.forEachIndexed { index, item ->
                                val suggestionFocus =
                                    remember(item.keyword, item.badge, index) { FocusRequester() }
                                PrismSuggestionRow(
                                    item.title,
                                    item.badge,
                                    /* The row that was focused vanishes once the list collapses;
                                    hand focus back to the field so Down still reaches results. */
                                    { selectSuggestion(item) },
                                    Modifier.focusRequester(suggestionFocus)
                                        .then(
                                            if (index == 0)
                                                Modifier.focusAnchor(firstSuggestionFocus)
                                            else Modifier
                                        )
                                        .focusProperties {
                                            if (index == 0) {
                                                upTo(
                                                    filterReturnAnchor,
                                                    clearHistoryFocus,
                                                    focus.source,
                                                    focus.input,
                                                )
                                                if (clearHistoryFocus.attached)
                                                    right = clearHistoryFocus.requester
                                            }
                                            if (index == suggestionRows.lastIndex) down = focus.mini
                                        }
                                        .onFocusChanged {
                                            if (it.isFocused) focus.onFocused(suggestionFocus)
                                        },
                                    artwork = item.artwork,
                                    subtitle = item.subtitle,
                                )
                            }
                    }
            } else {
                SearchResults(
                    SearchResultsState(
                        searchType,
                        keyword,
                        displayMusicResults,
                        localMusicMatches.size,
                        entities,
                        busy,
                        hasMore,
                        showMore,
                        currentSongKey,
                        mvCapableIds,
                        favoriteKeys,
                    ),
                    SearchResultsFocus(
                        focus.list,
                        focus.mini,
                        focus.results,
                        focus.more,
                        filterReturnAnchor,
                        focus.input,
                        searchRowLayout,
                        moreEdges,
                        focus.detailFor,
                        focus.trackFor,
                        ::stepRows,
                        focus.memory,
                        focus.registerTrack,
                        onEntryFocusChanged = { firstResultFocused = it },
                    ),
                    onPlay = actions.play,
                    onTrackMenu = actions.showTrackMenu,
                    onOpenEntity = { actions.openEntity(searchType, it) },
                    onEntityMenu = { entity, requester ->
                        actions.showEntityMenu(searchType, entity, requester)
                    },
                    onLoadMore = {
                        if (!busy && hasMore) {
                            appendFromCount = currentResultCount
                            actions.cancelResultsFocus()
                            search(searchTerm, append = true)
                        }
                    },
                    columns = cols,
                )
            }
        }
        }
    }
}

internal fun searchEntityFocusKey(searchType: String, entry: SearchEntity): String {
    val id =
        entry.data.optString("id").ifBlank {
            entry.data.optString("title").ifBlank { entry.data.optString("name") }
        }
    return "$searchType:${entry.pluginId}:$id"
}

internal data class SearchResultsState(
    val type: String,
    val keyword: String,
    val results: List<Song>,
    val localCount: Int,
    val entities: List<SearchEntity>,
    val busy: Boolean,
    val hasMore: Boolean,
    val showMore: Boolean,
    val currentSongKey: String?,
    val mvCapableIds: Set<String>,
    val favoriteKeys: Set<String> = emptySet(),
)

internal data class SearchResultsFocus(
    val list: LazyListState,
    val mini: FocusRequester,
    val entry: FocusAnchor,
    val more: FocusAnchor,
    val chip: FocusAnchor,
    val input: FocusAnchor,
    val rowLayout: Modifier,
    val moreEdges: Modifier,
    val card: (String) -> FocusRequester,
    val track: (String) -> FocusRequester,
    val stepRows: (Int, Int, Int, (Int) -> FocusRequester) -> Modifier,
    val memory: MutableState<Triple<FocusRequester, Int, Int>?>,
    val registerTrack: (Song, FocusRequester) -> Unit,
    val onEntryFocusChanged: (Boolean) -> Unit = {},
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.SearchResults(
    state: SearchResultsState,
    focus: SearchResultsFocus,
    onPlay: (Song) -> Unit,
    onTrackMenu: (Song) -> Unit,
    onOpenEntity: (SearchEntity) -> Unit,
    onEntityMenu: (SearchEntity, FocusRequester) -> Unit,
    onLoadMore: () -> Unit,
    columns: Int = 6,
) {
    val c = LocalPrismColors.current
    val (searchType, keyword, results, localCount, entities, busy, hasMore, showMore) = state
    val emptyActionModifier = Modifier.focusAnchor(focus.entry)
        .onFocusChanged { focus.onEntryFocusChanged(it.isFocused) }
        .then(if (hasMore) Modifier.focusAnchor(focus.more).then(focus.moreEdges) else Modifier)
    fun entityFocus(entry: SearchEntity) =
        focus.card(searchEntityFocusKey(searchType, entry))
    /* 条目数在页头已经写着，网格结果不需要再单开一行标题：
    这一行连同上下的留白会从可视区里抢走接近一整行卡片的高度，
    网格恰好只放得下一行时，聚焦边框就被下沿裁掉一截。 */
    Spacer(Modifier.height(if (searchType == "music") 18.dp else 14.dp))
    if (searchType == "music") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("搜索结果", color = c.foreground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            val resultCount = results.size
            if (resultCount > 0) {
                val countText = if (localCount > 0) "本机 $localCount · 在线 ${resultCount - localCount}" else "$resultCount 条"
                Text(countText, color = c.muted, fontSize = 11.sp)
            }
            if (resultCount > 0) {
                Spacer(Modifier.weight(1f))
                Text("长按确定键：收藏 / 找歌手", color = c.muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    if (searchType != "music") {
        if (entities.isEmpty() && busy) {
            SearchPlaceholder(cards = true, portrait = searchType == "artist", columns = columns, rows = 2)
        }
        else if (entities.isEmpty())
            PrismEmptyState(
                if (hasMore) "本页暂无结果" else "没有找到「$keyword」的结果。可以换关键词或搜索类型。",
                if (hasMore) "加载更多" else "修改关键词",
                if (hasMore) onLoadMore else ({ focus.input.requestIfAttached(); Unit }),
                actionModifier = emptyActionModifier,
                centered = true,
            )
        else {
            val motion = LocalAuraMotion.current
            val tier = LocalAuraVisualTier.current
            val animateReveal = motion && tier != AuraVisualTier.Lite
            val revealAlpha = remember(searchType, keyword) { androidx.compose.animation.core.Animatable(if (animateReveal) 0f else 1f) }
            LaunchedEffect(searchType, keyword, animateReveal) {
                if (animateReveal && revealAlpha.value < 1f) {
                    revealAlpha.animateTo(1f, androidx.compose.animation.core.tween(120, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                } else if (!animateReveal) {
                    revealAlpha.snapTo(1f)
                }
            }
            val itemCount = entities.size + if (showMore) 1 else 0
            fun itemFocus(index: Int) =
                if (index == entities.size) focus.more.requester else entityFocus(entities[index])
            CompositionLocalProvider(
                LocalBringIntoViewSpec provides rememberEdgeBringIntoViewSpec(12.dp),
                LocalFocusRevealInScroll provides true,
            ) {
            LazyColumn(
                Modifier.weight(1f).padding(bottom = 10.dp).graphicsLayer { alpha = revealAlpha.value },
                state = focus.list,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                /* 首排与末排聚焦缩放 + 外光晕都需要足够留白，避免滚回顶部或底部时裁切金边。 */
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 24.dp),
            ) {
                items((itemCount + columns - 1) / columns) { rowIndex ->
                    Row(
                        focus.rowLayout.focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (index in rowIndex * columns until minOf((rowIndex + 1) * columns, itemCount)) {
                            val entry = entities.getOrNull(index)
                            val cardModifier = (if (entry == null) {
                                Modifier.focusAnchor(focus.more).then(focus.moreEdges)
                                    .focusProperties { right = FocusRequester.Cancel }
                            } else {
                                Modifier.focusRequester(entityFocus(entry))
                                    .then(if (index == 0) Modifier.focusAnchor(focus.entry) else Modifier)
                                    .onFocusChanged { focused ->
                                        if (index == 0) focus.onEntryFocusChanged(focused.isFocused)
                                        if (focused.isFocused) {
                                            focus.memory.value = Triple(entityFocus(entry), rowIndex, index % columns)
                                        }
                                    }
                            }).keepFocusVisible()
                                .then(if (rowIndex == 0) Modifier.focusProperties { upTo(focus.chip, focus.input) } else Modifier)
                                .then(focus.stepRows(index, columns, itemCount, ::itemFocus))
                            // Match the discovery shelf: pagination occupies the next card slot.
                            PrismSheetCard(
                                title = entry?.data?.let { data ->
                                    data.optString("title").ifBlank { data.optString("name").ifBlank { "未命名" } }
                                } ?: if (busy) "正在加载…" else if (hasMore) "加载更多" else "已加载全部",
                                artwork = entry?.data?.let { data ->
                                    data.optString("artwork").ifBlank { data.optString("coverImg") }
                                        .ifBlank { if (searchType == "artist") data.optString("avatar") else "" }
                                }.orEmpty(),
                                subtitle = entry?.sourceName ?: if (busy) "请稍候" else if (hasMore) "继续浏览" else "返回查看结果",
                                portrait = searchType == "artist",
                                modifier = cardModifier,
                                onLongPress = entry?.let { { onEntityMenu(it, entityFocus(it)) } },
                                artworkIcon = if (entry == null) "chevR" else null,
                            ) {
                                if (entry != null) onOpenEntity(entry)
                                else if (!busy && hasMore) onLoadMore()
                            }
                        }
                    }
                }
                if (busy) {
                    item(key = "search-loading") {
                        SearchPlaceholder(cards = true, portrait = searchType == "artist", columns = columns, rows = 1)
                    }
                }
            }
            }
        }
    } else {
        if (results.isNotEmpty()) {
            PrismTrackHeader()
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = .5f)))
        }
        if (results.isEmpty() && busy) SearchPlaceholder(cards = false, rows = 6)
        else if (results.isEmpty()) {
            PrismEmptyState(
                if (hasMore) "本页暂无歌曲" else "没有找到「$keyword」的歌曲。可以换关键词或音源。",
                if (hasMore) "加载更多" else "修改关键词",
                if (hasMore) onLoadMore else ({ focus.input.requestIfAttached(); Unit }),
                actionModifier = emptyActionModifier,
                centered = true,
            )
        } else {
            val motion = LocalAuraMotion.current
            val tier = LocalAuraVisualTier.current
            val animateReveal = motion && tier != AuraVisualTier.Lite
            val revealAlpha = remember(searchType, keyword) { androidx.compose.animation.core.Animatable(if (animateReveal) 0f else 1f) }
            LaunchedEffect(searchType, keyword, animateReveal) {
                if (animateReveal && revealAlpha.value < 1f) {
                    revealAlpha.animateTo(1f, androidx.compose.animation.core.tween(120, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                } else if (!animateReveal) {
                    revealAlpha.snapTo(1f)
                }
            }
            val resultKeys = remember(results) { uniqueComposeKeys(results) { it.key } }
            CompositionLocalProvider(
                LocalBringIntoViewSpec provides rememberEdgeBringIntoViewSpec(12.dp),
                LocalFocusRevealInScroll provides true,
            ) {
            LazyColumn(
                Modifier.weight(1f).padding(top = 4.dp, bottom = 10.dp).graphicsLayer { alpha = revealAlpha.value },
                state = focus.list,
                contentPadding = PaddingValues(vertical = 10.dp),
            ) {
                itemsIndexed(results, key = { index, _ -> resultKeys[index] }) { index, song ->
                    if (localCount > 0 && index == 0) {
                        Text(
                            "本机曲库 · 收藏 / 歌单 / 最近",
                            color = c.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
                        )
                    } else if (localCount > 0 && index == localCount) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(c.line.copy(alpha = .45f)))
                        Text(
                            "在线音源结果",
                            color = c.muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
                        )
                    }
                    val rowFocus = if (index == 0) focus.entry.requester else focus.track(song.key)
                    focus.registerTrack(song, rowFocus)
                    /* A search pick joins the queue playing now; it does not
                    wipe the songs you were listening to. */
                    PrismTrackRow(
                        song,
                        if (localCount > 0 && index >= localCount) index - localCount else index,
                        { onPlay(song) },
                        current = state.currentSongKey == song.key,
                        qualityTag = if (index < localCount) "本机" else null,
                        showMv = song.pluginId in state.mvCapableIds,
                        favorite = song.key in state.favoriteKeys,
                        highlight = keyword,
                        onLongPress = { onTrackMenu(song) },
                        /* 首行按上回分类 tab；其余行按行号上下点名，回到第一行再按上才离开列表。 */
                        modifier =
                            (if (index == 0) Modifier.focusAnchor(focus.entry)
                                else Modifier.focusRequester(rowFocus))
                                // The row draws its border inside its bounds. Let LazyColumn
                                // handle focus scrolling without a second reveal request.
                                .then(focus.rowLayout)
                                .then(
                                    if (index == 0)
                                        Modifier.focusProperties {
                                            left = focus.mini
                                            upTo(focus.chip, focus.input)
                                        }
                                    else Modifier.focusProperties {
                                        left = focus.mini
                                    }
                                )
                                .then(
                                    focus.stepRows(index, 1, results.size) { i ->
                                        if (i == 0) focus.entry.requester
                                        else focus.track(results[i].key)
                                    }
                                )
                                /* 末行按下去落「加载更多」。 */
                                .onFocusChanged {
                                    if (index == 0) focus.onEntryFocusChanged(it.isFocused)
                                    if (it.isFocused) {
                                        focus.memory.value = Triple(rowFocus, index, -1)
                                    }
                                },
                    )
                }
                if (busy && localCount > 0 && results.size == localCount) {
                    item(key = "online-loading") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(c.line.copy(alpha = .45f)))
                        Text(
                            "正在查询在线音源…",
                            color = c.muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
                        )
                        SearchPlaceholder(cards = false, rows = 4)
                    }
                }
                if (showMore)
                    item(key = "search-more") {
                        SearchPageFooter(
                            busy,
                            hasMore,
                            onLoadMore,
                            focus.rowLayout
                                .keepFocusVisible()
                                .focusAnchor(focus.more)
                                .then(focus.moreEdges),
                        )
                        if (busy) SearchPlaceholder(cards = false, rows = 3)
                    }
            }
            }
        }
    }
}

@Composable
internal fun SearchPageFooter(
    loading: Boolean,
    hasMore: Boolean,
    onLoad: () -> Unit,
    modifier: Modifier,
) {
    val actionable = hasMore && !loading
    Box(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        PrismAction(
            if (loading) "正在加载…" else if (hasMore) "加载更多" else "已加载全部",
            { if (actionable) onLoad() },
            modifier.widthIn(min = 160.dp).alpha(if (actionable) 1f else .6f),
            primary = hasMore,
            enabled = true,
            icon = if (loading) "history" else if (hasMore) "plus" else "check",
        )
    }
}

@Composable
internal fun SearchPlaceholder(
    cards: Boolean,
    portrait: Boolean = false,
    columns: Int = 6,
    rows: Int = if (cards) 2 else 6,
    suggestionCards: Boolean = false,
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val sweep = if (motion) {
        androidx.compose.animation.core.rememberInfiniteTransition(label = "search skeleton").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(1350, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "skeleton pulse",
        ).value
    } else 0.4f
    val base = c.foreground.copy(alpha = .065f + .055f * sweep)
    val soft = c.foreground.copy(alpha = .04f + .035f * sweep)
    if (cards && suggestionCards) {
        /* 对齐 PrismSearchSuggestionCard（3 列 84dp 横版卡片：64dp 左图 + 右侧 3 行），避免骨架跳变。 */
        Column(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(rows) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    repeat(columns) { col ->
                        val imageShape = if (portrait) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(10.dp)
                        Row(
                            Modifier.weight(1f)
                                .height(84.dp)
                                .background(c.panel, tv.prism.ui.widgets.PrismCardShape)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.size(64.dp).background(base, imageShape))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(
                                    Modifier.fillMaxWidth(if (col % 2 == 0) .72f else .58f)
                                        .height(14.dp)
                                        .background(base, RoundedCornerShape(6.dp)),
                                )
                                Box(
                                    Modifier.fillMaxWidth(.48f)
                                        .height(11.dp)
                                        .background(soft, RoundedCornerShape(5.dp)),
                                )
                                Box(
                                    Modifier.width(34.dp)
                                        .height(12.dp)
                                        .background(soft, RoundedCornerShape(6.dp)),
                                )
                            }
                        }
                    }
                }
            }
        }
    } else if (cards) {
        /* 对齐 PrismSheetCard（固定 132dp 宽 + 6dp 内边距 = 120dp 封面，非头像卡为 2 行标题 + 副标题），消除加载完成时的缩放与纵向跳变。 */
        val captionHeight = prismSheetCaptionHeight()
        Column(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(rows) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(columns) { col ->
                        val shape = if (portrait) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(10.dp)
                        Column(
                            Modifier.width(132.dp).padding(6.dp),
                            horizontalAlignment = if (portrait) Alignment.CenterHorizontally else Alignment.Start,
                        ) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1f).background(base, shape))
                            Spacer(Modifier.height(8.dp))
                            if (portrait) {
                                Box(
                                    Modifier.fillMaxWidth(if (col % 2 == 0) .76f else .62f)
                                        .height(15.dp)
                                        .background(base, RoundedCornerShape(6.dp)),
                                )
                                Spacer(Modifier.height(3.dp))
                                Box(
                                    Modifier.fillMaxWidth(.44f)
                                        .height(12.dp)
                                        .background(soft, RoundedCornerShape(5.dp)),
                                )
                            } else {
                                Column(
                                    Modifier.fillMaxWidth().heightIn(min = captionHeight),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth(if (col % 2 == 0) .84f else .72f)
                                            .height(14.dp)
                                            .background(base, RoundedCornerShape(6.dp)),
                                    )
                                    Box(
                                        Modifier.fillMaxWidth(if (col % 2 == 0) .56f else .48f)
                                            .height(14.dp)
                                            .background(base, RoundedCornerShape(6.dp)),
                                    )
                                    Box(
                                        Modifier.fillMaxWidth(.42f)
                                            .height(12.dp)
                                            .background(soft, RoundedCornerShape(5.dp)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(rows) { index ->
                Row(
                    Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.width(22.dp).height(10.dp).background(soft, RoundedCornerShape(5.dp)))
                    Box(Modifier.size(38.dp).background(base, RoundedCornerShape(7.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            Modifier.fillMaxWidth(if (index % 3 == 0) .42f else if (index % 3 == 1) .54f else .36f)
                                .height(11.dp)
                                .background(base, RoundedCornerShape(6.dp)),
                        )
                        Box(
                            Modifier.fillMaxWidth(if (index % 2 == 0) .26f else .32f)
                                .height(8.dp)
                                .background(soft, RoundedCornerShape(4.dp)),
                        )
                    }
                    Box(Modifier.width(48.dp).height(10.dp).background(soft, RoundedCornerShape(5.dp)))
                    Box(Modifier.width(34.dp).height(10.dp).background(soft, RoundedCornerShape(5.dp)))
                }
            }
        }
    }
}
