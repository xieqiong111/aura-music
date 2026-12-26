package tv.prism.ui

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.prism.ui.widgets.PrismDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.tv.material3.Text
import coil.imageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import tv.prism.ui.playback.QueueDialog
import tv.prism.ui.settings.PluginSourceRow
import tv.prism.MainActivity
import tv.prism.catalog.Discovery
import tv.prism.catalog.mergeBrowseDetailMetadata
import tv.prism.ui.widgets.FocusAnchor
import tv.prism.library.Song
import tv.prism.TrackMenuTarget
import tv.prism.library.SavedSubject
import tv.prism.CollectionMenuTarget
import tv.prism.directorySize
import tv.prism.clearDirectory
import tv.prism.remote.PhoneRemoteCommands
import tv.prism.library.LibraryBackup
import tv.prism.sources.Plugin
import tv.prism.ui.widgets.requestIfAttached
import tv.prism.ui.widgets.RestoreFocusAfterDialog
import tv.prism.ui.widgets.revealFocusRow
import tv.prism.ui.widgets.requestAfterScroll
import tv.prism.catalog.subjectTitle
import tv.prism.playback.PlaybackPhase
import tv.prism.playback.qualityOptions
import tv.prism.playback.ActiveQueue
import tv.prism.playback.PlaybackService
import tv.prism.sources.requestRevision
import tv.prism.DISCOVERY_FRESH_MS
import tv.prism.ui.widgets.ApplyPrismDialogWindow
import tv.prism.ui.widgets.AuraVisualTier
import tv.prism.ui.widgets.LocalAuraVisualTier
import tv.prism.ui.widgets.LocalPrismColors
import tv.prism.ui.widgets.prismDialogMotion
import tv.prism.ui.widgets.prismOpticalSurface
import tv.prism.ui.widgets.rememberAnimatedPrismColors
import tv.prism.ui.widgets.rememberAuraVisualTier
import tv.prism.ui.widgets.rememberPrismDialogReveal
import tv.prism.ui.widgets.LocalAuraMotion
import tv.prism.ui.widgets.LocalPlaybackActive
import tv.prism.ui.widgets.LocalMarqueeSuspended
import tv.prism.ui.widgets.PrismContentDialog
import tv.prism.ui.widgets.PrismAction
import tv.prism.ui.widgets.PrismPagePadding
import tv.prism.ui.widgets.PrismBackground
import tv.prism.ui.widgets.prismSafeDrawingPadding
import tv.prism.ui.home.HomePage
import tv.prism.ui.aura.AuraLibraryPage
import tv.prism.ui.aura.FnDestination
import tv.prism.fn.FnMusic
import tv.prism.ui.widgets.FocusRowRevealSpec
import tv.prism.ui.widgets.rememberEdgeBringIntoViewSpec
import tv.prism.ui.discovery.RecommendationShelf
import tv.prism.ui.home.HomePageState
import tv.prism.ui.home.HomePageFocus
import tv.prism.ui.home.HomePlaylistOrigin
import tv.prism.ui.home.homeSectionOptions
import tv.prism.ui.home.HomePageActions
import tv.prism.ui.widgets.PrismDetailHero
import tv.prism.ui.widgets.focusAnchor
import tv.prism.ui.widgets.PrismShelfHeader
import tv.prism.LoadingStatus
import tv.prism.ui.widgets.rememberVerticalFocusSearch
import tv.prism.ui.widgets.PrismSheetCard
import tv.prism.ui.widgets.PrismTrackRow
import tv.prism.ui.widgets.PrismPageHead
import tv.prism.CardFocusRow
import tv.prism.ui.widgets.RecommendationSkeleton
import tv.prism.ui.widgets.PrismEmptyState
import tv.prism.ui.widgets.PrismChartCard
import tv.prism.ui.search.SearchPage
import tv.prism.ui.search.SearchPageFocus
import tv.prism.ui.search.SearchPageActions
import tv.prism.ui.library.TrackActionsMenu
import tv.prism.playback.alternateSongSources
import tv.prism.playback.sameRecording
import tv.prism.ui.playback.OtherSourcesDialog
import tv.prism.ui.library.SubjectActionsMenu
import tv.prism.ui.library.CollectionActionsMenu
import tv.prism.ui.library.LibraryPage
import tv.prism.ui.library.PlaylistImportDialog
import tv.prism.ui.library.PlaylistImportDraft
import tv.prism.ui.library.LibraryPageFocus
import tv.prism.ui.library.LibraryPageActions
import tv.prism.sources.AccountFeedType
import tv.prism.sources.accountFeedRevision
import tv.prism.sources.accountFeedSessionRevision
import tv.prism.sources.accountFeedStateVersion
import tv.prism.sources.accountInfoState
import tv.prism.sources.cachedAccountFeed
import tv.prism.sources.clearAllAccountFeeds
import tv.prism.sources.fetchAccountFeed
import tv.prism.sources.needsLoginAccountFeedPlugins
import tv.prism.sources.readyAccountFeedPlugins
import tv.prism.ui.library.libraryCloudPlaylistRowOffset
import tv.prism.ui.library.libraryCloudSheetFocusKey
import tv.prism.ui.settings.AccountFeedPage
import tv.prism.ui.settings.PluginConfig
import tv.prism.ui.settings.accountPlaylistFocusKey
import tv.prism.ui.settings.SettingsPage
import tv.prism.ui.settings.AppearanceSettings
import tv.prism.ui.settings.PlaybackSettings
import tv.prism.sources.PluginWorkers
import tv.prism.ui.settings.AboutSettings
import tv.prism.ui.settings.DiscoverySettings
import tv.prism.ui.settings.SourcesPage
import tv.prism.ui.playback.PrismMiniPlayer
import tv.prism.ui.widgets.PartyRequestOverlay
import tv.prism.ui.widgets.StatusOverlay
import tv.prism.playback.qualityLadder
import tv.prism.ui.playback.PrismPlayer
import tv.prism.lyrics.LyricSources
import tv.prism.lyrics.LyricCalibration
import tv.prism.playback.PlaybackMode
import tv.prism.ui.playback.PrismScreenOff
import tv.prism.ui.playback.MvPlayer
import tv.prism.ui.widgets.PrismActionMenu
import tv.prism.ui.widgets.PrismMenuAction
import tv.prism.ui.widgets.AppUpdateDialog
import tv.prism.ui.widgets.GitHubProxyDialog
import tv.prism.updates.GitHubProxy
import tv.prism.ui.widgets.PrismMenuSection
import tv.prism.ui.widgets.PlatformIcon
import tv.prism.ui.widgets.auraFocus
import tv.prism.ui.widgets.keepFocusVisible
import tv.prism.ui.widgets.tvClickable
import tv.prism.ui.widgets.rowFocus
import tv.prism.lyrics.withoutOpeningHeading

private sealed interface SubpageFocusTarget {
    data class PluginConfig(val pluginId: String, val returningFeed: AccountFeedType? = null) : SubpageFocusTarget
    data class AccountFeed(val pluginId: String, val type: AccountFeedType, val origin: AccountFeedOrigin) : SubpageFocusTarget
    data class LibraryCloud(val returnFocusKey: String = "") : SubpageFocusTarget
    data class SettingsSection(val section: String) : SubpageFocusTarget
}

private data class SubpageFocusHandoff(val token: Long, val target: SubpageFocusTarget)

