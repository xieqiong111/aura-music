package tv.prism.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import tv.prism.library.Song
import tv.prism.sources.AccountFeedPage
import tv.prism.sources.AccountFeedType
import tv.prism.sources.AccountPlaylistItem
import tv.prism.sources.Plugin
import tv.prism.sources.Plugins
import tv.prism.sources.cachedAccountFeed
import tv.prism.sources.fetchAccountFeed
import tv.prism.ui.LocalDeviceProfile
import tv.prism.ui.requestKeyboardModeIfRemote
import tv.prism.ui.search.SearchPageFooter
import tv.prism.ui.search.SearchPlaceholder
import tv.prism.ui.widgets.FocusAnchor
import tv.prism.ui.widgets.Glyph
import tv.prism.ui.widgets.LocalFocusRevealInScroll
import tv.prism.ui.widgets.LocalListScrolling
import tv.prism.ui.widgets.LocalPrismColors
import tv.prism.ui.widgets.PlatformIcon
import tv.prism.ui.widgets.PrismAction
import tv.prism.ui.widgets.PrismEmptyState
import tv.prism.ui.widgets.PrismPageHead
import tv.prism.ui.widgets.PrismSheetCard
import tv.prism.ui.widgets.PrismTrackHeader
import tv.prism.ui.widgets.PrismTrackRow
import tv.prism.ui.widgets.downTo
import tv.prism.ui.widgets.focusAnchor
import tv.prism.ui.widgets.keepFocusVisible
import tv.prism.ui.widgets.rememberEdgeBringIntoViewSpec
import tv.prism.ui.widgets.rememberFocus
import tv.prism.ui.widgets.rememberVerticalFocusSearch
import tv.prism.ui.widgets.requestAfterScroll
import tv.prism.ui.widgets.requestIfAttached
import tv.prism.ui.widgets.uniqueComposeKeys
import tv.prism.ui.widgets.upTo

internal fun accountPlaylistFocusKey(pluginId: String, item: AccountPlaylistItem): String =
    "account-sheet:$pluginId:${item.id.ifBlank { item.dedupKey }}"