private fun SubpageFocusTarget.matchesPage(page: String): Boolean = when (this) {
    is SubpageFocusTarget.PluginConfig -> page == "plugins"
    is SubpageFocusTarget.SettingsSection -> page == "plugins"
    is SubpageFocusTarget.LibraryCloud -> page == "library"
    is SubpageFocusTarget.AccountFeed -> when (origin) {
        AccountFeedOrigin.PLUGIN_CONFIG -> page == "plugins"
        AccountFeedOrigin.LIBRARY_CLOUD -> page == "library"
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun MainActivity.PrismApp() {
        val deviceProfile = LocalDeviceProfile.current
        val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
        val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
        val windowFocused = windowInfo.isWindowFocused
        fun shouldAutoFocus(): Boolean =
            !deviceProfile.touchFirst || inputMode.inputMode != androidx.compose.ui.input.InputMode.Touch
        val shellDensity = androidx.compose.ui.platform.LocalDensity.current
        val shellLayoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
        val shellSafeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val shellHorizontalPadPx = if (!deviceProfile.isTv) {
            shellSafeInsets.getLeft(shellDensity, shellLayoutDirection) +
                shellSafeInsets.getRight(shellDensity, shellLayoutDirection)
        } else {
            0
        }
        val rootWidthPx = windowInfo.containerSize.width.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels
        val pageBodyWidth = with(shellDensity) {
            (rootWidthPx - shellHorizontalPadPx - PrismPagePadding.roundToPx() * 2)
                .coerceAtLeast(0)
                .toDp()
        }.coerceAtLeast(240.dp)
        val sheetGridCols = adaptiveSheetGridColumns(pageBodyWidth)
        val accountFeedCols = adaptiveSheetGridColumns((pageBodyWidth - 12.dp).coerceAtLeast(240.dp))
        val discoverChartCols = when {
            pageBodyWidth < 520.dp -> 1
            pageBodyWidth < 760.dp -> 2
            else -> 3
        }
        val currentSheetGridCols by rememberUpdatedState(sheetGridCols)
        val currentAccountFeedCols by rememberUpdatedState(accountFeedCols)
        val currentDiscoverChartCols by rememberUpdatedState(discoverChartCols)
        LaunchedEffect(windowFocused, deviceProfile.touchFirst) {
            if (windowFocused) inputMode.requestKeyboardModeIfRemote(deviceProfile)
        }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            withFrameNanos { }
            startPlaybackAndMaintenance()
        }
        val track = queue.getOrNull(queueIndex)
        val visibleLyrics = remember(lyrics, hideHeading, track) {
            if (hideHeading && track != null) lyrics.withoutOpeningHeading(track.title, track.artist) else lyrics
        }
        val state by plugins.state.collectAsState()
        val updateState by appUpdates.state.collectAsState()
        val libraryState by library.state.collectAsState()
        /* Disabled sources stay installed but disappear from pickers, search and discoverySession.recommendations. */
        /* Sync rewrites every Plugin object, so keying effects on the list glued the rails to disk
           writes. What actually changes the view is the set of sources, their version and config. */
        val pluginSignature = remember(state.plugins) { state.plugins.joinToString("|") {
            "${it.id}:${it.enabled}:${it.source.hashCode()}:${it.metadata}:${it.variables}"
        } }
        var guideOpen by remember { mutableStateOf(false) }
        val guideHelpFocus = remember { FocusRequester() }
        val activePlugins = remember(state.plugins) { state.plugins.filter { it.enabled } }
        /* 徽标只承诺能兑现的能力：有 mv 字段但没有 getMvSource 的插件不亮 MV。 */
        val mvCapableIds = remember(state.plugins) { state.plugins.filter { it.capabilities.has("mvSource") }.mapTo(HashSet()) { it.id } }
        val recommendationSource = remember(activePlugins, recommendationPluginId) {
            Discovery.select(activePlugins, recommendationPluginId) { it.recommendations }
        }
        val chartSource = remember(activePlugins, chartPluginId) {
            Discovery.select(activePlugins, chartPluginId) { it.charts }
        }
        val artistSeeds = remember(libraryState, state.plugins) { Discovery.artists(libraryState, state.plugins) }
        val savedArtists = libraryState.subjects.filter { it.kind == "artist" }
        val savedAlbums = libraryState.subjects.filter { it.kind == "album" }
        val searchState = searchViewModel.state.collectAsState()
        val searchNavigation by remember(searchState) { derivedStateOf { searchState.value.navigation() } }
        val libraryPageState = libraryViewModel.state.collectAsState()
        val selectedList by remember(libraryPageState) { derivedStateOf { libraryPageState.value.list } }
        val pluginPageState = pluginViewModel.state.collectAsState()
        val configured by remember(pluginPageState) { derivedStateOf { pluginPageState.value.configuredId } }
        val activeFeed by remember(pluginPageState) { derivedStateOf { pluginPageState.value.activeFeed } }
        val libraryActiveFeed = activeFeed?.takeIf { it.origin == AccountFeedOrigin.LIBRARY_CLOUD }
        val pluginActiveFeed = activeFeed?.takeIf { it.origin == AccountFeedOrigin.PLUGIN_CONFIG }
        val returningFeed by remember(pluginPageState) { derivedStateOf { pluginPageState.value.returningFeed } }
        val feedRefreshNonce by remember(pluginPageState) { derivedStateOf { pluginPageState.value.feedRefreshNonce } }
        val accountInfos by plugins.accountInfoState(this@PrismApp).collectAsState()
        val accountFeedVersion by plugins.accountFeedStateVersion().collectAsState()
        val readyCloudPlugins = remember(state.plugins, accountInfos, accountFeedVersion) {
            plugins.readyAccountFeedPlugins(state.plugins, accountInfos)
        }
        val needsLoginCloudPlugins = remember(state.plugins, accountInfos, accountFeedVersion) {
            plugins.needsLoginAccountFeedPlugins(state.plugins, accountInfos)
        }
        val settingsUi by settingsViewModel.state.collectAsState()
        val sourceConfigFocus = remember { mutableMapOf<String, FocusAnchor>() }
        /* 歌单 is one tab with two shapes: the cover grid ("playlists") and, after opening a
           card, that playlist's own table ("playlist:<id>"). Focus effects need both, so the
           reading lives here rather than inside the page composable. */
        val showingPlaylists = selectedList == "playlists"
        val selectedPlaylist = if (selectedList.startsWith("playlist:"))
            libraryState.playlists.firstOrNull { "playlist:${it.id}" == selectedList } else null
        val importDraft = remember { PlaylistImportDraft() }
        var importDialog by remember { mutableStateOf(false) }
        var importOrigin by remember { mutableStateOf<Pair<String, FocusRequester>?>(null) }
        var updateOrigin by remember { mutableStateOf<Pair<String, FocusRequester>?>(null) }
        var phoneOrigin by remember { mutableStateOf<Pair<String, FocusRequester>?>(null) }
        var playerOrigin by remember { mutableStateOf<Pair<String, FocusRequester>?>(null) }
        /* Set when 歌手/专辑 is opened from the player menu, so coming back reopens the
           menu on that row instead of dropping the remote on the progress bar. */
        var returnFromPlayerSearch by remember { mutableStateOf<(() -> Unit)?>(null) }
        LaunchedEffect(playerOpen) { if (playerOpen) returnFromPlayerSearch = null }
        /* Keep the selected source across phone autofill and full remote operations. */
        var pendingSong by remember { mutableStateOf<Song?>(null) }
        var playerSourceChooser by remember { mutableStateOf<Pair<Song, List<Plugin>>?>(null) }
        var trackMenu by remember { mutableStateOf<TrackMenuTarget?>(null) }
        val queuePlaybackFocus = remember { FocusRequester() }
        val queueRootFocus = remember { FocusRequester() }
        var subjectMenu by remember { mutableStateOf<SavedSubject?>(null) }
        var collectionMenu by remember { mutableStateOf<CollectionMenuTarget?>(null) }
        var menuReturnFocus by remember { mutableStateOf<FocusRequester?>(null) }
        LaunchedEffect(activeMv) {
            if (activeMv == null) {
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                if (!playerOpen && shouldAutoFocus()) {
                    val restored = menuReturnFocus?.let { runCatching { it.requestFocus() }.getOrDefault(false) } == true
                    if (!restored) focusRecovery++
                }
            }
        }
        var menuWasOpen by remember { mutableStateOf(false) }
        var menuPage by remember { mutableStateOf("") }
        var menuBrowse by remember { mutableStateOf<JSONObject?>(null) }
        var menuPlayer by remember { mutableStateOf(false) }
        var resumeAfterMv by remember { mutableStateOf(false) }
        /* Manage mode covers one list at a time: song keys, saved subject keys, or local playlist ids. */
        /* Manage owns selecting; the confirmation dialog owns the irreversible part. */
        var confirmBatchOpen by remember { mutableStateOf(false) }
        var batchRunning by remember { mutableStateOf(false) }
        val libraryBatchConfirmFocus = remember { FocusAnchor() }
        /* Long-press on a tab opens the list-level menu (play all / import / manage):
           toolbar actions stay reachable without crossing five tabs. */
        var githubProxyDialogOpen by remember { mutableStateOf(false) }
        var githubProxyOrigin by remember { mutableStateOf<FocusRequester?>(null) }
        var libraryListMenu by remember { mutableStateOf(false) }
        val settingsSection = settingsUi.section
        var homePlaylistOrigin by remember { mutableStateOf<HomePlaylistOrigin?>(null) }
        var returningHomePlaylist by remember { mutableStateOf<HomePlaylistOrigin?>(null) }
        var homeChartOrigin by remember { mutableStateOf(false) }
        fun openPlaylists() {
            homePlaylistOrigin = null
            libraryViewModel.open("playlists")
            page = "library"
        }
        fun returnToHomePlaylist(origin: HomePlaylistOrigin) {
            if (origin.playlistId != null && libraryViewModel.state.value.list == "playlist:${origin.playlistId}")
                libraryViewModel.open("playlists")
            homePlaylistOrigin = null
            returningHomePlaylist = origin
            page = "home"
        }
        fun openSources(add: Boolean) {
            guideOpen = false
            settingsViewModel.open("音源")
            page = "plugins"
            pluginViewModel.showAdd(add)
        }
        var cacheBytes by remember { mutableStateOf<Long?>(null) }
        var clearingCache by remember { mutableStateOf(false) }
        @OptIn(coil.annotation.ExperimentalCoilApi::class)
        fun clearCache() {
            if (!clearingCache) lifecycleScope.launch {
                clearingCache = true
                try {
                    withContext(Dispatchers.IO) {
                        val images = imageLoader.diskCache
                        clearDirectory(cacheDir, except = images?.directory?.toFile())
                        images?.clear()
                    }
                    getSharedPreferences("discovery", Context.MODE_PRIVATE).edit().clear().apply()
                    hotSearchCache.clear()
                    discoverySession.invalidateChartCache()
                    plugins.clearAllAccountFeeds(preserveAuthSession = true)
                    status = "缓存已清理"
                    chartSource?.let { discoverySession.loadCharts(it) }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    status = "清理缓存失败：${e.message ?: "未知错误"}"
                } finally {
                    clearingCache = false
                }
            }
        }
        LaunchedEffect(page, settingsSection, clearingCache) {
            if (page == "plugins" && settingsSection == "关于" && !clearingCache)
                cacheBytes = withContext(Dispatchers.IO) { directorySize(cacheDir) }
        }
        /* Tabs switch lists, so a selection carried across would arm the next tab's verb
           against items the remote never chose. */
        LaunchedEffect(selectedList) { confirmBatchOpen = false }
        var mvResolving by remember { mutableStateOf(false) }
        var mvRequestToken by remember { mutableIntStateOf(0) }
        var mvJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        var mvSwitchNotice by remember { mutableStateOf<Pair<Int, String>?>(null) }
        var mvError by remember(queue.getOrNull(queueIndex)?.key) { mutableStateOf("") }
        fun closeMv() {
            mvRequestToken++
            mvJob?.cancel()
            mvJob = null
            mvResolving = false
            mvSwitchNotice = null
            activeMv = null
            activeMvSong = null
            reportPlayback("")
            val shouldResume = resumeAfterMv
            resumeAfterMv = false
            if (shouldResume) {
                val player = controller
                if (player != null) {
                    // Gently fade music back in over 320ms to avoid an abrupt loudness jump exiting MV.
                    player.volume = 0.15f
                    player.play()
                    lifecycleScope.launch {
                        try {
                            for (step in 1..10) {
                                delay(32)
                                if (activeMv != null) break
                                player.volume = (0.15f + 0.85f * (step / 10f)).coerceIn(0f, 1f)
                            }
                        } finally {
                            player.volume = 1f
                        }
                    }
                }
            }
        }
        var mvQualitySwitching by remember { mutableStateOf("") }
        LaunchedEffect(activeMv) {
            if (activeMv == null) {
                mvJob?.cancel()
                mvJob = null
                mvResolving = false
                mvQualitySwitching = ""
                mvSwitchNotice = null
                resumeAfterMv = false
            }
        }
        fun openMv(song: Song?, qualityOverride: String? = null) {
            if (song == null || mvResolving) return
            val switchingSame = qualityOverride != null && activeMv != null && activeMvSong?.key == song.key
            val prefs = getSharedPreferences("mv_progress", android.content.Context.MODE_PRIVATE)
            val savedQuality = prefs.getString("pref_mv_quality", null)
            val token = ++mvRequestToken
            mvResolving = true
            mvQualitySwitching = qualityOverride.orEmpty()
            mvError = ""
            mvJob = lifecycleScope.launch {
                if (switchingSame) mvSwitchNotice = token to "正在切换至 ${tv.prism.playback.mvQualityLabel(qualityOverride!!)}…"
                else if (activeMv != null) mvSwitchNotice = token to "正在加载 MV…"
                else if (playerOpen) reportPlayback("正在解析 MV…") else status = "正在加载 MV：${song.title}"
                try {
                    val source = withTimeoutOrNull(15_000) {
                        plugins.resolveVideo(song, preferredQuality = savedQuality, selectedQuality = qualityOverride)
                    } ?: error("音源没有返回可播放的 MV 地址，或请求已超时")
                    if (token != mvRequestToken) return@launch
                    if (activeMv == null) resumeAfterMv = controller?.playWhenReady == true
                    playerScreenOff = false
                    controller?.pause()
                    if (qualityOverride != null) prefs.edit().putString("pref_mv_quality", qualityOverride).apply()
                    val previousUrl = activeMv?.url.orEmpty()
                    mvSwitchNotice = if (switchingSame) {
                        val label = source.availableQualities.firstOrNull { it.key.equals(source.quality, ignoreCase = true) }?.label
                            ?: tv.prism.playback.mvQualityLabel(source.quality.ifBlank { qualityOverride!! })
                        if (previousUrl.isNotBlank() && source.url == previousUrl) {
                            token to "该音源此曲仅提供单一画质流"
                        } else {
                            token to "已切换至 $label"
                        }
                    } else null
                    activeMvSong = song
                    activeMv = source
                    reportPlayback("")
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) {
                    if (token == mvRequestToken) {
                        val message = "MV 解析失败：${e.message ?: "音源不可用"}"
                        if (activeMv != null) mvSwitchNotice = token to message
                        if (queue.getOrNull(queueIndex)?.key == song.key) mvError = message
                        reportPlayback(message)
                    }
                } finally {
                    if (token == mvRequestToken || mvJob === coroutineContext[kotlinx.coroutines.Job]) {
                        mvResolving = false
                        mvQualitySwitching = ""
                        mvJob = null
                    }
                }
            }
        }

        /* 快照与导入命令读「选中且仍可用」的音源；弹窗内的列表另用 collectAsState 保证重组。 */
        fun importCapablePlugins() = plugins.state.value.plugins.filter { it.enabled && (it.metadata.optBoolean("importSheet") || it.metadata.optBoolean("importItem")) }
        fun importTargetPlugin() = importDraft.sourceId?.let { id -> importCapablePlugins().firstOrNull { it.id == id } }


        val fnNav = remember { FocusRequester() }
        val fnEntry = remember { FocusAnchor() }
        val fnPages = remember { setOf("fnmusic", "fncatalog", "fnsearch", "fnmine", "fnsettings") }
        val fnFocusRestorer = remember { mutableStateOf<(suspend () -> Boolean)?>(null) }
        val fnTabs = remember { listOf("fnmusic" to fnNav, "fncatalog" to FocusRequester(),
            "fnsearch" to FocusRequester(), "fnmine" to FocusRequester()) }
        var fnDestination by remember { mutableStateOf<FnDestination?>(null) }
        val fnRepo = remember { FnMusic.get(applicationContext) }
        val homeFocus = remember { FocusRequester() }
        val updatePromptFocus = remember { FocusAnchor() }
        val showUpdatePrompt = updateState.release != null && !updateState.skipped && updateState.remind
        val heroFocus = remember { FocusAnchor() }
        val homeBodyFocus = remember { FocusAnchor() }
        ReportDrawnWhen { homeBodyFocus.attached || fnEntry.attached }
        val homeListState = rememberLazyListState()
        val homeRowStates = remember { mutableMapOf<String, LazyListState>() }
        val homeFocusMemory = remember { mutableStateOf<FocusRequester?>(null) }
        val homePlayerFocus = remember { FocusAnchor() }
        val radioCardFocus = remember { FocusAnchor() }
        val discoverFocus = remember { FocusRequester() }
        val libraryFocus = remember { FocusRequester() }
        val searchFocus = remember { FocusRequester() }
        val searchInputFocus = remember { FocusAnchor() }
        /* The 类型/音源 strip sits between the field and the list, and the field's Down is
           named at the list, so the strip had no door of its own: these anchors make it a
           stop on the way, and opening the source row hands the remote to its chips. */
        val searchSourceFocus = remember { FocusAnchor() }
        val searchChipFocus = remember { FocusAnchor() }
        /* Coming back from a played track should land on the result you left, not on the
           text field, which sits one key above the list and invites another round of typing. */
        val searchResultsFocus = remember { FocusAnchor() }
        /* 「加载更多」是列表的最后一个焦点：末行按下去落它，它按上回末行。
           以前只有几何搜索，末行和按钮之间隔着留白，按下去偶尔跳到迷你条。 */
        val searchMoreFocus = remember { FocusAnchor() }
        /* One anchor per collection type. Playlist detail owns a separate Back action. */
        val libraryTabs = remember { listOf("favorites", "albums", "artists", "playlists", "recent", "cloud").associateWith { FocusAnchor() } }
        /* Opening a playlist's table happens one step inside 歌单, so the page still enters
           through that pill rather than losing the anchor to an unknown key. */
        val libraryTabKey = when {
            selectedList.startsWith("playlist:") -> "playlists"
            selectedList == "cloud" && readyCloudPlugins.isEmpty() -> "playlists"
            else -> selectedList
        }
        val libraryCloudSourceId by remember(libraryPageState) { derivedStateOf { libraryPageState.value.cloudSourceId } }
        val libraryCloudListState = remember(libraryCloudSourceId) { LazyListState() }
        val libraryCloudFocusMemory = remember(libraryCloudSourceId) {
            mutableStateOf<Pair<FocusRequester, Int>?>(null)
        }
        val libraryContentFocus = remember { FocusAnchor() }
        /* The manage-mode actions sit above the table; a row has no geometric neighbour there. */
        val libraryHeaderFocus = remember { FocusAnchor() }
        /* Each action slot owns an anchor: Right from the last tab lands on the first
           available action instead of crossing five tabs to nothing. */
        val libraryPlayAllFocus = remember { FocusAnchor() }
        val libraryImportFocus = remember { FocusAnchor() }
        /* The detail keeps its own focus boundary until Back returns to the originating card. */
        val playlistBackFocus = remember { FocusAnchor() }
        /* 空收藏的出口（去发现 / 导入歌单）锚在提示语下面：tab 按下去落在
           这里，而不是屏幕右上角那个按钮上。 */
        val libraryEmptyFocus = remember { FocusAnchor() }
        val libraryPlaylistListState = rememberLazyListState()
        /* 播放会把这首歌挪到「最近」第一条；那一行点名失败时，先滚回页首再落列表锚点。 */
        val librarySongListState = rememberSaveable(selectedList, saver = LazyListState.Saver) { LazyListState() }
        val discoverEntryFocus = remember { FocusAnchor() }
        /* 推荐 shelf 的分类条与首卡各持一个锚点：页头 Down 逐层进入，
           卡片 Up 回分类条，而不是跳去导航。 */
        val recommendEntryFocus = remember { FocusAnchor() }
        val recommendFirstCardFocus = remember { FocusAnchor() }
        /* 推荐之外第一个 shelf 的首卡：无推荐时页头/分类条 Down 的落点；
           滚远后节点不存在时 attached 为假，交还几何搜索。 */
        val discoverBelowFocus = remember { FocusAnchor() }
        /* Detail pages put their actions in the page head. A LazyColumn row has no geometric
           neighbour above it, so the first row declares the head as its Up target. */
        val detailHeaderFocus = remember { FocusAnchor() }
        var detailHeaderFocused by remember { mutableStateOf(false) }
        val detailLoadingFocus = remember { FocusAnchor() }
        var focusedBrowseGeneration by remember { mutableIntStateOf(-1) }
        LaunchedEffect(browseItem != null) { if (browseItem == null) focusedBrowseGeneration = -1 }
        /* Details are opened from cards in several lists; one requester per card lets Back
           return the remote to the exact card instead of the page's first entry. */
        val detailCardFocus = remember { mutableMapOf<String, FocusRequester>() }
        fun detailFocus(key: String) = detailCardFocus.getOrPut(key) { FocusRequester() }
        fun showSubjectMenu(plugin: Plugin, kind: String, item: JSONObject, focus: FocusRequester) {
            menuReturnFocus = focus
            subjectMenu = SavedSubject(plugin.id, kind, item, plugin.displayName)
        }

        /* Track rows are focus targets too: a detail opened from a row returns to that row,
           and a list that keeps its own LazyListState has to scroll back to it first. */
        val trackRowFocus = remember { mutableMapOf<String, FocusRequester>() }
        fun trackFocus(key: String) = trackRowFocus.getOrPut(key) { FocusRequester() }
        val browseAlbumRowState = remember(browseItem, browsePluginId) { LazyListState() }
        val browseSongListState = remember(browseGeneration, browsePluginId) { LazyListState() }
        /* 发现 owns one list state so returning from a chart can put the shelf back on screen
           under the card you came from — and so the mini player's Up can scroll to a card the
           list has since virtualized away. */
        val discoverListState = rememberLazyListState()
        val recommendationRow = rememberSaveable(recommendationSource?.id, saver = LazyListState.Saver) { LazyListState() }
        val seedRow = rememberLazyListState()
        val artistRow = rememberLazyListState()
        val albumRow = rememberLazyListState()
        /* The card the remote last held, with its row: the bar is outside this list, so Up
           from it has to be told where to go back to. */
        val discoverFocusMemory = remember { mutableStateOf<Pair<FocusRequester, Int>?>(null) }
        /* Same idea for the two lists that keep their head inside the scroll (a detail's hero and
           shelf titles, a chart's first row): scroll far enough and the node the mini bar would
           name for Up no longer exists, so Up looks like a dead key. The row records itself. */
        val detailFocusMemory = remember { mutableStateOf<Pair<FocusRequester, Int>?>(null) }
        /* 搜索页的迷你条上键恢复：记住结果行与其列表下标，行被回收时先滚回。
           第三位是网格内的列号（歌曲列表恒为 -1），供 down 键点名同列卡片。 */
        val (committedTerm, displayedSearchType, displayedSearchSources, hasSearchResults, editingSearch) = searchNavigation
        val searchFocusMemory = remember(committedTerm, displayedSearchType, pluginSignature, displayedSearchSources) {
            mutableStateOf<Triple<FocusRequester, Int, Int>?>(null)
        }
        val searchSuggestionsVisible = !busy && editingSearch
        val searchListState = rememberSaveable(committedTerm, displayedSearchType, saver = LazyListState.Saver) { LazyListState() }
        val searchNavigationScope = rememberCoroutineScope()
        DisposableEffect(page, committedTerm, displayedSearchType, pluginSignature, displayedSearchSources, searchSuggestionsVisible, searchSession.generation) {
            onDispose { searchNavigationScope.coroutineContext.cancelChildren() }
        }
        /* The 音乐榜单 shelf header is one item past the optional 歌手/专辑 shelves above it;
           a chart card's row index is this plus its chunk index. */
        val discoverChartsOffset = 1 + (if (artistSeeds.isNotEmpty()) 2 else 0) +
            (if (recommendationSource != null) 1 else 0) +
            (if (savedArtists.isNotEmpty()) 2 else 0) + (if (savedAlbums.isNotEmpty()) 2 else 0)
        /* 歌手/专辑 is sectioned; a card deep in it has to be scrolled back into view before
           its FocusRequester exists after returning from the detail it opened. */
        val librarySubjectListState = rememberSaveable(selectedList, saver = LazyListState.Saver) { LazyListState() }
        /* A chart keeps its scroll while a detail opened from one of its rows is on screen. */
        val chartSongListState = remember(discoverySession.chartSelection) { LazyListState() }
        val pluginsFocus = remember { FocusRequester() }
        val addFocus = remember { FocusRequester() }
        /* The settings content scrolls, which makes it a separate focus space: a directional
           search from the rail never reaches it, so the rail<->content edges are declared. */
        /* Rail order in one place: Down from 设置 enters the rail at its top, so the list
           the remote walks and the map of anchors cannot drift apart. */
        val settingsSections = remember { listOf("外观", "推荐", "音源", "播放", "关于", "服务器") }
        val sectionFocus = remember { mapOf("外观" to FocusAnchor(), "推荐" to FocusAnchor(), "音源" to FocusAnchor(), "播放" to FocusAnchor(), "关于" to FocusAnchor(), "服务器" to FocusAnchor()) }
        val sourceActionFocus = remember { FocusAnchor() }
        val sectionEntryFocus = remember { mapOf("外观" to FocusAnchor(), "推荐" to FocusAnchor(), "音源" to sourceActionFocus, "播放" to FocusAnchor(), "关于" to FocusAnchor(), "服务器" to FocusAnchor()) }
        val configEntryFocus = remember { FocusAnchor() }
        val accountFeedEntryFocus = remember { FocusAnchor() }
        val accountFeedListState = remember(activeFeed?.pluginId, activeFeed?.type) { LazyListState() }
        val accountFeedFocusMemory = remember(activeFeed?.pluginId, activeFeed?.type) {
            mutableStateOf<Pair<FocusRequester, Int>?>(null)
        }
        val miniFocus = remember { FocusRequester() }
        // 发现页先进入推荐分类，没有推荐时进入首张卡片或空状态入口。
        fun discoverContentEntry(): FocusAnchor = when {
            recommendEntryFocus.attached -> recommendEntryFocus
            discoverBelowFocus.attached -> discoverBelowFocus
            else -> discoverEntryFocus
        }
        /* The bar and the page bodies live in different scroll/focus spaces, so a directional
           search from the bar sometimes finds nothing. Name the landing spot per page instead. */
        fun entryFocus(target: String): FocusAnchor? = when (target) {
            "fnmusic", "fncatalog", "fnsearch", "fnmine", "fnsettings" -> fnEntry
            "home" -> when {
                showUpdatePrompt && updatePromptFocus.attached -> updatePromptFocus
                heroFocus.attached -> heroFocus
                else -> null
            }
            "search" -> searchInputFocus
            "library" -> when {
                libraryActiveFeed != null -> accountFeedEntryFocus
                selectedPlaylist != null -> playlistBackFocus
                else -> libraryTabs[libraryTabKey]
            }
            "plugins" -> when {
                pluginActiveFeed != null -> accountFeedEntryFocus
                configured != null -> configEntryFocus
                else -> sectionFocus.getValue(settingsSection)
            }
            "discover" -> when {
                browseItem != null -> detailHeaderFocus
                discoverySession.chartSelection != null -> discoverEntryFocus.takeIf { discoverySession.chartSongs.isNotEmpty() }
                else -> discoverContentEntry()
            }
            else -> null
        }
        val pageEntryFocus = entryFocus(page)
        val navTabs = if (page in setOf("home", "search", "library", "discover"))
            listOf("fnmusic" to fnNav, "home" to homeFocus, "search" to searchFocus, "library" to libraryFocus, "discover" to discoverFocus, "plugins" to pluginsFocus)
        else fnTabs + ((if (page == "fnsettings") "fnsettings" else "plugins") to pluginsFocus)
        var navFocused by remember { mutableStateOf(false) }
        var navRemoteFocused by remember { mutableStateOf(false) }
        var navPreviewPage by remember { mutableStateOf<String?>(null) }
        fun isTopNavPreview(): Boolean = navFocused && navPreviewPage == page
        var handoffSeq by remember { mutableLongStateOf(0L) }
        var focusHandoff by remember { mutableStateOf<SubpageFocusHandoff?>(null) }
        fun requestSubpageFocus(target: SubpageFocusTarget) {
            navPreviewPage = null
            focusHandoff = SubpageFocusHandoff(++handoffSeq, target)
        }
        fun consumeFocusHandoff(token: Long) {
            if (focusHandoff?.token == token) focusHandoff = null
        }
        fun clearFocusHandoff() {
            focusHandoff = null
        }
        fun activeTabFocus(): FocusRequester =
            navTabs.firstOrNull { it.first == page }?.second ?: homeFocus
        val navTabFocus = activeTabFocus()
        RestoreFocusAfterDialog(githubProxyDialogOpen, githubProxyOrigin, navTabFocus)
        fun focusActiveTab() {
            activeTabFocus().requestFocus()
        }
        val contentMenuOpen = trackMenu != null || subjectMenu != null || collectionMenu != null || libraryListMenu
        var resolvingSubject by remember { mutableStateOf("") }
        /* 界面侧补落焦：搜索页优先回结果首条，其余回页面入口；弹窗与播放页自己持有焦点。 */
        LaunchedEffect(focusRecovery) {
            if (focusRecovery == 0) return@LaunchedEffect
            if (playerOpen || queueOpen || contentMenuOpen || importDialog || activeMv != null) return@LaunchedEffect
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            val target = if (page == "search" && !searchSuggestionsVisible && searchResultsFocus.attached) searchResultsFocus
                else entryFocus(page)
            fun replayPendingKey() {
                replayKey?.let { key ->
                    replayKey = null
                    replaying = true
                    try { dispatchKeyEvent(KeyEvent(key)) } finally { replaying = false }
                }
            }
            repeat(6) {
                withFrameNanos { }
                if (target?.requestIfAttached() == true) {
                    replayPendingKey()
                    return@LaunchedEffect
                }
            }
            if (page in fnPages && fnFocusRestorer.value?.invoke() == true) {
                replayPendingKey()
                return@LaunchedEffect
            }
            if (runCatching { miniFocus.requestFocus() }.getOrDefault(false) ||
                runCatching { activeTabFocus().requestFocus() }.getOrDefault(false)
            ) {
                replayPendingKey()
                return@LaunchedEffect
            }
            replayKey = null
        }
        LaunchedEffect(contentMenuOpen, windowFocused) {
            if (contentMenuOpen) {
                menuWasOpen = true; menuPage = page; menuBrowse = browseItem; menuPlayer = playerOpen
                if (menuReturnFocus == null) menuReturnFocus = trackMenu?.originFocus?.let { detailCardFocus[it] }
            } else if (menuWasOpen && windowFocused) {
                menuWasOpen = false
                val target = menuReturnFocus; menuReturnFocus = null
                if (!shouldAutoFocus()) return@LaunchedEffect
                if (page != menuPage || browseItem !== menuBrowse || playerOpen != menuPlayer || importDialog) return@LaunchedEffect
                if (queueOpen) {
                    inputMode.requestKeyboardModeIfRemote(deviceProfile)
                    if (target?.requestAfterScroll { } != true)
                        (if (queue.isEmpty()) queueRootFocus else queuePlaybackFocus).requestAfterScroll { }
                    return@LaunchedEffect
                }
                repeat(4) {
                    withFrameNanos { }
                    if (!shouldAutoFocus()) return@LaunchedEffect
                    inputMode.requestKeyboardModeIfRemote(deviceProfile)
                    if (target != null && runCatching { target.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                }
                if (!shouldAutoFocus() || page != menuPage || browseItem !== menuBrowse || playerOpen != menuPlayer || importDialog || resolvingSubject.isNotBlank()) return@LaunchedEffect
                val content = when (page) {
                    "home" -> homeBodyFocus
                    "search" -> searchResultsFocus
                    "library" -> if (libraryActiveFeed != null) accountFeedEntryFocus else libraryContentFocus
                    "discover" -> discoverEntryFocus
                    "plugins" -> when {
                        pluginActiveFeed != null -> accountFeedEntryFocus
                        configured != null -> configEntryFocus
                        else -> null
                    }
                    else -> null
                }
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                if (!content.requestIfAttached() && !pageEntryFocus.requestIfAttached()) focusActiveTab()
            }
        }
        val pageScope = rememberCoroutineScope()
        val focusManager = LocalFocusManager.current
        /* Moving along the top bar previews each page; only leaving the bar hands focus to the
           body. Without this, the page focus effect and the preview would fight each other. */
        /* Settings rows remember themselves here; the mini player's Up returns to the last
           one instead of the page entry (the rail). */
        val bodyFocusMemory = remember { mutableStateOf<FocusRequester?>(null) }
        LaunchedEffect(configured, activeFeed, settingsSection) { bodyFocusMemory.value = null }
        fun resetDiscoveryRoot() {
            clearBrowse()
            homeChartOrigin = false
            discoverySession.closeChart()
            browseReturnPage = "discover"
            playerMenuRestoreRow = null
            pageScope.launch { discoverListState.scrollToItem(0) }
        }
        fun openPhoneHub(entry: String? = null, origin: FocusRequester? = null) {
            phoneOrigin = origin?.let { page to it }
            phoneSessions.remoteEntry = entry ?: when {
                page == "plugins" -> "settings"
                page == "search" || queue.isEmpty() -> "search"
                else -> "play"
            }
            /* Reopening the QR after hiding it reuses the live session, so the phone page that
               is already open keeps the same address. A leftover config form is not a remote. */
            if (phoneSessions.showRemoteQr()) return
            val issuedForOwner = !partyMode
            var issuedSession: tv.prism.remote.PhoneInput? = null
            val auraPhone = tv.prism.remote.AuraPhone(
                context = this@PrismApp,
                player = { controller },
                owner = { issuedForOwner && issuedSession != null && issuedSession === phoneSessions.remoteSession && !partyMode && !restoringBackup },
                play = { songs -> playCollection(songs) },
                enqueue = { song -> enqueueSong(song, false) },
                libraryProvider = { library },
                playAt = { songs, index -> playCollection(songs, shuffle = false, startIndex = index) },
                registerCover = ::registerRemoteBrowseCover,
                roamAction = { startFnRoam(restart = true) },
            )
            val commands = PhoneRemoteCommands(
                aura = auraPhone::execute,
                isRestoring = { restoringBackup },
                isPartyMode = { partyMode },
                playback = PhoneRemoteCommands.Playback(
                    toggle = {
                        val active = mvRemote
                        if (activeMv != null && active != null) active.togglePlay() else togglePhonePlayback()
                    },
                    step = { delta ->
                        val active = mvRemote
                        if (activeMv != null && active != null) {
                            if (delta < 0) active.prevOrRewind() else active.nextOrForward()
                        } else {
                            require(queue.isNotEmpty()) { "播放列表为空" }
                            step(delta)
                        }
                    },
                    favorite = {
                        val song = queue.getOrNull(queueIndex) ?: error("还没有正在播放的歌曲")
                        toggleFavorite(song)
                    },
                    seek = { target ->
                        val active = mvRemote
                        if (activeMv != null && active != null) {
                            val total = active.read().duration.takeIf { it > 0 } ?: target
                            active.seekTo(target.coerceIn(0L, total))
                        } else {
                            val limit = durationMs.takeIf { it > 0 } ?: target
                            seekPlayback(target.coerceIn(0L, limit))
                        }
                    },
                    playQueueItem = { index, key ->
                        require(queue.getOrNull(index)?.key == key) { "播放列表已变化，请重新选择歌曲" }
                        playAt(index, openPlayer = false)
                    },
                    queuePage = { offset ->
                        require(offset == -1 || offset in queue.indices) { "播放列表已变化，请重新定位" }
                        phoneQueueOffset = offset
                    },
                    removeQueue = { clientId, index, key ->
                        require(queue.getOrNull(index)?.key == key) { "播放列表已变化，请重新查看" }
                        if (partyMode) {
                            require(index != queueIndex) { "正在播放的歌曲不能移除" }
                            require(clientId.isNotBlank() && partyRequesterClients[key] == clientId) { "只能移除自己点的歌曲" }
                        }
                        removeQueueItem(index)
                    },
                    availableQualities = { currentPhoneQualities() },
                    quality = { tier ->
                        if (queue.isNotEmpty() && queue.getOrNull(queueIndex)?.pluginId != "local") switchQuality(tier)
                    },
                    mv = { open ->
                        if (open) {
                            val current = queue.getOrNull(queueIndex) ?: error("还没有正在播放的歌曲")
                            require(current.hasMv && plugins.state.value.plugins.any {
                                it.id == current.pluginId && it.enabled && it.capabilities.has("mvSource")
                            }) { "当前歌曲暂不支持 MV" }
                            openMv(current)
                        } else if (activeMv != null) {
                            closeMv()
                        }
                    },
                    mvAction = { cmd ->
                        val active = mvRemote ?: error("当前未在播放 MV")
                        when (cmd) {
                            "mvRestart" -> active.restart()
                            "mvLoop" -> active.toggleLoop()
                            "mvSpeed" -> active.cycleSpeed()
                            "mvFill" -> active.toggleFill()
                            else -> error("未知 MV 操作")
                        }
                    },
                ),
                search = PhoneRemoteCommands.Search(
                    start = { clientId, query ->
                        if (partyMode) {
                            partySearch(clientId, query)
                        } else {
                            check(contentTasks.values.none { it.running }) { "请等待当前导入或音源操作完成" }
                            searchViewModel.editDraft(query)
                            playerOpen = false
                            page = "search"
                            search(query)
                        }
                    },
                    select = { clientId, generation, key, play, next, guest ->
                        if (partyMode) {
                            require(!play) { "聚会点歌模式不能切歌，请点歌或插播下一首" }
                            val ps = partySearchFor(clientId)
                            require(generation == ps.session.generation) { "搜索结果已更新，请重新选择" }
                            val song = ps.results.firstOrNull { it.key == key } ?: error("这首歌已不在搜索结果中，请重新搜索")
                            enqueuePartySong(song, next, guest, clientId)
                        } else {
                            require(searchType == "music" && generation == searchSession.generation) { "搜索结果已更新，请重新选择" }
                            val song = results.firstOrNull { it.key == key } ?: error("这首歌已不在搜索结果中，请重新搜索")
                            if (play) playSingle(song) else enqueueSong(song, next)
                        }
                    },
                    more = { clientId ->
                        if (partyMode) {
                            val ps = partySearchFor(clientId)
                            check(!ps.busy && ps.nextPages.isNotEmpty()) { "当前无法加载更多" }
                            partySearch(clientId, ps.term, append = true)
                        } else {
                            check(!busy && hasMore && searchType == "music") { "当前无法加载更多" }
                            search(searchTerm, append = true, focusResults = false)
                        }
                    },
                    type = ::changePhoneSearchType,
                    source = { clientId, id -> if (partyMode) changePartySearchSource(clientId, id) else changePhoneSearchSource(id) },
                    subscription = ::searchUsingSubscription,
                ),
                sources = PhoneRemoteCommands.Sources(
                    plugins = plugins,
                    runContentTask = ::runContentTask,
                    importPlaylist = { name, url -> importPlaylist(name, url, importTargetPlugin()) },
                    resolveReplacement = ::resolvePluginReplacement,
                ),
                app = PhoneRemoteCommands.App(
                    preference = ::updatePreference,
                    toggleMiniLyrics = { updatePreference("miniLyrics", (!showMiniLyrics).toString()) },
                    homeShelf = { id, visible ->
                        require(homeSectionOptions.any { it.first == id }) {
                            "栏目不存在"
                        }
                        if (visible == (id in homeShelfHidden)) toggleHomeShelf(id)
                    },
                    showPlayer = { playerOpen = it },
                    page = { destination ->
                        returnFromPlayerSearch = null
                        if (destination == "discover") resetDiscoveryRoot()
                        page = destination
                        playerOpen = false
                    },
                    backup = { withContext(Dispatchers.IO) { LibraryBackup.build(this@PrismApp, library, plugins).toString() } },
                    restore = ::restorePhoneBackup,
                    testGithubProxy = { raw ->
                        val result = GitHubProxy.testConnectivity(raw)
                        result.ok to result.summary
                    },
                ),
                accountFeeds = PhoneRemoteCommands.AccountFeeds(
                    resolvePlugin = { id -> plugins.state.value.plugins.firstOrNull { it.id == id } },
                    revisionOf = { plugin -> plugins.accountFeedRevision(plugin) },
                    sessionRevisionOf = { plugin -> plugins.accountFeedSessionRevision(plugin) },
                    fetchFeed = { plugin, type, append, forceRefresh, basePage ->
                        plugins.fetchAccountFeed(plugin, type, append = append, forceRefresh = forceRefresh, basePage = basePage)
                    },
                    fetchSheetPage = { plugin, rawItem, pageNum ->
                        val loaded = plugins.client.callPage(plugin, "getMusicSheetInfo", pageNum.coerceAtLeast(1), "musicList") { p ->
                            JSONArray().put(JSONObject(rawItem.toString())).put(p)
                        }
                        val result = loaded.response
                        val items = result.optJSONArray("musicList")
                        val count = items?.length() ?: 0
                        val songs = (0 until minOf(count, 200)).mapNotNull { items?.optJSONObject(it)?.let(plugin::song) }
                        val info = mergeBrowseDetailMetadata("sheet", rawItem, result)
                        val title = info.optString("title").ifBlank { info.optString("name").ifBlank { "歌单详情" } }
                        val subtitle = listOfNotNull(
                            info.optString("artist").takeIf { it.isNotBlank() },
                            plugin.displayName.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        val artwork = info.optString("artwork").ifBlank { info.optString("coverImg") }
                        PhoneRemoteCommands.AccountSheetPage(
                            title = title,
                            subtitle = subtitle,
                            artwork = artwork,
                            songs = songs,
                            page = loaded.number,
                            hasMore = !result.optBoolean("isEnd", true),
                        )
                    },
                    openSheetOnTv = { plugin, rawItem ->
                        openBrowse(plugin, JSONObject(rawItem.toString()), "sheet")
                    },
                    playSingle = { song -> playSingle(song) },
                    playCollection = { songs, shuffle -> playCollection(songs, shuffle = shuffle) },
                    enqueueSong = { song, next ->
                        val alreadyCurrent = queue.getOrNull(queueIndex)?.key == song.key
                        enqueueSong(song, next)
                        !alreadyCurrent
                    },
                    playPersonalRadar = { plugin, songs, startIndex, loadedPage, hasMore, shuffle ->
                        playPersonalRadar(plugin, songs, startIndex, loadedPage, hasMore, shuffle)
                    },
                ),
            )
            phoneSessions.openRemote(
                snapshot = { clientId -> phoneSnapshot(importTargetPlugin()?.displayName.orEmpty(), importCapablePlugins().size, clientId) },
                command = commands::execute,
                cover = { key -> loadRemoteCover(key) },
                lyricsProvider = { key -> phoneLyricsJson(key) },
            )
            issuedSession = phoneSessions.remoteSession
        }
        val enterPage: (String) -> Unit = enter@{ target ->
            clearFocusHandoff()
            navPreviewPage = null
            returnFromPlayerSearch = null
            // Selecting the tab is an explicit trip to the discovery root, not Back.
            if (target == "discover") {
                resetDiscoveryRoot()
            }
            if (target == "library" && page == "library" && libraryActiveFeed != null) {
                accountFeedFocusMemory.value = null
                bodyFocusMemory.value = null
                libraryViewModel.finishCloudFocusReturn()
                pluginViewModel.closeAccountFeed(rememberReturn = false)
            }
            if (target == "plugins" && page == "plugins" && pluginActiveFeed != null) {
                accountFeedFocusMemory.value = null
                bodyFocusMemory.value = null
                pluginViewModel.closeAccountFeed(rememberReturn = false)
            }
            val origin = homePlaylistOrigin
            if (target == "home" && origin != null) {
                returnToHomePlaylist(origin)
                return@enter
            }
            homePlaylistOrigin = null
            homeChartOrigin = false
            page = target
            if (shouldAutoFocus()) {
                pageScope.launch {
                    if (target == "home" && !heroFocus.attached && homeListState.firstVisibleItemIndex > 0) {
                        runCatching { homeListState.scrollToItem(0) }
                    }
                    repeat(12) {
                        withFrameNanos { }
                        if (!shouldAutoFocus() || page != target || playerOpen) return@launch
                        if (entryFocus(target)?.requestIfAttached() == true) return@launch
                    }
                    if (!shouldAutoFocus()) return@launch
                    if (target == "home" && page == "home" && !playerOpen) {
                        if (radioCardFocus.requestIfAttached() || homeBodyFocus.requestIfAttached()) return@launch
                    }
                    if (page == target && !playerOpen) focusActiveTab()
                }
            }
        }
        /* 标签首帧算出并占固定槽位：聚焦后才出现会把整行重排。 */
        fun qualityTagOf(song: Song): String? {
            val qualities = song.data.optJSONObject("qualities") ?: return null
            return when {
                qualities.has("hires") -> "Hi-Res"
                qualities.has("flac24bit") -> "24-bit"
                qualities.has("flac") -> "无损"
                /* Standard-tier plugins say super instead of naming a codec. */
                qualities.has("super") -> "无损"
                else -> null
            }
        }
        /* Leaving the player through a subject link lands on a detail or search page, not on the mini
           player; keep the end-of-playback focus handoff from yanking the remote back. */
        var suppressMiniReturn by remember { mutableStateOf(false) }
        /* The album name alone is ambiguous, so the music-search fallback includes the artist. */
        fun searchSubject(name: String, kind: String, song: Song, playerMenuRow: String?) {
            if (playerOpen) {
                val originPage = page
                val originBrowse = captureBrowse()
                val originStack = browseStack.toList()
                returnFromPlayerSearch = {
                    browseStack.clear()
                    browseStack.addAll(originStack)
                    browseItem = null
                    originBrowse?.let(::restoreBrowse)
                    playerMenuRestoreRow = playerMenuRow
                    page = originPage
                    playerOpen = true
                }
            }
            playerOpen = false
            if (song.pluginId == FnMusic.ID) {
                fnDestination = FnDestination(name, kind, song.data.optString(kind + "Id"), song.data.optString("fnServer"))
                page = "fnsearch"
                return
            }
            val albumCapable = plugins.state.value.plugins.any { it.enabled && supportsSubjectSearch(it, "album") }
            val query = if (kind == "album" && song.artist.isNotBlank() && song.artist != "未知歌手") "${song.artist} $name" else name
            searchViewModel.editDraft(query)
            searchType = if (kind == "album" && !albumCapable) "music" else kind
            page = "search"
            if (!busy || searchSession.isRunning) search(query, navigating = true)
        }
        /* A song carries only the artist and album names; the detail calls need the source's own
           entity object. Our plugins also emit artistId/albumId (a Prism-only extra), which
           opens the detail directly and avoids guessing among search hits. Sources that only
           give names fall back to searching the same source. */
        fun openSubject(song: Song, kind: String, originFocus: String = "", menu: Boolean = false, playerMenuRow: String? = null) {
            subjectJob?.cancel()
            resolvingSubject = ""
            queueOpen = false
            val label = if (kind == "artist") "歌手" else "专辑"
            val name = (if (kind == "artist") song.artist else song.album).trim()
            if (name.isBlank() || name == "未知歌手") { status = "这首歌没有${label}信息"; return }
            if (playerOpen) suppressMiniReturn = true
            val plugin = plugins.state.value.plugins.firstOrNull { it.id == song.pluginId && it.enabled }
            if (plugin == null) {
                searchSubject(name, kind, song, playerMenuRow)
                return
            }
            fun acceptSubject(item: JSONObject) {
                if (menu) showSubjectMenu(plugin, kind, item, detailFocus(originFocus))
                else openBrowse(plugin, item, kind, originFocus, playerMenuRow)
            }
            val directId = (if (kind == "artist") song.data.optString("artistId") else song.data.optString("albumId"))
                .trim()
            if (directId.isNotBlank()) {
                val subject = JSONObject()
                    .put("id", directId)
                    .put("title", name)
                    .put("name", name)
                    .put("artist", song.artist)
                    .put("artwork", if (kind == "artist") song.data.optString("artistArtwork") else song.artwork)
                status = ""
                acceptSubject(subject)
                return
            }
            /* Without a platform id the only route is a subject search; a source that
               declares only song search gets the search page instead of an empty detail. */
            if (!supportsSubjectSearch(plugin, kind)) {
                searchSubject(name, kind, song, playerMenuRow)
                return
            }
            val originPage = page
            val originPlayer = playerOpen
            val originItem = browseItem
            resolvingSubject = "正在查找$label · $name"
            subjectJob = lifecycleScope.launch {
                try {
                    val response = plugins.client.call(plugin.source, plugin.variables, "search",
                        JSONArray().put(name).put(1).put(kind), plugin.id) as? JSONObject ?: error("音源未返回搜索结果")
                    val data = response.optJSONArray("data") ?: JSONArray()
                    if (originPage != page || originPlayer != playerOpen || originItem !== browseItem) return@launch
                    val candidates = (0 until minOf(data.length(), 50)).mapNotNull { data.optJSONObject(it) }
                    val wanted = normalizedName(name)
                    val exact = candidates.firstOrNull { normalizedName(subjectTitle(it)) == wanted }
                    val best = exact ?: if (kind == "album") {
                        candidates.firstOrNull {
                            val candidate = normalizedName(subjectTitle(it))
                            candidate.isNotBlank() && (candidate.contains(wanted) || wanted.contains(candidate))
                        } ?: candidates.firstOrNull()
                    } else null
                    if (best == null) {
                        status = "没有找到「$name」的$label，已改为搜索"
                        searchSubject(name, kind, song, playerMenuRow)
                    } else {
                        status = ""
                        acceptSubject(best)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) {
                    if (originPage != page || originPlayer != playerOpen || originItem !== browseItem) return@launch
                    status = "打开$label 失败：${e.message ?: "未知错误"}，已改为搜索"
                    searchSubject(name, kind, song, playerMenuRow)
                } finally { if (kotlinx.coroutines.currentCoroutineContext().isActive) resolvingSubject = "" }
            }
        }
        var playerWasOpen by remember { mutableStateOf(false) }
        /* Which tiers a plugin actually serves is knowable in advance, but only by asking it. One
           probe per track, cached for the session, and deliberately started after playback has
           resolved its own stream: two concurrent getMediaSource calls on the same track fight
           each other and the loser reports a tier as missing. A lone failure is not evidence —
           two in a row ends the ladder. */
        val currentPlaybackSong = playbackSong()
        val currentPlaybackPlugin = currentPlaybackSong?.let { target ->
            state.plugins.firstOrNull { it.id == target.pluginId }
        }
        LaunchedEffect(
            playerOpen,
            queueIndex,
            currentPlaybackSong?.key,
            currentPlaybackPlugin?.source,
            currentPlaybackPlugin?.metadata?.optJSONArray("supportedQualities")?.toString(),
            currentPlaybackPlugin?.variables?.toString(),
        ) {
            availableTiers = emptyList()
            if (!playerOpen || currentPlaybackSong == null) return@LaunchedEffect
            val plugin = currentPlaybackPlugin ?: return@LaunchedEffect
            availableTiers = qualityOptions(plugin, currentPlaybackSong)
        }
        /* 关闭播放页后回到离开的那一行；点不到（那首歌已被挪走）就滚回页首用列表锚点。 */
        suspend fun restorePlayerReturnFocus(): Boolean {
            fun tryRequest(requester: FocusRequester?): Boolean =
                requester != null && runCatching { requester.requestFocus() }.getOrDefault(false)
            val remembered = when (page) {
                "home" -> homeFocusMemory.value
                "search" -> searchFocusMemory.value?.first
                "library" -> when {
                    libraryActiveFeed != null -> accountFeedFocusMemory.value?.first ?: bodyFocusMemory.value
                    selectedList == "cloud" -> libraryCloudFocusMemory.value?.first ?: bodyFocusMemory.value
                    else -> bodyFocusMemory.value
                }
                "discover" -> detailFocusMemory.value?.first ?: discoverFocusMemory.value?.first
                "plugins" -> if (pluginActiveFeed != null) accountFeedFocusMemory.value?.first ?: bodyFocusMemory.value else bodyFocusMemory.value
                else -> null
            }
            val opener = playerOrigin?.takeIf { it.first == page }?.second
            if (opener?.requestAfterScroll { } == true) return true
            repeat(3) { withFrameNanos { }; if (tryRequest(remembered)) return true }
            when (page) {
                "fnmusic", "fncatalog", "fnsearch", "fnmine", "fnsettings" -> {
                    if (fnFocusRestorer.value?.invoke() == true) return true
                    repeat(4) {
                        withFrameNanos { }
                        if (fnEntry.requestIfAttached()) return true
                    }
                    return false
                }
                "home" -> return homeBodyFocus.requestIfAttached()
                "search" -> {
                    val index = searchFocusMemory.value?.second ?: 0
                    runCatching { searchListState.scrollToItem(index) }
                    repeat(4) { withFrameNanos { }; if (tryRequest(remembered)) return true }
                    return searchResultsFocus.requestIfAttached()
                }
                "library" -> {
                    if (libraryActiveFeed != null) {
                        val memory = accountFeedFocusMemory.value
                        memory?.let { runCatching { accountFeedListState.scrollToItem(it.second) } }
                        repeat(4) { withFrameNanos { }; if (tryRequest(remembered)) return true }
                        return accountFeedEntryFocus.requestIfAttached()
                    }
                    if (selectedList == "cloud") {
                        val memory = libraryCloudFocusMemory.value
                        memory?.let { runCatching { libraryCloudListState.scrollToItem(it.second) } }
                        repeat(4) { withFrameNanos { }; if (tryRequest(remembered)) return true }
                        return libraryContentFocus.requestIfAttached()
                    }
                    return libraryContentFocus.requestIfAttached()
                }
                "discover" -> {
                    val memory = detailFocusMemory.value ?: discoverFocusMemory.value
                    val list = when {
                        browseItem != null -> browseSongListState
                        discoverySession.chartSelection != null -> chartSongListState
                        else -> discoverListState
                    }
                    memory?.let { runCatching { list.scrollToItem(it.second) } }
                    repeat(4) { withFrameNanos { }; if (tryRequest(remembered)) return true }
                    return discoverEntryFocus.requestIfAttached()
                }
                "plugins" -> {
                    if (pluginActiveFeed != null) {
                        val memory = accountFeedFocusMemory.value
                        memory?.let { runCatching { accountFeedListState.scrollToItem(it.second) } }
                        repeat(4) { withFrameNanos { }; if (tryRequest(remembered)) return true }
                        return accountFeedEntryFocus.requestIfAttached()
                    }
                    return if (configured != null) configEntryFocus.requestIfAttached()
                    else sectionFocus.getValue(settingsSection).requestIfAttached()
                }
            }
            return false
        }
        LaunchedEffect(playerOpen) {
            if (!playerOpen) {
                playerScreenOff = false
                screenOffSettled = true
            }
            if (playerOpen) {
                clearFocusHandoff()
                playerWasOpen = true
            }
            else if (playerWasOpen) {
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                repeat(2) { withFrameNanos { } }
                /* Leaving the player for a subject page on purpose: that page owns the
                   focus handoff, so the mini player must not pull the remote back behind
                   the detail (which left the first Back with no focus owner). */
                val enteringNewDetail = page == "discover" && browseItem != null && focusedBrowseGeneration != browseGeneration
                if (!suppressMiniReturn && !enteringNewDetail && shouldAutoFocus()) {
                    var restored = restorePlayerReturnFocus()
                    if (!restored) {
                        repeat(4) {
                            if (!restored) {
                                withFrameNanos { }
                                restored = runCatching { miniFocus.requestFocus() }.getOrDefault(false)
                            }
                        }
                    }
                    if (!restored) {
                        runCatching { focusActiveTab() }
                    }
                }
                suppressMiniReturn = false
                playerOrigin = null
                playerWasOpen = false
            }
        }
        RestoreFocusAfterDialog(
            open = importDialog,
            origin = importOrigin?.second,
            fallback = when {
                selectedPlaylist != null -> playlistBackFocus.requester
                libraryHeaderFocus.attached -> libraryHeaderFocus.requester
                else -> libraryEmptyFocus.requester
            },
            enabled = page == importOrigin?.first && !playerOpen && !phoneSessions.dialogVisible && !libraryListMenu,
        )
        RestoreFocusAfterDialog(
            open = updateDialogOpen,
            origin = updateOrigin?.second,
            fallback = if (page == "home") heroFocus.requester else pageEntryFocus?.requester,
            enabled = page == updateOrigin?.first && !playerOpen,
        )
        RestoreFocusAfterDialog(
            open = phoneSessions.dialogVisible && phoneSessions.remoteMode,
            origin = phoneOrigin?.second,
            fallback = pageEntryFocus?.requester,
            enabled = page == phoneOrigin?.first && !playerOpen && !phoneSessions.dialogVisible,
        )
        RestoreFocusAfterDialog(
            open = guideOpen,
            origin = guideHelpFocus,
            fallback = heroFocus.requester,
            enabled = page == "home" && !playerOpen,
        )
        var homeInitialFocused by remember { mutableStateOf(false) }
        suspend fun focusHomeLanding(ignoreNav: Boolean = false) {
            if (!windowFocused || !shouldAutoFocus()) return
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            if (!heroFocus.attached && homeListState.firstVisibleItemIndex > 0) {
                runCatching { homeListState.scrollToItem(0) }
            }
            repeat(12) {
                withFrameNanos { }
                if (!shouldAutoFocus() || (!ignoreNav && navFocused) || playerOpen || guideOpen || page != "home") return
                val target = when {
                    showUpdatePrompt && updatePromptFocus.attached -> updatePromptFocus
                    heroFocus.attached -> heroFocus
                    else -> null
                }
                if (target?.requestIfAttached() == true) {
                    homeInitialFocused = true
                    return
                }
            }
            if (shouldAutoFocus() && (radioCardFocus.requestIfAttached() || homeBodyFocus.requestIfAttached())) homeInitialFocused = true
        }
        LaunchedEffect(windowFocused, state.plugins.isEmpty(), activePlugins.isEmpty()) {
            if (!windowFocused || page != "home" || navFocused || playerOpen || guideOpen || updateDialogOpen || phoneSessions.dialogVisible || contentMenuOpen || importDialog) return@LaunchedEffect
            if (!homeInitialFocused) {
                focusHomeLanding()
            }
        }
        LaunchedEffect(activePlugins.isEmpty(), queue.isEmpty()) {
            if (page != "home" || !windowFocused || playerOpen || guideOpen || updateDialogOpen || phoneSessions.dialogVisible || contentMenuOpen || importDialog) return@LaunchedEffect
            /* Swapping between PrismHero and HomeSourceGuide detaches the focused header before
               the replacement attaches, letting Compose park focus on TopNavigation; reclaim it. */
            focusHomeLanding(ignoreNav = true)
        }
        LaunchedEffect(page, focusHandoff, configured, pluginActiveFeed, playerOpen, windowFocused) {
            val handoff = focusHandoff ?: return@LaunchedEffect
            val target = handoff.target as? SubpageFocusTarget.SettingsSection ?: return@LaunchedEffect
            if (playerOpen || !windowFocused) return@LaunchedEffect
            if (page != "plugins" || configured != null || pluginActiveFeed != null) return@LaunchedEffect
            if (!shouldAutoFocus()) {
                consumeFocusHandoff(handoff.token)
                return@LaunchedEffect
            }
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            repeat(8) {
                withFrameNanos { }
                if (!shouldAutoFocus() || page != "plugins" || playerOpen || focusHandoff?.token != handoff.token) return@LaunchedEffect
                if (sectionFocus.getValue(target.section).requestIfAttached()) {
                    consumeFocusHandoff(handoff.token)
                    return@LaunchedEffect
                }
            }
            consumeFocusHandoff(handoff.token)
        }
        val mountLibraryList = remember(page) { libraryViewModel.state.value.list }
        var focusedPage by remember { mutableStateOf(if (page == "home") "home" else "") }
        LaunchedEffect(page, windowFocused) {
            if (page != "search") focusSearchResults = false
            if (navPreviewPage != null && navPreviewPage != page) navPreviewPage = null
            if (focusHandoff?.target?.matchesPage(page) == false) clearFocusHandoff()
            if (page == focusedPage) return@LaunchedEffect
            if (!windowFocused) return@LaunchedEffect
            val entryLibraryList = mountLibraryList
            focusedPage = page
            /* The bar already owns focus while previewing; moving it now would stop the user
               from continuing left/right along the tabs. The player owns focus the same way:
               a detail's Back restores the player, and the page must not yank the remote
               out from under it. */
            if (isTopNavPreview() || playerOpen) return@LaunchedEffect
            /* Back from a detail restores the card that opened it; that effect owns focus. */
            if (pendingReturnFocus.isNotBlank() || (page == "home" && returningHomePlaylist != null))
                return@LaunchedEffect
            /* An explicit subpage handoff owns its destination's exact focus target. */
            if (focusHandoff?.target?.matchesPage(page) == true) return@LaunchedEffect
            if (!shouldAutoFocus()) {
                if (page == "library" && libraryViewModel.state.value.list != entryLibraryList) {
                    libraryViewModel.open(entryLibraryList)
                }
                return@LaunchedEffect
            }
            if (page == "home") {
                focusHomeLanding()
                return@LaunchedEffect
            }
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            withFrameNanos { }
            if (!shouldAutoFocus()) return@LaunchedEffect
            when (page) {
                "fnmusic", "fncatalog", "fnsearch", "fnmine", "fnsettings" -> fnEntry.requestIfAttached()
                "search" -> if (!focusSearchResults) searchInputFocus.requestIfAttached()
                /* A detail is opened from a card on another page: the effect below waits for its
                   songs and lands on the first one. Taking the bar's tab here would park the
                   remote on the top bar until the user pressed Down again. */
                "discover" -> if (browseItem == null && discoverySession.chartSelection == null) discoverContentEntry().requestIfAttached()
                /* Opening 我的 from 设置 should land on the list tab that is lit, not on the
                   bar's copy of it — otherwise the highlight and the remote disagree. */
                "library" -> {
                    val targetList = entryLibraryList
                    val targetTabKey = when {
                        targetList.startsWith("playlist:") -> "playlists"
                        targetList == "cloud" && readyCloudPlugins.isEmpty() -> "playlists"
                        else -> targetList
                    }
                    val targetPlaylist = if (targetList.startsWith("playlist:")) {
                        libraryState.playlists.firstOrNull { "playlist:${it.id}" == targetList }
                    } else null
                    for (attempt in 0 until 4) {
                        if (libraryViewModel.state.value.list != targetList) {
                            libraryViewModel.open(targetList)
                        }
                        val focused = when {
                            libraryActiveFeed != null -> accountFeedEntryFocus.requestIfAttached()
                            targetPlaylist != null -> playlistBackFocus.requestIfAttached()
                            else -> libraryTabs[targetTabKey].requestIfAttached()
                        }
                        if (focused) {
                            if (libraryViewModel.state.value.list != targetList) {
                                libraryViewModel.open(targetList)
                            }
                            break
                        }
                        withFrameNanos { }
                    }
                }
                "plugins" -> when {
                    pluginActiveFeed != null -> accountFeedEntryFocus.requestIfAttached()
                    configured != null -> configEntryFocus.requestIfAttached()
                    else -> sectionFocus.getValue(settingsSection).requestIfAttached()
                }
            }
        }
        /* 发现 swaps between the chart grid and two lists. Swapping recomposes away the node that
           held focus, so hand focus to whatever the new shape shows first — or back to the bar
           when the list came back empty, which would otherwise strand focus nowhere. */
        LaunchedEffect(page, browseItem != null, browseGeneration, discoverySession.chartSelection, windowFocused) {
            if (playerOpen || contentMenuOpen || queueOpen || importDialog || phoneSessions.dialogVisible) return@LaunchedEffect
            val returningToCard = pendingReturnFocus.isNotBlank()
            val enteringNewDetail = page == "discover" && !returningToCard && (
                (browseItem != null && focusedBrowseGeneration != browseGeneration) ||
                    discoverySession.chartSelection != null
            )
            if (navFocused && !enteringNewDetail && !returningToCard) return@LaunchedEffect
            /* A new list shape means a new set of rows; the old position must not be scrolled back. */
            detailFocusMemory.value = null
            val returnKey = pendingReturnFocus
            if (returnKey.isNotBlank()) {
                if (!windowFocused) return@LaunchedEffect
                pendingReturnFocus = ""
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                /* Wait one frame so a newly re-mounted LazyColumn (e.g. returning from a chart or
                   detail into Discover) attaches its LazyListState before scrolling to the card. */
                withFrameNanos { }
                /* A detail opened from a song row returns to that row. The list may have been
                   recreated while the detail was open, and a row below the fold is not composed,
                   so scroll to it before asking for focus. */
                if (returnKey.startsWith("song:") && browseItem != null) {
                    val key = returnKey.removePrefix("song:")
                    val index = browseSongs.indexOfFirst { it.key == key }
                    if (index >= 0) runCatching { browseSongListState.scrollToItem(detailSongRowOffset() + index) }
                }
                /* The album shelf is a LazyRow: a card beyond the viewport is not composed,
                   so scroll to it only when it is not already visible on screen. */
                if (browseItem != null && returnKey.startsWith("album:")) {
                    val id = returnKey.substringAfterLast(':')
                    val index = browseAlbums.indexOfFirst { it.optString("id") == id }
                    if (index >= 0) {
                        runCatching { browseSongListState.revealFocusRow(2, false) }
                        if (browseAlbumRowState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                            runCatching { browseAlbumRowState.scrollToItem(index) }
                        }
                    }
                }
                if (page == "discover" && browseItem == null && returnKey.startsWith("recommend:")) {
                    val index = discoverySession.recommendations.indexOfFirst {
                        returnKey == "recommend:${recommendationSource?.id}:${it.optString("id")}"
                    }
                    if (index >= 0) {
                        discoverListState.scrollToItem(0)
                        recommendationRow.scrollToItem(index)
                    }
                }
                if (page == "home" && returnKey == "home:hot-chart") {
                    runCatching { homeListState.scrollToItem(0) }
                }
                /* A chart card is a row of the 发现 list. Scroll it back into view before
                   asking for focus: below the fold the node does not exist yet. */
                fun resolveChartRowIndex(): Int = if (returnKey.startsWith("chart:")) {
                    val key = returnKey.substringAfter(':')
                    val index = discoverySession.charts.indexOfFirst {
                        it.optString("id").ifBlank { it.optString("title") } == key
                    }
                    if (index >= 0) discoverChartsOffset + index / currentDiscoverChartCols.coerceAtLeast(1) else -1
                } else -1
                val chartRowIndex = resolveChartRowIndex()
                if (chartRowIndex >= 0) {
                    runCatching { discoverListState.scrollToItem(chartRowIndex) }
                }
                var resolvedReturnKey = returnKey
                /* Subject and saved-sheet cards in 我的 use "subject:<subject.key>" and
                   "sheet:<subject.key>"; scroll using the live adaptive column count before focusing. */
                if (page == "library") {
                    if (libraryActiveFeed != null && (returnKey.startsWith("song:") || returnKey.startsWith("account-sheet:"))) {
                        val feed = libraryActiveFeed
                        val feedPlugin = state.plugins.firstOrNull { it.id == feed.pluginId }
                        val cached = if (feedPlugin != null) plugins.cachedAccountFeed(feedPlugin, feed.type) else null
                        if (cached != null) {
                            if (returnKey.startsWith("account-sheet:") && feed.type.isPlaylistFeed) {
                                val at = cached.playlists.indexOfFirst { accountPlaylistFocusKey(feed.pluginId, it) == returnKey }
                                val feedCols = currentAccountFeedCols.coerceAtLeast(1)
                                if (at >= 0) runCatching { accountFeedListState.scrollToItem(at / feedCols) }
                            } else if (returnKey.startsWith("song:") && !feed.type.isPlaylistFeed) {
                                val key = returnKey.removePrefix("song:")
                                val at = cached.songs.indexOfFirst { it.key == key }
                                if (at >= 0) runCatching { accountFeedListState.scrollToItem(at) }
                            }
                        }
                    } else if (selectedList == "cloud" && returnKey.startsWith("library-cloud-card:")) {
                        runCatching { libraryCloudListState.scrollToItem(0) }
                    } else if (selectedList == "cloud" && returnKey.startsWith("library-cloud-sheet:")) {
                        val cloudPlugin =
                            readyCloudPlugins.firstOrNull { it.id == libraryCloudSourceId } ?: readyCloudPlugins.firstOrNull()
                        val cached = cloudPlugin?.let { plugins.cachedAccountFeed(it, AccountFeedType.USER_PLAYLISTS) }
                        if (cloudPlugin != null && cached != null) {
                            val at = cached.playlists.indexOfFirst {
                                libraryCloudSheetFocusKey(cloudPlugin.id, it) == returnKey
                            }
                            if (at >= 0) {
                                val cloudCols = currentSheetGridCols.coerceAtLeast(1)
                                runCatching {
                                    libraryCloudListState.scrollToItem(libraryCloudPlaylistRowOffset(cloudPlugin) + at / cloudCols)
                                }
                            }
                        }
                    } else if (returnKey.startsWith("subject:")) {
                        val subjectKey = returnKey.removePrefix("subject:")
                        val subject = libraryState.subjects.firstOrNull {
                            it.key == subjectKey && (it.kind == "artist" || it.kind == "album")
                        }
                        if (subject != null) {
                            val group = libraryState.subjects.filter { it.kind == subject.kind }
                            val at = group.indexOfFirst { it.key == subjectKey }
                            val gridCols = currentSheetGridCols.coerceAtLeast(1)
                            if (at >= 0) runCatching { librarySubjectListState.scrollToItem(at / gridCols) }
                        }
                    } else if (returnKey.startsWith("sheet:")) {
                        val sheetKey = returnKey.removePrefix("sheet:")
                        val savedSheets = libraryState.subjects.filter { it.kind == "sheet" }
                        val directAt = savedSheets.indexOfFirst { it.key == sheetKey }
                        val at = if (directAt >= 0) directAt else {
                            val parts = sheetKey.split(":", limit = 2)
                            if (parts.size == 2) {
                                savedSheets.indexOfFirst { it.pluginId == parts[0] && it.data.optString("id") == parts[1] }
                                    .also { idx -> if (idx >= 0) resolvedReturnKey = "sheet:${savedSheets[idx].key}" }
                            } else -1
                        }
                        if (at >= 0) {
                            val gridCols = currentSheetGridCols.coerceAtLeast(1)
                            val localRows = (libraryState.playlists.size + gridCols - 1) / gridCols
                            runCatching { libraryPlaylistListState.scrollToItem(localRows + 1 + at / gridCols) }
                        }
                    } else {
                        val parts = returnKey.split(":", limit = 3)
                        val kind = parts.getOrNull(0)
                        if (parts.size == 3 && (kind == "artist" || kind == "album")) {
                            val pluginId = parts[1]
                            val id = parts[2]
                            val group = libraryState.subjects.filter { it.kind == kind }
                            val at = group.indexOfFirst { it.pluginId == pluginId && it.data.optString("id") == id }
                            if (at >= 0) {
                                resolvedReturnKey = "subject:${group[at].key}"
                                val gridCols = currentSheetGridCols.coerceAtLeast(1)
                                runCatching { librarySubjectListState.scrollToItem(at / gridCols) }
                            }
                        }
                    }
                }
                if (page == "plugins") {
                    val feed = pluginActiveFeed
                    val feedPlugin = feed?.let { target -> state.plugins.firstOrNull { it.id == target.pluginId } }
                    val cached = if (feed != null && feedPlugin != null) plugins.cachedAccountFeed(feedPlugin, feed.type) else null
                    if (feed != null && cached != null) {
                        if (returnKey.startsWith("account-sheet:") && feed.type.isPlaylistFeed) {
                            val at = cached.playlists.indexOfFirst { accountPlaylistFocusKey(feed.pluginId, it) == returnKey }
                            val feedCols = currentAccountFeedCols.coerceAtLeast(1)
                            if (at >= 0) runCatching { accountFeedListState.scrollToItem(at / feedCols) }
                        } else if (returnKey.startsWith("song:") && !feed.type.isPlaylistFeed) {
                            val key = returnKey.removePrefix("song:")
                            val at = cached.songs.indexOfFirst { it.key == key }
                            if (at >= 0) runCatching { accountFeedListState.scrollToItem(at) }
                        }
                    }
                }
                if (!shouldAutoFocus()) {
                    if (browseItem != null) focusedBrowseGeneration = browseGeneration
                    return@LaunchedEffect
                }
                repeat(16) { attempt ->
                    withFrameNanos { }
                    if (!shouldAutoFocus()) return@LaunchedEffect
                    val refreshedChartRow = resolveChartRowIndex()
                    if (attempt == 2 && refreshedChartRow >= 0) {
                        runCatching { discoverListState.scrollToItem(refreshedChartRow) }
                    }
                    inputMode.requestKeyboardModeIfRemote(deviceProfile)
                    val requester = detailCardFocus[resolvedReturnKey]
                    if (requester != null && runCatching { requester.requestFocus() }.getOrDefault(false)) {
                        if (browseItem != null) focusedBrowseGeneration = browseGeneration
                        return@LaunchedEffect
                    }
                }
                /* The origin was a list row that is gone, or a card the parent no longer shows.
                   Land on the page entry rather than leaving the remote with no focus owner. */
                withFrameNanos { }
                if (!shouldAutoFocus()) return@LaunchedEffect
                val recovered = when (page) {
                    "search" -> searchInputFocus.requestIfAttached()
                    "library" -> when {
                        libraryActiveFeed != null -> accountFeedEntryFocus.requestIfAttached()
                        selectedPlaylist != null -> playlistBackFocus.requestIfAttached()
                        else -> libraryTabs[libraryTabKey].requestIfAttached()
                    }
                    "home" -> entryFocus("home").requestIfAttached()
                    "plugins" -> when {
                        pluginActiveFeed != null -> accountFeedEntryFocus.requestIfAttached()
                        configured != null -> configEntryFocus.requestIfAttached()
                        else -> sectionFocus.getValue(settingsSection).requestIfAttached()
                    }
                    "discover" -> if (browseItem == null && discoverySession.chartSelection == null) {
                        discoverContentEntry().requestIfAttached() || run {
                            runCatching { discoverListState.scrollToItem(0) }
                            withFrameNanos { }
                            discoverContentEntry().requestIfAttached()
                        }
                    } else false
                    else -> false
                }
                if (recovered) return@LaunchedEffect
                if (page != "discover") return@LaunchedEffect
            }
            if (page != "discover") return@LaunchedEffect
            if (browseItem != null && focusedBrowseGeneration == browseGeneration) return@LaunchedEffect
            if (browseItem != null && !windowFocused) return@LaunchedEffect
            if (!shouldAutoFocus()) {
                if (browseItem != null && discoverySession.chartSelection == null) {
                    snapshotFlow { !browseLoading && browseStatus != "正在加载…" }.first { it }
                    if (!shouldAutoFocus()) {
                        runCatching { browseSongListState.scrollToItem(0) }
                        focusedBrowseGeneration = browseGeneration
                        return@LaunchedEffect
                    }
                } else {
                    return@LaunchedEffect
                }
            }
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            /* A detail composes its head before its songs finish loading. Park focus on
               a non-visual container while loading so Back is never swallowed, without
               flashing a focus ring on 收藏 before 播放全部 appears. */
            val waitingForLoadingDetail = (browseItem != null && browseLoading && browseSongs.isEmpty()) ||
                (discoverySession.chartSelection != null && discoverySession.chartSongs.isEmpty() && discoverySession.chartDetailStatus == "正在加载榜单…")
            if (waitingForLoadingDetail) {
                for (attempt in 0 until 4) {
                    if (!shouldAutoFocus()) return@LaunchedEffect
                    if (detailLoadingFocus.requestIfAttached()) break
                    withFrameNanos { }
                }
            }
            when {
                browseItem != null && discoverySession.chartSelection == null -> snapshotFlow {
                    !browseLoading && browseStatus != "正在加载…"
                }.first { it }
                discoverySession.chartSelection != null -> snapshotFlow {
                    discoverySession.chartSongs.isNotEmpty() || discoverySession.chartDetailStatus != "正在加载榜单…"
                }.first { it }
                else -> Unit
            }
            if (!shouldAutoFocus()) {
                if (browseItem != null) {
                    runCatching { browseSongListState.scrollToItem(0) }
                    focusedBrowseGeneration = browseGeneration
                }
                return@LaunchedEffect
            }
            if (discoverySession.chartSelection != null && discoverySession.chartSongs.isEmpty()) { focusActiveTab(); return@LaunchedEffect }
            if (browseItem != null) runCatching { browseSongListState.scrollToItem(0) }
            /* A detail opens on its own actions: the hero is at the top of the scroll, so the
               remote starts on 播放全部 instead of teleporting the list past the cover. */
            val target = when {
                browseItem != null -> detailHeaderFocus
                discoverySession.chartSelection != null -> discoverEntryFocus
                else -> discoverContentEntry()
            }
            repeat(16) {
                withFrameNanos { }
                if (!shouldAutoFocus()) return@LaunchedEffect
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                if (target.requestIfAttached()) {
                    if (target !== detailHeaderFocus) return@LaunchedEffect
                    withFrameNanos { }
                    if (detailHeaderFocused) {
                        focusedBrowseGeneration = browseGeneration
                        return@LaunchedEffect
                    }
                }
            }
            if (!shouldAutoFocus()) return@LaunchedEffect
            /* A restored detail whose hero failed to attach (empty page, an error) still needs
               a focused node; the first song row or the bar's 发现 tab always exists. */
            if (browseItem != null) {
                val first = browseSongs.firstOrNull()
                val requester = first?.let { detailCardFocus["song:${it.key}"] }
                if (requester != null && runCatching { requester.requestFocus() }.getOrDefault(false)) {
                    focusedBrowseGeneration = browseGeneration
                    return@LaunchedEffect
                }
            }
            focusActiveTab()
        }
        val closeAccountFeed: (Boolean) -> Unit = { rememberReturn ->
            val closing = pluginViewModel.state.value.activeFeed
            accountFeedFocusMemory.value = null
            bodyFocusMemory.value = null
            if (closing?.origin == AccountFeedOrigin.LIBRARY_CLOUD) {
                if (rememberReturn) {
                    libraryViewModel.setReturningCloudFocus(closing.returnFocusKey)
                    if (page == "library") requestSubpageFocus(SubpageFocusTarget.LibraryCloud(closing.returnFocusKey.orEmpty()))
                } else {
                    libraryViewModel.finishCloudFocusReturn()
                }
            } else if (closing?.origin == AccountFeedOrigin.PLUGIN_CONFIG && rememberReturn && page == "plugins") {
                requestSubpageFocus(SubpageFocusTarget.PluginConfig(closing.pluginId, closing.type))
            }
            pluginViewModel.closeAccountFeed(rememberReturn = rememberReturn)
        }
        val closeConfig: () -> Unit = {
            val origin = configured
            clearFocusHandoff()
            navPreviewPage = null
            accountFeedFocusMemory.value = null
            pluginViewModel.configure(null)
            inputMode.requestKeyboardModeIfRemote(deviceProfile)
            if (shouldAutoFocus()) {
                pageScope.launch {
                    repeat(6) {
                        withFrameNanos { }
                        if (!shouldAutoFocus()) return@launch
                        if (origin?.let { sourceConfigFocus[it] }.requestIfAttached()) return@launch
                    }
                    if (shouldAutoFocus()) sourceActionFocus.requestIfAttached()
                }
            }
        }
        fun openPlaylistTable(id: String) {
            navPreviewPage = null
            libraryViewModel.open("playlist:$id")
        }
        fun closePlaylistTable() {
            val list = libraryViewModel.state.value.list
            if (!list.startsWith("playlist:")) return
            navPreviewPage = null
            val id = list.removePrefix("playlist:")
            val origin = homePlaylistOrigin
            if (origin?.playlistId == id) returnToHomePlaylist(origin)
            else libraryViewModel.closePlaylist(id)
        }
        /* A phone import also chooses the new playlist, without changing the open TV page. */
        LaunchedEffect(playlistToShow) {
            val id = playlistToShow ?: return@LaunchedEffect
            playlistToShow = null
            if (libraryState.playlists.any { it.id == id }) {
                if (page == "library") openPlaylistTable(id) else libraryViewModel.open("playlist:$id", autoFocus = false)
            }
        }
        fun enterLibraryManage() {
            libraryViewModel.manage(true)
            /* Rows trade 播放 for a checkbox, so the remote belongs on the first item: one press
               selects, Down walks. */
            if (shouldAutoFocus()) {
                pageScope.launch {
                    withFrameNanos { }
                    if (shouldAutoFocus()) libraryContentFocus.requestIfAttached()
                }
            }
        }
        fun exitLibraryManage() {
            libraryViewModel.manage(false)
            confirmBatchOpen = false
            if (shouldAutoFocus()) {
                pageScope.launch {
                    withFrameNanos { }
                    if (shouldAutoFocus()) libraryHeaderFocus.requestIfAttached()
                }
            }
        }
        fun runLibraryBatch() {
            val keys = libraryViewModel.state.value.selected
            if (keys.isEmpty()) { status = "先用确定键选中要处理的条目"; return }
            val playlistId = selectedPlaylist?.id
            if (batchRunning) return
            batchRunning = true
            lifecycleScope.launch {
                try {
                    when {
                        selectedList == "recent" -> { library.removeRecent(keys); status = "已删除 ${keys.size} 条播放记录" }
                        selectedList in setOf("artists", "albums") -> { library.removeSubjects(keys); status = "已移除 ${keys.size} 个收藏" }
                        showingPlaylists -> { library.removePlaylists(keys); status = "已删除 ${keys.size} 个歌单" }
                        playlistId != null -> { library.removeSongsFrom(playlistId, keys); status = "已从歌单移出 ${keys.size} 首" }
                        else -> { library.removeFavorites(keys); status = "已取消收藏 ${keys.size} 首" }
                    }
                    exitLibraryManage()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { status = e.message ?: "操作失败"; confirmBatchOpen = false }
                finally { batchRunning = false }
            }
        }
        fun closeChartDetail() {
            if (homeChartOrigin) {
                homeChartOrigin = false
                pendingReturnFocus = "home:hot-chart"
                discoverySession.closeChart()
                page = "home"
            } else {
                /* Back belongs on the chart card you chose, not on whichever one the grid
                   happens to show first. */
                val selected = discoverySession.chartSelection
                pendingReturnFocus = "chart:" + selected?.optString("id").orEmpty().ifBlank { selected?.optString("title").orEmpty() }
                discoverySession.closeChart()
            }
        }
        BackHandler {
            when {
                playerScreenOff && playerOpen -> {
                    /* Fallback when the wake press reaches the BackHandler instead of dispatchKeyEvent. */
                    playerScreenOff = false
                    screenOffSettled = true
                }
                playerOpen -> playerOpen = false
                page == "library" && libraryActiveFeed != null -> closeAccountFeed(true)
                /* Back steps out of 管理 first: leaving the page while the confirm dialog
                   is open would hide the confirmation. */
                page == "library" && libraryViewModel.state.value.managing -> exitLibraryManage()
                /* A playlist's table is one step inside the 歌单 tab, so Back steps out of the
                   table rather than leaving 我的 for 首页. */
                page == "library" && libraryViewModel.state.value.list.startsWith("playlist:") -> closePlaylistTable()
                page == "library" && homePlaylistOrigin != null -> homePlaylistOrigin?.let(::returnToHomePlaylist)
                (page == "search" || page == "fnsearch") && returnFromPlayerSearch != null -> {
                    val restore = returnFromPlayerSearch
                    returnFromPlayerSearch = null
                    restore?.invoke()
                }
                browseItem != null && page == "discover" -> leaveBrowse()
                discoverySession.chartSelection != null && page == "discover" -> closeChartDetail()
                page == "plugins" && pluginActiveFeed != null -> closeAccountFeed(true)
                page == "plugins" && configured != null -> closeConfig()
                else -> {
                    val now = android.os.SystemClock.elapsedRealtime()
                    when (resolveRootBackAction(
                        page = page,
                        navOnActiveTab = navFocused && !navRemoteFocused,
                        nowMs = now,
                        exitArmedAtMs = exitArmedAt,
                    )) {
                        RootBackAction.FOCUS_ACTIVE_TAB -> {
                            pendingSong = null
                            navPreviewPage = null
                            clearFocusHandoff()
                            if (shouldAutoFocus()) {
                                if (!runCatching { activeTabFocus().requestFocus() }.getOrDefault(false)) {
                                    pageScope.launch {
                                        repeat(4) {
                                            withFrameNanos { }
                                            if (shouldAutoFocus() && runCatching { activeTabFocus().requestFocus() }.getOrDefault(false)) return@launch
                                        }
                                    }
                                }
                            }
                        }
                        RootBackAction.RETURN_TO_SETTINGS -> {
                            pendingSong = null
                            page = "plugins"
                            if (shouldAutoFocus()) {
                                pageScope.launch {
                                    withFrameNanos { }
                                    if (shouldAutoFocus()) focusActiveTab()
                                }
                            }
                        }
                        RootBackAction.RETURN_TO_HOME -> {
                            pendingSong = null
                            page = "fnmusic"
                            if (shouldAutoFocus()) {
                                pageScope.launch {
                                    withFrameNanos { }
                                    if (shouldAutoFocus()) focusActiveTab()
                                }
                            }
                        }
                        RootBackAction.ARM_EXIT -> {
                            exitArmedAt = now
                            status = "再按一次返回键退出"
                        }
                        RootBackAction.EXIT -> {
                            saveResume()
                            exitingAfterResumeSave = true
                            recovery?.ready?.cancel(); recovery = null
                            resolving?.cancel(); streamSwap?.cancel()
                            /* Back can arrive while the controller is still connecting; stopping only the
                               connected instance would let the audio survive the exit. */
                            val ready = controller
                            if (ready != null) runCatching { resetStream(ready) }
                            else connection?.let { pending ->
                                ActiveQueue.attempt.clear()
                                pending.addListener({
                                    runCatching { pending.get() }.getOrNull()?.let { runCatching { it.stop(); it.clearMediaItems() } }
                                }, ContextCompat.getMainExecutor(this@PrismApp))
                            }
                            queue = emptyList(); queueIndex = -1; playing = false; lyrics = emptyList(); loadedKey = ""; ActiveQueue.source = null
                            playbackPhase = PlaybackPhase.Idle
                            lyricCalibrationMs = 0L
                            stopService(Intent(this@PrismApp, PlaybackService::class.java)); finish()
                        }
                    }
                }
            }
        }
        val seenPluginTiers = remember { mutableMapOf<String, String>() }
        LaunchedEffect(state.plugins) {
            val nextTiers = state.plugins.associate { plugin ->
                plugin.id to "${plugin.source.hashCode()}:${plugin.variables}:${plugin.metadata.optJSONArray("supportedQualities")}"
            }
            val invalidatedIds = buildSet {
                nextTiers.forEach { (id, sig) ->
                    val prev = seenPluginTiers[id]
                    if (prev != null && prev != sig) add(id)
                }
                seenPluginTiers.keys.filter { it !in nextTiers }.forEach(::add)
            }
            seenPluginTiers.clear()
            seenPluginTiers.putAll(nextTiers)
            if (invalidatedIds.isNotEmpty()) {
                unsupportedTiers.keys.filter { key -> key.substringBefore(':') in invalidatedIds }
                    .forEach(unsupportedTiers::remove)
            }
            if (selectedPlugin.isNotEmpty() && activePlugins.none { it.id == selectedPlugin }) selectedPlugin = ""
            searchSources = searchSources.intersect(activePlugins.map { it.id }.toSet())
        }
        var observedFeedState by remember(activeFeed?.pluginId, activeFeed?.type) {
            mutableStateOf<Pair<String, Boolean>?>(null)
        }
        LaunchedEffect(state.plugins, activeFeed) {
            val feed = activeFeed ?: return@LaunchedEffect
            val target = state.plugins.firstOrNull { it.id == feed.pluginId }
            if (target == null || !target.enabled || !feed.type.isSupportedBy(target.capabilities)) {
                closeAccountFeed(target != null)
                return@LaunchedEffect
            }
            val currentRevision = plugins.accountFeedRevision(target)
            val hasAnyVar = target.variables.keys().asSequence().any { target.variables.optString(it).isNotBlank() }
            val previous = observedFeedState
            observedFeedState = currentRevision to hasAnyVar
            if (previous != null && previous.first != currentRevision) {
                if (previous.second && !hasAnyVar) closeAccountFeed(true)
                else pluginViewModel.bumpFeedRefresh()
            }
        }
        val recommendationRevision = remember(recommendationSource) { recommendationSource?.requestRevision() }
        LaunchedEffect(recommendationRevision, page == "discover") {
            if (page == "discover") discoverySession.prepareTags(recommendationSource)
        }
        LaunchedEffect(recommendationRevision, discoverySession.recommendationTag.optString("id"), page == "discover") {
            if (page == "discover") discoverySession.refreshRecommendations(recommendationSource)
        }
        val chartRevision = remember(chartSource) { chartSource?.requestRevision() }
        LaunchedEffect(firstFrameDrawn, chartRevision) {
            if (firstFrameDrawn) discoverySession.changeChartSource(chartSource)
        }
        LaunchedEffect(page) {
            if (firstFrameDrawn && page == "discover") discoverySession.refreshChartsOnEntry(chartSource)
        }
        LaunchedEffect(page, chartRevision, discoverySession.charts.take(3).map { it.optString("id") }) {
            if (page == "discover" && chartSource != null) discoverySession.loadChartPreviews(chartSource)
        }
        val hostState by lifecycle.currentStateFlow.collectAsState()
        val motionEnabled = hostState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) && !reduceMotion && (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled())
        val visualTier = rememberAuraVisualTier()
        /* The screen-off fade and wake fade are the screen's own state, not 动效: they must run
           even when 减少动效 is on. Only hidden background motion obeys the switch here. */
        CompositionLocalProvider(
            LocalAuraVisualTier provides visualTier,
            LocalPrismColors provides rememberAnimatedPrismColors(theme, motionEnabled),
            LocalAuraMotion provides (motionEnabled && !(playerScreenOff && screenOffSettled)),
            LocalPlaybackActive provides playbackActive,
            LocalMarqueeSuspended provides (repeatedDirection != KeyEvent.KEYCODE_UNKNOWN),
        ) {
            val c = LocalPrismColors.current
            Box(Modifier.fillMaxSize()) {
            /* Cold start: the light comes into the room before the furniture does. Drawn above
               everything by zIndex because it is inserted first, and only once per process. */
            if (guideOpen) {
                val guideFocus = remember { FocusRequester() }
                PrismContentDialog("添加音源指南", "", { guideOpen = false }, guideFocus) {
                    Text("音源在哪里找？", color = c.foreground, fontSize = 18.sp)
                    Text("音源是连接音乐服务的 MusicFree 插件。到你信任的插件作者项目主页，按说明复制插件（.js）或订阅（.json）地址。歌曲分享链接不能作为音源地址。", color = c.muted, fontSize = 15.sp)
                    Text("如何添加音源？", color = c.foreground, fontSize = 18.sp)
                    Text("在电视上输入地址，或直接用同一局域网下的手机扫左侧二维码粘贴填写，最后在电视确认添加。", color = c.muted, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PrismAction("我有地址，去添加", { openSources(true) }, Modifier.focusRequester(guideFocus), primary = true)
                        PrismAction("扫码手机填写", { openSources(true) }, icon = "qr")
                    }
                }
            }
            Box(Modifier.fillMaxSize().focusProperties { canFocus = !playerOpen }) {
            PrismBackground {
                Column(
                    Modifier.fillMaxSize()
                        .prismSafeDrawingPadding(includeIme = true)
                        .padding(horizontal = PrismPagePadding, vertical = 20.dp),
                ) {
                    TopNavigation(page, navTabs, pageEntryFocus,
                        onPreviewPage = {
                            clearFocusHandoff()
                            navPreviewPage = it
                            if (page != it) {
                                returnFromPlayerSearch = null
                                playerMenuRestoreRow = null
                                if (it == "discover") resetDiscoveryRoot()
                                if (it == "library") libraryViewModel.state.value.openingPlaylist?.let(libraryViewModel::finishPlaylistOpen)
                            }
                            page = it
                        }, onEnterPage = enterPage,
                        onNavFocusChanged = { focused ->
                            navFocused = focused
                            if (!focused) {
                                navPreviewPage = null
                                navRemoteFocused = false
                            }
                        }, onOpenPhone = { openPhoneHub(origin = it) },
                        restoreHomeOnDown = homePlaylistOrigin != null,
                        miniFocus = miniFocus,
                        onRemoteFocusChanged = { navRemoteFocused = it },
                        onReenterBody = {
                            clearFocusHandoff()
                            navPreviewPage = null
                            pageScope.launch {
                                if (page in fnPages && fnFocusRestorer.value?.invoke() == true) return@launch
                                val remembered = when (page) {
                                    "home" -> homeFocusMemory.value
                                    "search" -> if (!searchSuggestionsVisible) searchFocusMemory.value?.first else null
                                    "library" -> when {
                                        libraryActiveFeed != null -> accountFeedFocusMemory.value?.first ?: bodyFocusMemory.value
                                        selectedList == "cloud" -> libraryCloudFocusMemory.value?.first ?: bodyFocusMemory.value
                                        else -> bodyFocusMemory.value
                                    }
                                    "discover" -> when {
                                        browseItem != null -> detailFocusMemory.value?.first
                                        discoverySession.chartSelection != null -> detailFocusMemory.value?.first
                                        else -> discoverFocusMemory.value?.first
                                    }
                                    "plugins" -> if (pluginActiveFeed != null) accountFeedFocusMemory.value?.first ?: bodyFocusMemory.value else bodyFocusMemory.value
                                    else -> null
                                }
                                if (remembered != null && runCatching { remembered.requestFocus() }.getOrDefault(false)) {
                                    return@launch
                                }
                                if (entryFocus(page)?.requestIfAttached() == true) {
                                    return@launch
                                }
                                when (page) {
                                    "home" -> {
                                        if (homeListState.firstVisibleItemIndex > 0) runCatching { homeListState.scrollToItem(0) }
                                    }
                                    "library" -> when {
                                        libraryActiveFeed != null -> if (accountFeedListState.firstVisibleItemIndex > 0) runCatching { accountFeedListState.scrollToItem(0) }
                                        selectedList == "cloud" -> if (libraryCloudListState.firstVisibleItemIndex > 0) runCatching { libraryCloudListState.scrollToItem(0) }
                                    }
                                    "discover" -> when {
                                        browseItem != null -> if (browseSongListState.firstVisibleItemIndex > 0) runCatching { browseSongListState.scrollToItem(0) }
                                        discoverySession.chartSelection != null -> if (chartSongListState.firstVisibleItemIndex > 0) runCatching { chartSongListState.scrollToItem(0) }
                                        else -> if (discoverListState.firstVisibleItemIndex > 0) runCatching { discoverListState.scrollToItem(0) }
                                    }
                                    "plugins" -> {
                                        if (pluginActiveFeed != null && accountFeedListState.firstVisibleItemIndex > 0) {
                                            runCatching { accountFeedListState.scrollToItem(0) }
                                        }
                                    }
                                }
                                repeat(10) {
                                    withFrameNanos { }
                                    if (playerOpen) return@launch
                                    if (entryFocus(page)?.requestIfAttached() == true) return@launch
                                }
                                if (page in fnPages && fnFocusRestorer.value?.invoke() == true) return@launch
                                if (page == "home" && (radioCardFocus.requestIfAttached() || homeBodyFocus.requestIfAttached())) return@launch
                                if (!playerOpen) focusActiveTab()
                            }
                        },
                        partyMode = partyMode)
                    Spacer(Modifier.height(18.dp))
                    if (state.error != null || libraryState.error != null) Text(state.error ?: libraryState.error.orEmpty(), fontSize = 12.sp, color = c.danger, modifier = Modifier.padding(bottom = 8.dp), maxLines = 2)
                    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                        val pageReveal = remember { Animatable(1f) }
                        LaunchedEffect(page) {
                            if (page != "home") homeFocusMemory.value = null
                            if (motionEnabled) {
                                pageReveal.snapTo(if (navFocused) .88f else .72f)
                                pageReveal.animateTo(1f, tween(160, easing = FastOutSlowInEasing))
                            } else {
                                pageReveal.snapTo(1f)
                            }
                        }
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            val p = pageReveal.value
                            alpha = p
                            translationY = (1f - p) * 6.dp.toPx()
                        }) {
                        when (page) {
                            "fnmusic", "fncatalog", "fnsearch", "fnmine", "fnsettings" -> AuraLibraryPage(
                                Modifier.focusAnchor(fnEntry).focusProperties { up = navTabFocus }, page,
                                fnDestination, { fnDestination = null }, { enterPage(it) },
                                miniFocus = miniFocus,
                                onOpenPlayerOrigin = { playerOrigin = page to it },
                                onRegisterFocusRestorer = { fnFocusRestorer.value = it },
                                onOpenRadioMenu = { radioMenuOpen = true })
                            "home" -> HomePage(
                                state = HomePageState(
                                    library = libraryState,
                                    hiddenShelves = homeShelfHidden,
                                    hasActiveSources = activePlugins.isNotEmpty(),
                                    hasInstalledSources = state.plugins.isNotEmpty(),
                                    hasQueue = queue.isNotEmpty(),
                                    song = queue.getOrNull(queueIndex),
                                    playing = playing && playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED,
                                    updateVersion = updateState.release?.tag.takeIf { showUpdatePrompt },
                                    radioActive = ActiveQueue.radio,
                                    radioLoading = radioLoading,
                                    radioStatus = radioStatus,
                                    hasChartSource = chartSource != null,
                                    chartLoading = discoverySession.chartLoading,
                                    chartStatus = discoverySession.chartStatus,
                                    chartTitle = discoverySession.charts.firstOrNull()?.optString("title").orEmpty(),
                                ),
                                focus = HomePageFocus(navTabFocus, miniFocus, heroFocus, guideHelpFocus, homeBodyFocus, homePlayerFocus,
                                    updatePromptFocus, radioCardFocus, homeListState, homeRowStates, ::detailFocus, { entryFocus("home") }),
                                actions = HomePageActions(
                                    showUpdate = {
                                        updateOrigin = page to updatePromptFocus.requester
                                        updateDialogOpen = true
                                    },
                                    skipUpdate = appUpdates::skip,
                                    openSources = ::openSources,
                                    showGuide = { guideOpen = true },
                                    continuePlayback = {
                                        if (queue.isNotEmpty()) {
                                            playerOrigin = page to (if (activePlugins.isEmpty()) homePlayerFocus else heroFocus).requester
                                            playerMenuRestoreRow = null
                                            playerOpen = true
                                        }
                                        else if (activePlugins.isEmpty()) { settingsViewModel.open("音源"); page = "plugins" }
                                        else page = "search"
                                    },
                                    startRadio = { startRadio() },
                                    openRadioMenu = { radioMenuOpen = true },
                                    openChart = {
                                        val target = discoverySession.charts.firstOrNull()
                                        val source = chartSource
                                        if (source == null) { settingsViewModel.open("音源"); page = "plugins" }
                                        else {
                                            homeChartOrigin = target != null
                                            page = "discover"
                                            if (target != null) discoverySession.openChart(source, target)
                                            else if (!discoverySession.chartLoading) lifecycleScope.launch { discoverySession.loadCharts(source) }
                                        }
                                    },
                                    discover = { resetDiscoveryRoot(); page = "discover" },
                                    manageShelves = { settingsViewModel.open("推荐"); page = "plugins" },
                                    openPlaylists = { origin ->
                                        homePlaylistOrigin = origin
                                        libraryViewModel.open(origin.playlistId?.let { "playlist:$it" } ?: "playlists")
                                        page = "library"
                                    },
                                    playShelf = { playCollection(it) },
                                    playSong = { playSingle(it) },
                                    openTrackMenu = { song, list, requester ->
                                        menuReturnFocus = requester
                                        trackMenu = TrackMenuTarget(song, list)
                                    },
                                ),
                                returnToPlaylist = returningHomePlaylist,
                                onPlaylistFocusRestored = { returningHomePlaylist = null },
                                onCardFocused = {
                                    homeFocusMemory.value = it
                                    bodyFocusMemory.value = it
                                },
                            )
                            "discover" -> Column(Modifier.fillMaxSize()) {
                                val plugin = chartSource
                                val selectedChart = discoverySession.chartSelection
                                /* A detail page keeps its head out of the scrolling list, so the
                                   geometric search from here never reached the bar and Up stranded
                                   the ring on 播放全部. */
                                val headUp = Modifier.focusProperties { up = navTabFocus }
                                if (browseItem != null) {
                                    val item = browseItem
                                    if (item != null) {
                                        val artistPlayAllFocus = remember(browseGeneration, browsePluginId) { FocusAnchor() }
                                        val firstSongFocus = remember(browseGeneration, browsePluginId) { FocusAnchor() }
                                        var browseMoreFocused by remember(browseGeneration, browsePluginId) { mutableStateOf(false) }
                                        var browseAppendFromCount by remember(browseGeneration, browsePluginId) { mutableIntStateOf(-1) }
                                        var browseCountAtMoreFocus by remember(browseGeneration, browsePluginId) { mutableIntStateOf(-1) }
                                        var pendingBrowseFocusIndex by remember(browseGeneration, browsePluginId) { mutableIntStateOf(-1) }
                                        val showBrowseMore =
                                            browseMore || browseMoreFocused || browseAppendFromCount >= 0 || pendingBrowseFocusIndex >= 0
                                        fun focusSongSection(index: Int, target: FocusAnchor) {
                                            if (target.requestIfAttached()) return
                                            pageScope.launch {
                                                browseSongListState.scrollToItem(index)
                                                repeat(4) {
                                                    withFrameNanos { }
                                                    if (target.requestIfAttached()) return@launch
                                                }
                                            }
                                        }
                                        val sourceName = state.plugins.firstOrNull { it.id == browsePluginId }?.displayName.orEmpty()
                                        val eyebrow = when (browseKind) { "artist" -> "ARTIST / 歌手"; "album" -> "ALBUM / 专辑"; else -> "PLAYLIST / 歌单" }
                                        val artwork = browseInfo?.optString("artwork").orEmpty().ifBlank { item.optString("artwork") }
                                            .ifBlank { if (browseKind == "artist") browseInfo?.optString("avatar").orEmpty().ifBlank { item.optString("avatar") } else "" }
                                        val publish = browseInfo?.optString("publishDate").orEmpty().ifBlank {
                                            browseInfo?.optLong("publishTime", 0L)?.takeIf { it > 0 }
                                                ?.let { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date(it)) }.orEmpty()
                                        }.ifBlank { item.optString("publishDate").ifBlank { item.optString("date") }.ifBlank { item.optString("description") } }
                                        val subjectMeta = buildList {
                                            fun count(key: String) = listOf(browseInfo?.optLong(key, 0L) ?: 0L, item.optLong(key, 0L)).firstOrNull { it > 0 }
                                            when (browseKind) {
                                                "artist" -> {
                                                    count("fans")?.let { add("$it 粉丝") }
                                                    count("worksNum")?.let { add("$it 首作品") }
                                                    if (browseSongs.isNotEmpty()) add("${browseSongs.size} 首热门")
                                                    /* Only cards the source actually returned as albums are
                                                       counted; a source that answers with songs gets no
                                                       album claim here. */
                                                    if (browseAlbums.isNotEmpty()) {
                                                        add(if (browseAlbums.size >= 60) "60+ 张专辑" else "${browseAlbums.size} 张专辑")
                                                    }
                                                }
                                                "album" -> {
                                                    item.optString("artist").takeIf { it.isNotBlank() }?.let(::add)
                                                    if (publish.isNotBlank()) add(publish)
                                                    browseInfo?.optString("company").orEmpty().takeIf { it.isNotBlank() }?.let(::add)
                                                }
                                                else -> if (browseSongs.isNotEmpty()) add("${browseSongs.size} 首")
                                            }
                                            if (sourceName.isNotBlank()) add(sourceName)
                                        }.joinToString(" · ")
                                        val description = browseInfo?.optString("description").orEmpty().ifBlank {
                                            if (browseKind == "artist") "" else item.optString("description")
                                        }
                                        val libraryFavoriteKeys = remember(libraryState.favorites) {
                                            libraryState.favorites.mapTo(HashSet()) { it.key }
                                        }
                                        var albumRowFocused by remember(browseGeneration) { mutableStateOf(false) }
                                        var heroActionsFocused by remember(browseGeneration) { mutableStateOf(false) }
                                        var lastAlbumFocus by remember(browseGeneration, browsePluginId) {
                                            mutableStateOf<Pair<String, Int>?>(null)
                                        }
                                        val detailDefaultReveal = LocalBringIntoViewSpec.current
                                        val detailReveal = remember(detailDefaultReveal, browseGeneration) {
                                            FocusRowRevealSpec(detailDefaultReveal) { albumRowFocused || heroActionsFocused }
                                        }
                                        val detailMotion = LocalAuraMotion.current
                                        fun focusAlbumShelf(): Boolean {
                                            if (browseAlbums.isEmpty()) return false
                                            val idx = lastAlbumFocus?.let { (id, oldIdx) ->
                                                browseAlbums.indexOfFirst { it.optString("id") == id }
                                                    .takeIf { it >= 0 } ?: oldIdx
                                            }?.coerceIn(0, browseAlbums.lastIndex) ?: 0
                                            val albumId = browseAlbums[idx].optString("id")
                                            val target = detailFocus("album:$browsePluginId:$albumId")
                                            // Focus synchronously when already visible so the album shelf never
                                            // shifts horizontally on Down -> Up round-trips.
                                            if (runCatching { target.requestFocus() }.getOrDefault(false)) return true
                                            pageScope.launch {
                                                browseSongListState.revealFocusRow(2, detailMotion)
                                                target.requestAfterScroll { browseAlbumRowState.scrollToItem(idx) }
                                            }
                                            return true
                                        }
                                        fun focusDetailHeroTop() {
                                            pageScope.launch {
                                                if (detailMotion) browseSongListState.animateScrollToItem(0)
                                                else browseSongListState.scrollToItem(0)
                                                repeat(6) {
                                                    if (detailHeaderFocus.requestIfAttached()) return@launch
                                                    withFrameNanos { }
                                                }
                                                navTabFocus.requestFocus()
                                            }
                                        }
                                        LaunchedEffect(heroActionsFocused) {
                                            if (heroActionsFocused) {
                                                if (detailMotion) browseSongListState.animateScrollToItem(0)
                                                else browseSongListState.scrollToItem(0)
                                            }
                                        }
                                        suspend fun focusBrowseSongAt(rawIndex: Int): Boolean {
                                            if (browseSongs.isEmpty()) return detailHeaderFocus.requestIfAttached()
                                            val idx = rawIndex.coerceIn(0, browseSongs.lastIndex)
                                            val rowIdx = detailSongRowOffset() + idx
                                            fun targetRequester(): FocusRequester = trackFocus(browseSongs[idx].key)
                                            repeat(4) {
                                                if (runCatching { targetRequester().requestFocus() }.getOrDefault(false)) {
                                                    browseSongListState.revealFocusRow(rowIdx, detailMotion)
                                                    return true
                                                }
                                                withFrameNanos { }
                                            }
                                            browseSongListState.revealFocusRow(rowIdx, false)
                                            repeat(8) {
                                                withFrameNanos { }
                                                if (runCatching { targetRequester().requestFocus() }.getOrDefault(false)) {
                                                    browseSongListState.revealFocusRow(rowIdx, false)
                                                    return true
                                                }
                                            }
                                            return false
                                        }
                                        LaunchedEffect(browseAppendFromCount, browseCountAtMoreFocus, browseSongs.size, browseLoading, browseMore, browseMoreFocused) {
                                            val baseline =
                                                if (browseAppendFromCount >= 0) browseAppendFromCount
                                                else if (browseMoreFocused) browseCountAtMoreFocus
                                                else -1
                                            if (baseline >= 0 && browseSongs.size > baseline) {
                                                pendingBrowseFocusIndex = baseline
                                                browseAppendFromCount = -1
                                                browseCountAtMoreFocus = -1
                                            } else if (
                                                !browseLoading &&
                                                    ((browseAppendFromCount >= 0 && browseSongs.size <= browseAppendFromCount) ||
                                                        (!browseMore && browseMoreFocused && pendingBrowseFocusIndex < 0))
                                            ) {
                                                pendingBrowseFocusIndex = (browseSongs.size - 1).coerceAtLeast(0)
                                                browseAppendFromCount = -1
                                                browseCountAtMoreFocus = -1
                                            }
                                        }
                                        LaunchedEffect(pendingBrowseFocusIndex, playerOpen) {
                                            val target = pendingBrowseFocusIndex
                                            if (target < 0 || playerOpen) return@LaunchedEffect
                                            try {
                                                focusBrowseSongAt(target)
                                            } finally {
                                                if (pendingBrowseFocusIndex == target) {
                                                    pendingBrowseFocusIndex = -1
                                                    browseMoreFocused = false
                                                }
                                            }
                                        }
                                        LaunchedEffect(albumRowFocused) {
                                            if (albumRowFocused) {
                                                withFrameNanos { }
                                                browseSongListState.revealFocusRow(2, detailMotion)
                                            }
                                        }
                                        CompositionLocalProvider(LocalBringIntoViewSpec provides detailReveal) {
                                        if (browseLoading && browseSongs.isEmpty()) {
                                            Box(
                                                Modifier.size(0.dp)
                                                    .focusAnchor(detailLoadingFocus)
                                                    .focusProperties { up = navTabFocus }
                                                    .focusable(),
                                            )
                                        }
                                        LazyColumn(
                                            state = browseSongListState,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            item {
                                                PrismDetailHero(
                                                    title = browseTitle, eyebrow = eyebrow, meta = subjectMeta,
                                                    description = description, artwork = artwork,
                                                    portrait = browseKind == "artist",
                                                    onBack = ::leaveBrowse,
                                                    onActionsFocusChanged = { heroActionsFocused = it },
                                                    modifier = Modifier.padding(bottom = 20.dp),
                                                ) {
                                                    val saved = libraryState.subjects.any { it.key == SavedSubject(browsePluginId, browseKind, item).key }
                                                    /* The hero sits inside the scrolling list, so the head's Up has
                                                       no geometric neighbour to the bar; name it. */
                                                    val heroUp = Modifier.focusProperties { up = navTabFocus }
                                                        .onPreviewKeyEvent { event ->
                                                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown &&
                                                                browseKind == "artist" && browseAlbums.isNotEmpty()
                                                            ) {
                                                                focusAlbumShelf()
                                                            } else false
                                                        }
                                                    val playAllInHero = browseSongs.isNotEmpty()
                                                    val fromPlayer = browseStack.any { it.playerOpen }
                                                    // Keep automatic focus off secondary actions until the primary action is ready.
                                                    val actionEdge = heroUp.focusProperties { canFocus = !browseLoading }
                                                    val primaryEdge = actionEdge.onFocusChanged { detailHeaderFocused = it.isFocused }
                                                    if (playAllInHero) {
                                                        PrismAction("播放全部", { playCollection(browseSongs.toList()) }, primaryEdge.focusAnchor(detailHeaderFocus), primary = true, icon = "play")
                                                        PrismAction("随机播放", { playCollection(browseSongs.toList(), shuffle = true) }, actionEdge, icon = "shuffle")
                                                    }
                                                    PrismAction(if (saved) "已收藏" else "收藏", {
                                                        toggleSubject(browsePluginId, browseKind, item, sourceName)
                                                    }, if (!playAllInHero && !browseLoading) primaryEdge.focusAnchor(detailHeaderFocus) else actionEdge,
                                                        icon = if (saved) "heartFilled" else "heart")
                                                    if (fromPlayer) {
                                                        PrismAction("发现主页", { resetDiscoveryRoot() }, actionEdge, icon = "compass")
                                                    }
                                                    if (!playAllInHero && !fromPlayer && queue.isNotEmpty()) PrismAction("打开播放器", { playerOpen = true }, actionEdge)
                                                }
                                            }
                                            if (browseKind == "artist" && (browseAlbums.isNotEmpty() || browseAlbumStatus.isNotBlank())) {
                                                item { PrismShelfHeader("专辑", browseAlbums.size.takeIf { it > 0 }, "", {}, countUnit = "张") }
                                                if (browseAlbums.isEmpty()) item {
                                                    LoadingStatus(browseAlbumStatus, 13)
                                                } else item {
                                                    val firstSongFocus = browseSongs.firstOrNull()?.let { trackFocus(it.key) }
                                                    val (albumLayout, focusAlbumExit) = rememberVerticalFocusSearch()
                                                    val albumNavigation = albumLayout.onPreviewKeyEvent { event ->
                                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                        when (event.key) {
                                                            Key.DirectionUp -> { focusDetailHeroTop(); true }
                                                            Key.DirectionDown -> {
                                                                val movedToPlayAll = browseKind == "artist" && browseSongs.isNotEmpty() &&
                                                                    focusAlbumExit(event.key) { artistPlayAllFocus.requester }
                                                                movedToPlayAll || focusAlbumExit(event.key) { firstSongFocus }
                                                            }
                                                            else -> false
                                                        }
                                                    }
                                                    val albumEdgeReveal = rememberEdgeBringIntoViewSpec(12.dp)
                                                    CompositionLocalProvider(LocalBringIntoViewSpec provides albumEdgeReveal) {
                                                    LazyRow(albumNavigation.onFocusChanged { albumRowFocused = it.hasFocus }.focusGroup(),
                                                        state = browseAlbumRowState, horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)) {
                                                        itemsIndexed(browseAlbums) { albumIndex, album ->
                                                            val albumId = album.optString("id")
                                                            val albumMeta = listOf(
                                                                album.optString("artist"),
                                                                album.optString("publishDate").ifBlank { album.optString("date") }.ifBlank { album.optString("description") },
                                                                listOf(album.optInt("worksNum", 0), album.optInt("size", 0)).firstOrNull { it > 0 }?.let { "$it 首" }.orEmpty(),
                                                            ).filter { it.isNotBlank() }.joinToString(" · ")
                                                            PrismSheetCard(
                                                                album.optString("title").ifBlank { album.optString("name").ifBlank { "未知专辑" } },
                                                                album.optString("artwork"),
                                                                albumMeta,
                                                                Modifier.focusRequester(detailFocus("album:$browsePluginId:$albumId"))
                                                                    .onFocusChanged { if (it.isFocused) lastAlbumFocus = albumId to albumIndex },
                                                                onLongPress = { state.plugins.firstOrNull { it.id == browsePluginId }?.let {
                                                                    showSubjectMenu(it, "album", album, detailFocus("album:$browsePluginId:$albumId"))
                                                                } },
                                                            ) {
                                                                state.plugins.firstOrNull { it.id == browsePluginId }?.let { openBrowse(it, album, "album") }
                                                            }
                                                        }
                                                    }
                                                    }
                                                }
                                            }
                                            item {
                                                PrismShelfHeader(
                                                    if (browseKind == "artist") "热门歌曲" else "歌曲",
                                                    browseSongs.size.takeIf { it > 0 },
                                                    if (browseKind == "artist" && browseSongs.isNotEmpty()) "播放全部" else "",
                                                    { if (browseSongs.isNotEmpty()) playCollection(browseSongs.toList()) },
                                                    actionIcon = "play",
                                                    primaryAction = true,
                                                    actionEdges = Modifier.focusAnchor(artistPlayAllFocus)
                                                        .focusProperties {
                                                            if (browseAlbums.isEmpty()) up = if (detailHeaderFocus.attached) detailHeaderFocus.requester else navTabFocus
                                                        }
                                                        .onPreviewKeyEvent { event ->
                                                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                                                focusSongSection(detailSongRowOffset(), firstSongFocus)
                                                                true
                                                            } else if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                                                if (browseAlbums.isNotEmpty()) focusAlbumShelf()
                                                                else { focusDetailHeroTop(); true }
                                                            } else false
                                                        },
                                                )
                                            }
                                            if (browseSongs.isEmpty() && browseStatus.isNotBlank()) item {
                                                LoadingStatus(browseStatus, 13)
                                            }
                                            itemsIndexed(browseSongs) { index, song ->
                                                val rowFocus = trackFocus(song.key)
                                                detailCardFocus["song:${song.key}"] = rowFocus
                                                PrismTrackRow(song, index, { playSingle(song) }, showAlbum = browseKind != "album",
                                                    modifier = Modifier.focusRequester(rowFocus).then(
                                                        if (index == 0) Modifier.focusAnchor(firstSongFocus)
                                                            .onPreviewKeyEvent { event ->
                                                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                                                    if (browseKind == "artist") {
                                                                        focusSongSection(detailSongRowOffset() - 1, artistPlayAllFocus)
                                                                        true
                                                                    } else if (browseAlbums.isEmpty()) {
                                                                        focusDetailHeroTop()
                                                                        true
                                                                    } else false
                                                                } else false
                                                            }
                                                            .focusProperties {
                                                                left = miniFocus
                                                                if (browseKind != "artist" && browseAlbums.isEmpty()) {
                                                                    up = if (detailHeaderFocus.attached) detailHeaderFocus.requester else navTabFocus
                                                                }
                                                            } else Modifier.focusProperties {
                                                                left = miniFocus
                                                                if (index == browseSongs.lastIndex && !showBrowseMore) down = miniFocus
                                                            }
                                                    ),
                                                    current = queue.getOrNull(queueIndex)?.key == song.key,
                                                    qualityTag = qualityTagOf(song), showMv = song.pluginId in mvCapableIds,
                                                    favorite = song.key in libraryFavoriteKeys,
                                                    /* Reaching the end also requests the next page. */
                                                    onFocus = {
                                                        detailFocusMemory.value = rowFocus to (detailSongRowOffset() + index)
                                                        if (index == browseSongs.lastIndex && browseMore && !browseLoading) loadBrowse(true)
                                                    },
                                                    onLongPress = { trackMenu = TrackMenuTarget(song, originFocus = "song:${song.key}") })
                                            }
                                            if (browseLoading && browseSongs.isNotEmpty()) item {
                                                Text("正在加载更多…", color = c.muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                                            }
                                            if (showBrowseMore) item(key = "browse-more") {
                                                PrismAction(
                                                    if (browseLoading) "正在加载…" else if (browseMore) "加载更多" else "已加载全部",
                                                    {
                                                        if (!browseLoading && browseMore) {
                                                            browseAppendFromCount = browseSongs.size
                                                            loadBrowse(true)
                                                        }
                                                    },
                                                    Modifier.alpha(if (browseMore && !browseLoading) 1f else .6f)
                                                        .onFocusChanged {
                                                            browseMoreFocused = it.isFocused
                                                            if (it.isFocused) {
                                                                if (browseCountAtMoreFocus < 0) browseCountAtMoreFocus = browseSongs.size
                                                            } else if (!browseLoading && browseAppendFromCount < 0 && pendingBrowseFocusIndex < 0) {
                                                                browseCountAtMoreFocus = -1
                                                            }
                                                        }
                                                        .onPreviewKeyEvent { event ->
                                                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp && browseSongs.isNotEmpty()) {
                                                                browseAppendFromCount = -1
                                                                browseCountAtMoreFocus = -1
                                                                pendingBrowseFocusIndex = -1
                                                                pageScope.launch { focusBrowseSongAt(browseSongs.lastIndex) }
                                                                true
                                                            } else false
                                                        }
                                                        .focusProperties { down = miniFocus },
                                                    enabled = true,
                                                )
                                            }
                                        }
                                        }
                                    }
                                } else if (selectedChart != null) {
                                    @OptIn(ExperimentalLayoutApi::class)
                                    PrismPageHead(selectedChart.optString("title").ifBlank { "榜单" }) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            if (discoverySession.chartSongs.isNotEmpty()) {
                                                PrismAction(
                                                    "播放全部",
                                                    { playCollection(discoverySession.chartSongs) },
                                                    Modifier.focusAnchor(detailHeaderFocus).then(headUp),
                                                    primary = true,
                                                    icon = "play",
                                                )
                                                PrismAction(
                                                    "随机播放",
                                                    { playCollection(discoverySession.chartSongs, shuffle = true) },
                                                    headUp,
                                                    icon = "shuffle",
                                                )
                                            }
                                            PrismAction(
                                                "返回",
                                                ::closeChartDetail,
                                                headUp,
                                                icon = "back",
                                            )
                                        }
                                    }
                                    if (discoverySession.chartSongs.isEmpty()) {
                                        Box(
                                            Modifier.size(0.dp)
                                                .focusAnchor(detailLoadingFocus)
                                                .focusProperties { up = navTabFocus }
                                                .focusable(),
                                        )
                                        LoadingStatus(discoverySession.chartDetailStatus, 13)
                                    }
                                    else {
                                        val chartFavoriteKeys = remember(libraryState.favorites) {
                                            libraryState.favorites.mapTo(HashSet()) { it.key }
                                        }
                                        LazyColumn(state = chartSongListState, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp)) {
                                            itemsIndexed(discoverySession.chartSongs) { index, song ->
                                            val rowFocus = if (index == 0) discoverEntryFocus.requester else trackFocus(song.key)
                                            detailCardFocus["song:${song.key}"] = rowFocus
                                            PrismTrackRow(song, index, { playSingle(song) }, modifier = if (index == 0) Modifier.focusAnchor(discoverEntryFocus).focusProperties { left = miniFocus; if (detailHeaderFocus.attached) up = detailHeaderFocus.requester; if (index == discoverySession.chartSongs.lastIndex) down = miniFocus } else Modifier.focusRequester(rowFocus).focusProperties { left = miniFocus; if (index == discoverySession.chartSongs.lastIndex) down = miniFocus }, current = queue.getOrNull(queueIndex)?.key == song.key, qualityTag = qualityTagOf(song), showMv = song.pluginId in mvCapableIds, favorite = song.key in chartFavoriteKeys, onFocus = { detailFocusMemory.value = rowFocus to index }, onLongPress = { trackMenu = TrackMenuTarget(song, originFocus = "song:${song.key}") })
                                            }
                                        }
                                    }
                                } else Box(Modifier.weight(1f).fillMaxWidth()) {
                                val chartCols = discoverChartCols
                                val focusScope = rememberCoroutineScope()
                                val cardCoordinates = remember { mutableMapOf<FocusRequester, LayoutCoordinates>() }
                                var focusedShelfCard by remember { mutableStateOf<FocusRequester?>(null) }
                                var focusedDiscoverRow by remember { mutableStateOf<Int?>(null) }
                                val discoverRowMemory = remember { mutableMapOf<Int, FocusRequester>() }
                                val motion = LocalAuraMotion.current
                                LaunchedEffect(focusedDiscoverRow) {
                                    val row = focusedDiscoverRow ?: return@LaunchedEffect
                                    withFrameNanos { }
                                    discoverListState.revealFocusRow(row, motion)
                                }
                                fun discoverRow(index: Int) = Modifier.onFocusChanged {
                                    if (it.hasFocus) focusedDiscoverRow = index
                                    else if (focusedDiscoverRow == index) focusedDiscoverRow = null
                                }.focusGroup()
                                fun trackCard(requester: FocusRequester, row: Int) = Modifier
                                        .onPlaced { cardCoordinates[requester] = it }
                                        .onFocusChanged { state ->
                                            if (state.isFocused) {
                                                focusedShelfCard = requester
                                                discoverFocusMemory.value = requester to row
                                                discoverRowMemory[row] = requester
                                            } else if (focusedShelfCard === requester) focusedShelfCard = null
                                        }
                                fun centerX(requester: FocusRequester): Float? = cardCoordinates[requester]
                                    ?.takeIf { it.isAttached }?.let { it.positionInRoot().x + it.size.width / 2f }
                                /* 推荐 shelf 被滚出视口后节点被回收，锚点 attached 为假；
                                   边界按键先滚回页首再交焦，避免「再也回不去」的焦点夹层。 */
                                fun revealRecommendation(target: FocusAnchor, fallback: FocusAnchor) {
                                    focusScope.coroutineContext.cancelChildren()
                                    focusScope.launch {
                                        discoverListState.scrollToItem(0)
                                        repeat(4) { withFrameNanos { } }
                                        if (!target.requestIfAttached()) fallback.requestIfAttached()
                                    }
                                }
                                val belowUpReveals = Modifier.onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp && recommendationSource != null && discoverySession.recommendations.isEmpty() && !recommendEntryFocus.attached) {
                                        revealRecommendation(recommendFirstCardFocus, recommendEntryFocus); true
                                    } else false
                                }
                                val artistsFirst = savedArtists.isNotEmpty()
                                // Adjacent rows have different card widths; choose by screen position, not item number.
                                val recommendCards = if (recommendationSource != null)
                                    discoverySession.recommendations.map { detailFocus("recommend:${recommendationSource.id}:${it.optString("id")}") }
                                else emptyList()
                                val seedCards = artistSeeds.map { detailFocus("seed:${it.key}") }
                                val artistCards = savedArtists.map { detailFocus("${it.kind}:${it.pluginId}:${it.data.optString("id")}") }
                                val albumCards = savedAlbums.map { detailFocus("${it.kind}:${it.pluginId}:${it.data.optString("id")}") }
                                val chartCardRows = discoverySession.charts.chunked(chartCols).map { group ->
                                    group.map { detailFocus("chart:${it.optString("id").ifBlank { it.optString("title") }}") }
                                }
                                val seedListRow = if (recommendationSource == null) 1 else 2
                                val artistListRow = seedListRow + if (seedCards.isEmpty()) 0 else 2
                                val albumListRow = artistListRow + if (artistCards.isEmpty()) 0 else 2
                                val shelfRows = buildList {
                                    if (recommendCards.isNotEmpty()) add(CardFocusRow(recommendCards, recommendationRow) to 0)
                                    if (seedCards.isNotEmpty()) add(CardFocusRow(seedCards, seedRow) to seedListRow)
                                    if (artistCards.isNotEmpty()) add(CardFocusRow(artistCards, artistRow) to artistListRow)
                                    if (albumCards.isNotEmpty()) add(CardFocusRow(albumCards, albumRow) to albumListRow)
                                    chartCardRows.forEachIndexed { index, cards ->
                                        add(CardFocusRow(cards) to (discoverChartsOffset + index))
                                    }
                                }
                                fun keepHorizontalFocus(index: Int, count: Int) = Modifier.focusProperties {
                                    if (index == 0) left = FocusRequester.Cancel
                                    if (index == count - 1) right = FocusRequester.Cancel
                                }
                                fun stepRow(direction: Key, row: List<FocusRequester>, column: Int): Modifier {
                                    val ordinal = shelfRows.indexOfFirst { it.first.cards === row }
                                    if (ordinal < 0) return Modifier
                                    val (target, targetRow) = shelfRows.getOrNull(ordinal + if (direction == Key.DirectionUp) -1 else 1)
                                        ?: return Modifier.focusProperties {
                                            if (direction == Key.DirectionUp) {
                                                up = if (recommendEntryFocus.attached) recommendEntryFocus.requester else navTabFocus
                                            } else down = miniFocus
                                        }
                                    return Modifier.onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown || event.key != direction) return@onPreviewKeyEvent false
                                        val x = row.getOrNull(column)?.let(::centerX)
                                        focusScope.coroutineContext.cancelChildren()
                                        fun nearest(): FocusRequester? {
                                            val visible = target.horizontal?.layoutInfo?.visibleItemsInfo?.map { it.index }
                                                ?: target.cards.indices.toList()
                                            return visible.mapNotNull { index ->
                                                target.cards.getOrNull(index)?.let { card ->
                                                    centerX(card)?.let { cardX ->
                                                        card to if (x == null) kotlin.math.abs(index - column).toFloat()
                                                        else kotlin.math.abs(cardX - x)
                                                    }
                                                }
                                            }.minByOrNull { it.second }?.first
                                        }
                                        // Grid rows (horizontal == null) preserve column alignment instead of snapping to the last-visited column.
                                        val previous = if (target.horizontal != null) discoverRowMemory[targetRow] else null
                                        val fallback = if (target.horizontal == null && target.cards.isNotEmpty()) {
                                            target.cards.getOrNull(column.coerceAtMost(target.cards.lastIndex))
                                        } else null
                                        // Move focus synchronously when the target card is already mounted;
                                        // LaunchedEffect(focusedDiscoverRow) smoothly reveals the row in parallel.
                                        val immediate = previous?.takeIf { it in target.cards } ?: nearest() ?: fallback
                                        if (immediate != null && runCatching { immediate.requestFocus() }.getOrDefault(false)) {
                                            return@onPreviewKeyEvent true
                                        }
                                        focusScope.launch {
                                            discoverListState.revealFocusRow(targetRow, motion)
                                            val index = target.cards.indexOf(previous)
                                            if (index >= 0 && previous != null && previous.requestAfterScroll {
                                                    target.horizontal?.scrollToItem(index)
                                                }) return@launch
                                            repeat(6) {
                                                withFrameNanos { }
                                                val candidate = nearest() ?: if (it >= 2) fallback else null
                                                val requester = candidate ?: return@repeat
                                                if (runCatching { requester.requestFocus() }.getOrDefault(false)) return@launch
                                            }
                                        }
                                        true
                                    }
                                }
                                /* MusicFree has no global artist/album listing to fill the
                                   sketch's grids with, so these shelves show what you kept from
                                   a detail page; the discoverySession.charts below remain source-driven. */
                                val defaultReveal = LocalBringIntoViewSpec.current
                                val verticalReveal = remember(defaultReveal) {
                                    FocusRowRevealSpec(defaultReveal) { focusedDiscoverRow != null }
                                }
                                CompositionLocalProvider(LocalBringIntoViewSpec provides verticalReveal) {
                                LazyColumn(state = discoverListState, modifier = Modifier.fillMaxSize().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(22.dp),
                                    /* 首尾行聚焦缩放 + 光晕保留完整呼吸空间。 */
                                    contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp)) {
                                    if (recommendationSource != null) item(key = "discover-recommendations") {
                                        CompositionLocalProvider(LocalBringIntoViewSpec provides defaultReveal) {
                                            RecommendationShelf(
                                                recommendationSource.displayName, discoverySession.recommendations, discoverySession.recommendationTags, discoverySession.recommendationTag,
                                                discoverySession.recommendationLoading, discoverySession.recommendationMore, discoverySession.recommendationStatus,
                                                onSelectTag = { discoverySession.recommendationTag = it },
                                                onMore = { lifecycleScope.launch { discoverySession.loadRecommendations(recommendationSource, append = true) } },
                                                up = navTabFocus, entry = recommendEntryFocus,
                                                firstCard = recommendFirstCardFocus, below = discoverBelowFocus,
                                                cardFocus = { sheet -> detailFocus("recommend:${recommendationSource.id}:${sheet.optString("id")}") },
                                                edges = { index -> trackCard(recommendCards[index], 0).then(stepRow(Key.DirectionDown, recommendCards, index)) }, rowState = recommendationRow, modifier = discoverRow(0),
                                                onMenu = { item, focus -> showSubjectMenu(recommendationSource, "sheet", item, focus) }) {
                                                    openBrowse(recommendationSource, it, "sheet", "recommend:${recommendationSource.id}:${it.optString("id")}")
                                                }
                                        }
                                    }
                                    if (artistSeeds.isNotEmpty()) {
                                        item(key = "discover-seeds-title") { PrismShelfHeader("从常听歌手继续", null, "", {}) }
                                        item(key = "discover-seeds") {
                                            CompositionLocalProvider(LocalBringIntoViewSpec provides defaultReveal) {
                                                LazyRow(state = seedRow, modifier = discoverRow(seedListRow), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)) {
                                                    itemsIndexed(artistSeeds) { index, seed ->
                                                        PrismSheetCard(seed.artist, seed.data.optString("artistArtwork"), "歌手作品 · ${seed.sourceLabel}", portrait = true,
                                                            modifier = Modifier.focusRequester(seedCards[index]).then(trackCard(seedCards[index], seedListRow))
                                                                .then(keepHorizontalFocus(index, seedCards.size))
                                                                .then(if (index == 0) Modifier.focusAnchor(discoverBelowFocus) else Modifier)
                                                                .then(stepRow(Key.DirectionUp, seedCards, index))
                                                                .then(stepRow(Key.DirectionDown, seedCards, index))
                                                                .then(belowUpReveals),
                                                            shelfFocused = focusedShelfCard === seedCards[index],
                                                                onLongPress = {
                                                                openSubject(seed, "artist", "seed:${seed.key}", menu = true)
                                                            }) { openSubject(seed, "artist", "seed:${seed.key}") }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (artistsFirst) {
                                        item(key = "discover-artists-title") { PrismShelfHeader("歌手", null, "", {}) }
                                        item(key = "discover-artists") {
                                            CompositionLocalProvider(LocalBringIntoViewSpec provides defaultReveal) {
                                                LazyRow(state = artistRow, modifier = discoverRow(artistListRow), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)) {
                                                    itemsIndexed(savedArtists) { index, subject ->
                                                        PrismSheetCard(subject.title, subject.artwork, "${subject.kindLabel} · ${subject.sourceName.ifBlank { "已收藏" }}", portrait = subject.kind == "artist",
                                                            modifier = Modifier.focusRequester(artistCards[index]).then(trackCard(artistCards[index], artistListRow))
                                                                .then(keepHorizontalFocus(index, artistCards.size))
                                                                .then(if (artistSeeds.isEmpty() && index == 0) Modifier.focusAnchor(discoverBelowFocus) else Modifier)
                                                                .then(stepRow(Key.DirectionUp, artistCards, index))
                                                                .then(stepRow(Key.DirectionDown, artistCards, index))
                                                                .then(if (artistSeeds.isEmpty()) belowUpReveals else Modifier)
                                                                , shelfFocused = focusedShelfCard === artistCards[index],
                                                                onLongPress = {
                                                                    menuReturnFocus = detailFocus("${subject.kind}:${subject.pluginId}:${subject.data.optString("id")}")
                                                                    subjectMenu = subject
                                                                }) {
                                                            state.plugins.firstOrNull { it.id == subject.pluginId }?.let { openBrowse(it, subject.data, subject.kind) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (savedAlbums.isNotEmpty()) {
                                        item(key = "discover-albums-title") { PrismShelfHeader("专辑", null, "", {}) }
                                        item(key = "discover-albums") {
                                            CompositionLocalProvider(LocalBringIntoViewSpec provides defaultReveal) {
                                                LazyRow(state = albumRow, modifier = discoverRow(albumListRow), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)) {
                                                    itemsIndexed(savedAlbums) { index, subject ->
                                                        PrismSheetCard(subject.title, subject.artwork, "${subject.kindLabel} · ${subject.sourceName.ifBlank { "已收藏" }}", portrait = subject.kind == "artist",
                                                            modifier = Modifier.focusRequester(albumCards[index]).then(trackCard(albumCards[index], albumListRow))
                                                                .then(keepHorizontalFocus(index, albumCards.size))
                                                                .then(if (artistSeeds.isEmpty() && savedArtists.isEmpty() && index == 0) Modifier.focusAnchor(discoverBelowFocus) else Modifier)
                                                                .then(stepRow(Key.DirectionUp, albumCards, index))
                                                                .then(stepRow(Key.DirectionDown, albumCards, index))
                                                                .then(if (artistSeeds.isEmpty() && savedArtists.isEmpty()) belowUpReveals else Modifier)
                                                                , shelfFocused = focusedShelfCard === albumCards[index],
                                                                onLongPress = {
                                                                    menuReturnFocus = detailFocus("${subject.kind}:${subject.pluginId}:${subject.data.optString("id")}")
                                                                    subjectMenu = subject
                                                                }) {
                                                            state.plugins.firstOrNull { it.id == subject.pluginId }?.let { openBrowse(it, subject.data, subject.kind) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    item(key = "discover-charts-title") { PrismShelfHeader("音乐榜单", null, "", {}) }
                                    if (discoverySession.charts.isEmpty()) item(key = "chart-loading-or-empty") {
                                        if (discoverySession.chartLoading && (recommendationSource != null || shelfRows.isNotEmpty())) RecommendationSkeleton()
                                        else if (recommendationSource == null && shelfRows.isEmpty()) {
                                            PrismEmptyState(discoverySession.chartStatus, "发现设置", { settingsViewModel.open("推荐"); page = "plugins" },
                                                Modifier.focusAnchor(discoverEntryFocus).focusProperties { up = navTabFocus; down = miniFocus })
                                        } else LoadingStatus(discoverySession.chartStatus, 13)
                                    }
                                    else itemsIndexed(discoverySession.charts.chunked(chartCols), key = { index, group ->
                                        "chart-row:$index:${group.first().optString("id")}"
                                    }) { chunkIndex, group ->
                                        val rowCards = chartCardRows.getOrNull(chunkIndex).orEmpty()
                                        val cardRow = discoverChartsOffset + chunkIndex
                                        Row(
                                            discoverRow(cardRow).fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            group.forEachIndexed { column, chart ->
                                                val chartId = chart.optString("id")
                                                val chartKey = chartId.ifBlank { chart.optString("title") }
                                                val cardFocus = detailFocus("chart:$chartKey")
                                                PrismChartCard(
                                                    chart.optString("title").ifBlank { "榜单" },
                                                    chart.optString("coverImg").ifBlank { chart.optString("artwork") },
                                                    discoverySession.chartPreviews[chartId].orEmpty(),
                                                    Modifier.weight(1f).focusRequester(cardFocus).then(trackCard(cardFocus, cardRow))
                                                        .focusProperties {
                                                            left = rowCards.getOrNull(column - 1) ?: FocusRequester.Cancel
                                                            right = rowCards.getOrNull(column + 1) ?: FocusRequester.Cancel
                                                        }
                                                        .then(if (artistSeeds.isEmpty() && savedArtists.isEmpty() && savedAlbums.isEmpty() && chart === discoverySession.charts.firstOrNull()) Modifier.focusAnchor(discoverBelowFocus) else Modifier)
                                                        .then(stepRow(Key.DirectionUp, rowCards, column))
                                                        .then(stepRow(Key.DirectionDown, rowCards, column))
                                                        .then(if (artistSeeds.isEmpty() && savedArtists.isEmpty() && savedAlbums.isEmpty() && chunkIndex == 0) belowUpReveals else Modifier)
                                                        , onLongPress = {
                                                            menuReturnFocus = cardFocus
                                                            plugin?.let { subjectMenu = SavedSubject(it.id, "chart", chart, it.displayName) }
                                                        },
                                                ) { plugin?.let { homeChartOrigin = false; discoverySession.openChart(it, chart) } }
                                            }
                                            repeat(chartCols - group.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                }
                                }
                                }
                            }
                            "search" -> {
                                fun applySearchSources(next: Set<String>, preferredId: String? = null) {
                                    if (next == searchSources) return
                                    searchSources = next
                                    if (preferredId != null && preferredId in next) selectedPlugin = preferredId
                                    else if (next.size == 1) selectedPlugin = next.first()
                                    val scopedTypes = searchTypeChoices(activePlugins.filter { next.isEmpty() || it.id in next })
                                    if (scopedTypes.none { it.first == searchType }) {
                                        searchType = scopedTypes.firstOrNull()?.first ?: "music"
                                    }
                                    focusSearchResults = false
                                    val query = searchViewModel.state.value.draft
                                    if (query.isNotBlank()) {
                                        search(query, focusResults = false, navigating = true)
                                    } else {
                                        searchSession.cancel()
                                        searchViewModel.clearResults()
                                    }
                                }
                                SearchPage(
                                    searchViewModel, plugins, activePlugins, pluginSignature, libraryState,
                                    searchTypeChoices(activePlugins.filter { searchSources.isEmpty() || it.id in searchSources }),
                                    searchHistory, recentArtists, hotSearchCache,
                                    busy, searchSession.isRunning, playerOpen, navFocused, focusSearchResults, queue.getOrNull(queueIndex)?.key, mvCapableIds,
                                    SearchPageFocus(
                                        navTabFocus, miniFocus, searchInputFocus, searchSourceFocus, searchChipFocus,
                                        searchResultsFocus, searchMoreFocus, searchListState, searchNavigationScope,
                                        searchFocusMemory, ::detailFocus, ::trackFocus,
                                        { song, requester -> detailCardFocus["song:${song.key}"] = requester },
                                        { bodyFocusMemory.value = it },
                                    ),
                                    SearchPageActions(
                                        submit = { query, append -> search(query, append = append) },
                                        useMusicType = { searchType = "music" },
                                        changeType = { type, focusResults ->
                                            if (searchType != type) {
                                                searchType = type
                                                val query = searchViewModel.state.value.draft
                                                if (query.isNotBlank()) {
                                                    search(query, focusResults = focusResults, navigating = true)
                                                } else {
                                                    searchSession.cancel()
                                                    searchViewModel.clearResults()
                                                }
                                            }
                                        },
                                        selectSource = { id ->
                                            val next = if (id == null || searchSources == setOf(id)) emptySet() else setOf(id)
                                            applySearchSources(next, id)
                                        },
                                        toggleSource = { id ->
                                            val next = if (id == null) emptySet() else if (id in searchSources) searchSources - id else searchSources + id
                                            applySearchSources(next, id)
                                        },
                                        cancelResultsFocus = { focusSearchResults = false },
                                        fillOnPhone = { draft, onReturn ->
                                            phoneSessions.openForm(listOf("keyword" to "搜索关键词"), mapOf("keyword" to draft),
                                                title = "填写搜索关键词", message = "填写后回到电视按搜索，不会自动切页或播放。",
                                                onReturn = onReturn) {
                                                searchViewModel.editDraft(it["keyword"].orEmpty().take(120))
                                            }
                                        },
                                        clearHistory = { type ->
                                            if (type == "artist") saveRecentArtists(emptyList())
                                            searchHistory = searchHistory - type
                                            saveSearchHistory()
                                            status = "已清空当前分类的搜索历史"
                                        },
                                        openRecentArtist = { plugin, artist -> openBrowse(plugin, artist.data, "artist", "") },
                                        addSource = { settingsViewModel.open("音源"); page = "plugins" },
                                        play = ::playSingle,
                                        showTrackMenu = { trackMenu = TrackMenuTarget(it, originFocus = "song:${it.key}") },
                                        openEntity = { type, entity ->
                                            state.plugins.firstOrNull { it.id == entity.pluginId }?.let {
                                                if (type == "artist") {
                                                    val artist = SavedSubject(it.id, "artist", entity.data, it.displayName)
                                                    saveRecentArtists((listOf(artist) + recentArtists.filterNot { old -> old.key == artist.key }).take(8))
                                                }
                                                openBrowse(it, entity.data, type)
                                            }
                                        },
                                        showEntityMenu = { type, entity, requester ->
                                            state.plugins.firstOrNull { it.id == entity.pluginId }?.let { showSubjectMenu(it, type, entity.data, requester) }
                                        },
                                    ),
                                )
                            }
                            "library" -> {
                                val feedRoute = libraryActiveFeed
                                val feedPlugin = feedRoute?.let { route -> state.plugins.firstOrNull { it.id == route.pluginId } }
                                if (feedRoute != null && feedPlugin != null && feedPlugin.enabled && feedRoute.type.isSupportedBy(feedPlugin.capabilities)) {
                                    val feedFavoriteKeys = remember(libraryState.favorites) {
                                        libraryState.favorites.mapTo(HashSet()) { it.key }
                                    }
                                    val feedHandoffToken = focusHandoff?.takeIf {
                                        it.target == SubpageFocusTarget.AccountFeed(feedRoute.pluginId, feedRoute.type, feedRoute.origin)
                                    }?.token
                                    AccountFeedPage(
                                        plugin = feedPlugin,
                                        type = feedRoute.type,
                                        plugins = plugins,
                                        refreshNonce = feedRefreshNonce,
                                        listState = accountFeedListState,
                                        entryFocus = accountFeedEntryFocus,
                                        navFocus = navTabFocus,
                                        miniFocus = miniFocus,
                                        focusMemory = accountFeedFocusMemory,
                                        bodyFocusMemory = bodyFocusMemory,
                                        detailFocus = ::detailFocus,
                                        trackFocus = ::trackFocus,
                                        registerTrackFocus = { key, requester -> detailCardFocus[key] = requester },
                                        currentSongKey = queue.getOrNull(queueIndex)?.key,
                                        favoriteKeys = feedFavoriteKeys,
                                        mvCapableIds = mvCapableIds,
                                        qualityTagOf = ::qualityTagOf,
                                        playerOpen = playerOpen,
                                        pendingReturnFocus = pendingReturnFocus.isNotBlank(),
                                        canAutoFocus = { (!isTopNavPreview() || feedHandoffToken != null) && !playerOpen && shouldAutoFocus() },
                                        onAutoFocusDone = { feedHandoffToken?.let(::consumeFocusHandoff) },
                                        backLabel = "返回云端",
                                        onBack = { closeAccountFeed(true) },
                                        onOpenPlaylist = { item, focusKey ->
                                            openBrowse(feedPlugin, item.copyRaw(), "sheet", originFocus = focusKey)
                                        },
                                        onPlaylistMenu = { item, requester ->
                                            showSubjectMenu(feedPlugin, "sheet", item.copyRaw(), requester)
                                        },
                                        onPlayAll = { songs, shuffle -> playCollection(songs, shuffle = shuffle) },
                                        onPlayRadar = { songs, startIndex, loadedPage, hasMore, shuffle ->
                                            if (songs.isNotEmpty()) {
                                                playPersonalRadar(
                                                    feedPlugin,
                                                    songs,
                                                    startIndex = if (startIndex < 0) songs.indices.random() else startIndex,
                                                    loadedPage = loadedPage,
                                                    hasMore = hasMore,
                                                    shuffle = shuffle,
                                                )
                                            }
                                        },
                                        onPlaySong = { song -> playSingle(song) },
                                        onTrackMenu = { song, originKey ->
                                            trackMenu = TrackMenuTarget(song, originFocus = originKey)
                                        },
                                        gridColumns = accountFeedCols,
                                    )
                                } else {
                                    val cloudHandoffToken = focusHandoff?.takeIf {
                                        it.target is SubpageFocusTarget.LibraryCloud
                                    }?.token
                                    LibraryPage(
                                    libraryViewModel, libraryState, plugins, readyCloudPlugins, needsLoginCloudPlugins, accountInfos,
                                    queue.getOrNull(queueIndex)?.key, mvCapableIds,
                                    LibraryPageFocus(
                                        navTabFocus, miniFocus, libraryContentFocus, libraryHeaderFocus, playlistBackFocus,
                                        libraryEmptyFocus, libraryPlayAllFocus, libraryImportFocus, libraryBatchConfirmFocus, libraryTabs,
                                        libraryPlaylistListState, librarySongListState, librarySubjectListState, libraryCloudListState,
                                        ::detailFocus, ::trackFocus, { bodyFocusMemory.value = it },
                                        { requester, row -> libraryCloudFocusMemory.value = requester to row },
                                        { list, requester -> detailCardFocus["playlist:${list.id}"] = requester },
                                        { song, requester -> detailCardFocus["song:${song.key}"] = requester },
                                        canAutoFocus = { (!isTopNavPreview() || cloudHandoffToken != null) && !playerOpen && shouldAutoFocus() },
                                        playerOpen = playerOpen,
                                        onAutoFocusDone = { cloudHandoffToken?.let(::consumeFocusHandoff) },
                                    ),
                                    LibraryPageActions(
                                        playSong = { playSingle(it) },
                                        playAll = { playCollection(it) },
                                        openSubject = { subject ->
                                            val originKey = if (subject.kind == "sheet") "sheet:${subject.key}" else "subject:${subject.key}"
                                            state.plugins.firstOrNull { it.id == subject.pluginId }?.let {
                                                openBrowse(it, subject.data, subject.kind, originFocus = originKey)
                                            }
                                        },
                                        openPlaylist = ::openPlaylistTable,
                                        closePlaylist = ::closePlaylistTable,
                                        importPlaylist = { origin ->
                                            importOrigin = page to origin
                                            importDialog = true
                                        },
                                        fillOnPhone = { field, query, onReturn, onQuery ->
                                            phoneSessions.openForm(
                                                listOf("keyword" to field), mapOf("keyword" to query),
                                                title = "填写查找关键词",
                                                message = "提交后，电视会直接筛选当前列表。",
                                                onReturn = onReturn,
                                            ) { values -> onQuery(values["keyword"].orEmpty().take(120)) }
                                        },
                                        discover = { resetDiscoveryRoot(); page = "discover" },
                                        enterManage = ::enterLibraryManage,
                                        exitManage = ::exitLibraryManage,
                                        onBack = { onBackPressedDispatcher.onBackPressed() },
                                        confirmSelection = {
                                            if (libraryViewModel.state.value.selected.isEmpty()) status = "先用确定键选中要处理的条目"
                                            else confirmBatchOpen = true
                                        },
                                        showListMenu = { menuReturnFocus = it; libraryListMenu = true },
                                        showTrackMenu = { song, list -> trackMenu = TrackMenuTarget(song, list, "song:${song.key}") },
                                        showSubjectMenu = { subject, requester -> menuReturnFocus = requester; subjectMenu = subject },
                                        showPlaylistMenu = { list, requester ->
                                            menuReturnFocus = requester
                                            collectionMenu = CollectionMenuTarget(list.name, list.songs, list.id)
                                        },
                                        onOpenCloudLogin = {
                                            pluginViewModel.closeAccountFeed(rememberReturn = false)
                                            val singleTarget = needsLoginCloudPlugins.singleOrNull()
                                            if (singleTarget != null) {
                                                requestSubpageFocus(SubpageFocusTarget.PluginConfig(singleTarget.id))
                                            } else {
                                                requestSubpageFocus(SubpageFocusTarget.SettingsSection("音源"))
                                            }
                                            settingsViewModel.open("音源")
                                            pluginViewModel.configure(singleTarget?.id)
                                            page = "plugins"
                                        },
                                        onOpenCloudSourceConfig = { targetPlugin ->
                                            pluginViewModel.closeAccountFeed(rememberReturn = false)
                                            requestSubpageFocus(SubpageFocusTarget.PluginConfig(targetPlugin.id))
                                            settingsViewModel.open("音源")
                                            pluginViewModel.configure(targetPlugin.id)
                                            page = "plugins"
                                        },
                                        onOpenCloudFeed = { targetPlugin, feedType, focusKey ->
                                            requestSubpageFocus(
                                                SubpageFocusTarget.AccountFeed(
                                                    pluginId = targetPlugin.id,
                                                    type = feedType,
                                                    origin = AccountFeedOrigin.LIBRARY_CLOUD,
                                                )
                                            )
                                            pluginViewModel.openAccountFeed(
                                                pluginId = targetPlugin.id,
                                                type = feedType,
                                                origin = AccountFeedOrigin.LIBRARY_CLOUD,
                                                returnFocusKey = focusKey,
                                            )
                                        },
                                        onOpenCloudPlaylist = { targetPlugin, item, focusKey ->
                                            openBrowse(targetPlugin, item.copyRaw(), "sheet", originFocus = focusKey)
                                        },
                                        onCloudPlaylistMenu = { targetPlugin, item, requester ->
                                            showSubjectMenu(targetPlugin, "sheet", item.copyRaw(), requester)
                                        },
                                    ),
                                    gridColumns = sheetGridCols,
                                    cloudColumns = sheetGridCols,
                                )
                                }
                            }
                            else -> {
                                val selected = state.plugins.firstOrNull { it.id == configured }
                                val feedRoute = pluginActiveFeed
                                val feedPlugin = feedRoute?.let { route -> state.plugins.firstOrNull { it.id == route.pluginId } }
                                val settingsScroll = rememberScrollState()
                                /* Each section starts at its own top: a scroll position carried
                                   across would hide the new section's header and entry row. */
                                LaunchedEffect(settingsSection) { settingsScroll.scrollTo(0) }
                                if (feedRoute != null && feedPlugin != null && feedPlugin.enabled && feedRoute.type.isSupportedBy(feedPlugin.capabilities)) {
                                    val feedFavoriteKeys = remember(libraryState.favorites) {
                                        libraryState.favorites.mapTo(HashSet()) { it.key }
                                    }
                                    val feedHandoffToken = focusHandoff?.takeIf {
                                        it.target == SubpageFocusTarget.AccountFeed(feedRoute.pluginId, feedRoute.type, feedRoute.origin)
                                    }?.token
                                    AccountFeedPage(
                                        plugin = feedPlugin,
                                        type = feedRoute.type,
                                        plugins = plugins,
                                        refreshNonce = feedRefreshNonce,
                                        listState = accountFeedListState,
                                        entryFocus = accountFeedEntryFocus,
                                        navFocus = navTabFocus,
                                        miniFocus = miniFocus,
                                        focusMemory = accountFeedFocusMemory,
                                        bodyFocusMemory = bodyFocusMemory,
                                        detailFocus = ::detailFocus,
                                        trackFocus = ::trackFocus,
                                        registerTrackFocus = { key, requester -> detailCardFocus[key] = requester },
                                        currentSongKey = queue.getOrNull(queueIndex)?.key,
                                        favoriteKeys = feedFavoriteKeys,
                                        mvCapableIds = mvCapableIds,
                                        qualityTagOf = ::qualityTagOf,
                                        playerOpen = playerOpen,
                                        pendingReturnFocus = pendingReturnFocus.isNotBlank(),
                                        canAutoFocus = { (!isTopNavPreview() || feedHandoffToken != null) && !playerOpen && shouldAutoFocus() },
                                        onAutoFocusDone = { feedHandoffToken?.let(::consumeFocusHandoff) },
                                        onBack = { closeAccountFeed(true) },
                                        onOpenPlaylist = { item, focusKey ->
                                            openBrowse(feedPlugin, item.copyRaw(), "sheet", originFocus = focusKey)
                                        },
                                        onPlaylistMenu = { item, requester ->
                                            showSubjectMenu(feedPlugin, "sheet", item.copyRaw(), requester)
                                        },
                                        onPlayAll = { songs, shuffle -> playCollection(songs, shuffle = shuffle) },
                                        onPlayRadar = { songs, startIndex, loadedPage, hasMore, shuffle ->
                                            if (songs.isNotEmpty()) {
                                                playPersonalRadar(
                                                    feedPlugin,
                                                    songs,
                                                    startIndex = if (startIndex < 0) songs.indices.random() else startIndex,
                                                    loadedPage = loadedPage,
                                                    hasMore = hasMore,
                                                    shuffle = shuffle,
                                                )
                                            }
                                        },
                                        onPlaySong = { song -> playSingle(song) },
                                        onTrackMenu = { song, originKey ->
                                            trackMenu = TrackMenuTarget(song, originFocus = originKey)
                                        },
                                        gridColumns = accountFeedCols,
                                    )
                                } else if (selected != null) {
                                    val configHandoffToken = focusHandoff?.takeIf {
                                        (it.target as? SubpageFocusTarget.PluginConfig)?.pluginId == selected.id
                                    }?.token
                                    PluginConfig(
                                        selected, configEntryFocus, bodyFocusMemory, closeConfig,
                                        plugins, busy, lifecycleScope, { status = it },
                                        searchSource = { searchUsingSources(setOf(selected.id)) },
                                        onPhoneForm = { fields, values, onReturn, submit -> phoneSessions.openForm(fields, values, onReturn = onReturn, onSubmit = submit) },
                                        returningFeed = returningFeed,
                                        onFeedReturnHandled = pluginViewModel::finishFeedReturn,
                                        onOpenAccountFeed = { type ->
                                            requestSubpageFocus(
                                                SubpageFocusTarget.AccountFeed(
                                                    pluginId = selected.id,
                                                    type = type,
                                                    origin = AccountFeedOrigin.PLUGIN_CONFIG,
                                                )
                                            )
                                            pluginViewModel.openAccountFeed(selected.id, type)
                                        },
                                        onAccountFeedsCleared = {
                                            if (pluginViewModel.state.value.activeFeed?.pluginId == selected.id) {
                                                closeAccountFeed(true)
                                            }
                                        },
                                        canAutoFocus = { (!isTopNavPreview() || configHandoffToken != null) && !playerOpen && shouldAutoFocus() },
                                        onAutoFocusDone = { configHandoffToken?.let(::consumeFocusHandoff) },
                                        navFocus = navTabFocus,
                                    )
                                } else SettingsPage(
                                    settingsSection, settingsSections, settingsScroll, navTabFocus, miniFocus, sectionFocus, sectionEntryFocus,
                                    selectSection = { settingsViewModel.open(it) },
                                ) { edgeToRail, entryUpScrollsBack, entryEdge ->
                                    when (settingsSection) {
                                        "服务器" -> {
                                            PrismAction("管理音乐服务器", { enterPage("fnsettings") },
                                                entryEdge.focusAnchor(sectionEntryFocus.getValue("服务器")), icon = "link")
                                            Spacer(Modifier.height(12.dp))
                                            PrismAction("其他音源与本地音乐", { enterPage("home") }, edgeToRail, icon = "layers")
                                        }
                                        "外观" -> AppearanceSettings(theme, reduceMotion, oledPixelShift,
                                            playerIdleEnabled, playerIdleMinutes, playerIdleAction,
                                            sectionEntryFocus.getValue("外观"), sectionFocus.getValue("外观").requester,
                                            navTabFocus, entryUpScrollsBack, edgeToRail, bodyFocusMemory, ::updatePreference)
                                        "播放" -> PlaybackSettings(quality, autoSourceFallback, playMode, pluginWorkerLimit,
                                            PluginWorkers.automatic(this@PrismApp), showMiniLyrics, showPlayerLyrics, immersionZoom,
                                            lyricFontLevel, hideHeading, subLyrics,
                                            lyricLrclib, lyricKugou, lyricNetease,
                                            sectionEntryFocus.getValue("播放"), entryEdge, edgeToRail, bodyFocusMemory,
                                            ::updatePreference, { setAutoSourceFallback(it) })
                                    }
                                    if (settingsSection == "关于") AboutSettings(
                                        updateState, cacheBytes, clearingCache, sectionEntryFocus.getValue("关于"),
                                        entryEdge, edgeToRail, bodyFocusMemory, {
                                            updateOrigin = bodyFocusMemory.value?.let { page to it }
                                            checkAppUpdates()
                                        }, appUpdates::setRemind,
                                        onConfigureGithubProxy = {
                                            githubProxyOrigin = bodyFocusMemory.value
                                            githubProxyDialogOpen = true
                                        },
                                        clearCache = ::clearCache,
                                        onBackup = { openPhoneHub("settings", bodyFocusMemory.value) },
                                    )
                                    if (settingsSection == "推荐") DiscoverySettings(
                                        activePlugins, recommendationPluginId, chartPluginId, homeShelfHidden,
                                        sectionEntryFocus.getValue("推荐"), entryEdge, edgeToRail, bodyFocusMemory,
                                        ::updatePreference, ::toggleHomeShelf, ::openPlaylists,
                                    )
                                    if (settingsSection == "音源") SourcesPage(
                                        pluginViewModel, plugins, state, busyState, subscriptionUpdateProgress,
                                        lifecycleScope, navTabFocus, sourceActionFocus, addFocus, entryEdge,
                                        edgeToRail, bodyFocusMemory, ::showPluginImport, { status = it },
                                        ::searchUsingSubscription, theme,
                                    ) { plugin, owned, onRemoved, edge ->
                                        PluginSourceRow(plugin, owned, {
                                            requestSubpageFocus(SubpageFocusTarget.PluginConfig(plugin.id))
                                            pluginViewModel.configure(plugin.id)
                                        }, onRemoved,
                                            sourceConfigFocus.getOrPut(plugin.id) { FocusAnchor() }, edge)
                                    }
                                }
                            }
                        }
                    }
                    }
                    PrismMiniPlayer(
                        song = queue.getOrNull(queueIndex),
                        playbackSource = playbackSong(),
                        playbackMessage = playbackPhase.takeIf { it.holdControls }?.message.orEmpty(),
                        playing = playing && !playerOpen && activeMv == null,
                        // Read the playback clock inside the mini player so progress ticks do not
                        // invalidate the surrounding page content (including home shelf cards).
                        progress = {
                            val total = durationMs
                            if (total > 0) (positionMs.toFloat() / total).coerceIn(0f, 1f) else 0f
                        },
                        lyrics = visibleLyrics,
                        lyricPosition = { positionMs - lyricCalibrationMs },
                        showLyric = showMiniLyrics,
                        visible = !playerOpen && activeMv == null,
                        onOpen = {
                            if (queue.getOrNull(queueIndex) == null) page = "fnsearch"
                            else {
                                playerOrigin = page to miniFocus
                                playerMenuRestoreRow = null
                                playerOpen = true
                            }
                        },
                        onToggle = { togglePlayback() },
                        openFocus = miniFocus,
                        /* After a search result plays, Up should reach the list you were
                           browsing. The text field is only the landing spot while the page
                           has no results to return to. */
                        upTarget = if (page == "search" && hasSearchResults) searchResultsFocus else pageEntryFocus,
                        upMemory = bodyFocusMemory,
                        onDownToNav = { focusActiveTab() },
                        /* The 发现 cards live in a list the bar is not part of: after a fast scroll
                           to the bottom the card has no node any more, so Up has to scroll its row
                           back before the remembered requester can take the remote. */
                        upRestore = when {
                            page in fnPages -> {
                                {
                                    pageScope.launch {
                                        if (fnFocusRestorer.value?.invoke() != true && !fnEntry.requestIfAttached()) {
                                            runCatching { focusActiveTab() }
                                        }
                                    }
                                    true
                                }
                            }
                            page == "home" -> {
                                {
                                    val remembered = homeFocusMemory.value
                                    if (remembered != null && runCatching { remembered.requestFocus() }.getOrDefault(false)) {
                                        true
                                    } else if (entryFocus("home")?.requestIfAttached() == true) {
                                        true
                                    } else {
                                        pageScope.launch {
                                            runCatching { homeListState.scrollToItem(0) }
                                            repeat(4) {
                                                withFrameNanos { }
                                                if (entryFocus("home")?.requestIfAttached() == true) return@launch
                                            }
                                            focusActiveTab()
                                        }
                                        true
                                    }
                                }
                            }
                            /* 搜索结果的行随滚动被回收后，迷你条的上键先滚回那一行再交焦，
                               焦点才回得去用户离开的那一条。 */
                            page == "search" && !searchSuggestionsVisible -> {
                                {
                                    val memory = searchFocusMemory.value
                                    if (memory == null) false
                                    else {
                                        searchNavigationScope.coroutineContext.cancelChildren()
                                        searchNavigationScope.launch {
                                            val (requester, index, _) = memory
                                            if (!requester.requestAfterScroll { searchListState.scrollToItem(index) }
                                                && !searchResultsFocus.requestIfAttached()) searchInputFocus.requestIfAttached()
                                        }
                                        true
                                    }
                                }
                            }
                            /* 详情页与榜单把封面/标题也放在同一个列表里：一直 Down 到底，头图会被回收，
                               迷你条的 Up 就没有落点（看着像失焦）。先原地要焦点，要不到再按行号滚回来。 */
                            page == "discover" && (browseItem != null || discoverySession.chartSelection != null) -> {
                                val detailList = if (browseItem != null) browseSongListState else chartSongListState
                                {
                                    val memory = detailFocusMemory.value
                                    if (memory == null) false
                                    else {
                                        pageScope.launch {
                                            val (requester, row) = memory
                                            if (!requester.requestAfterScroll { detailList.scrollToItem(row) }
                                                && !detailHeaderFocus.requestIfAttached()) focusActiveTab()
                                        }
                                        true
                                    }
                                }
                            }
                            page == "discover" -> {
                                {
                                    val memory = discoverFocusMemory.value
                                    if (memory == null) false
                                    else {
                                        pageScope.launch {
                                            val (requester, row) = memory
                                            runCatching { discoverListState.scrollToItem(row) }
                                            repeat(4) { withFrameNanos { } }
                                            if (!runCatching { requester.requestFocus() }.getOrDefault(false)
                                                && !discoverEntryFocus.requestIfAttached()) focusActiveTab()
                                        }
                                        true
                                    }
                                }
                            }
                            page == "library" && libraryActiveFeed != null -> {
                                {
                                    val memory = accountFeedFocusMemory.value
                                    if (memory == null) false
                                    else {
                                        pageScope.launch {
                                            val (requester, row) = memory
                                            if (!requester.requestAfterScroll { accountFeedListState.scrollToItem(row) }
                                                && !accountFeedEntryFocus.requestIfAttached()) focusActiveTab()
                                        }
                                        true
                                    }
                                }
                            }
                            page == "library" && selectedList == "cloud" -> {
                                {
                                    val memory = libraryCloudFocusMemory.value
                                    if (memory == null) false
                                    else {
                                        pageScope.launch {
                                            val (requester, row) = memory
                                            if (!requester.requestAfterScroll { libraryCloudListState.scrollToItem(row) }
                                                && !libraryContentFocus.requestIfAttached()) focusActiveTab()
                                        }
                                        true
                                    }
                                }
                            }
                            page == "plugins" && pluginActiveFeed != null -> {
                                {
                                    val memory = accountFeedFocusMemory.value
                                    if (memory == null) false
                                    else {
                                        pageScope.launch {
                                            val (requester, row) = memory
                                            if (!requester.requestAfterScroll { accountFeedListState.scrollToItem(row) }
                                                && !accountFeedEntryFocus.requestIfAttached()) focusActiveTab()
                                        }
                                        true
                                    }
                                }
                            }
                            else -> null
                        },
                    )
                }
                StatusOverlay({ status }) { page == "search" && busy }
            }
            }
            val playerMotion = motionEnabled
            AnimatedVisibility(
                visible = playerOpen,
                enter = fadeIn(tween(if (playerMotion) 220 else 0, easing = FastOutSlowInEasing)) +
                    scaleIn(tween(if (playerMotion) 240 else 0, easing = FastOutSlowInEasing), initialScale = .965f),
                exit = fadeOut(tween(if (playerMotion) 150 else 0, easing = FastOutSlowInEasing)) +
                    scaleOut(tween(if (playerMotion) 160 else 0, easing = FastOutSlowInEasing), targetScale = .985f),
            ) {
                Box(Modifier.fillMaxSize()) {
                    val song = queue.getOrNull(queueIndex)
                    val playerVisible = playerOpen && !playerScreenOff && activeMv == null
                    /* The whole ladder the current source claims, plus the rungs this song has
                       already refused. Together they let the quality sheet show what exists
                       before the user spends a click finding out it does not. */
                    val ladder = remember(currentPlaybackSong?.key, currentPlaybackPlugin) {
                        val target = currentPlaybackSong ?: song
                        val owner = currentPlaybackPlugin ?: state.plugins.firstOrNull { it.id == target?.pluginId }
                        if (target == null || owner == null || target.pluginId == "local") emptyList()
                        else qualityLadder(owner, target)
                    }
                    /* 息屏渐隐期间与唤醒渐亮期间，播放器留在幕布下方；完全黑掉后才离场，
                       不留隐藏动画。 */
                    if (!playerScreenOff || !screenOffSettled) CompositionLocalProvider(
                        LocalAuraMotion provides (motionEnabled && playerVisible),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            val streamSong = playbackSong() ?: song
                            val otherSources = remember(streamSong, activePlugins) {
                                streamSong?.let { alternateSongSources(it, activePlugins) }.orEmpty()
                            }
                            val externalLyricSources = enabledExternalLyricSources()
                            LaunchedEffect(playerVisible, playbackPhase, streamSong?.key) {
                                if (playerVisible && playbackPhase == PlaybackPhase.Ready) {
                                    refreshAuraBadgeSnapshot(retryUntilOutput = false)
                                }
                            }
                            val saved = if (song?.pluginId == FnMusic.ID) {
                                val mutation by fnRepo.mutationVersion.collectAsState()
                                remember(song, mutation) { fnRepo.isFavorite(song) }
                            } else remember(song?.key, libraryState.favorites) {
                                song != null && libraryState.favorites.any { it.key == song.key }
                            }
                            val playerAudioBadges = remember(streamFacts, auraBadgeRuntime, streamSong?.key, readySpec, playingQuality, quality, durationMs / 1000L) {
                                currentAudioBadges(streamSong)
                            }
                            val displayQueueIndex = remember(queueIndex, ActiveQueue.order, playMode, queue.size) {
                                playbackIndices().indexOf(queueIndex).coerceAtLeast(0)
                            }
                            PrismPlayer(song, visibleLyrics, lyricStatus, { positionMs }, durationMs, playing, playMode,
                                saved, tierFor(song), playingQuality,
                                displayQueueIndex, queue.size, playbackPhase, playbackDetail,
                                streamFormat,
                                audioBadges = playerAudioBadges,
                                streamSeekable = streamSeekable,
                                playbackSource = streamSong,
                                onOtherSources = if (streamSong != null && otherSources.isNotEmpty()) {
                                    { playerSourceChooser = streamSong to otherSources }
                                } else null,
                                hasMv = song != null && song.hasMv && song.pluginId in mvCapableIds,
                                mvResolving = mvResolving,
                                mvError = mvError,
                                mvOpen = activeMv != null,
                                visible = playerVisible,
                                overlayOpen = playerSourceChooser != null || queueOpen || radioMenuOpen || phoneSessions.dialogVisible || pendingSong != null ||
                                    trackMenu != null || subjectMenu != null || collectionMenu != null || updateDialogOpen,
                                readPosition = { trustedPosition() },
                                lyricFontLevel = lyricFontLevel,
                                onLyricFontLevel = { level ->
                                    updatePreference("lyricFontLevel", level)
                                },
                                hideHeading = hideHeading, onHideHeading = { updatePreference("hideHeading", it.toString()) },
                                showLyrics = showPlayerLyrics,
                                onShowLyrics = { show -> updatePreference("playerLyrics", show.toString()) },
                                immersionZoom = immersionZoom,
                                onImmersionZoom = { enabled -> updatePreference("immersionZoom", enabled.toString()) },
                                subLyrics = subLyrics,
                                lyricTranslating = lyricTranslating,
                                onSubLyrics = { show ->
                                    updatePreference("subLyrics", show.toString())
                                    if (show) requestTranslationForCurrentTrack()
                                },
                                lyricSource = lyricSourceOverride.orEmpty(),
                                lyricSourceLabel = lyricSourceLabel,
                                lyricActiveSource = lyricActiveSource,
                                lyricLrclib = LyricSources.LRCLIB in externalLyricSources,
                                lyricKugou = LyricSources.KUGOU in externalLyricSources,
                                lyricNetease = LyricSources.NETEASE in externalLyricSources,
                                onToggleNeteaseLyrics = { enabled ->
                                    updatePreference("lyricNetease", enabled.toString())
                                },
                                lyricProbes = lyricProbes,
                                onProbeLyrics = { probeLyricSources() },
                                onLyricSource = { selectLyricSource(it) },
                                lyricOffsetMs = lyricCalibrationMs,
                                onLyricCalibration = { value ->
                                    lyricCalibrationMs = value
                                    playbackSong()?.let { LyricCalibration.save(this@PrismApp, it.key, value) }
                                },
                                onScreenOff = { playerScreenOff = true; screenOffSettled = false },
                                onBack = { playerMenuRestoreRow = null; playerOpen = false }, onPlay = { togglePlayback() },
                                onPrevious = { step(-1) }, onNext = { step(1) }, onShuffle = {
                                    val modes = PlaybackMode.entries
                                    updatePreference("mode", modes[(modes.indexOf(playMode) + 1) % modes.size].id)
                                    saveResume()
                                },
                                /* The sheet's play-mode row is a stepper: left walks back through
                                   the modes instead of wrapping forward from the other side. */
                                onModeStep = { dir ->
                                    val modes = PlaybackMode.entries
                                    updatePreference("mode", modes[(modes.indexOf(playMode) + dir + modes.size) % modes.size].id)
                                    saveResume()
                                },
                                radioActive = ActiveQueue.radio,
                                radioLoading = radioLoading,
                                personalRadarActive = ActiveQueue.personalRadar?.hasMore == true,
                                onRadioToggle = {
                                    when {
                                        ActiveQueue.radio -> { leaveRadio(); saveResume() }
                                        radioLoading -> { radioJob?.cancel(); radioStatus = "已取消准备" }
                                        else -> startRadio(keepCurrent = true)
                                    }
                                },
                                onRadioMenu = { radioMenuOpen = true },
                                onFavorite = { toggleFavorite(song) },
                                onSeek = { target -> seekPlayback(target) },
                                onSongMenu = { current, focus ->
                                    menuReturnFocus = focus
                                    trackMenu = TrackMenuTarget(current, list = "player", queueIndex = queueIndex)
                                },
                                onArtist = song?.let { s -> { openSubject(s, "artist", playerMenuRow = "artist") } },
                                onAlbum = song?.let { s -> { openSubject(s, "album", playerMenuRow = "album") } },
                                onQueue = { queueOpen = true },
                                onMv = { openMv(song) },
                                /* A tier the plugin left unanswered is dropped, so the pill only cycles
                                   through streams this song can actually play. */
                                tiers = availableTiers.filterNot { it in unsupportedTiers[playbackSong()?.key].orEmpty() },
                                ladder = ladder,
                                /* 本地文件没有可切换的音质，pluginId 是 "local"。行要置灰，而不是
                                   摆一排按了没反应的箭头。 */
                                qualityEnabled = (playbackSong() ?: song)?.pluginId?.let { it != "local" && it != FnMusic.ID } ?: false,
                                qualitySwitching = qualitySwitching,
                                qualityNotice = qualityNotice,
                                onSelectQuality = { tier -> switchQuality(tier) },
                                menuStartRow = playerMenuRestoreRow,
                                onMenuStartConsumed = { playerMenuRestoreRow = null },
                                oledPixelShift = oledPixelShift,
                                playerIdleMinutes = if (playerIdleEnabled) playerIdleMinutes else 0,
                                playerIdleAction = playerIdleAction,
                                sleepTimerLabel = sleepTimerLabel,
                                onSleepTimerStep = { dir -> stepSleepTimer(dir) })
                        }
                    }
                    /* 幕布：渐隐时盖住正在淡出的播放器；唤醒时播放器先回到幕布下，再渐亮出来。
                       幕布是屏幕自身状态的一部分，减少动效时直接到位。 */
                    val curtain = remember { Animatable(0f) }
                    LaunchedEffect(playerScreenOff, screenOffSettled, motionEnabled) {
                        when {
                            playerScreenOff && !screenOffSettled -> {
                                if (motionEnabled) curtain.animateTo(1f, tween(780, easing = FastOutSlowInEasing)) else curtain.snapTo(1f)
                                screenOffSettled = true
                            }
                            !playerScreenOff && curtain.value > 0f -> {
                                // Let the re-mounted player compose behind black before lifting the curtain.
                                repeat(2) { withFrameNanos { } }
                                if (motionEnabled) curtain.animateTo(0f, tween(380, easing = FastOutSlowInEasing)) else curtain.snapTo(0f)
                            }
                        }
                    }
                    /* 黑色只由幕布一层来画：息屏层透明、盖在幕布之上接焦点/点击并显示
                       提示。唤醒时保留组件到幕布退场，让暖光与提示随幕布一同柔和消退。 */
                    if (curtain.value > 0f) Box(
                        Modifier.fillMaxSize()
                            .alpha(curtain.value)
                            .background(Color.Black)
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent().changes.forEach { it.consume() }
                                    }
                                }
                            },
                    )
                    if (playerScreenOff || curtain.value > 0f) PrismScreenOff(
                        active = playerScreenOff,
                        keepAwake = playerScreenOff && playing && playbackState in setOf(Player.STATE_READY, Player.STATE_BUFFERING),
                        motion = motionEnabled,
                        settled = screenOffSettled,
                        onWake = { playerScreenOff = false },
                    )
                }
            }
            }
            activeMv?.let { source ->
                val mvSong = activeMvSong ?: queue.getOrNull(queueIndex)
                val queueMvs = remember(queue, queueIndex, playMode, mvCapableIds) {
                    playbackIndices().mapNotNull { queue.getOrNull(it) }.filter { it.hasMv && it.pluginId in mvCapableIds }
                }
                val mvPos = mvSong?.let { s -> queueMvs.indexOfFirst { it.key == s.key } } ?: -1
                val prevMvSong = if (mvPos > 0) queueMvs[mvPos - 1] else null
                val nextMvSong = if (mvPos >= 0 && mvPos < queueMvs.lastIndex) queueMvs[mvPos + 1] else null
                val sameAsQueueTrack = mvSong?.key == queue.getOrNull(queueIndex)?.key
                val mvLyrics = if (sameAsQueueTrack) visibleLyrics else emptyList()
                MvPlayer(
                    source = source,
                    title = mvSong?.title.orEmpty(),
                    artist = mvSong?.artist.orEmpty(),
                    progressKey = mvSong?.key.orEmpty(),
                    songPositionMs = if (sameAsQueueTrack) trustedPosition() else 0L,
                    songDurationMs = if (sameAsQueueTrack) durationMs else 0L,
                    lyrics = mvLyrics,
                    subLyrics = subLyrics,
                    lyricOffsetMs = lyricCalibrationMs,
                    qualitySwitching = mvQualitySwitching,
                    onSelectQuality = mvSong?.let { target -> { q -> openMv(target, qualityOverride = q) } },
                    onPrevMv = prevMvSong?.let { target -> { openMv(target) } },
                    onNextMv = nextMvSong?.let { target -> { openMv(target) } },
                    externalNotice = mvSwitchNotice,
                    onRemoteSession = { session -> mvRemote = session },
                    onClose = ::closeMv,
                )
            }
            if (radioMenuOpen) {
                fun closeRadioMenu() {
                    radioMenuOpen = false
                    if (shouldAutoFocus()) {
                        pageScope.launch {
                            withFrameNanos { }
                            if (!playerOpen && shouldAutoFocus()) {
                                if (page == "home") radioCardFocus.requestIfAttached() else discoverEntryFocus.requestIfAttached()
                            }
                        }
                    }
                }
                val isFnRoamContext = page in fnPages || queue.getOrNull(queueIndex)?.pluginId == FnMusic.ID
                PrismActionMenu(if (isFnRoamContext) "飞牛漫游" else "极光电台",
                    if (radioStatus.contains("暂") || radioStatus.contains("失败")) radioStatus
                    else if (isFnRoamContext) {
                        if (playerOpen) "保留当前歌曲，从飞牛曲库继续无限漫游" else "随机探索飞牛曲库，播至队尾自动续播"
                    } else if (playerOpen) "保留当前歌曲和进度，为接下来的队列穿插新发现"
                    else "从收藏与常听出发，穿插榜单和推荐歌单中的曲目",
                    onDismiss = { closeRadioMenu() }, actions = buildList {
                        add(PrismMenuAction(
                            if (ActiveQueue.radio) {
                                if (isFnRoamContext) "换一批漫游歌曲" else "更换接下来的歌曲"
                            } else {
                                if (isFnRoamContext) "开启飞牛漫游" else "开启电台"
                            },
                            "radio",
                        ) {
                            closeRadioMenu(); startRadio(restart = true, keepCurrent = playerOpen || ActiveQueue.radio)
                        })
                        if (ActiveQueue.radio) add(PrismMenuAction(
                            if (isFnRoamContext) "退出飞牛漫游" else "退出极光电台",
                            "close",
                            description = "保留当前队列",
                        ) {
                            leaveRadio(); saveResume(); closeRadioMenu()
                        })
                    })
            }
            if (updateDialogOpen) AppUpdateDialog(updateState, appUpdates.releasePage,
                onCheck = { checkAppUpdates() }, onDownload = { downloadAppUpdate() },
                onInstall = { if (updateJob?.isActive != true) updateJob = lifecycleScope.launch { appUpdates.install(this@PrismApp) } },
                onCancel = { cancelAppUpdate() }, onSkip = {
                    appUpdates.skip()
                    updateDialogOpen = false
                },
                onDismiss = { updateDialogOpen = false },
                onOpenProxy = {
                    updateDialogOpen = false
                    githubProxyOrigin = bodyFocusMemory.value
                    githubProxyDialogOpen = true
                })
            if (githubProxyDialogOpen) GitHubProxyDialog(
                currentProxy = GitHubProxy.safeEditableValue(updateState.githubProxy),
                onSave = { raw ->
                    runCatching {
                        val saved = appUpdates.setGithubProxy(raw)
                        status = if (saved.isBlank()) "已恢复直连 GitHub" else "已保存 GitHub 代理"
                        null
                    }.getOrElse { it.message ?: "代理地址无效" }
                },
                onPhoneFill = { draft, onReturn ->
                    phoneSessions.openForm(
                        listOf("proxy" to "GitHub 代理地址"),
                        mapOf("proxy" to draft),
                        title = "填写 GitHub 代理地址",
                        message = "支持 http://IP:端口、socks5://IP:端口 或 https://反代域名/，留空恢复直连。",
                        onReturn = onReturn,
                    ) { values ->
                        runCatching {
                            val saved = appUpdates.setGithubProxy(values["proxy"].orEmpty())
                            status = if (saved.isBlank()) "已恢复直连 GitHub" else "已保存 GitHub 代理"
                            githubProxyDialogOpen = false
                        }.onFailure {
                            status = it.message ?: "代理地址无效"
                        }
                    }
                },
                onDismiss = { githubProxyDialogOpen = false },
                onTest = { raw -> GitHubProxy.testConnectivity(raw) },
            )
            var subjectHint by remember(resolvingSubject) { mutableStateOf(false) }
            LaunchedEffect(resolvingSubject) {
                if (resolvingSubject.isNotEmpty()) { delay(400); subjectHint = true }
            }
            if (subjectHint) Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopEnd) {
                Text(resolvingSubject, Modifier.background(c.panel, RoundedCornerShape(10.dp)).padding(12.dp),
                    color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (queueOpen) {
                val order = playbackIndices()
                val radarSession = ActiveQueue.personalRadar
                val radarEndless = radarSession?.hasMore == true
                val following = when {
                    queue.isEmpty() -> null
                    ActiveQueue.radio || playMode == PlaybackMode.SEQUENTIAL -> queue.getOrNull(queueIndex + 1)
                    playMode == PlaybackMode.REPEAT_ONE -> queue.getOrNull(queueIndex)
                    radarEndless && playMode == PlaybackMode.SHUFFLE && order.indexOf(queueIndex) >= order.lastIndex -> null
                    else -> queue[nextIndex(1)]
                }
                val fnMutation by fnRepo.mutationVersion.collectAsState()
                val queueFavorites = remember(libraryState.favorites, queue, fnMutation) {
                    val base = libraryState.favorites.filterNot { it.pluginId == FnMusic.ID }.toMutableList()
                    val fnFavs = queue.filter { it.pluginId == FnMusic.ID && fnRepo.isFavorite(it) }
                    base + fnFavs.distinctBy { it.key }
                }
                QueueDialog(queue, order, queueIndex, following, ActiveQueue.radio,
                    queueFavorites, queuePlaybackFocus, queueRootFocus, ::detailFocus, motionEnabled,
                    mvCapableIds = mvCapableIds,
                    partyRequesters = partyRequesters,
                    personalRadarActive = radarEndless,
                    personalRadarSource = radarSession?.sourceName.orEmpty(),
                    personalRadarLoading = personalRadarLoading,
                    onClose = { queueOpen = false },
                    onSongMenu = { song, targetIndex, focus ->
                        menuReturnFocus = focus
                        trackMenu = TrackMenuTarget(
                            song,
                            list = "queue",
                            originFocus = "queue:${song.key}:$targetIndex",
                            queueIndex = targetIndex,
                        )
                    },
                    onPlay = { playAt(it, openPlayer = false) })
            }
            val alternateFavoriteKeys = if (playerSourceChooser != null || trackMenu != null) {
                remember(libraryState.favorites) { libraryState.favorites.map { it.key }.toSet() }
            } else emptySet()
            playerSourceChooser?.let { (chooserSong, sources) ->
                OtherSourcesDialog(chooserSong, sources, plugins, alternateFavoriteKeys, onDismiss = { playerSourceChooser = null },
                    onPlay = { candidate ->
                        playerSourceChooser = null
                        val currentOriginal = queue.getOrNull(queueIndex)
                        if (currentOriginal != null && (playbackSong()?.key == chooserSong.key || currentOriginal.key == chooserSong.key)) {
                            playAlternateSource(
                                original = currentOriginal,
                                candidateSong = candidate.song,
                                matchesRecording = candidate.matchesRecording,
                                targetQueueIndex = queueIndex,
                                preservePauseState = true,
                            )
                        } else status = "当前曲目已切换，请重新打开其他音源"
                    })
            }
            trackMenu?.let { target ->
                var choosingSource by remember(target) { mutableStateOf(false) }
                val available = remember(target, activePlugins) { alternateSongSources(target.song, activePlugins) }
                if (choosingSource) {
                    // Reuse the parent menu's focus restoration when the chooser closes.
                    val sources = remember(target) { available }
                    OtherSourcesDialog(target.song, sources, plugins, alternateFavoriteKeys, onDismiss = { trackMenu = null },
                        onPlay = { candidate ->
                            trackMenu = null
                            queueOpen = false
                            playAlternateSource(
                                original = target.song,
                                candidateSong = candidate.song,
                                matchesRecording = candidate.matchesRecording,
                                targetQueueIndex = target.queueIndex ?: -1,
                                preservePauseState = target.list == "player",
                            )
                        })
                } else TrackActionsMenu(target, libraryState, activePlugins,
                    openOtherSources = if (available.isEmpty()) null else ({ choosingSource = true }),
                    openMv = { song ->
                        trackMenu = null
                        queueOpen = false
                        openMv(song)
                    },
                    openSubject = { song, kind, origin -> openSubject(song, kind, origin) },
                    find = { term, type ->
                        trackMenu = null
                        queueOpen = false
                        playerOpen = false
                        searchViewModel.editDraft(term)
                        searchType = type
                        page = "search"
                        if (term.isNotBlank() && (!busy || searchSession.isRunning)) search(term, navigating = true)
                    },
                    onDismiss = { trackMenu = null })
            }
            subjectMenu?.let { subject ->
                SubjectActionsMenu(subject, libraryState, activePlugins,
                    readOrigin = { detailCardFocus.entries.firstOrNull { it.value === menuReturnFocus }?.key },
                    onDismiss = { subjectMenu = null })
            }
            collectionMenu?.let { CollectionActionsMenu(it, onDismiss = { collectionMenu = null }) }
            if (libraryListMenu) {
                val menuSongs: List<Song> = when {
                    selectedList == "recent" -> libraryState.recent
                    selectedList == "favorites" -> libraryState.favorites
                    selectedList.startsWith("playlist:") -> selectedPlaylist?.songs.orEmpty()
                    else -> emptyList()
                }
                val menuManageable = when {
                    selectedList in setOf("artists", "albums") -> libraryState.subjects.any { it.kind == if (selectedList == "artists") "artist" else "album" }
                    showingPlaylists -> libraryState.playlists.isNotEmpty()
                    else -> menuSongs.isNotEmpty()
                }
                val menuTitle = when {
                    selectedList == "recent" -> "最近播放"
                    selectedList == "artists" -> "收藏的歌手"
                    selectedList == "albums" -> "收藏的专辑"
                    selectedPlaylist != null -> selectedPlaylist?.name.orEmpty()
                    showingPlaylists -> "我的歌单"
                    else -> "收藏的歌曲"
                }
                PrismActionMenu(menuTitle, onDismiss = { libraryListMenu = false }, actions = buildList {
                        if (menuSongs.isNotEmpty()) {
                            add(PrismMenuAction("播放全部", "play") { libraryListMenu = false; playCollection(menuSongs) })
                            add(PrismMenuAction("随机播放", "shuffle") { libraryListMenu = false; playCollection(menuSongs, shuffle = true) })
                        }
                        if (showingPlaylists) {
                            add(PrismMenuAction("导入歌单", "import", navigates = true, keepOpen = true) {
                                importOrigin = menuReturnFocus?.let { page to it }
                                importDialog = true
                            })
                        }
                        if (menuManageable) {
                            add(PrismMenuAction("批量管理", "list", navigates = true, section = PrismMenuSection.MANAGEMENT) { libraryListMenu = false; enterLibraryManage() })
                        }
                    })
            }
            if (confirmBatchOpen) {
                val showingSubjects = selectedList in setOf("artists", "albums")
                val batchVerb = when {
                    selectedList == "recent" -> "删除记录"
                    showingSubjects -> "移除收藏"
                    showingPlaylists -> "删除歌单"
                    selectedPlaylist != null -> "移出歌单"
                    else -> "取消收藏"
                }
                val batchUnit = when {
                    selectedList == "recent" -> "条"
                    showingSubjects || showingPlaylists -> "个"
                    else -> "首"
                }
                val batchNote = when {
                    selectedList == "recent" -> "删除后无法恢复"
                    showingSubjects -> "移除后可以重新收藏"
                    showingPlaylists -> "歌单和其中的歌曲会一起删除"
                    selectedPlaylist != null -> "歌曲只会移出歌单，不会删除"
                    else -> "歌曲将从收藏列表移除"
                }
                val cancelFocus = remember { FocusRequester() }
                /* The remote lands on 取消: the destructive verb must be reached on purpose. */
                PrismDialog(onDismissRequest = { if (!batchRunning) confirmBatchOpen = false }) {
                    ApplyPrismDialogWindow()
                    val reveal = rememberPrismDialogReveal()
                    val shape = RoundedCornerShape(20.dp)
                    LaunchedEffect(Unit) {
                        if (shouldAutoFocus()) {
                            repeat(2) { withFrameNanos { } }
                            if (shouldAutoFocus()) cancelFocus.requestFocus()
                        }
                    }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(Modifier.padding(horizontal = 16.dp).widthIn(max = 520.dp).fillMaxWidth()
                            .prismDialogMotion(reveal)
                            .prismOpticalSurface(shape, c, isDialog = true)
                            .padding(horizontal = 30.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(batchVerb, color = c.foreground, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                            Text("已选 ${libraryViewModel.state.collectAsState().value.selected.size} $batchUnit，$batchNote", color = c.muted, fontSize = 13.sp)
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                                PrismAction("取消", { if (!batchRunning) confirmBatchOpen = false }, Modifier.focusRequester(cancelFocus))
                                PrismAction(if (batchRunning) "处理中…" else "确认", { runLibraryBatch() }, primary = true, destructive = true, enabled = !batchRunning)
                            }
                        }
                    }
                }
            }
            var batchWasOpen by remember { mutableStateOf(false) }
            LaunchedEffect(confirmBatchOpen) {
                if (confirmBatchOpen) batchWasOpen = true
                else if (batchWasOpen) {
                    withFrameNanos { }
                    if (shouldAutoFocus()) {
                        if (!libraryBatchConfirmFocus.requestIfAttached() && !libraryHeaderFocus.requestIfAttached()) {
                            if (!libraryContentFocus.requestIfAttached()) libraryEmptyFocus.requestIfAttached()
                        }
                    }
                    batchWasOpen = false
                }
            }
            if (importDialog) PlaylistImportDialog(importDraft,
                onDismiss = { importDialog = false }, onReopen = { importDialog = true },
                onStarted = { libraryListMenu = false },
                onError = { status = it })
            pluginReplacements.firstOrNull()?.let { replacement ->
                key(replacement.incoming.id) {
                    val primaryFocus = remember { FocusRequester() }
                    val closeFocus = remember { FocusRequester() }
                    val newVersion = replacement.incoming.metadata.optString("version").ifBlank { "未知版本" }
                    val incomingAuthor = replacement.incoming.metadata.optString("author").trim()
                    val incomingSubtitle = listOfNotNull(
                        "待导入版本：v${newVersion.removePrefix("v")}",
                        incomingAuthor.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    val replaceable = replacement.candidates.filter { replacement.replacementBlocker(it) == null }
                    val singleReplaceTarget = replaceable.singleOrNull()?.takeIf { replacement.candidates.size == 1 }
                    val allSubscriptionBlocked = replaceable.isEmpty() && replacement.candidates.all { it.subscriptionManaged }
                    val cancelAction = { if (!busy) resolvePluginReplacement(replacement.incoming.id, "cancel") }
                    PrismContentDialog(
                        title = "已有同名音源「${replacement.incoming.displayName}」",
                        subtitle = incomingSubtitle,
                        onDismiss = cancelAction,
                        initialFocus = primaryFocus,
                        width = 540.dp,
                        closeFocus = closeFocus,
                    ) {
                        Text(
                            when {
                                replaceable.isEmpty() && allSubscriptionBlocked ->
                                    "电视上已在订阅分组中安装了同名音源（订阅音源随原订阅更新，不支持直接覆盖）。如需同时使用当前导入的版本，可选择「并存安装」，两份音源的配置互不影响。"
                                replaceable.isEmpty() ->
                                    "当前已安装的同名音源无法直接覆盖。如需同时使用当前导入的版本，可选择「并存安装」，两份音源的配置互不影响。"
                                singleReplaceTarget != null ->
                                    "选择「覆盖更新」可升级音源并保留原有的登录状态与配置；选择「并存安装」则会额外新增一份独立音源。"
                                else ->
                                    "可选择要覆盖的已有音源（保留其登录状态与配置），或在底部选择「并存安装」新增一份独立音源："
                            },
                            color = c.muted,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                        )
                        Column(
                            Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            replacement.candidates.forEachIndexed { index, candidate ->
                                val oldVer = candidate.metadata.optString("version").ifBlank { "未知版本" }.removePrefix("v")
                                val oldAuthor = candidate.metadata.optString("author").trim()
                                val groupName = if (candidate.subscriptionManaged) {
                                    plugins.subscriptionLabel(candidate.origin).ifBlank { "订阅分组" }
                                } else "单独安装"
                                val metaLine = listOfNotNull("v$oldVer", oldAuthor.takeIf { it.isNotBlank() }, groupName).joinToString(" · ")
                                val blocker = replacement.replacementBlocker(candidate)
                                if (blocker != null || singleReplaceTarget != null) {
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(c.background.copy(alpha = .55f))
                                            .border(1.dp, c.line, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        PlatformIcon(candidate.platform, Modifier.size(24.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                "当前已安装：${candidate.displayName}",
                                                color = c.foreground,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                if (blocker != null) "$metaLine · $blocker" else metaLine,
                                                color = c.muted,
                                                fontSize = 12.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (singleReplaceTarget != null) {
                                            Text(
                                                "→ v${newVersion.removePrefix("v")}",
                                                color = c.accent,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                } else {
                                    val isFirstReplaceable = candidate.id == replaceable.first().id
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .keepFocusVisible()
                                            .then(if (isFirstReplaceable) Modifier.focusRequester(primaryFocus) else Modifier)
                                            .auraFocus(RoundedCornerShape(14.dp), 1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(c.background.copy(alpha = .55f))
                                            .border(1.dp, c.line, RoundedCornerShape(14.dp))
                                            .tvClickable({
                                                if (!busy) resolvePluginReplacement(replacement.incoming.id, "replace", candidate.id)
                                            })
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        PlatformIcon(candidate.platform, Modifier.size(24.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                "覆盖「${candidate.displayName}」",
                                                color = c.foreground,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                "$metaLine · 保留原配置与登录",
                                                color = c.muted,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text("覆盖更新", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PrismAction(
                                "取消",
                                cancelAction,
                                Modifier.widthIn(min = 96.dp),
                                enabled = !busy,
                            )
                            PrismAction(
                                if (busy && singleReplaceTarget == null) "处理中…" else "并存安装",
                                { if (!busy) resolvePluginReplacement(replacement.incoming.id, "new") },
                                Modifier.widthIn(min = 116.dp)
                                    .then(if (replaceable.isEmpty()) Modifier.focusRequester(primaryFocus) else Modifier),
                                primary = replaceable.isEmpty(),
                                enabled = !busy,
                            )
                            if (singleReplaceTarget != null) {
                                PrismAction(
                                    if (busy) "更新中…" else "覆盖更新",
                                    { if (!busy) resolvePluginReplacement(replacement.incoming.id, "replace", singleReplaceTarget.id) },
                                    Modifier.widthIn(min = 120.dp).focusRequester(primaryFocus),
                                    primary = true,
                                    enabled = !busy,
                                )
                            }
                        }
                    }
                }
            }
            PartyRequestOverlay({ partyRequestNotice }) { playerScreenOff }
            if (phoneSessions.dialogVisible) phoneSessions.activeSession?.let { input ->
                PhoneConnectionDialog(
                    url = input.url,
                    phoneRemoteMode = phoneSessions.remoteMode,
                    phoneRemoteEntry = phoneSessions.remoteEntry,
                    phoneFormTitle = phoneSessions.formTitle,
                    partyMode = partyMode,
                    onTogglePartyMode = { updatePreference("partyMode", (!partyMode).toString()) },
                    connectedCount = phoneSessions.remoteConnectedCount,
                    pulseToken = phoneSessions.remotePulseToken,
                    autoDismissOnConnect = phoneSessions.remoteAutoDismissArmed,
                    formOpened = phoneSessions.formOpened,
                    formSubmitted = phoneSessions.formSubmitted,
                    onDismiss = { if (phoneSessions.remoteMode) phoneSessions.hideRemoteDialog() else phoneSessions.dismissActive() },
                    onEndRemote = phoneSessions::dismissActive,
                )
            }
        }
    }