/**
 * Unified TV page for read-only account-scoped plugin feeds:
 * - Playlist grid mode ([AccountFeedType.USER_PLAYLISTS])
 * - Track list mode ([AccountFeedType.DAILY_RECOMMEND], [AccountFeedType.PERSONAL_RADAR])
 *
 * Never gates calls on display-only `getAccountInfo()`; unauthenticated or plugin errors
 * surface verbatim with retry and back actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AccountFeedPage(
    plugin: Plugin,
    type: AccountFeedType,
    plugins: Plugins,
    refreshNonce: Int,
    listState: LazyListState,
    entryFocus: FocusAnchor,
    navFocus: FocusRequester,
    miniFocus: FocusRequester,
    focusMemory: MutableState<Pair<FocusRequester, Int>?>,
    bodyFocusMemory: MutableState<FocusRequester?>,
    detailFocus: (String) -> FocusRequester,
    trackFocus: (String) -> FocusRequester,
    registerTrackFocus: (String, FocusRequester) -> Unit,
    currentSongKey: String?,
    favoriteKeys: Set<String>,
    mvCapableIds: Set<String>,
    qualityTagOf: (Song) -> String?,
    playerOpen: Boolean,
    pendingReturnFocus: Boolean,
    canAutoFocus: () -> Boolean = { true },
    onAutoFocusDone: () -> Unit = {},
    backLabel: String = "返回配置",
    onBack: () -> Unit,
    onOpenPlaylist: (AccountPlaylistItem, String) -> Unit,
    onPlaylistMenu: (AccountPlaylistItem, FocusRequester) -> Unit,
    onPlayAll: (List<Song>, Boolean) -> Unit,
    onPlaySong: (Song) -> Unit,
    onTrackMenu: (Song, String) -> Unit,
    onPlayRadar: (songs: List<Song>, startIndex: Int, loadedPage: Int, hasMore: Boolean, shuffle: Boolean) -> Unit = { songs, startIndex, _, _, shuffle ->
        if (shuffle || startIndex <= 0) onPlayAll(songs, shuffle) else songs.getOrNull(startIndex)?.let(onPlaySong)
    },
    gridColumns: Int = 6,
) {
    Box(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
    val cols = gridColumns.coerceAtLeast(1)
    val currentCols by rememberUpdatedState(cols)
    val c = LocalPrismColors.current
    val deviceProfile = LocalDeviceProfile.current
    val windowInfo = LocalWindowInfo.current
    val windowFocused = windowInfo.isWindowFocused
    val inputMode = LocalInputModeManager.current
    fun shouldAutoFocus(): Boolean =
        canAutoFocus() && (!deviceProfile.touchFirst || inputMode.inputMode != InputMode.Touch)
    val revealSpec = rememberEdgeBringIntoViewSpec(12.dp)
    val scope = rememberCoroutineScope()
    val navScope = rememberCoroutineScope()
    var pageData by remember(plugin.id, type) {
        mutableStateOf(plugins.cachedAccountFeed(plugin, type))
    }
    var loading by remember(plugin.id, type) {
        mutableStateOf(pageData == null)
    }
    var loadingMore by remember(plugin.id, type) { mutableStateOf(false) }
    var error by remember(plugin.id, type) { mutableStateOf("") }
    var appendError by remember(plugin.id, type) { mutableStateOf("") }
    var requestToken by remember(plugin.id, type) { mutableIntStateOf(0) }
    var fetchJob by remember(plugin.id, type) { mutableStateOf<Job?>(null) }
    DisposableEffect(plugin.id, type) {
        onDispose {
            fetchJob?.cancel()
            navScope.coroutineContext.cancelChildren()
        }
    }

    val playlists = pageData?.playlists.orEmpty()
    val songs = pageData?.songs.orEmpty()
    val loadedPage = (pageData?.loadedPage ?: 1).coerceAtLeast(1)
    val hasItems = if (type.isPlaylistFeed) playlists.isNotEmpty() else songs.isNotEmpty()
    val itemCount = if (type.isPlaylistFeed) playlists.size else songs.size
    val hasMore = pageData?.hasMore == true
    val isPersonalRadar = type == AccountFeedType.PERSONAL_RADAR

    val playAllFocus = remember(plugin.id, type) { FocusAnchor() }
    val shuffleFocus = remember(plugin.id, type) { FocusRequester() }
    val refreshFocus = remember(plugin.id, type) { FocusAnchor() }
    val backFocus = remember(plugin.id, type) { FocusRequester() }
    val firstContentFocus = remember(plugin.id, type) { FocusAnchor() }
    val moreFocus = remember(plugin.id, type) { FocusAnchor() }
    val retryFocus = remember(plugin.id, type) { FocusAnchor() }

    val (rowLayout, focusSearchRow) = rememberVerticalFocusSearch()
    var moreFocused by remember(plugin.id, type) { mutableStateOf(false) }
    var appendFromCount by remember(plugin.id, type) { mutableIntStateOf(-1) }
    var countAtMoreFocus by remember(plugin.id, type) { mutableIntStateOf(-1) }
    var pendingAppendFocusIndex by remember(plugin.id, type) { mutableIntStateOf(-1) }
    var pendingRetryFocus by remember(plugin.id, type) { mutableStateOf(false) }
    var retryingInPlace by remember(plugin.id, type) { mutableStateOf(false) }
    val showMore = hasMore || moreFocused || appendFromCount >= 0 || pendingAppendFocusIndex >= 0 || appendError.isNotBlank()

    fun load(
        append: Boolean,
        forceRefresh: Boolean = false,
        clearOnFailure: Boolean = false,
        inPlace: Boolean = false,
    ) {
        if (append && (loading || loadingMore)) return
        if (inPlace && loading) return
        val token = ++requestToken
        val currentPage = pageData
        if (!append) {
            fetchJob?.cancel()
            retryingInPlace = inPlace
            loading = true
            loadingMore = false
            if (!inPlace) error = ""
            appendError = ""
        } else {
            loadingMore = true
            appendError = ""
        }
        fetchJob = scope.launch {
            try {
                val loaded = plugins.fetchAccountFeed(
                    plugin = plugin,
                    type = type,
                    append = append,
                    forceRefresh = forceRefresh,
                    basePage = if (append) currentPage else null,
                )
                if (token != requestToken) return@launch
                if (append && currentPage != null && loaded.loadedPage < currentPage.loadedPage) {
                    appendError = "列表已过期，请刷新"
                    return@launch
                }
                pageData = loaded
                error = ""
                appendError = ""
                retryingInPlace = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token != requestToken) return@launch
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "加载失败"
                if (append && hasItems) {
                    appendError = msg
                } else {
                    if (clearOnFailure) pageData = null
                    error = msg
                }
            } finally {
                if (token == requestToken) {
                    loading = false
                    loadingMore = false
                    retryingInPlace = false
                }
            }
        }
    }

    fun retryLoad() {
        pendingRetryFocus = true
        load(append = false, forceRefresh = true, inPlace = true)
    }

    var lastAppliedRefreshNonce by remember(plugin.id, type) { mutableIntStateOf(refreshNonce) }
    LaunchedEffect(plugin.id, type, refreshNonce) {
        val forcedByNonce = refreshNonce != lastAppliedRefreshNonce
        lastAppliedRefreshNonce = refreshNonce
        val cached = if (!forcedByNonce) plugins.cachedAccountFeed(plugin, type) else null
        if (cached != null) {
            pageData = cached
            loading = false
            error = ""
            appendError = ""
        } else {
            load(append = false, forceRefresh = forcedByNonce, clearOnFailure = forcedByNonce)
        }
    }

    LaunchedEffect(plugin.id, type, loading, pendingRetryFocus, windowFocused) {
        if (!pendingRetryFocus || loading || !windowFocused) return@LaunchedEffect
        if (!shouldAutoFocus() || playerOpen) {
            pendingRetryFocus = false
            return@LaunchedEffect
        }
        repeat(6) {
            withFrameNanos {}
            if (!windowInfo.isWindowFocused) return@LaunchedEffect
            if (!shouldAutoFocus() || playerOpen) {
                pendingRetryFocus = false
                return@LaunchedEffect
            }
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            val restored =
                if (hasItems) entryFocus.requestIfAttached() || firstContentFocus.requestIfAttached()
                else retryFocus.requestIfAttached()
            if (restored) {
                pendingRetryFocus = false
                return@LaunchedEffect
            }
        }
        pendingRetryFocus = false
    }

    var pageHasFocus by remember(plugin.id, type) { mutableStateOf(false) }
    var itemFocused by remember(plugin.id, type) { mutableStateOf(false) }
    var lastFocusedWasItems by remember(plugin.id, type) { mutableStateOf(false) }
    var hadPendingReturn by remember(plugin.id, type) { mutableStateOf(pendingReturnFocus) }
    var returnSawLoading by remember(plugin.id, type) { mutableStateOf(pendingReturnFocus && (loading || !hasItems)) }
    // If mounted while returning from SheetDetail/TrackDetail, PrismApp owns focus restoration;
    // if mounted during TopNavigation preview (!canAutoFocus()) or touch mode, never steal focus.
    var initialFocused by remember(plugin.id, type) {
        mutableStateOf(pendingReturnFocus || !shouldAutoFocus())
    }
    LaunchedEffect(plugin.id, type, pendingReturnFocus, loading, hasItems) {
        if (pendingReturnFocus) {
            hadPendingReturn = true
            if (loading || !hasItems) returnSawLoading = true
        } else if (hadPendingReturn && (loading || !hasItems)) {
            returnSawLoading = true
        }
    }
    // Consume any pending handoff token even if mount was suppressed by pendingReturnFocus or !shouldAutoFocus().
    LaunchedEffect(plugin.id, type, pendingReturnFocus, windowFocused, playerOpen) {
        if (!windowFocused || playerOpen) return@LaunchedEffect
        if (pendingReturnFocus || !shouldAutoFocus()) {
            onAutoFocusDone()
        }
    }
    // Audit #8: Returning from SheetDetail/TrackDetail after cache TTL expired leaves PrismApp's
    // return loop unable to focus an unmounted item; once loading finishes without focus landing
    // inside the feed, allow auto-focus recovery onto entryFocus / backFocus.
    LaunchedEffect(
        plugin.id,
        type,
        pendingReturnFocus,
        hadPendingReturn,
        returnSawLoading,
        loading,
        hasItems,
        windowFocused,
        playerOpen,
    ) {
        if (!hadPendingReturn || pendingReturnFocus || !returnSawLoading) return@LaunchedEffect
        if (loading || playerOpen || !windowFocused) return@LaunchedEffect
        repeat(2) { withFrameNanos {} }
        if (!windowInfo.isWindowFocused || playerOpen || pendingReturnFocus) return@LaunchedEffect
        hadPendingReturn = false
        returnSawLoading = false
        if (!itemFocused && !pageHasFocus && shouldAutoFocus()) {
            initialFocused = false
        }
    }
    // Audit #12: When a forced reload empties pageData (error or empty list) while the user was
    // already focused on content items, recover focus to retry / refresh / back.
    var hadItems by remember(plugin.id, type) { mutableStateOf(hasItems) }
    var needsEmptyRecovery by remember(plugin.id, type) { mutableStateOf(false) }
    LaunchedEffect(plugin.id, type, hasItems, loading) {
        if (hasItems) {
            hadItems = true
            needsEmptyRecovery = false
        } else if (hadItems && !loading) {
            hadItems = false
            if (initialFocused && (lastFocusedWasItems || !pageHasFocus)) {
                needsEmptyRecovery = true
            }
        }
    }
    LaunchedEffect(plugin.id, type, needsEmptyRecovery, loading, hasItems, pendingReturnFocus, windowFocused, playerOpen) {
        if (!needsEmptyRecovery || loading || hasItems || pendingReturnFocus || playerOpen || !windowFocused) return@LaunchedEffect
        if (!shouldAutoFocus()) {
            needsEmptyRecovery = false
            return@LaunchedEffect
        }
        repeat(6) {
            withFrameNanos {}
            if (!windowInfo.isWindowFocused) return@LaunchedEffect
            if (!shouldAutoFocus() || playerOpen || hasItems) {
                needsEmptyRecovery = false
                return@LaunchedEffect
            }
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            val recovered =
                retryFocus.requestIfAttached() ||
                    refreshFocus.requestIfAttached() ||
                    runCatching { backFocus.requestFocus() }.getOrDefault(false)
            if (recovered) {
                needsEmptyRecovery = false
                lastFocusedWasItems = false
                return@LaunchedEffect
            }
        }
        needsEmptyRecovery = false
    }
    LaunchedEffect(plugin.id, type, initialFocused, pendingReturnFocus, loading, hasItems, error.isNotBlank(), windowFocused) {
        if (initialFocused || pendingReturnFocus || playerOpen || !windowFocused || !shouldAutoFocus()) return@LaunchedEffect
        inputMode.requestKeyboardModeIfRemote(deviceProfile)
        if (loading && !hasItems) {
            repeat(4) {
                withFrameNanos {}
                if (!windowInfo.isWindowFocused) return@LaunchedEffect
                if (pendingReturnFocus || playerOpen || !shouldAutoFocus()) {
                    if (!playerOpen) onAutoFocusDone()
                    return@LaunchedEffect
                }
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                if (runCatching { backFocus.requestFocus() }.getOrDefault(false)) {
                    onAutoFocusDone()
                    return@LaunchedEffect
                }
            }
            return@LaunchedEffect
        }
        repeat(8) {
            withFrameNanos {}
            if (!windowInfo.isWindowFocused) return@LaunchedEffect
            if (pendingReturnFocus || playerOpen || !shouldAutoFocus()) {
                if (!playerOpen) onAutoFocusDone()
                return@LaunchedEffect
            }
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            if (entryFocus.requestIfAttached()) {
                initialFocused = true
                onAutoFocusDone()
                return@LaunchedEffect
            }
        }
        if (windowInfo.isWindowFocused && shouldAutoFocus() && !pendingReturnFocus && !playerOpen) {
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            runCatching { backFocus.requestFocus() }
            initialFocused = true
            onAutoFocusDone()
        }
    }

    suspend fun focusItemAt(rawIndex: Int): Boolean {
        if (itemCount <= 0) return entryFocus.requestIfAttached()
        val idx = rawIndex.coerceIn(0, itemCount - 1)
        val rowIdx = if (type.isPlaylistFeed) idx / currentCols else idx
        fun targetRequester(): FocusRequester =
            if (type.isPlaylistFeed) detailFocus(accountPlaylistFocusKey(plugin.id, playlists[idx]))
            else trackFocus(songs[idx].key)
        repeat(4) {
            if (runCatching { targetRequester().requestFocus() }.getOrDefault(false)) return true
            withFrameNanos {}
        }
        return targetRequester().requestAfterScroll { listState.scrollToItem(rowIdx) }
    }

    fun focusLastItem() {
        val last = itemCount - 1
        if (last < 0) {
            if (!refreshFocus.requestIfAttached()) runCatching { backFocus.requestFocus() }
            return
        }
        val target =
            if (type.isPlaylistFeed) detailFocus(accountPlaylistFocusKey(plugin.id, playlists[last]))
            else trackFocus(songs[last].key)
        if (!focusSearchRow(Key.DirectionUp) { target }) {
            navScope.launch { focusItemAt(last) }
        }
    }

    // Keep the focused load-more footer until focus transfers to newly appended items (or last item).
    LaunchedEffect(appendFromCount, countAtMoreFocus, itemCount, loadingMore, hasMore, moreFocused, appendError) {
        val baseline =
            if (appendFromCount >= 0) appendFromCount
            else if (moreFocused) countAtMoreFocus
            else -1
        if (baseline >= 0 && itemCount > baseline) {
            pendingAppendFocusIndex = baseline
            appendFromCount = -1
            countAtMoreFocus = -1
        } else if (!loadingMore && appendError.isNotBlank()) {
            appendFromCount = -1
        } else if (
            !loadingMore &&
                appendError.isBlank() &&
                ((appendFromCount >= 0 && itemCount <= appendFromCount) ||
                    (!hasMore && moreFocused && pendingAppendFocusIndex < 0))
        ) {
            pendingAppendFocusIndex = (itemCount - 1).coerceAtLeast(0)
            appendFromCount = -1
            countAtMoreFocus = -1
        }
    }
    LaunchedEffect(pendingAppendFocusIndex, playerOpen) {
        val target = pendingAppendFocusIndex
        if (target < 0 || playerOpen) return@LaunchedEffect
        try {
            if (shouldAutoFocus()) focusItemAt(target)
        } finally {
            if (pendingAppendFocusIndex == target) {
                pendingAppendFocusIndex = -1
                moreFocused = false
            }
        }
    }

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
                if (unit > 1 && showMore) {
                    navScope.coroutineContext.cancelChildren()
                    if (!focusSearchRow(Key.DirectionDown) { moreFocus.requester }) {
                        navScope.launch {
                            moreFocus.requester.requestAfterScroll { listState.scrollToItem(nextRow) }
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                return@onPreviewKeyEvent focusSearchRow(Key.DirectionDown) {
                    if (showMore) moreFocus.requester else miniFocus
                }
            }
            val next = (nextRow * unit + index % unit).coerceAtMost(total - 1)
            navScope.coroutineContext.cancelChildren()
            if (unit > 1) {
                if (!focusSearchRow(event.key) { requester(next) }) {
                    navScope.launch {
                        requester(next).requestAfterScroll { listState.scrollToItem(nextRow) }
                    }
                }
                true
            } else {
                focusSearchRow(event.key) { requester(next) }
            }
        }

    val moreEdges =
        Modifier.onFocusChanged {
            moreFocused = it.isFocused
            if (it.isFocused) {
                lastFocusedWasItems = true
                if (countAtMoreFocus < 0) countAtMoreFocus = itemCount
            } else {
                appendFromCount = -1
                countAtMoreFocus = -1
            }
        }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                    appendFromCount = -1
                    countAtMoreFocus = -1
                    pendingAppendFocusIndex = -1
                    navScope.coroutineContext.cancelChildren()
                    focusLastItem()
                    true
                } else false
            }
            .focusProperties { down = miniFocus }

    val showTrackPlayActions = !type.isPlaylistFeed && songs.isNotEmpty()
    val headerDown = Modifier.focusProperties {
        up = navFocus
        downTo(firstContentFocus, retryFocus, moreFocus)
    }

    CompositionLocalProvider(LocalListScrolling provides { listState.isScrollInProgress }) {
        Column(
            Modifier.fillMaxSize()
                .onFocusChanged { pageHasFocus = it.hasFocus }
        ) {
            @OptIn(ExperimentalLayoutApi::class)
            PrismPageHead(type.title) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showTrackPlayActions) {
                        PrismAction(
                            "播放全部",
                            {
                                if (isPersonalRadar) onPlayRadar(songs.toList(), 0, loadedPage, hasMore, false)
                                else onPlayAll(songs.toList(), false)
                            },
                            Modifier.focusAnchor(playAllFocus)
                                .focusAnchor(entryFocus)
                                .then(headerDown)
                                .focusProperties { right = shuffleFocus }
                                .onFocusChanged { if (it.isFocused) lastFocusedWasItems = true }
                                .rememberFocus(bodyFocusMemory),
                            primary = true,
                            icon = "play",
                        )
                        PrismAction(
                            "随机播放",
                            {
                                if (isPersonalRadar) onPlayRadar(songs.toList(), -1, loadedPage, hasMore, true)
                                else onPlayAll(songs.toList(), true)
                            },
                            Modifier.focusRequester(shuffleFocus)
                                .then(headerDown)
                                .focusProperties {
                                    left = playAllFocus.requester
                                    right = refreshFocus.requester
                                }
                                .onFocusChanged { if (it.isFocused) lastFocusedWasItems = true }
                                .rememberFocus(bodyFocusMemory),
                            icon = "shuffle",
                        )
                    }
                    PrismAction(
                        if (loading) "刷新中…" else "刷新",
                        { if (!loading && !loadingMore) load(append = false, forceRefresh = true) },
                        Modifier.focusAnchor(refreshFocus)
                            .then(headerDown)
                            .focusProperties {
                                if (showTrackPlayActions) left = shuffleFocus
                                right = backFocus
                            }
                            .onFocusChanged { if (it.isFocused) lastFocusedWasItems = false }
                            .rememberFocus(bodyFocusMemory),
                        icon = "refresh",
                    )
                    PrismAction(
                        backLabel,
                        onBack,
                        Modifier.focusRequester(backFocus)
                            .then(headerDown)
                            .focusProperties { left = refreshFocus.requester }
                            .onFocusChanged { if (it.isFocused) lastFocusedWasItems = false }
                            .rememberFocus(bodyFocusMemory),
                        icon = "back",
                    )
                }
            }

            // Subtitle strip: platform icon + source name + loaded count + long-press hint
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlatformIcon(plugin.platform, Modifier.size(18.dp))
                val unitLabel = if (type.isPlaylistFeed) "个歌单" else "首歌曲"
                val subtitleText = buildList {
                    add(plugin.displayName)
                    if (itemCount > 0) add("$itemCount $unitLabel" + if (hasMore) "+" else "")
                    else if (loading) add("正在加载…")
                    if (isPersonalRadar && hasItems && hasMore) add("播放自动无限续曲")
                }.joinToString(" · ")
                Text(
                    subtitleText,
                    color = c.muted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                if (hasItems) {
                    Text(
                        if (type.isPlaylistFeed) "长按确定键：收藏歌单" else "长按确定键：收藏 / 队列 / 找歌手",
                        color = c.muted,
                        fontSize = 12.sp,
                    )
                }
            }

            if (error.isNotBlank() && hasItems) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.danger.copy(alpha = .12f))
                        .border(1.dp, c.danger.copy(alpha = .35f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Glyph("info", Modifier.size(16.dp), c.danger)
                    Text(
                        "刷新失败：$error（已保留当前列表）",
                        color = c.foreground,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when {
                loading && !hasItems && !retryingInPlace -> {
                    SearchPlaceholder(
                        cards = type.isPlaylistFeed,
                        columns = cols,
                        rows = if (type.isPlaylistFeed) 2 else 6,
                    )
                }
                error.isNotBlank() && !hasItems -> {
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(top = 24.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.foreground.copy(alpha = .04f))
                            .border(1.dp, c.line.copy(alpha = .55f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 24.dp, vertical = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Glyph("info", Modifier.size(20.dp), c.accent)
                            Text(
                                "无法加载${type.title}",
                                color = c.foreground,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Text(
                            error,
                            color = c.muted,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            Modifier.padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val errorBackFocus = remember(plugin.id, type) { FocusRequester() }
                            PrismAction(
                                if (loading) "重试中…" else "重试",
                                { if (!loading) retryLoad() },
                                Modifier.keepFocusVisible()
                                    .focusAnchor(retryFocus)
                                    .focusAnchor(entryFocus)
                                    .focusProperties {
                                        up = refreshFocus.requester
                                        right = errorBackFocus
                                    }
                                    .onFocusChanged { if (it.isFocused) lastFocusedWasItems = false }
                                    .rememberFocus(bodyFocusMemory),
                                primary = true,
                                icon = "refresh",
                            )
                            PrismAction(
                                backLabel,
                                onBack,
                                Modifier.keepFocusVisible()
                                    .focusRequester(errorBackFocus)
                                    .focusProperties {
                                        up = backFocus
                                        left = retryFocus.requester
                                    }
                                    .onFocusChanged { if (it.isFocused) lastFocusedWasItems = false }
                                    .rememberFocus(bodyFocusMemory),
                                icon = "back",
                            )
                        }
                    }
                }
                !hasItems -> {
                    PrismEmptyState(
                        hint = "当前账号暂无${type.title}内容。",
                        action = if (loading) "加载中…" else "重新加载",
                        onAction = { if (!loading) retryLoad() },
                        actionModifier = Modifier.keepFocusVisible()
                            .focusAnchor(retryFocus)
                            .focusAnchor(entryFocus)
                            .focusProperties { up = refreshFocus.requester }
                            .onFocusChanged { if (it.isFocused) lastFocusedWasItems = false }
                            .rememberFocus(bodyFocusMemory),
                    )
                }
                type.isPlaylistFeed -> {
                    val playlistRows = remember(playlists, cols) { playlists.chunked(cols) }
                    val playlistRowKeys = remember(playlistRows) {
                        uniqueComposeKeys(playlistRows) { row -> "row:${row.first().dedupKey}" }
                    }
                    CompositionLocalProvider(
                        LocalBringIntoViewSpec provides revealSpec,
                        LocalFocusRevealInScroll provides true,
                    ) {
                        LazyColumn(
                            Modifier.weight(1f).padding(bottom = 10.dp),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 24.dp),
                        ) {
                            itemsIndexed(playlistRows, key = { rowIndex, _ -> playlistRowKeys[rowIndex] }) { rowIndex, row ->
                                Row(
                                    rowLayout.focusGroup(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    row.forEachIndexed { col, item ->
                                        val flatIndex = rowIndex * cols + col
                                        val focusKey = accountPlaylistFocusKey(plugin.id, item)
                                        val cardFocus = detailFocus(focusKey)
                                        val subtitle = listOfNotNull(
                                            item.worksNum?.let { "$it 首" },
                                            item.artist.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ").ifBlank { item.sourceName }
                                        PrismSheetCard(
                                            title = item.title,
                                            artwork = item.artwork,
                                            subtitle = subtitle,
                                            modifier = Modifier.keepFocusVisible()
                                                .focusRequester(cardFocus)
                                                .then(
                                                    if (flatIndex == 0) Modifier.focusAnchor(firstContentFocus).focusAnchor(entryFocus)
                                                    else Modifier
                                                )
                                                .then(
                                                    if (rowIndex == 0) Modifier.focusProperties {
                                                        upTo(refreshFocus)
                                                    } else Modifier
                                                )
                                                .then(
                                                    stepRows(flatIndex, cols, playlists.size) { targetIdx ->
                                                        detailFocus(accountPlaylistFocusKey(plugin.id, playlists[targetIdx]))
                                                    }
                                                )
                                                .onFocusChanged { state ->
                                                    if (state.isFocused) {
                                                        itemFocused = true
                                                        lastFocusedWasItems = true
                                                        focusMemory.value = cardFocus to rowIndex
                                                        bodyFocusMemory.value = cardFocus
                                                    }
                                                },
                                            onLongPress = { onPlaylistMenu(item, cardFocus) },
                                        ) {
                                            onOpenPlaylist(item, focusKey)
                                        }
                                    }
                                }
                            }
                            if (showMore) {
                                item(key = "account-feed-more") {
                                    if (appendError.isNotBlank()) {
                                        Text(
                                            "加载更多失败：$appendError",
                                            color = c.danger,
                                            fontSize = 12.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(bottom = 6.dp),
                                        )
                                    }
                                    SearchPageFooter(
                                        loading = loadingMore,
                                        hasMore = hasMore || appendError.isNotBlank(),
                                        onLoad = {
                                            if (!loadingMore && (hasMore || appendError.isNotBlank())) {
                                                appendFromCount = itemCount
                                                load(append = true)
                                            }
                                        },
                                        modifier = rowLayout.keepFocusVisible()
                                            .focusAnchor(moreFocus)
                                            .then(moreEdges),
                                    )
                                    if (loadingMore) SearchPlaceholder(cards = true, columns = cols, rows = 1)
                                }
                            }
                        }
                    }
                }
                else -> {
                    PrismTrackHeader()
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = .5f)))
                    val songKeys = remember(songs) { uniqueComposeKeys(songs) { it.key } }
                    CompositionLocalProvider(
                        LocalBringIntoViewSpec provides revealSpec,
                        LocalFocusRevealInScroll provides true,
                    ) {
                    LazyColumn(
                        Modifier.weight(1f).padding(top = 4.dp, bottom = 10.dp),
                        state = listState,
                        contentPadding = PaddingValues(vertical = 10.dp),
                    ) {
                        itemsIndexed(songs, key = { index, _ -> songKeys[index] }) { index, song ->
                            val rowFocus = trackFocus(song.key)
                            val originKey = "song:${song.key}"
                            registerTrackFocus(originKey, rowFocus)
                            PrismTrackRow(
                                song = song,
                                index = index,
                                onClick = {
                                    if (isPersonalRadar) onPlayRadar(songs.toList(), index, loadedPage, hasMore, false)
                                    else onPlaySong(song)
                                },
                                current = currentSongKey == song.key,
                                qualityTag = qualityTagOf(song),
                                showMv = song.pluginId in mvCapableIds,
                                favorite = song.key in favoriteKeys,
                                onFocus = {
                                    itemFocused = true
                                    lastFocusedWasItems = true
                                    focusMemory.value = rowFocus to index
                                    bodyFocusMemory.value = rowFocus
                                },
                                onLongPress = { onTrackMenu(song, originKey) },
                                modifier = Modifier.focusRequester(rowFocus)
                                    .then(if (index == 0) Modifier.focusAnchor(firstContentFocus) else Modifier)
                                    .then(rowLayout)
                                    .then(
                                        if (index == 0) Modifier.focusProperties {
                                            left = miniFocus
                                            upTo(playAllFocus, refreshFocus)
                                        } else Modifier.focusProperties {
                                            left = miniFocus
                                        }
                                    )
                                    .then(
                                        stepRows(index, 1, songs.size) { targetIdx ->
                                            trackFocus(songs[targetIdx].key)
                                        }
                                    ),
                            )
                        }
                        if (showMore) {
                            item(key = "account-feed-more") {
                                if (appendError.isNotBlank()) {
                                    Text(
                                        "加载更多失败：$appendError",
                                        color = c.danger,
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
                                    )
                                }
                                SearchPageFooter(
                                    loading = loadingMore,
                                    hasMore = hasMore || appendError.isNotBlank(),
                                    onLoad = {
                                        if (!loadingMore && (hasMore || appendError.isNotBlank())) {
                                            appendFromCount = itemCount
                                            load(append = true)
                                        }
                                    },
                                    modifier = rowLayout.keepFocusVisible()
                                        .focusAnchor(moreFocus)
                                        .then(moreEdges),
                                )
                                if (loadingMore) SearchPlaceholder(cards = false, rows = 3)
                            }
                        }
                    }
                    }
                }
            }
        }
    }
    }
}
