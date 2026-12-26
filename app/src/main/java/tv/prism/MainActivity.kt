package tv.prism


import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clipToBounds
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import org.json.JSONArray
import org.json.JSONObject
import tv.prism.library.Song
import tv.prism.playback.SourceRecovery
import tv.prism.playback.HEAD_START_MS
import tv.prism.playback.PinnedSources
import tv.prism.playback.RaceOutcome
import tv.prism.playback.RaceResult
import tv.prism.playback.headStartRace
import tv.prism.playback.sameRecording
import tv.prism.playback.PlaybackOrder
import tv.prism.playback.ActiveQueue
import tv.prism.playback.PlayingSource
import tv.prism.updates.AppUpdates
import tv.prism.sources.Plugins
import tv.prism.library.MusicLibrary
import tv.prism.playback.ResumeStore
import tv.prism.ui.SearchViewModel
import tv.prism.ui.LibraryViewModel
import tv.prism.ui.PluginViewModel
import tv.prism.ui.SettingsViewModel
import tv.prism.playback.MvRemoteSession
import tv.prism.playback.VideoSource
import tv.prism.library.SavedSubject
import tv.prism.catalog.SearchSession
import tv.prism.catalog.SearchUpdate
import tv.prism.catalog.SearchSuggestion
import tv.prism.playback.PlaybackMode
import tv.prism.lyrics.LyricLine
import tv.prism.lyrics.LyricStatus
import tv.prism.remote.PhoneSessions
import tv.prism.remote.ContentTask
import tv.prism.sources.PluginReplacement
import tv.prism.catalog.Discovery
import tv.prism.catalog.DiscoverySession
import tv.prism.catalog.availableSearchTypes
import tv.prism.catalog.mergeBrowseDetailMetadata
import tv.prism.playback.ACTION_OPEN_PLAYER
import tv.prism.playback.EXTRA_OPEN_PLAYER
import tv.prism.playback.audioMediaItem
import tv.prism.playback.songMediaMetadata
import tv.prism.playback.AudioStreamFacts
import tv.prism.playback.AuraBadgeRuntime
import tv.prism.playback.PlayerAudioBadges
import tv.prism.playback.PlaybackStallWatchdog
import tv.prism.playback.QmcDecryptionException
import tv.prism.playback.StallAction
import tv.prism.playback.audioStreamLabel
import tv.prism.playback.buildPlayerAudioBadges
import tv.prism.playback.extractAudioStreamFacts
import tv.prism.playback.formatMergedStreamLabel
import tv.prism.audio.signal.AuraCommands
import tv.prism.ui.aura.audioCommand
import tv.prism.sources.AppPlugins
import tv.prism.sources.SourcePlatforms
import tv.prism.sources.PluginWorkers
import tv.prism.ui.DeviceProfile
import tv.prism.ui.LocalDeviceProfile
import tv.prism.ui.LocalPrismDensity
import tv.prism.ui.PrismApp
import tv.prism.ui.resolveDeviceProfile
import tv.prism.ui.resolveEffectiveDensity
import tv.prism.ui.isConstrainedRamDevice
import tv.prism.ui.isUhdWindow
import tv.prism.ui.widgets.LocalPrismColors
import tv.prism.ui.widgets.prismColors
import tv.prism.ui.widgets.PrismBackground
import tv.prism.ui.widgets.AuraBrand
import tv.prism.lyrics.LyricCalibration
import tv.prism.playback.PlaybackService
import tv.prism.catalog.SearchResultsPage
import tv.prism.sources.Plugin
import tv.prism.sources.accountFeedSessionRevision
import tv.prism.sources.fetchPersonalRadarBatch
import tv.prism.sources.requestRevision
import tv.prism.playback.PersonalRadarSession
import tv.prism.catalog.isAlbumShaped
import tv.prism.ui.widgets.FocusAnchor
import tv.prism.ui.widgets.PrismShelfHeader
import tv.prism.ui.widgets.PrismAction
import tv.prism.ui.widgets.focusAnchor
import tv.prism.ui.widgets.RecommendationSkeleton
import tv.prism.ui.widgets.PrismSheetCard
import tv.prism.playback.qualityAttempts
import tv.prism.playback.qualityOptions
import tv.prism.playback.UnsupportedAudioEncryptionException
import tv.prism.playback.audioQualityLabel
import tv.prism.playback.likelyPreviewClip
import tv.prism.playback.recoveryDurationAccepted
import tv.prism.lyrics.Lyrics
import tv.prism.lyrics.LyricPayload
import tv.prism.lyrics.LyricProbe
import tv.prism.lyrics.LyricProbeState
import tv.prism.lyrics.LyricLookup
import tv.prism.lyrics.LyricSourcePrefs
import tv.prism.lyrics.LyricSources
import tv.prism.lyrics.withoutOpeningHeading
import tv.prism.sources.MusicPlatform
import tv.prism.sources.SyncResult
import tv.prism.playback.PlaybackPhase
import tv.prism.playback.playbackAttemptCommand
import tv.prism.playback.playbackQueueStateCommand
import tv.prism.playback.playbackSessionStepCommand
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import kotlinx.coroutines.flow.distinctUntilChanged
import tv.prism.playback.PlaybackResume
import tv.prism.ui.playback.lyricFontLevels
import tv.prism.remote.PhoneRemoteSnapshot
import tv.prism.library.LibraryBackup
import tv.prism.ui.widgets.requestIfAttached
import tv.prism.ui.playback.PrismLoadingSkeleton

internal class PlaybackRecovery(
    val sources: SourceRecovery,
    val autoplay: Boolean = true,
    val pinOnReady: Boolean = true,
    val onFailure: () -> Unit,
) {
    var ready: CompletableDeferred<Long>? = null
    var mediaId = ""
    var position = 0L
}

internal class QualitySwitch(val songKey: String, var position: Long) {
    var mediaId = ""
    var ready: CompletableDeferred<Long>? = null
    var replaced = false
}

internal const val DISCOVERY_FRESH_MS = 15 * 60_000L
internal data class CardFocusRow(val cards: List<FocusRequester>, val horizontal: LazyListState? = null)
internal data class CollectionMenuTarget(val title: String, val songs: List<Song>, val playlistId: String? = null)
internal data class TrackMenuTarget(
    val song: Song,
    val list: String? = null,
    val originFocus: String = "",
    val queueIndex: Int? = null,
)
internal data class PartyRequestNotice(val token: Int, val title: String, val artist: String, val guest: String, val next: Boolean)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MainActivity : ComponentActivity() {
    internal lateinit var appUpdates: AppUpdates
    internal var repeatedDirection by mutableIntStateOf(KeyEvent.KEYCODE_UNKNOWN)
    internal var lastDirectionRepeatAt = 0L
    internal var firstFrameDrawn by mutableStateOf(false)
    internal var updateDialogOpen by mutableStateOf(false)
    internal var updateJob: Job? = null

    internal fun checkAppUpdates() {
        updateDialogOpen = true
        if (updateJob?.isActive == true) return
        updateJob = lifecycleScope.launch { appUpdates.check(force = true) }
    }
    internal fun cancelAppUpdate() {
        updateJob?.cancel(); appUpdates.cancelNetwork()
    }
    internal fun downloadAppUpdate() {
        if (updateJob?.isActive == true) return
        updateJob = lifecycleScope.launch { appUpdates.download() }
    }

    internal lateinit var plugins: Plugins
    internal val discoverySession by lazy { DiscoverySession(this, lifecycleScope) { plugins.client } }
    internal lateinit var library: MusicLibrary
    internal lateinit var resumeStore: ResumeStore
    internal lateinit var pinnedSources: PinnedSources
    internal var lyricHeadStartMs = HEAD_START_MS
    /* Position to restore once the controller connects; -1 means nothing is waiting. */
    internal var resumePending = -1L
    internal var exitingAfterResumeSave = false
    internal var connection: ListenableFuture<MediaController>? = null
    internal var controller by mutableStateOf<MediaController?>(null)
    internal var status by mutableStateOf("正在连接播放器…")
    internal var playbackPhase: PlaybackPhase
        get() = ActiveQueue.phase
        set(value) { ActiveQueue.phase = value }
    internal var playbackDetail: String
        get() = ActiveQueue.failureDetail
        set(value) { ActiveQueue.failureDetail = value }

    /* 持焦节点被换掉后按键会整页落空；记一次，由界面按当前页面补落焦。 */
    internal var focusRecovery by mutableStateOf(0)
    /* 被吞掉的那次按键，落焦后重放一次。 */
    internal var replayKey by mutableStateOf<KeyEvent?>(null)
    internal var replaying = false
    /* A BACK swallowed by lost focus: the down event is forwarded to the dispatcher so the
       press still navigates, and its matching up event is absorbed. */
    private var swallowedBackDown = -1L
    internal val replayableKeys = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_SELECT,
    )

    internal fun reportPlayback(message: String) {
        status = message
    }
    internal var page by mutableStateOf("fnmusic")
    internal val searchViewModel by viewModels<SearchViewModel>()
    internal val libraryViewModel by viewModels<LibraryViewModel>()
    internal val pluginViewModel by viewModels<PluginViewModel>()
    internal val settingsViewModel by viewModels<SettingsViewModel>()
    internal var playerOpen by mutableStateOf(false)
    internal var activeMv by mutableStateOf<VideoSource?>(null)
    internal var activeMvSong by mutableStateOf<Song?>(null)
    internal var mvRemote by mutableStateOf<MvRemoteSession?>(null)
    internal var playerScreenOff by mutableStateOf(false)
    // Retain the player during the fade; remove it once the black curtain is opaque.
    internal var screenOffSettled by mutableStateOf(true)
    internal var appReady by mutableStateOf(false)
    private var pendingOpenPlayer = false
    internal val wakeKeys = mutableSetOf<Int>()
    internal var selectedPlugin by mutableStateOf("")
    internal var searchSources: Set<String>
        get() = searchViewModel.state.value.sources
        set(value) { searchViewModel.setSources(value) }
    internal var recommendationPluginId by mutableStateOf("")
    internal var chartPluginId by mutableStateOf("")
    internal var radioLoading by mutableStateOf(false)
    internal var radioStatus by mutableStateOf("")
    internal var radioJob: Job? = null
    internal var radioAdvanceJob: Job? = null
    internal var radioRetryAt = 0L
    private var personalRadarJob: Job? = null
    private var personalRadarAdvanceJob: Job? = null
    private var personalRadarRetryAt = 0L
    internal var personalRadarLoading by mutableStateOf(false)
    internal var radioMenuOpen by mutableStateOf(false)
    internal val radioSheets = mutableListOf<String>()
    internal val results get() = searchViewModel.state.value.songs
    internal var searchType: String
        get() = searchViewModel.state.value.type
        set(value) { searchViewModel.setType(value) }
    internal val entities get() = searchViewModel.state.value.entities
    internal var searchTerm: String
        get() = searchViewModel.state.value.term
        set(value) { searchViewModel.setTerm(value) }
    internal var recentArtists by mutableStateOf<List<SavedSubject>>(emptyList())
    internal var searchHistory by mutableStateOf<Map<String, List<String>>>(emptyMap())
    /* Initialized in onCreate (or pre-injected before onCreate by tests for isolated storage).
       Never read this during Activity construction / field initializers. */
    internal lateinit var searchPreferences: SharedPreferences
    internal val hasMore get() = searchViewModel.state.value.hasMore
    internal val searchSession by lazy {
        SearchSession(lifecycleScope, plugins.client, searchPreferences) { update ->
            when (update) {
                is SearchUpdate.Page -> searchViewModel.setPage(update.value)
                is SearchUpdate.Term -> searchTerm = update.value
                is SearchUpdate.Notice -> status = update.value
                is SearchUpdate.Running -> busy = update.value
                SearchUpdate.Unavailable -> focusSearchResults = false
            }
        }
    }
    internal val hotSearchCache = linkedMapOf<String, Pair<Long, List<SearchSuggestion>>>()
    internal var focusSearchResults by mutableStateOf(false)
    internal var browseTitle by mutableStateOf("")
    internal var browseReturnPage by mutableStateOf("home")
    internal var playerMenuRestoreRow by mutableStateOf<String?>(null)
    internal var browseKind by mutableStateOf("")
    internal var browseItem by mutableStateOf<JSONObject?>(null)
    internal var browsePluginId by mutableStateOf("")
    internal var browseSongs by mutableStateOf<List<Song>>(emptyList())
    internal var browsePage by mutableIntStateOf(1)
    internal var browseMore by mutableStateOf(false)
    internal var browseStatus by mutableStateOf("")
    internal var browseLoading by mutableStateOf(false)
    internal var browseJob: Job? = null
    internal var browseGeneration by mutableIntStateOf(0)
    /* An artist page carries its albums above the songs. The info object is a Prism-only extra
       from our own plugins (bio, photo, publish date); standard plugins simply omit it. */
    internal var browseAlbums by mutableStateOf<List<JSONObject>>(emptyList())
    internal var browseAlbumStatus by mutableStateOf("")
    internal var browseAlbumLoading by mutableStateOf(false)
    internal var browseAlbumJob: Job? = null
    internal var browseInfo by mutableStateOf<JSONObject?>(null)
    /* Detail pages stack: an album opened from an artist returns there, and a detail opened
       from the player returns to the player. */
    internal val browseStack = ArrayDeque<BrowseReturn>()
    /* The card that opened a detail, so Back can put the remote back on it instead of
       dropping focus on the first row. */
    internal var pendingReturnFocus by mutableStateOf("")
    internal var queueOpen by mutableStateOf(false)
    internal var subjectJob: Job? = null
    internal var queue: List<Song>
        get() = ActiveQueue.songs
        set(value) { ActiveQueue.songs = value }
    internal var queueIndex: Int
        get() = ActiveQueue.index
        set(value) { ActiveQueue.index = value }
    internal var playMode by mutableStateOf(PlaybackMode.SEQUENTIAL)
    internal var quality by mutableStateOf("standard")
    internal var autoSourceFallback by mutableStateOf(false)
    internal var recovery: PlaybackRecovery? = null
    internal var streamFormat by mutableStateOf("")
    internal var streamFacts by mutableStateOf(AudioStreamFacts())
    internal var auraBadgeRuntime by mutableStateOf(AuraBadgeRuntime())
    private var badgeSnapshotJob: Job? = null
    /* The tier of the stream that is actually playing, blank until a source resolves one.
       The preference is what to ask for; this is what came back after the ladder ran. */
    internal var playingQuality by mutableStateOf("")
    /* A tier the plugin answered with no URL is one it does not serve; offering it in the
       player pill again would promise a stream that cannot play. Keyed by song. */
    internal val unsupportedTiers = mutableStateMapOf<String, Set<String>>()
    // Per-song session overrides leave the global quality preference unchanged.
    internal val songTier = mutableStateMapOf<String, String>()
    internal fun tierFor(song: Song?): String = song?.let { songTier[it.key] } ?: quality
    internal val tierCache = mutableMapOf<String, List<String>>()
    internal var availableTiers by mutableStateOf<List<String>>(emptyList())
    /* 正在为哪一档取流。面板靠它把「按了」和「切好了」分开显示，也靠它吃掉连发键。 */
    internal var qualitySwitching by mutableStateOf("")
    /* 上一次切换为什么没成。面板里那一行提示的生命周期比状态条短，四秒后自己散。 */
    internal var qualityNotice by mutableStateOf("")
    internal var qualityNoticeJob: Job? = null
    internal var playing by mutableStateOf(false)
    internal var playbackActive by mutableStateOf(false)
    internal var exitArmedAt = 0L
    internal var playbackState by mutableIntStateOf(Player.STATE_IDLE)
    internal val busyState = mutableStateOf(false)
    internal var busy by busyState
    internal val subscriptionUpdateProgress = mutableStateOf<Pair<String, String>?>(null)
    internal var resolving: Job? = null
    /* A tier swap is not a track change; it gets its own job so it can never cancel, or be
       cancelled by, the resolver that put the current song on screen. */
    internal var streamSwap: Job? = null
    internal var qualitySwap: QualitySwitch? = null
    /* One re-mint per track per failure: a second 403 on a freshly minted address means the
       source itself is refusing, and asking a third time would only spin. */
    internal var remintKey = ""
    /* The song the player actually holds. Re-picking it — from an album page, a shelf or the
       queue — has to keep the audio running instead of starting the track over. */
    internal var loadedKey = ""
    /* Automatic skips share one failure pass; manual selection or normal track advancement resets it. */
    internal val failedSongs = mutableSetOf<String>()
    internal var autoSkipToken = 0

    internal var lyricJob: Job? = null
    internal var lyrics by mutableStateOf<List<LyricLine>>(emptyList())
    internal var lyricStatus by mutableStateOf<LyricStatus>(LyricStatus.Empty())
    internal var lyricToken = 0
    /* 歌词字号档位与副歌词开关全机共享；校准是当前这首歌的（换歌即重载）。 */
    internal var lyricFontLevel by mutableStateOf("标准")
    internal var hideHeading by mutableStateOf(true)
    internal var subLyrics by mutableStateOf(true)
    internal var lyricTranslating by mutableStateOf(false)
    private var currentLyricPayload: LyricPayload? = null
    internal var lyricCalibrationMs by mutableStateOf(0L)
    internal var lyricLrclib by mutableStateOf(false)
    internal var lyricKugou by mutableStateOf(false)
    internal var lyricNetease by mutableStateOf(false)
    internal var lyricSourceLabel by mutableStateOf("")
    internal var lyricActiveSource by mutableStateOf("")
    internal var lyricSourceOverride by mutableStateOf<String?>(null)
    internal var lyricOverrideKey = ""
    internal var lyricProbes by mutableStateOf<Map<String, LyricProbe>>(emptyMap())
    private var lyricProbeJob: Job? = null
    private var lyricProbeKey = ""
    internal var positionMs by mutableLongStateOf(0L)
    internal var streamSeekable by mutableStateOf(false)
    internal var durationMs by mutableLongStateOf(0L)
    internal var theme by mutableStateOf("gold")
    internal var showMiniLyrics by mutableStateOf(false)
    internal var showPlayerLyrics by mutableStateOf(true)
    internal var immersionZoom by mutableStateOf(false)
    internal var reduceMotion by mutableStateOf(false)
    internal var oledPixelShift by mutableStateOf(true)
    internal var playerIdleEnabled by mutableStateOf(false)
    internal var playerIdleMinutes by mutableIntStateOf(5)
    internal var playerIdleAction by mutableStateOf("gallery")
    internal var sleepTimerState by mutableStateOf(tv.prism.playback.SleepTimerState())
    internal var sleepTimerLabel by mutableStateOf("关闭")
    private var sleepTimerJob: Job? = null
    private var activeDeviceProfile = DeviceProfile()

    internal fun setSleepTimer(presetId: String) {
        val preset = tv.prism.playback.SleepTimerPolicy.fromId(presetId) ?: return
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        when (preset) {
            tv.prism.playback.SleepTimerPreset.OFF -> {
                sleepTimerState = tv.prism.playback.SleepTimerState()
                sleepTimerLabel = "关闭"
                status = "已关闭睡眠定时"
            }
            tv.prism.playback.SleepTimerPreset.END_OF_TRACK -> {
                sleepTimerState = tv.prism.playback.SleepTimerState(mode = preset.id)
                sleepTimerLabel = "播完本首"
                status = "睡眠定时：播完本首后暂停"
            }
            else -> {
                val endsAt = android.os.SystemClock.elapsedRealtime() + preset.durationMs
                val next = tv.prism.playback.SleepTimerState(mode = preset.id, endsAtElapsedMs = endsAt)
                sleepTimerState = next
                sleepTimerLabel = next.displayLabel(android.os.SystemClock.elapsedRealtime())
                status = "睡眠定时：${preset.label}后暂停"
                sleepTimerJob = lifecycleScope.launch {
                    while (true) {
                        val now = android.os.SystemClock.elapsedRealtime()
                        val remaining = next.remainingMs(now)
                        sleepTimerLabel = next.displayLabel(now)
                        if (remaining <= 0L) {
                            controller?.pause()
                            playing = false
                            if (playerOpen) playerScreenOff = true
                            sleepTimerState = tv.prism.playback.SleepTimerState()
                            sleepTimerLabel = "关闭"
                            status = "睡眠定时已到，已暂停播放"
                            break
                        }
                        delay(if (remaining <= 60_000L) 1_000L else 15_000L)
                    }
                }
            }
        }
    }

    internal fun stepSleepTimer(dir: Int) {
        val next = tv.prism.playback.SleepTimerPolicy.nextPreset(sleepTimerState.mode, dir)
        setSleepTimer(next.id)
    }

    private fun purgeLegacyDisplayPreferences() {
        val appearance = getSharedPreferences("appearance", MODE_PRIVATE)
        if (appearance.contains("ui_scale") || appearance.contains("edge_padding") || appearance.contains("control_mode")) {
            appearance.edit()
                .remove("ui_scale")
                .remove("edge_padding")
                .remove("control_mode")
                .apply()
        }
    }

    private fun loadPlayerIdlePreferences() {
        val appearance = getSharedPreferences("appearance", MODE_PRIVATE)
        val legacyMinutes = appearance.getInt("player_idle_minutes", 0)
        val duration = appearance.getInt("player_idle_duration", legacyMinutes).let {
            if (it in setOf(3, 5, 10)) it else 5
        }
        val enabled = if (appearance.contains("player_idle_enabled")) {
            appearance.getBoolean("player_idle_enabled", false)
        } else {
            legacyMinutes in setOf(3, 5, 10)
        }
        playerIdleEnabled = enabled
        playerIdleMinutes = duration
    }
    internal var partyMode by mutableStateOf(false)
    internal var partyRequestNotice by mutableStateOf<PartyRequestNotice?>(null)
    private var partyRequestToken = 0
    internal val partyRequesters = mutableStateMapOf<String, String>()
    internal val partyRequesterClients = mutableStateMapOf<String, String>()
    internal inner class PartyClientSearch {
        var term by mutableStateOf("")
        var results by mutableStateOf<List<Song>>(emptyList())
        var nextPages by mutableStateOf<Map<String, Int>>(emptyMap())
        var busy by mutableStateOf(false)
        var sources by mutableStateOf<Set<String>>(emptySet())
        val session: SearchSession = SearchSession(lifecycleScope, plugins.client, searchPreferences) { update ->
            when (update) {
                is SearchUpdate.Page -> {
                    results = update.value.songs
                    nextPages = update.value.nextPages
                }
                is SearchUpdate.Term -> term = update.value
                is SearchUpdate.Running -> busy = update.value
                is SearchUpdate.Notice, SearchUpdate.Unavailable -> Unit
            }
        }
    }
    internal val partySearches = LinkedHashMap<String, PartyClientSearch>()
    internal fun partySearchFor(clientId: String): PartyClientSearch {
        val key = clientId.ifBlank { "default" }
        partySearches.remove(key)?.let { existing ->
            partySearches[key] = existing
            return existing
        }
        while (partySearches.size >= 16) {
            val eldestKey = partySearches.entries.firstOrNull()?.key ?: break
            partySearches.remove(eldestKey)?.session?.cancel()
        }
        return PartyClientSearch().also { partySearches[key] = it }
    }
    /* 0 is automatic; PluginWorkers turns it into a count for this device. */
    internal var pluginWorkerLimit by mutableIntStateOf(0)
    /* Home shelves are visible unless the user hides them, so a new favourite list —
       an imported playlist most of all — shows up on its own. */
    internal var homeShelfHidden by mutableStateOf(setOf<String>())
    /* The import runs outside the composable that owns 我的's tab state, so the playlist it
       writes comes across as an id to open rather than a page nobody can find. */
    internal var playlistToShow by mutableStateOf<String?>(null)
    internal val phoneSessions = PhoneSessions(this, themeProvider = { theme }) { status = it }
    internal data class PreloadedTrack(
        val song: Song,
        val streamSong: Song,
        val plugin: Plugin,
        val source: JSONObject,
        val quality: String,
        val item: MediaItem,
        val queueIndex: Int = -1,
        val lyrics: LyricPayload? = null,
        val parsedLyrics: List<LyricLine> = emptyList(),
        val lyricStatus: LyricStatus = LyricStatus.Empty(),
        val lyricResolved: Boolean = false,
    )
    private class LyricPreloadOutcome(val payload: LyricPayload?)
    internal var preloadLyricTimeoutMs: Long = 8_000L
    internal var preloadedNext: PreloadedTrack? = null
    private var preloadJob: Job? = null
    private var prefetchedArtKey = ""
    internal val contentTasks = mutableStateMapOf<String, ContentTask>()
    internal var contentTaskRevision = 0L
    internal var phoneQueueOffset = -1
    internal var restoringBackup by mutableStateOf(false)
    internal var restoreMessage by mutableStateOf("")
    internal var restoreFailed by mutableStateOf(false)
    internal val pluginReplacements = mutableStateListOf<PluginReplacement>()
    internal var lastPlayingSample = 0L
    internal var seekHold = SeekHold()
    internal var playbackSuppressionReason by mutableIntStateOf(Player.PLAYBACK_SUPPRESSION_REASON_NONE)
    internal val stallWatchdog = PlaybackStallWatchdog()

    private fun applySuppressionReason(reason: Int) {
        playbackSuppressionReason = reason
        if (reason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
            if (playbackPhase == PlaybackPhase.Ready) {
                playbackDetail = if (reason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS) {
                    "音频焦点被占用，等待恢复…"
                } else {
                    "播放被系统暂停，等待恢复…"
                }
            }
        } else if (playbackDetail in setOf("音频焦点被占用，等待恢复…", "播放被系统暂停，等待恢复…")) {
            playbackDetail = ""
        }
    }

    internal val listener = object : Player.Listener {
        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            streamSeekable = availableCommands.contains(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            playing = playWhenReady
        }
        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            applySuppressionReason(playbackSuppressionReason)
        }
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                seekHold.onSeekDiscontinuity(newPosition.positionMs)
                stallWatchdog.onSeek(newPosition.positionMs, android.os.SystemClock.elapsedRealtime())
            }
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            seekHold.clear()
            val pre = preloadedNext
            if (pre != null && mediaItem?.mediaId == pre.item.mediaId &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
            ) {
                adoptPreloadedTransition(pre, (controller?.duration ?: 0L).coerceAtLeast(0L))
                return
            }
            controller?.let(::prunePlayedPrefixIfSynced)
        }
        override fun onTracksChanged(tracks: Tracks) {
            if (!ActiveQueue.attempt.accepts(controller?.currentMediaItem?.mediaId)) return
            val group = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            val format = group?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } }
            streamFormat = format?.let(::audioStreamLabel).orEmpty()
            streamFacts = format?.let(::extractAudioStreamFacts) ?: AudioStreamFacts()
            refreshAuraBadgeSnapshot()
        }
    }

    private fun Player.indexOfMediaId(mediaId: String?): Int {
        if (mediaId.isNullOrBlank()) return -1
        for (i in 0 until mediaItemCount) {
            if (getMediaItemAt(i).mediaId == mediaId) return i
        }
        return -1
    }

    private fun prunePlayedPrefixIfSynced(player: Player) {
        val activeId = ActiveQueue.attempt.item?.mediaId ?: return
        if (player.currentMediaItem?.mediaId != activeId) return
        val activeIdx = player.indexOfMediaId(activeId)
        if (activeIdx > 0) {
            runCatching { player.removeMediaItems(0, activeIdx) }
        }
    }

    private fun clearPreload(player: Player? = controller) {
        preloadJob?.cancel()
        preloadJob = null
        val pre = preloadedNext
        preloadedNext = null
        if (pre != null && player != null) {
            val activeIdx = player.indexOfMediaId(ActiveQueue.attempt.item?.mediaId)
            if (activeIdx >= 0) {
                if (player.mediaItemCount > activeIdx + 1) {
                    runCatching { player.removeMediaItems(activeIdx + 1, player.mediaItemCount) }
                }
            } else {
                val preIdx = player.indexOfMediaId(pre.item.mediaId)
                if (preIdx >= 0 && player.currentMediaItem?.mediaId != pre.item.mediaId) {
                    runCatching { player.removeMediaItem(preIdx) }
                }
            }
        }
    }

    private fun upcomingAutoSongIndex(): Int? {
        if (queue.isEmpty() || activeMv != null) return null
        return when {
            ActiveQueue.radio -> (queueIndex + 1).takeIf { it in queue.indices }
            playMode == PlaybackMode.REPEAT_ONE -> null
            playMode == PlaybackMode.SEQUENTIAL && queueIndex == queue.lastIndex -> null
            else -> {
                val target = nextIndex(1)
                if (target == queueIndex || target !in queue.indices) null else target
            }
        }
    }

    private fun upcomingAutoSong(): Song? = upcomingAutoSongIndex()?.let { queue.getOrNull(it) }

    private fun prefetchArtwork(song: Song) {
        val art = song.artwork
        if (art.isBlank() || prefetchedArtKey == "${song.key}|$art") return
        if (!art.startsWith("http://") && !art.startsWith("https://") && !art.startsWith("content://")) return
        prefetchedArtKey = "${song.key}|$art"
        val loader = coil.Coil.imageLoader(this)
        val constrained = isConstrainedRamDevice(this)
        val fullArt = tv.prism.sources.ArtworkUrls.highResOrNull(art) ?: art
        val fullSize = if (constrained) 512 else 1024
        loader.enqueue(
            coil.request.ImageRequest.Builder(this)
                .data(fullArt)
                .size(fullSize)
                .precision(coil.size.Precision.INEXACT)
                .memoryCacheKey("$fullArt#full")
                .build()
        )
        if (!constrained) {
            loader.enqueue(coil.request.ImageRequest.Builder(this).data(art).size(96).allowHardware(false).build())
        }
    }

    private fun statusForLyric(payload: LyricPayload?, parsed: List<LyricLine>): LyricStatus = when {
        payload == null || !payload.hasContent -> LyricStatus.Empty()
        parsed.isNotEmpty() -> LyricStatus.Ready
        payload.text.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("<") -> LyricStatus.Empty("暂无可用歌词")
        isInstrumentalLyric(payload.text) -> LyricStatus.Empty("纯音乐 · 暂无歌词")
        else -> LyricStatus.Empty()
    }

    private suspend fun primaryLyricRacer(plugin: Plugin, song: Song): RaceOutcome<LyricPayload> = try {
        val payload = withTimeout(15_000L) { pluginLyric(plugin, song) }
        val valid = payload != null && payload.hasContent && (
            (payload.text.isNotBlank() && isInstrumentalLyric(payload.text)) ||
                withContext(Dispatchers.Default) { payload.lines().isNotEmpty() }
        )
        if (valid) RaceOutcome.Hit(payload!!) else RaceOutcome.Miss
    } catch (_: TimeoutCancellationException) {
        RaceOutcome.Failed()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        RaceOutcome.Failed(e)
    }

    private suspend fun externalLyricRacer(song: Song, externalSources: Set<String>): RaceOutcome<LyricPayload> =
        when (val external = LyricSources.fetchExternal(song, externalSources, preferTranslation = subLyrics)) {
            is LyricLookup.Found -> RaceOutcome.Hit(external.payload)
            LyricLookup.Missing -> RaceOutcome.Miss
            LyricLookup.Failed -> RaceOutcome.Failed()
        }

    private suspend fun resolveLyricsForTrack(plugin: Plugin, song: Song): LyricPayload? {
        val externalSources = enabledExternalLyricSources()
        val base = when {
            externalSources.isEmpty() -> pluginLyric(plugin, song)
            plugin.id == tv.prism.fn.FnMusic.ID ->
                pluginLyric(plugin, song) ?: (LyricSources.fetchExternal(song, externalSources, preferTranslation = subLyrics) as? LyricLookup.Found)?.payload
            else -> when (val race = headStartRace(
                headStartMs = lyricHeadStartMs,
                enableFallback = true,
                primary = { primaryLyricRacer(plugin, song) },
                fallback = { externalLyricRacer(song, externalSources) },
            )) {
                is RaceResult.Won -> race.value.takeIf { it.hasContent }
                is RaceResult.Exhausted -> null
            }
        }
        return if (base != null && subLyrics && LyricSources.NETEASE in externalSources) {
            enrichPayloadTranslation(song, base)
        } else {
            base
        }
    }

    private fun maybePreloadNext(player: Player) {
        if (playbackPhase != PlaybackPhase.Ready || !player.isPlaying || activeMv != null) return
        if (qualitySwap != null || recovery != null || resolving?.isActive == true) return
        val remaining = durationMs - positionMs
        if (durationMs <= 12_000L || remaining !in 1_500L..25_000L) return
        val currentKey = loadedKey.takeIf { it.isNotBlank() } ?: return
        val nextIdx = upcomingAutoSongIndex() ?: return
        val nextSong = queue.getOrNull(nextIdx) ?: return
        // Warm cover art + ambience palette immediately for both online and local upcoming tracks.
        prefetchArtwork(nextSong)
        if (nextSong.pluginId == "local") return
        if ((preloadedNext?.song?.key == nextSong.key && preloadedNext?.queueIndex == nextIdx) || preloadJob?.isActive == true) return
        val activePlugins = plugins.state.value.plugins
        val streamSong = if(nextSong.pluginId==tv.prism.fn.FnMusic.ID) nextSong else pinnedSources.resolve(nextSong, activePlugins) ?: nextSong
        val plugin = activePlugins.firstOrNull { it.id == streamSong.pluginId && it.enabled } ?: return
        preloadJob = lifecycleScope.launch {
            try {
                val attempts = qualityAttempts(qualityOptions(plugin, streamSong), tierFor(streamSong))
                var resolved: JSONObject? = null
                var resolvedTier = ""
                for (tier in attempts) {
                    val candidate = runCatching { plugins.mediaSource(plugin, streamSong, tier) }.getOrNull()
                    val uri = Uri.parse(candidate?.optString("url") ?: "")
                    if (candidate != null && uri.scheme in listOf("http", "https") && !uri.host.isNullOrBlank()) {
                        resolved = candidate
                        resolvedTier = tier
                        break
                    }
                }
                val result = resolved ?: return@launch
                if (loadedKey != currentKey || upcomingAutoSong()?.key != nextSong.key || activeMv != null) return@launch
                val actualTier = result.optString("quality").ifBlank { resolvedTier }
                val baseItem = runCatching { audioMediaItem(nextSong, result) }.getOrNull() ?: return@launch
                val preparedItem = baseItem.buildUpon().setMediaId(java.util.UUID.randomUUID().toString()).build()
                val livePlayer = controller ?: return@launch
                if (loadedKey != currentKey || upcomingAutoSong()?.key != nextSong.key || activeMv != null) return@launch
                val activeId = ActiveQueue.attempt.item?.mediaId ?: return@launch
                if (livePlayer.currentMediaItem?.mediaId != activeId) return@launch
                val activeIdx = livePlayer.indexOfMediaId(activeId)
                if (activeIdx < 0) return@launch
                if (livePlayer.mediaItemCount > activeIdx + 1) {
                    runCatching { livePlayer.removeMediaItems(activeIdx + 1, livePlayer.mediaItemCount) }
                }
                if (activeIdx > 0) {
                    runCatching { livePlayer.removeMediaItems(0, activeIdx) }
                }
                // Queue next audio item FIRST so ExoPlayer starts buffering immediately without waiting for lyrics.
                livePlayer.addMediaItem(preparedItem)
                val initial = PreloadedTrack(nextSong, streamSong, plugin, result, actualTier, preparedItem, queueIndex = nextIdx)
                preloadedNext = initial

                // Resolve & parse lyrics (including external fallback when enabled) in the background before transition.
                // Only mark lyricResolved = true when resolution actually finishes; a timeout or transient error
                // leaves lyricResolved = false so transition falls back to loadLyrics() without dropping gapless audio.
                val lyricAttempt = runCatching {
                    withTimeoutOrNull(preloadLyricTimeoutMs) {
                        LyricPreloadOutcome(resolveLyricsForTrack(plugin, streamSong))
                    }
                }.getOrNull()
                if (lyricAttempt != null) {
                    val preLyrics = lyricAttempt.payload
                    val parsed = if (preLyrics != null && preLyrics.hasContent) {
                        withContext(Dispatchers.Default) { preLyrics.lines() }
                    } else emptyList()
                    val preStatus = statusForLyric(preLyrics, parsed)
                    if (preloadedNext?.item?.mediaId == preparedItem.mediaId) {
                        preloadedNext = initial.copy(
                            lyrics = preLyrics,
                            parsedLyrics = parsed,
                            lyricStatus = preStatus,
                            lyricResolved = true,
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Silent best-effort preload; normal playAt handles full recovery on transition.
            }
        }
    }

    private fun applyPreloadedLyrics(pre: PreloadedTrack) {
        if (pre.lyricResolved) {
            lyricJob?.cancel()
            lyricToken++
            lyricSourceOverride = null
            lyricOverrideKey = pre.song.key
            if (lyricProbeKey != pre.song.key) {
                lyricProbeJob?.cancel()
                lyricProbes = emptyMap()
                lyricProbeKey = ""
            }
            currentLyricPayload = pre.lyrics
            lyricTranslating = false
            lyrics = pre.parsedLyrics
            lyricSourceLabel = pre.lyrics?.source.orEmpty()
            lyricActiveSource = pre.lyrics?.sourceId.orEmpty()
            lyricStatus = pre.lyricStatus
            if (subLyrics && pre.lyrics != null && LyricSources.NETEASE in enabledExternalLyricSources() &&
                pre.lyrics.sourceId != LyricSources.NETEASE && !currentLyricsHaveTranslation()
            ) {
                requestTranslationForCurrentTrack()
            }
        } else {
            loadLyrics(pre.plugin, pre.streamSong)
        }
    }

    private fun adoptPreloadedTransition(
        pre: PreloadedTrack,
        duration: Long,
        expectedQueueIndex: Int? = null,
    ) {
        val targetIndex = expectedQueueIndex?.takeIf { queue.getOrNull(it)?.key == pre.song.key }
            ?: pre.queueIndex.takeIf { queue.getOrNull(it)?.key == pre.song.key }
            ?: upcomingAutoSongIndex()?.takeIf { queue.getOrNull(it)?.key == pre.song.key }
        if (targetIndex == null) {
            clearPreload()
            if (queueIndex in queue.indices) {
                playAt(queueIndex, openPlayer = false, autoplay = controller?.playWhenReady == true, restart = true)
            } else {
                resetStream(controller)
                playbackPhase = PlaybackPhase.Idle
                playbackDetail = ""
            }
            return
        }
        preloadedNext = null
        preloadJob?.cancel()
        preloadJob = null
        ActiveQueue.attempt.adopt(pre.item)
        ActiveQueue.listenKey = ""
        ActiveQueue.source = PlayingSource(pre.song.key, pre.streamSong)
        queueIndex = targetIndex
        loadedKey = pre.song.key
        playingQuality = pre.quality
        streamFormat = ""
        streamFacts = AudioStreamFacts()
        auraBadgeRuntime = AuraBadgeRuntime()
        seekHold.clear()
        positionMs = 0L
        durationMs = if (duration > 0L) duration else (pre.song.durationSeconds * 1000).toLong().coerceAtLeast(0L)
        playbackState = Player.STATE_READY
        playbackPhase = PlaybackPhase.Ready
        playbackActive = controller?.isPlaying == true
        playbackSuppressionReason = controller?.playbackSuppressionReason ?: Player.PLAYBACK_SUPPRESSION_REASON_NONE
        playbackDetail = ""
        stallWatchdog.reset(pre.song.key, pre.item.mediaId, clearRetries = true)
        remintKey = ""
        failedSongs.clear()
        lyricCalibrationMs = LyricCalibration.load(this, pre.song.key)
        controller?.let { p ->
            prunePlayedPrefixIfSynced(p)
            listener.onTracksChanged(p.currentTracks)
            streamSeekable = p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        }
        enrichReadyTrack(pre.item.mediaId)
        applyPreloadedLyrics(pre)
        reportPlayback("正在播放：${pre.song.title}")
        lifecycleScope.launch { runCatching { library.record(pre.song) } }
        if (ActiveQueue.radio) ensureRadioTail()
        if (ActiveQueue.personalRadar != null) ensurePersonalRadarTail()
        syncSessionQueueState()
        saveResume()
    }

    private fun installStream(player: Player, source: MediaItem, at: Long): String {
        clearPreload(player)
        seekHold.clear()
        val item = ActiveQueue.attempt.begin(source)
        playbackState = Player.STATE_BUFFERING
        playbackActive = false
        positionMs = at
        stallWatchdog.reset(loadedKey, item.mediaId, clearRetries = false)
        if (playbackPhase != PlaybackPhase.Switching) playbackPhase = PlaybackPhase.Buffering
        player.setMediaItem(item, at)
        return item.mediaId
    }

    private var specJob: Job? = null
    private var specAttempt: String? = null
    internal var readySpec by mutableStateOf<Pair<String, JSONObject>?>(null)

    private fun enrichReadyTrack(id: String) {
        if (specAttempt == id) return
        specJob?.cancel()
        specAttempt = id
        readySpec = null
        val song = playbackSong() ?: return
        if (song.pluginId != tv.prism.fn.FnMusic.ID || song.data.optBoolean("fnSpecChecked") ||
            (song.data.optJSONObject("fnSource")?.length() ?: 0) > 0) return
        specJob = lifecycleScope.launch {
            try {
                tv.prism.fn.FnMusic.get(this@MainActivity).enrichSourceSpec(song)
                if (ActiveQueue.attempt.accepts(id)) {
                    song.data.optJSONObject("fnSource")?.let { readySpec = song.key to it }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Missing catalog details must never interrupt an already playable stream.
            }
        }
    }

    internal fun resetStream(player: Player?, pause: Boolean = true) {
        specJob?.cancel()
        specAttempt = null
        readySpec = null
        clearPreload(player)
        seekHold.clear()
        ActiveQueue.attempt.clear()
        playbackState = Player.STATE_IDLE
        playbackActive = false
        playbackSuppressionReason = Player.PLAYBACK_SUPPRESSION_REASON_NONE
        stallWatchdog.reset(clearRetries = true)
        loadedKey = ""
        if (pause) player?.pause()
        player?.stop()
        player?.clearMediaItems()
    }

    internal fun trustedPosition(player: Player? = controller): Long {
        val p = player ?: return positionMs
        if (resumePending >= 0 || playbackPhase.holdControls ||
            !ActiveQueue.attempt.accepts(p.currentMediaItem?.mediaId) ||
            (playbackState != Player.STATE_READY && playbackState != Player.STATE_ENDED) ||
            (p.playbackState != Player.STATE_READY && p.playbackState != Player.STATE_ENDED) ||
            qualitySwap?.replaced == true || recovery?.ready != null) return positionMs
        return seekHold.resolve(p.currentPosition.coerceAtLeast(0L))
    }

    internal fun onAttemptEvent(data: Bundle) {
        val id = data.getString("mediaId") ?: return
        if (data.getBoolean("autoTransition")) {
            val pre = preloadedNext
            if (pre != null && pre.item.mediaId == id) {
                adoptPreloadedTransition(pre, data.getLong("duration").coerceAtLeast(0L))
            }
            return
        }
        if (!ActiveQueue.attempt.accepts(id)) {
            // If the background preloaded next track failed before transition, silently drop it
            // so the current track stays undisturbed and normal playAt runs on end.
            if (data.getBundle("error") != null && preloadedNext?.item?.mediaId == id) {
                clearPreload()
            }
            return
        }
        data.getBundle("error")?.let {
            handleStreamError(id, PlaybackException.fromBundle(it), data.getString("httpCode"), data.getString("protection"))
            return
        }
        if (data.getBoolean("pause")) {
            if (controller?.playWhenReady == false && recovery?.mediaId == id) pauseRecoveryIfPending()
            return
        }
        if (data.containsKey("active")) {
            onAttemptActive(data.getBoolean("active"))
            return
        }
        if (data.containsKey("suppressionReason")) {
            applySuppressionReason(data.getInt("suppressionReason"))
            if (!data.containsKey("state")) return
        }
        val state = data.getInt("state")
        playbackState = state
        val duration = data.getLong("duration").coerceAtLeast(0L)
        val pendingRecovery = recovery?.takeIf { it.mediaId == id }?.ready
        val pendingQuality = qualitySwap?.takeIf { it.mediaId == id }?.ready
        when (state) {
            Player.STATE_BUFFERING -> if (playbackPhase == PlaybackPhase.Ready) playbackPhase = PlaybackPhase.Buffering
            Player.STATE_READY, Player.STATE_ENDED -> {
                if (duration > 0) durationMs = duration
                if (state == Player.STATE_READY || duration > 0) {
                    pendingRecovery?.complete(duration)
                    pendingQuality?.complete(duration)
                }
                if (pendingRecovery != null || pendingQuality != null || playbackPhase == PlaybackPhase.Failed) return
                if (state == Player.STATE_READY) {
                    enrichReadyTrack(id)
                    ActiveQueue.source?.let { activeSource ->
                        val currentOriginal = queue.getOrNull(queueIndex)
                        if (currentOriginal != null && activeSource.originalKey == currentOriginal.key &&
                            activeSource.pinEligible && activeSource.song.key != currentOriginal.key) {
                            pinnedSources.pin(currentOriginal.key, activeSource.song)
                            ActiveQueue.source = activeSource.copy(pinEligible = false)
                        }
                    }
                    if (qualitySwap == null || playbackPhase != PlaybackPhase.Switching) {
                        playbackPhase = PlaybackPhase.Ready
                        refreshAuraBadgeSnapshot()
                        if (playbackDetail == "播放停滞，正在重新缓冲恢复…") playbackDetail = ""
                        if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                            applySuppressionReason(playbackSuppressionReason)
                        }
                    }
                } else if (qualitySwap == null) finishCurrentTrack()
            }
        }
    }

    private fun onAttemptActive(active: Boolean) {
        playbackActive = active
        if (!active) { lastPlayingSample = 0L; return }
        refreshAuraBadgeSnapshot()
        if (recovery?.ready != null || qualitySwap?.ready != null) return
        failedSongs.clear()
        if (ActiveQueue.radio) {
            queue.getOrNull(queueIndex)?.let { song ->
                val key = Discovery.radioIdentity(song)
                ActiveQueue.radioRecent = (ActiveQueue.radioRecent.filterNot { it == key } + key).takeLast(80)
            }
            ensureRadioTail()
        }
        if (ActiveQueue.personalRadar != null) ensurePersonalRadarTail()
    }

    private fun finishCurrentTrack() {
        if (playbackState != Player.STATE_ENDED || queue.isEmpty() || playbackPhase == PlaybackPhase.Failed ||
            playbackPhase == PlaybackPhase.Finished) return
        ActiveQueue.listenKey = ""
        if (sleepTimerState.endOfTrack) {
            sleepTimerJob?.cancel()
            sleepTimerJob = null
            sleepTimerState = tv.prism.playback.SleepTimerState()
            sleepTimerLabel = "关闭"
            positionMs = durationMs
            playbackPhase = PlaybackPhase.Finished
            controller?.pause()
            playing = false
            if (playerOpen) playerScreenOff = true
            reportPlayback("睡眠定时：本首播完已暂停")
            return
        }
        when {
            ActiveQueue.radio -> step(1)
            playMode == PlaybackMode.REPEAT_ONE -> {
                val player = controller
                if (player != null && ActiveQueue.attempt.accepts(player.currentMediaItem?.mediaId) &&
                    player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) &&
                    player.isCurrentMediaItemSeekable
                ) {
                    positionMs = 0L
                    lastPlayingSample = 0L
                    player.seekTo(0L)
                    player.play()
                    playbackState = player.playbackState
                    playbackPhase = if (playbackState == Player.STATE_READY) PlaybackPhase.Ready else PlaybackPhase.Buffering
                } else {
                    val activeOverride = ActiveQueue.source?.song?.takeUnless { s ->
                        queue.getOrNull(queueIndex)?.let { pinnedSources.isPinnedTo(it.key, s.key) } == true
                    }
                    playAt(queueIndex, openPlayer = false, restart = true, sourceSong = activeOverride)
                }
            }
            ActiveQueue.personalRadar?.hasMore == true && (
                (playMode == PlaybackMode.SEQUENTIAL && queueIndex >= queue.lastIndex) ||
                    (playMode == PlaybackMode.SHUFFLE && playbackIndices().let { order ->
                        val pos = order.indexOf(queueIndex)
                        pos < 0 || pos >= order.lastIndex
                    })
            ) -> step(1)
            playMode == PlaybackMode.SEQUENTIAL && queueIndex == queue.lastIndex -> {
                positionMs = durationMs
                playbackPhase = PlaybackPhase.Finished
                controller?.pause()
                playing = false
                reportPlayback(PlaybackPhase.Finished.message)
            }
            else -> step(1) // Shuffle wraps within the current random order.
        }
    }

    private fun streamErrorReason(error: PlaybackException, httpCode: String?, protection: String?): String = when {
        protection != null -> protection
        httpCode != null -> "音频地址不可访问（HTTP $httpCode）"
        error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "音频地址请求失败"
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "网络连接失败"
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "网络连接超时"
        else -> "当前音频暂时无法播放"
    }

    private fun checkPlaybackStall(player: Player) {
        if (activeMv != null || resumePending >= 0 || playbackPhase.holdControls ||
            qualitySwap != null || recovery?.ready != null || resolving?.isActive == true || streamSwap?.isActive == true) {
            return
        }
        val mediaId = player.currentMediaItem?.mediaId ?: return
        if (!ActiveQueue.attempt.accepts(mediaId)) return
        val action = stallWatchdog.observe(
            songKey = loadedKey,
            mediaId = mediaId,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            playbackState = player.playbackState,
            playWhenReady = player.playWhenReady,
            suppressed = playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE,
            nowMs = android.os.SystemClock.elapsedRealtime(),
            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
        )
        when (action) {
            StallAction.None -> Unit
            is StallAction.Reconnect -> recoverFromStall(player, mediaId, action.resumeAtMs, escalate = false)
            is StallAction.Fallback -> recoverFromStall(player, mediaId, action.resumeAtMs, escalate = true)
            StallAction.GiveUp -> {
                val original = queue.getOrNull(queueIndex) ?: return
                showPlaybackFailure(original, "播放中途持续停滞，请重试或切换音源")
            }
        }
    }

    private fun recoverFromStall(player: Player, id: String, resumeAtMs: Long, escalate: Boolean) {
        val original = queue.getOrNull(queueIndex) ?: return
        val streamSong = playbackSong() ?: original
        positionMs = resumeAtMs
        if (!escalate) {
            if (original.pluginId == "local") {
                playbackPhase = PlaybackPhase.Buffering
                playbackDetail = "播放停滞，正在重新缓冲恢复…"
                reportPlayback(playbackDetail)
                val wantPlay = player.playWhenReady
                player.prepare()
                player.seekTo(positionMs)
                if (wantPlay) player.play()
                return
            }
            val owner = plugins.state.value.plugins.firstOrNull { it.id == streamSong.pluginId && it.enabled }
            if (owner != null) {
                val tier = playingQuality.ifBlank { quality }
                streamSwap?.cancel()
                playbackPhase = PlaybackPhase.Switching
                playbackDetail = "播放停滞，正在重新缓冲恢复…"
                reportPlayback(playbackDetail)
                streamSwap = lifecycleScope.launch {
                    val source = try { plugins.mediaSource(owner, streamSong, tier, refresh = true) }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { null }
                    if (!ActiveQueue.attempt.accepts(id)) return@launch
                    val wantPlay = player.playWhenReady
                    val targetAt = positionMs.coerceAtLeast(0L)
                    val replacement = source?.let { runCatching { audioMediaItem(original, it) }.getOrNull() }
                    if (replacement == null) {
                        if (!wantPlay) {
                            playbackPhase = if (player.playbackState == Player.STATE_READY) PlaybackPhase.Ready else PlaybackPhase.Buffering
                            playbackDetail = ""
                            return@launch
                        }
                        recoverFromStall(player, id, targetAt, escalate = true)
                        return@launch
                    }
                    playingQuality = source.optString("quality").ifBlank { tier }
                    loadedKey = original.key
                    installStream(player, replacement, targetAt)
                    player.prepare()
                    if (wantPlay) player.play() else playbackDetail = ""
                }
                return
            }
        }
        val synthetic = PlaybackException(
            "播放中途停滞，重新缓冲失败",
            java.io.IOException("Playback stalled at ${resumeAtMs}ms"),
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        )
        handleStreamError(id, synthetic, null, null)
    }

    private fun handleStreamError(id: String, error: PlaybackException, httpCode: String?, protection: String?) {
        if (!ActiveQueue.attempt.accepts(id)) return
        val player = controller ?: return
        val at = trustedPosition()
        positionMs = at
        loadedKey = ""
        val reason = streamErrorReason(error, httpCode, protection)
        val prepareFailure = protection?.let(::QmcDecryptionException) ?: IllegalStateException(reason, error)
        qualitySwap?.takeIf { it.mediaId == id }?.ready?.let {
            it.completeExceptionally(prepareFailure)
            return
        }
        recovery?.takeIf { it.mediaId == id }?.ready?.let {
            it.completeExceptionally(prepareFailure)
            return
        }
        if (qualitySwap != null) {
            qualitySwap = null
            qualitySwitching = ""
            streamSwap?.cancel()
        }
        val original = queue.getOrNull(queueIndex) ?: return
        val streamSong = playbackSong() ?: original
        val wasPlaying = player.playWhenReady
        if (error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED) {
            showPlaybackFailure(original, "设备暂时无法输出声音")
            return
        }
        // Refresh an expired URL once before the usual failure recovery.
        if (recovery == null && httpCode in setOf("403", "404", "410") && original.pluginId != "local" &&
            remintKey != original.key) {
            val owner = plugins.state.value.plugins.firstOrNull { it.id == streamSong.pluginId }
            if (owner != null) {
                remintKey = original.key
                val tier = playingQuality.ifBlank { quality }
                streamSwap?.cancel()
                playbackPhase = PlaybackPhase.Switching
                streamSwap = lifecycleScope.launch {
                    val source = try { plugins.mediaSource(owner, streamSong, tier, refresh = true) }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (e: Exception) { null }
                    if (!ActiveQueue.attempt.accepts(id)) return@launch
                    val replacement = source?.let { runCatching { audioMediaItem(original, it) }.getOrNull() }
                    if (replacement == null) {
                        handleStreamError(id, error, httpCode, protection)
                        return@launch
                    }
                    playingQuality = source.optString("quality").ifBlank { tier }
                    loadedKey = original.key
                    installStream(player, replacement, positionMs)
                    player.prepare()
                }
                return
            }
        }
        if (original.pluginId != "local") {
            val owner = plugins.state.value.plugins.firstOrNull { it.id == streamSong.pluginId && it.enabled }
            val ladder = if (owner != null) qualityAttempts(qualityOptions(owner, streamSong), tierFor(streamSong)) else emptyList()
            val failedTier = playingQuality.ifBlank { ladder.firstOrNull().orEmpty() }
            val failedIdx = ladder.indexOfFirst { it.equals(failedTier, ignoreCase = true) }
            val remainingLowerTiers = (if (failedIdx >= 0) ladder.drop(failedIdx + 1) else emptyList())
                .filterNot { it in unsupportedTiers[streamSong.key].orEmpty() }
            val stalePinned = streamSong.key != original.key && pinnedSources.isPinnedTo(original.key, streamSong.key)
            if (autoSourceFallback && wasPlaying && original.pluginId != tv.prism.fn.FnMusic.ID) {
                val existing = recovery?.takeIf { it.sources.original.key == original.key }
                if (existing == null && stalePinned && remainingLowerTiers.isEmpty()) pinnedSources.unpin(original.key)
                val sources = existing?.sources ?: SourceRecovery(
                    plugins = plugins,
                    original = original,
                    primary = streamSong,
                    preferred = tierFor(streamSong),
                    allowCrossSource = true,
                    initialTiers = remainingLowerTiers,
                    fallbackToOriginal = stalePinned,
                    onPrimaryExhausted = {
                        if (stalePinned) pinnedSources.unpin(original.key)
                    },
                )
                val pass = existing ?: PlaybackRecovery(sources, autoplay = true, pinOnReady = true) {
                    val detail = sources.protectionFailure ?: sources.failureDetail ?: "未找到可播放的同版本"
                    advanceAfterFailure(original, detail)
                }.also { recovery = it }
                pass.sources.failed(prepareFailure)
                playbackPhase = PlaybackPhase.Switching
                continueRecovery(pass, at)
                return
            }
            // Same-source downward tier fallback & stale-pin self-healing remain active even when
            // cross-source fallback is disabled, so a single bad high tier does not abort the track.
            val existingSame = recovery?.takeIf { it.sources.original.key == original.key && !it.sources.allowCrossSource }
            if (existingSame != null || remainingLowerTiers.isNotEmpty() || stalePinned) {
                if (existingSame == null && stalePinned && remainingLowerTiers.isEmpty()) pinnedSources.unpin(original.key)
                val sources = existingSame?.sources ?: SourceRecovery(
                    plugins = plugins,
                    original = original,
                    primary = streamSong,
                    preferred = tierFor(original),
                    allowCrossSource = false,
                    initialTiers = remainingLowerTiers,
                    fallbackToOriginal = stalePinned,
                    onPrimaryExhausted = {
                        if (stalePinned) pinnedSources.unpin(original.key)
                    },
                )
                val canPin = ActiveQueue.source?.let { it.originalKey == original.key && it.pinEligible } == true || stalePinned
                val pass = existingSame ?: PlaybackRecovery(sources, autoplay = wasPlaying, pinOnReady = canPin) {
                    val detail = sources.protectionFailure ?: sources.failureDetail ?: reason
                    advanceAfterFailure(original, detail, wasPlaying && ActiveQueue.radio)
                }.also { recovery = it }
                pass.sources.failed(prepareFailure)
                playbackPhase = PlaybackPhase.Switching
                continueRecovery(pass, at)
                return
            }
        }
        advanceAfterFailure(original, reason, wasPlaying && (autoSourceFallback || ActiveQueue.radio))
    }

    internal fun isOpenPlayerIntent(intent: Intent?): Boolean =
        intent?.action == ACTION_OPEN_PLAYER ||
            intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true

    internal fun openPlayerFromSessionIntent(): Boolean {
        if (queue.getOrNull(queueIndex) == null) return false
        playerScreenOff = false
        if (activeMv == null) playerOpen = true
        return true
    }

    private fun handleSessionIntent(intent: Intent?) {
        if (!isOpenPlayerIntent(intent)) return
        intent?.removeExtra(EXTRA_OPEN_PLAYER)
        if (intent?.action == ACTION_OPEN_PLAYER) intent.action = null
        if (appReady) {
            pendingOpenPlayer = false
            openPlayerFromSessionIntent()
        } else {
            pendingOpenPlayer = true
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSessionIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appReady = false
        pendingOpenPlayer = false
        if (savedInstanceState == null) handleSessionIntent(intent)
        if (!::searchPreferences.isInitialized) searchPreferences = getSharedPreferences("search", MODE_PRIVATE)
        val pluginLoad = if (::plugins.isInitialized) null else lifecycleScope.async(Dispatchers.IO) { AppPlugins.get(applicationContext) }
        SourcePlatforms.initialize(this)
        appUpdates = (application as PrismApplication).appUpdates
        resumeStore = ResumeStore(this)
        pinnedSources = PinnedSources(this)
        val restoreQueue = queue.isEmpty()
        val localLoad = if (::library.isInitialized) null else lifecycleScope.async(Dispatchers.IO) {
            MusicLibrary(applicationContext) to if (restoreQueue) resumeStore.read() else null
        }
        quality = getSharedPreferences("playback", MODE_PRIVATE).getString("quality", "standard") ?: "standard"
        autoSourceFallback = getSharedPreferences("playback", MODE_PRIVATE).getBoolean(SourceRecovery.PREFERENCE, false)
        theme = getSharedPreferences("appearance", MODE_PRIVATE).getString("theme", "gold") ?: "gold"
        showMiniLyrics = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("mini_lyrics", false)
        reduceMotion = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("reduce_motion", false)
        oledPixelShift = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("oled_pixel_shift", true)
        loadPlayerIdlePreferences()
        purgeLegacyDisplayPreferences()
        val initialProfile = resolveDeviceProfile(this).also { activeDeviceProfile = it }
        WindowCompat.setDecorFitsSystemWindows(window, initialProfile.isTv)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        playerIdleAction = getSharedPreferences("appearance", MODE_PRIVATE).getString("player_idle_action", "gallery").let { if (it in setOf("gallery", "immersion", "zoom_immersion", "screen_off")) it!! else "gallery" }
        partyMode = getSharedPreferences("playback", MODE_PRIVATE).getBoolean("party_mode", false)
        if (!partyMode) {
            partySearches.values.forEach { it.session.cancel() }
            partySearches.clear()
            partyRequesters.clear()
            partyRequesterClients.clear()
        }
        lyricFontLevel = getSharedPreferences("appearance", MODE_PRIVATE).getString("lyric_font_level", "标准") ?: "标准"
        hideHeading = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("hide_heading", true)
        subLyrics = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("sub_lyrics", true)
        showPlayerLyrics = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("player_lyrics", true)
        immersionZoom = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("immersion_zoom", false)
        lyricLrclib = LyricSourcePrefs.lrclib(this)
        lyricKugou = LyricSourcePrefs.kugou(this)
        lyricNetease = LyricSourcePrefs.netease(this)
        pluginWorkerLimit = PluginWorkers.saved(this)
        searchHistory = loadSearchHistory()
        recentArtists = loadRecentArtists()
        playMode = readPlaybackMode()
        homeShelfHidden = getSharedPreferences("home", MODE_PRIVATE).getStringSet("hidden_shelves", null)?.toSet() ?: emptySet()
        recommendationPluginId = getSharedPreferences("home", MODE_PRIVATE).getString("recommendation_plugin", "") ?: ""
        chartPluginId = getSharedPreferences("home", MODE_PRIVATE).getString("chart_plugin", "") ?: ""
        setContent {
            val config = LocalConfiguration.current
            val baseDensity = LocalDensity.current
            val containerSize = LocalWindowInfo.current.containerSize
            val profile = remember(config, containerSize) {
                val device = resolveDeviceProfile(this@MainActivity, config)
                device.copy(uhdWindow = device.isTv && containerSize.isUhdWindow()).also { activeDeviceProfile = it }
            }
            val effectiveDensity = remember(profile, baseDensity, config, containerSize) {
                // TV apps can have a 1080p window even with a UHD panel.
                if (profile.isTv) resolveEffectiveDensity(this@MainActivity, profile, baseDensity, containerSize)
                else resolveEffectiveDensity(this@MainActivity, profile, baseDensity)
            }
            val prismDensityOverride = if (kotlin.math.abs(effectiveDensity.density - baseDensity.density) > 0.001f) effectiveDensity else null
            LaunchedEffect(profile.isTv) {
                WindowCompat.setDecorFitsSystemWindows(window, profile.isTv)
            }
            CompositionLocalProvider(
                LocalDensity provides effectiveDensity,
                LocalPrismDensity provides prismDensityOverride,
                LocalDeviceProfile provides profile,
            ) {
                MaterialTheme {
                    if (appReady) PrismApp()
                    else CompositionLocalProvider(LocalPrismColors provides prismColors(theme)) {
                        PrismBackground {
                            AuraBrand(Modifier.align(Alignment.Center))
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            snapshotFlow {
                val (hasQueue, canPrev, canNext) = computeSessionQueueState()
                listOf(controller, hasQueue, canPrev, canNext)
            }.distinctUntilChanged().collect {
                syncSessionQueueState()
            }
        }
        lifecycleScope.launch {
            localLoad?.await()?.let { (loadedLibrary, saved) ->
                library = loadedLibrary
                // The service may already own the queue when the activity is recreated.
                if (queue.isEmpty() && saved != null) {
                    queue = saved.songs
                    queueIndex = saved.index
                    ActiveQueue.radio = saved.radio
                    ActiveQueue.radioRecent = saved.radioRecent
                    ActiveQueue.order = ActiveQueue.order.restored(saved.shuffleOrder, saved.index,
                        playMode == PlaybackMode.SHUFFLE && !saved.radio)
                    positionMs = saved.position
                    if (saved.finished) {
                        durationMs = saved.position
                        playbackPhase = PlaybackPhase.Finished
                    } else resumePending = saved.position
                }
            }
            pluginLoad?.await()?.let { plugins = it }
            if (pendingOpenPlayer) {
                pendingOpenPlayer = false
                openPlayerFromSessionIntent()
            }
            appReady = true
        }
    }

    internal fun startPlaybackAndMaintenance() {
        if (firstFrameDrawn || isDestroyed) return
        firstFrameDrawn = true
        val restoringQueue = resumePending >= 0
        connect()
        if (!restoringQueue) playbackSong()?.let { song ->
            /* 重建时后台服务仍在播这首歌：校准要和歌曲身份一起恢复，不能回默认 0。 */
            lyricCalibrationMs = LyricCalibration.load(this@MainActivity, song.key)
            plugins.state.value.plugins.firstOrNull { it.id == song.pluginId }?.let { loadLyrics(it, song) }
        }
        lifecycleScope.launch(Dispatchers.IO) { AppPlugins.schedule(this@MainActivity) }
        lifecycleScope.launch {
            delay(10_000)
            if (updateJob?.isActive != true) updateJob = lifecycleScope.launch { appUpdates.check() }
        }
        lifecycleScope.launch {
            var nextResumeSave = android.os.SystemClock.elapsedRealtime() + 15_000L
            while (isActive) {
                val p = controller
                /* While a restored track is still being prepared, the controller reports 0 and
                   would overwrite the saved position with it. */
                if (p != null && ActiveQueue.attempt.accepts(p.currentMediaItem?.mediaId)) {
                    positionMs = trustedPosition(p)
                    val duration = p.duration
                    if (duration > 0 && playbackState == Player.STATE_READY && qualitySwap?.replaced != true && recovery?.ready == null) {
                        if (durationMs != duration) durationMs = duration
                    }
                    if (playbackPhase != PlaybackPhase.Finished && playbackPhase != PlaybackPhase.Failed && resolving?.isActive != true) {
                        val livePlayWhenReady = p.playWhenReady
                        if (playing != livePlayWhenReady) playing = livePlayWhenReady
                    }
                    if (ActiveQueue.radio && p.isPlaying) ensureRadioTail()
                    if (ActiveQueue.personalRadar != null && p.isPlaying) ensurePersonalRadarTail()
                    checkPlaybackStall(p)
                    maybePreloadNext(p)
                }
                sampleListen(p)
                val now = android.os.SystemClock.elapsedRealtime()
                if (now >= nextResumeSave) {
                    saveResume()
                    nextResumeSave = now + 15_000L
                }
                val foreground = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
                val playerVisible = playerOpen && !playerScreenOff && activeMv == null
                val miniVisible = !playerOpen && activeMv == null && queue.getOrNull(queueIndex) != null
                delay(if (foreground && (playerVisible || miniVisible)) 500 else 1_000)
            }
        }
    }

    internal suspend fun sampleListen(player: Player?) {
        val song = queue.getOrNull(queueIndex)
        if (player?.isPlaying == true && song != null && (song.pluginId != "local" || song.data.optBoolean("persisted")) && song.key == loadedKey && resolving?.isActive != true) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (ActiveQueue.listenKey != song.key) {
                ActiveQueue.listenKey = song.key; ActiveQueue.listenMs = 0; ActiveQueue.listenCounted = false
                lastPlayingSample = 0
            }
            if (!ActiveQueue.listenCounted && lastPlayingSample > 0)
                ActiveQueue.listenMs += (now - lastPlayingSample).coerceIn(0, 1000)
            lastPlayingSample = now
            if (!ActiveQueue.listenCounted && ActiveQueue.listenMs >= 30_000) {
                ActiveQueue.listenCounted = true
                try {
                    library.recordListen(song,System.currentTimeMillis())
                    if (song.pluginId == tv.prism.fn.FnMusic.ID) tv.prism.fn.FnMusic.get(this).reportPlayed(song)
                }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { status = e.message ?: "收听记录保存失败" }
            }
        } else lastPlayingSample = 0
    }

    private fun computeSessionQueueState(): Triple<Boolean, Boolean, Boolean> {
        if (activeMv != null) return Triple(true, false, false)
        if (queue.isEmpty()) return Triple(false, false, false)
        val canPrev = if (ActiveQueue.radio) queueIndex > 0 else queue.size > 1
        val canNext = queue.size > 1 || ActiveQueue.radio || ActiveQueue.personalRadar?.hasMore == true
        return Triple(true, canPrev, canNext)
    }

    internal fun syncSessionQueueState(
        target: MediaController? = controller,
        overrideState: Triple<Boolean, Boolean, Boolean>? = null,
    ) {
        val c = target ?: return
        if (!c.isConnected) return
        val (hasQueue, canPrev, canNext) = overrideState ?: computeSessionQueueState()
        c.sendCustomCommand(
            playbackQueueStateCommand,
            Bundle().apply {
                putBoolean("hasQueue", hasQueue)
                putBoolean("canPrev", canPrev)
                putBoolean("canNext", canNext)
            },
        )
    }

    internal fun connect(retryPlayback: Boolean = false) {
        val previous = controller
        controller = null
        previous?.removeListener(listener)
        connection?.let(MediaController::releaseFuture)
        val appContext = applicationContext
        val future = MediaController.Builder(appContext, SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java)))
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (isDestroyed || isFinishing || this@MainActivity.controller !== controller) return
                    this@MainActivity.controller = null
                    playbackPhase = PlaybackPhase.Failed
                    playbackDetail = "播放器连接中断，按播放重新连接"
                    reportPlayback(playbackDetail)
                }

                override fun onCustomCommand(controller: MediaController, command: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
                    if (this@MainActivity.controller === controller) {
                        when (command.customAction) {
                            playbackAttemptCommand.customAction -> onAttemptEvent(args)
                            playbackSessionStepCommand.customAction -> {
                                val direction = args.getInt("direction", 0)
                                if (direction != 0) step(if (direction > 0) 1 else -1)
                            }
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }).buildAsync()
        connection = future
        future.addListener({
            if (connection !== future || isDestroyed) return@addListener
            try {
                val player = future.get()
                controller = player
                if (playbackDetail == "播放器连接中断，按播放重新连接" || playbackDetail.startsWith("播放器连接失败：")) {
                    playbackDetail = ""
                }
                player.addListener(listener)
                syncSessionQueueState(player)
                streamSeekable = player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                playing = player.playWhenReady
                playbackActive = player.isPlaying
                playbackState = player.playbackState
                applySuppressionReason(player.playbackSuppressionReason)
                if (ActiveQueue.attempt.accepts(player.currentMediaItem?.mediaId)) {
                    loadedKey = queue.getOrNull(queueIndex)?.key.orEmpty()
                    listener.onTracksChanged(player.currentTracks)
                    if (playbackPhase == PlaybackPhase.Connecting) {
                        playbackPhase = if (playbackState == Player.STATE_READY) PlaybackPhase.Ready else PlaybackPhase.Buffering
                    }
                    if (playbackState == Player.STATE_ENDED) finishCurrentTrack()
                } else if (playbackPhase == PlaybackPhase.Connecting) playbackPhase = PlaybackPhase.Idle
                /* Restore paused: reopening the app should show where you stopped, not start
                   talking to the room on its own. */
                val at = resumePending
                if (at >= 0 && queue.isNotEmpty()) {
                    resumePending = -1
                    playAt(queueIndex, openPlayer = false, autoplay = retryPlayback, startAt = at)
                } else if (retryPlayback && queue.isNotEmpty()) {
                    playAt(queueIndex, openPlayer = false, startAt = positionMs, sourceSong = playbackSong())
                }
                syncSessionQueueState(player)
            } catch (e: Exception) {
                playbackPhase = PlaybackPhase.Failed
                playbackDetail = "播放器连接失败：${e.cause?.message ?: e.message}"
                reportPlayback(playbackDetail)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    internal fun searchUsingSubscription(url: String) {
        val current = plugins.state.value
        require(url in current.subscriptions) { "订阅已移除" }
        searchUsingSources(current.plugins.filter { it.origin == url || (it.origin.isBlank() && it.url == url) }.mapTo(linkedSetOf()) { it.id })
    }

    internal fun searchUsingSources(ids: Set<String>) {
        check(!busy) { "请等待当前操作完成后再切换音源" }
        val sources = plugins.state.value.plugins.filter { it.id in ids && it.enabled && it.capabilities.has("search") }
        // An empty filter means ALL sources; never turn a disabled/removed group into that scope.
        require(sources.isNotEmpty()) { "没有已启用且支持搜索的音源" }
        searchSources = sources.mapTo(linkedSetOf()) { it.id }
        selectedPlugin = sources.first().id
        val types = searchTypeChoices(sources)
        if (types.none { it.first == searchType }) searchType = types.firstOrNull()?.first ?: "music"
        searchViewModel.clearResults()
        page = "search"; playerOpen = false; focusSearchResults = false
        if (searchTerm.isNotBlank()) search(searchTerm, focusResults = false)
    }

    internal fun search(query: String, append: Boolean = false, focusResults: Boolean = true, navigating: Boolean = false) {
        val requestedType = searchType
        val sources = searchSources
        searchSession.search(
            query, requestedType,
            plugins.state.value.plugins.filter { it.enabled && (sources.isEmpty() || it.id in sources) },
            append, navigating, deferSubmission = false,
            initialPage = SearchResultsPage(results, entities, searchViewModel.nextPages),
            onAccepted = {
                if (!append) {
                    val term = query.trim()
                    val previous = searchHistory[requestedType].orEmpty()
                    val updated = (listOf(term) + previous.filterNot { it.equals(term, ignoreCase = true) }).take(30)
                    if (updated != previous) {
                        searchHistory = searchHistory + (requestedType to updated)
                        saveSearchHistory()
                    }
                    focusSearchResults = focusResults
                }
            },
        )
    }

    internal fun captureBrowse(): BrowseSnapshot? = browseItem?.let { item ->
        BrowseSnapshot(browseTitle, browseKind, item, browsePluginId, browseSongs, browsePage,
            browseMore, browseStatus, browseAlbums, browseInfo)
    }

    internal fun restoreBrowse(snapshot: BrowseSnapshot) {
        browseTitle = snapshot.title
        browseKind = snapshot.kind
        browseItem = snapshot.item
        browsePluginId = snapshot.pluginId
        browseSongs = snapshot.songs
        browsePage = snapshot.page
        browseMore = snapshot.more
        browseStatus = snapshot.status
        browseAlbums = snapshot.albums
        browseInfo = snapshot.info
        browseAlbumStatus = ""
        browseLoading = false
        browseAlbumLoading = false
    }

    /* Back leaves the detail, not the page the detail happened to live on: the snapshot is
       whatever the user was looking at when the detail opened. */
    internal fun clearBrowse() {
        browseJob?.cancel()
        browseAlbumJob?.cancel()
        browseGeneration++
        browseLoading = false
        browseAlbumLoading = false
        browseItem = null
        browseAlbums = emptyList()
        browseInfo = null
        browseStack.clear()
        playerMenuRestoreRow = null
        pendingReturnFocus = ""
    }

    internal fun leaveBrowse() {
        browseJob?.cancel()
        browseAlbumJob?.cancel()
        browseGeneration++
        browseLoading = false
        browseAlbumLoading = false
        val previous = browseStack.removeLastOrNull()
        browseItem = null
        browseAlbums = emptyList()
        browseInfo = null
        browseAlbumStatus = ""
        pendingReturnFocus = previous?.focusKey.orEmpty()
        if (previous == null) { page = browseReturnPage; return }
        previous.browse?.let { restoreBrowse(it) }
        playerMenuRestoreRow = previous.playerMenuRow
        page = previous.page
        playerOpen = previous.playerOpen
    }

    internal fun openBrowse(plugin: Plugin, item: JSONObject, kind: String, originFocus: String? = null, playerMenuRow: String? = null) {
        browseJob?.cancel()
        browseAlbumJob?.cancel()
        browseGeneration++
        browseLoading = false
        browseAlbumLoading = false
        val nested = page == "discover" && browseItem != null
        /* Whatever opened this detail is the card Back should return to. A detail opened from
           the player is different: Back restores the player, not a card. A detail opened from a
           song row passes that row's key so Back lands on the row instead of a card that may
           not even be in the parent list. */
        val returnFocus = when {
            playerOpen -> ""
            originFocus != null -> originFocus
            else -> "$kind:${plugin.id}:${item.optString("id")}"
        }
        pendingReturnFocus = ""
        if (nested) browseStack.addLast(BrowseReturn(page, playerOpen, captureBrowse(), returnFocus, if (playerOpen) playerMenuRow else null))
        else {
            browseStack.clear()
            browseStack.addLast(BrowseReturn(page, playerOpen, null, returnFocus, if (playerOpen) playerMenuRow else null))
        }
        if (!nested) browseReturnPage = page
        playerOpen = false
        browseTitle = item.optString("title").ifBlank { item.optString("name").ifBlank { "详情" } }
        browseKind = kind
        browseItem = item
        browsePluginId = plugin.id
        browseSongs = emptyList()
        browseAlbums = emptyList()
        browseInfo = null
        browsePage = 1
        browseMore = false
        browseLoading = true
        browseStatus = "正在加载…"
        browseAlbumStatus = if (kind == "artist") "正在加载专辑…" else ""
        page = "discover"
        if (kind == "artist") loadBrowseAlbums()
        loadBrowse(false)
    }

    internal fun loadBrowse(append: Boolean) {
        val item = browseItem ?: return
        val plugin = plugins.state.value.plugins.firstOrNull { it.id == browsePluginId } ?: run {
            browseLoading = false
            browseStatus = "音源已移除"
            return
        }
        if (browseJob?.isActive == true) return
        val generation = browseGeneration
        browseJob = lifecycleScope.launch {
            browseLoading = true
            browseStatus = "正在加载…"
            try {
                val nextPage = if (append) browsePage + 1 else 1
                val method = when (browseKind) { "artist" -> "getArtistWorks"; "album" -> "getAlbumInfo"; else -> "getMusicSheetInfo" }
                val loaded = plugins.client.callPage(plugin, method, nextPage, if (browseKind == "artist") "data" else "musicList") { page ->
                    val args = JSONArray().put(item).put(page)
                    if (browseKind == "artist") args.put("music")
                    args
                }
                if (generation != browseGeneration) return@launch
                val result = loaded.response
                val items = if (browseKind == "artist") result.optJSONArray("data") else result.optJSONArray("musicList")
                val count = items?.length() ?: 0
                val songs = (0 until minOf(count, 200)).mapNotNull { items?.optJSONObject(it)?.let(plugin::song) }
                browseSongs = if (append) browseSongs + songs else songs
                if (!append) {
                    val info = mergeBrowseDetailMetadata(browseKind, item, result)
                    browseItem = info
                    browseInfo = info
                    browseTitle = info.optString("title").ifBlank { info.optString("name").ifBlank { browseTitle } }
                }
                browsePage = loaded.number
                browseMore = !result.optBoolean("isEnd", true)
                browseStatus = if (browseSongs.isEmpty()) { if (browseMore) "本页暂无歌曲，可继续加载" else "暂无歌曲" } else ""
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { browseStatus = "加载失败：${e.message ?: "未知错误"}" }
            finally { if (generation == browseGeneration) browseLoading = false }
        }
    }

    internal fun loadBrowseAlbums() {
        val item = browseItem ?: return
        if (browseKind != "artist" || browseAlbumLoading) return
        val plugin = plugins.state.value.plugins.firstOrNull { it.id == browsePluginId } ?: return
        val generation = browseGeneration
        browseAlbumJob = lifecycleScope.launch {
            browseAlbumLoading = true
            try {
                val result = plugins.client.call(plugin.source, plugin.variables, "getArtistWorks",
                    JSONArray().put(item).put(1).put("album"), plugin.id) as? JSONObject ?: error("音源未返回专辑")
                val data = result.optJSONArray("data") ?: JSONArray()
                val raw = (0 until minOf(data.length(), 60)).mapNotNull { data.optJSONObject(it) }
                val albums = raw.filter(::isAlbumShaped)
                browseAlbums = albums
                browseAlbumStatus = if (albums.isEmpty() && raw.isNotEmpty()) "该音源把歌曲当作歌手作品返回，未显示为专辑" else ""
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {
                /* A source without album works is not an error on this page; the row disappears. */
                browseAlbums = emptyList()
                browseAlbumStatus = ""
            } finally { if (generation == browseGeneration) browseAlbumLoading = false }
        }
    }

    internal fun supportsSubjectSearch(plugin: Plugin?, kind: String): Boolean =
        plugin?.supportsSearchType(kind) == true

    /* Rows above the first song in the detail LazyColumn: the hero, an optional artist album
       shelf (header + one row), then the song shelf header. Needed to scroll back to a row. */
    internal fun detailSongRowOffset(): Int =
        2 + if (browseKind == "artist" && (browseAlbums.isNotEmpty() || browseAlbumStatus.isNotBlank())) 2 else 0

    internal fun normalizedName(value: String): String =
        value.lowercase().replace(Regex("[\\s·・/\\\\|（）()\\[\\]【】《》<>-]"), "")

    internal fun leaveRadio() {
        if (ActiveQueue.radio && playMode == PlaybackMode.SHUFFLE)
            ActiveQueue.order = ActiveQueue.order.randomized(queueIndex)
        ActiveQueue.radio = false
        radioJob?.cancel(); radioAdvanceJob?.cancel()
    }

    internal fun leavePersonalRadar() {
        ActiveQueue.personalRadar = null
        personalRadarJob?.cancel()
        personalRadarAdvanceJob?.cancel()
        personalRadarJob = null
        personalRadarAdvanceJob = null
        personalRadarLoading = false
    }

    internal fun playQueue(
        songs: List<Song>,
        index: Int = 0,
        radio: Boolean = false,
        radarSession: PersonalRadarSession? = null,
    ) {
        if (songs.isEmpty()) return
        if (!radio) leaveRadio()
        if (radarSession == null || radio) leavePersonalRadar()
        else {
            personalRadarJob?.cancel()
            personalRadarAdvanceJob?.cancel()
            personalRadarRetryAt = 0L
        }
        phoneQueueOffset = -1
        clearPreload()
        ActiveQueue.replace(songs, index, radio, playMode == PlaybackMode.SHUFFLE, radarSession = radarSession)
        syncSessionQueueState()
        playAt(index, restart = true)
    }

    internal fun playPersonalRadar(
        plugin: Plugin,
        songs: List<Song>,
        startIndex: Int = 0,
        loadedPage: Int = 1,
        hasMore: Boolean = true,
        shuffle: Boolean = false,
    ) {
        if (songs.isEmpty()) return
        leaveRadio()
        val mode = if (shuffle) PlaybackMode.SHUFFLE else PlaybackMode.SEQUENTIAL
        playMode = mode
        getSharedPreferences("playback", MODE_PRIVATE).edit { putString("mode", mode.id) }
        val resolvedIndex = if (shuffle && startIndex < 0) songs.indices.random() else startIndex.coerceIn(0, songs.lastIndex)
        val session = PersonalRadarSession(
            pluginId = plugin.id,
            revision = plugins.accountFeedSessionRevision(plugin),
            nextPage = (loadedPage + 1).coerceAtLeast(1),
            hasMore = hasMore,
            sourceName = plugin.displayName,
        )
        playQueue(songs, index = resolvedIndex, radio = false, radarSession = session)
        if (queue.size - queueIndex <= 3) ensurePersonalRadarTail()
    }

    internal fun playCollection(songs: List<Song>, shuffle: Boolean = false, startIndex: Int = -1) {
        if (songs.isEmpty()) return
        updatePreference("mode", (if (shuffle) PlaybackMode.SHUFFLE else PlaybackMode.SEQUENTIAL).id)
        val index = when {
            startIndex in songs.indices -> startIndex
            shuffle -> songs.indices.random()
            else -> 0
        }
        playQueue(songs, index)
    }

    /* A single pick joins the listening context instead of replacing it: insert right after
       the current track and play it, so 上一首 is still what you were hearing. */
    internal fun playSingle(song: Song) {
        leaveRadio()
        leavePersonalRadar()
        if (queue.isEmpty()) { playQueue(listOf(song)); return }
        playAt(ActiveQueue.placeForImmediatePlayback(song))
    }

    internal fun playAlternateSource(
        original: Song,
        candidateSong: Song,
        matchesRecording: Boolean = false,
        targetQueueIndex: Int = -1,
        preservePauseState: Boolean = false,
    ) {
        if (controller == null) {
            reportPlayback("播放器未连接")
            return
        }
        radioAdvanceJob?.cancel()
        val exactRecording = matchesRecording || sameRecording(original, candidateSong)
        val selectedSource = candidateSong.takeUnless { it.key == original.key }
        if (exactRecording && selectedSource == null) {
            pinnedSources.unpin(original.key)
        }
        val activeIndex = when {
            targetQueueIndex in queue.indices && queue[targetQueueIndex].key == original.key -> targetQueueIndex
            queue.getOrNull(queueIndex)?.key == original.key -> queueIndex
            else -> -1
        }
        if (activeIndex >= 0 && activeIndex == queueIndex) {
            val at = if (!exactRecording || playbackPhase == PlaybackPhase.Finished) 0L else trustedPosition()
            val shouldPlay = if (preservePauseState && exactRecording) {
                playing || playbackPhase == PlaybackPhase.Failed || playbackPhase == PlaybackPhase.Finished
            } else true
            playAt(
                queueIndex,
                openPlayer = playerOpen,
                autoplay = shouldPlay,
                startAt = at,
                sourceSong = selectedSource,
                restart = true,
                pinSource = exactRecording && selectedSource != null,
            )
            return
        }
        val target = when {
            activeIndex >= 0 -> activeIndex
            queue.isEmpty() -> {
                leaveRadio()
                phoneQueueOffset = -1
                clearPreload()
                ActiveQueue.replace(listOf(original), 0, false, playMode == PlaybackMode.SHUFFLE)
                0
            }
            else -> {
                leaveRadio()
                ActiveQueue.placeForImmediatePlayback(original)
            }
        }
        playAt(
            target,
            openPlayer = playerOpen || activeIndex < 0,
            autoplay = true,
            startAt = 0L,
            sourceSong = selectedSource,
            restart = true,
            pinSource = exactRecording && selectedSource != null,
        )
    }

    internal fun enqueueSong(song: Song, next: Boolean) {
        if (!ActiveQueue.enqueue(song, next)) {
            status = "这首歌已是当前曲目"
            return
        }
        clearPreload()
        syncSessionQueueState()
        saveResume()
        status = "${if (next) "已设为下一首" else "已添加到播放队列"}：${song.title}"
    }

    internal fun partySearch(clientId: String, query: String, append: Boolean = false) {
        val searchState = partySearchFor(clientId)
        val sources = searchState.sources
        searchState.session.search(
            query = query,
            type = "music",
            selected = plugins.state.value.plugins.filter { it.enabled && (sources.isEmpty() || it.id in sources) },
            append = append,
            navigating = false,
            deferSubmission = false,
            initialPage = SearchResultsPage(songs = searchState.results, nextPages = searchState.nextPages),
            onAccepted = {},
        )
    }

    internal fun changePartySearchSource(clientId: String, id: String) {
        val searchState = partySearchFor(clientId)
        require(!searchState.busy) { "正在搜索，请稍后再切换音源" }
        if (id.isEmpty()) {
            searchState.sources = emptySet()
        } else {
            plugins.state.value.plugins.firstOrNull { it.id == id && it.enabled } ?: error("这个音源不存在或已停用")
            searchState.sources = if (id in searchState.sources) searchState.sources - id else searchState.sources + id
        }
        searchState.results = emptyList()
        searchState.nextPages = emptyMap()
        if (searchState.term.isNotBlank()) partySearch(clientId, searchState.term)
    }

    private fun truncateGuestName(raw: String, maxCodePoints: Int = 12): String {
        val text = raw.trim()
        if (text.codePointCount(0, text.length) <= maxCodePoints) return text
        return text.substring(0, text.offsetByCodePoints(0, maxCodePoints))
    }

    internal fun enqueuePartySong(song: Song, next: Boolean, guest: String, clientId: String = "") {
        if (ActiveQueue.radio) leaveRadio()
        if (ActiveQueue.personalRadar != null) leavePersonalRadar()
        val cleanGuest = truncateGuestName(guest, 12)
        if (partyRequesters.size > 128) {
            val activeKeys = queue.mapTo(HashSet()) { it.key }
            partyRequesters.keys.retainAll(activeKeys)
            partyRequesterClients.keys.retainAll(activeKeys)
        }
        val wasEmpty = queue.isEmpty()
        val wasFinished = playbackPhase == PlaybackPhase.Finished
        if (wasEmpty) {
            if (cleanGuest.isNotEmpty()) partyRequesters[song.key] = cleanGuest else partyRequesters.remove(song.key)
            if (clientId.isNotBlank()) partyRequesterClients[song.key] = clientId else partyRequesterClients.remove(song.key)
            playQueue(listOf(song))
            partyRequestNotice = PartyRequestNotice(++partyRequestToken, song.title, song.artist, cleanGuest, next = false)
            return
        }
        if (!ActiveQueue.enqueue(song, next)) {
            error("《${song.title}》正在播放中")
        }
        if (cleanGuest.isNotEmpty()) partyRequesters[song.key] = cleanGuest else partyRequesters.remove(song.key)
        if (clientId.isNotBlank()) partyRequesterClients[song.key] = clientId else partyRequesterClients.remove(song.key)
        clearPreload()
        syncSessionQueueState()
        saveResume()
        if (wasFinished) {
            val target = queue.indexOfFirst { it.key == song.key }
            if (target >= 0) playAt(target, openPlayer = false)
        }
        partyRequestNotice = PartyRequestNotice(++partyRequestToken, song.title, song.artist, cleanGuest, next = next)
    }

    internal fun removeQueueItem(index: Int) {
        if (index !in queue.indices) return
        val removedKey = queue.getOrNull(index)?.key
        clearPreload()
        val autoplay = controller?.playWhenReady == true
        val removingCurrent = index == queueIndex
        val stopAtTail = removingCurrent && index == queue.lastIndex && playMode == PlaybackMode.SEQUENTIAL && !ActiveQueue.radio
        val following = if (removingCurrent && playMode == PlaybackMode.SHUFFLE && !ActiveQueue.radio && queue.size > 1)
            nextIndex(1) else null
        ActiveQueue.removeAt(index)
        if (phoneQueueOffset >= queue.size) {
            phoneQueueOffset = if (queue.isEmpty()) -1 else 0
        }
        if (removedKey != null && queue.none { it.key == removedKey }) {
            partyRequesters.remove(removedKey)
            partyRequesterClients.remove(removedKey)
        }
        when {
            queue.isEmpty() || stopAtTail -> {
                autoSkipToken++
                resolving?.cancel(); streamSwap?.cancel(); lyricJob?.cancel(); lyricToken++
                qualitySwap = null; qualitySwitching = ""
                recovery?.ready?.cancel(); recovery = null
                leaveRadio()
                leavePersonalRadar()
                queueIndex = queue.lastIndex
                ActiveQueue.source = null
                lyrics = emptyList(); lyricStatus = LyricStatus.Empty()
                positionMs = 0; durationMs = 0
                playbackPhase = PlaybackPhase.Idle
                playbackDetail = ""
                resetStream(controller)
                if (queue.isNotEmpty()) reportPlayback("已停止，按播放从当前曲目继续")
            }
            index < queueIndex -> queueIndex -= 1
            removingCurrent -> {
                queueIndex = following?.let { it - if (it > index) 1 else 0 } ?: index.coerceAtMost(queue.lastIndex)
                playAt(queueIndex, openPlayer = false, autoplay = autoplay)
            }
        }
        syncSessionQueueState()
        saveResume()
    }

    /** Fetch independently of the discovery page, so FM also works directly from the home card. */
    internal suspend fun radioCandidates(): Pair<List<Song>, Boolean> {
        val installed = plugins.state.value.plugins
        val recommendation = Discovery.select(installed, recommendationPluginId) { it.recommendations }
        val chartSource = Discovery.select(installed, chartPluginId) { it.charts }
        val activeIds = installed.filter { it.enabled }.map { it.id }.toSet()
        val candidates = discoverySession.chartPreviews.values.flatten().filter { it.pluginId in activeIds }.toMutableList()
        var failed = false
        suspend fun request(plugin: Plugin, method: String, args: JSONArray = JSONArray()) =
            plugins.client.call(plugin.source, plugin.variables, method, args, plugin.id)
        val completed = kotlinx.coroutines.withTimeoutOrNull(12_000) {
            if (recommendation != null) try {
                val ownsCache = discoverySession.recommendationContext.startsWith("${recommendation.id}|")
                val tag = if (ownsCache) discoverySession.recommendationTag else JSONObject().put("id", "").put("title", "推荐")
                val sheets = if (ownsCache && discoverySession.recommendations.isNotEmpty()) discoverySession.recommendations else {
                    val result = request(recommendation, "getRecommendSheetsByTag", JSONArray().put(tag).put(1)) as? JSONObject
                    val data = result?.optJSONArray("data") ?: JSONArray()
                    (0 until minOf(data.length(), 100)).mapNotNull { data.optJSONObject(it) }
                }
                val sheet = sheets.filterNot { "${recommendation.id}:${it.optString("id")}" in radioSheets }.ifEmpty { sheets }.randomOrNull()
                if (sheet != null) {
                    val result = request(recommendation, "getMusicSheetInfo", JSONArray().put(sheet).put(1)) as? JSONObject
                    val songs = result?.optJSONArray("musicList") ?: error("歌单没有返回曲目")
                    candidates += (0 until minOf(songs.length(), 100)).mapNotNull { songs.optJSONObject(it)?.let(recommendation::song) }
                    radioSheets += "${recommendation.id}:${sheet.optString("id")}"; while (radioSheets.size > 12) radioSheets.removeAt(0)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { failed = true }
            if (candidates.isEmpty() && chartSource != null) try {
                val chart = discoverySession.charts.firstOrNull() ?: (request(chartSource, "getTopLists") as? JSONArray)?.let { groups ->
                    (0 until minOf(groups.length(), 30)).firstNotNullOfOrNull { groups.optJSONObject(it)?.optJSONArray("data")?.optJSONObject(0) }
                }
                if (chart != null) candidates += discoverySession.fetchChart(chartSource, chart).take(100)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { failed = true }
            true
        } ?: false
        val enabled = plugins.state.value.plugins.filter { it.enabled }.map { it.id }.toSet()
        return candidates.filter { it.pluginId in enabled } to (failed || !completed)
    }

    internal fun startFnRoam(restart: Boolean = false, keepCurrent: Boolean = false) {
        if (!restart && ActiveQueue.radio && queue.isNotEmpty() && queue.getOrNull(queueIndex)?.pluginId == tv.prism.fn.FnMusic.ID) {
            playerOpen = true
            if (controller?.currentMediaItem != null && playbackState != Player.STATE_ENDED) controller?.play()
            else if (playbackState == Player.STATE_ENDED) step(1) else playAt(queueIndex)
            return
        }
        if (radioLoading) return
        leavePersonalRadar()
        radioAdvanceJob?.cancel()
        radioJob = lifecycleScope.launch {
            radioLoading = true
            radioStatus = "飞牛漫游 正在开启…"
            try {
                val continuing = queue.getOrNull(queueIndex)?.takeIf {
                    keepCurrent && it.key == loadedKey && playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED
                }
                val excluded = buildSet {
                    continuing?.let { add(it.key) }
                    if (restart) queue.getOrNull(queueIndex)?.let { add(it.key) }
                    addAll(ActiveQueue.radioRecent)
                }
                val songs = tv.prism.fn.FnMusic.get(this@MainActivity).roamBatch(count = 12, excludeKeys = excluded)
                if (songs.isEmpty()) {
                    radioStatus = "飞牛曲库暂无可漫游曲目"
                } else {
                    radioStatus = "飞牛曲库漫游中 · 无限续播"
                    radioRetryAt = 0L
                    if (continuing != null) {
                        ActiveQueue.radio = true
                        val identity = Discovery.radioIdentity(continuing)
                        ActiveQueue.radioRecent = (ActiveQueue.radioRecent.filterNot { it == identity } + identity).takeLast(80)
                        queue = listOf(continuing) + songs.filterNot { it.key == continuing.key }
                        queueIndex = 0
                        saveResume()
                    } else {
                        playQueue(songs, radio = true)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                radioStatus = "飞牛漫游暂不可用，请检查服务器连接"
            } finally {
                radioLoading = false
            }
        }
    }

    internal fun startRadio(restart: Boolean = false, keepCurrent: Boolean = false) {
        val fnActive = runCatching { tv.prism.fn.FnMusic.get(this).activeId != null }.getOrDefault(false)
        val inFnContext = page in setOf("fnmusic", "fncatalog", "fnsearch", "fnmine", "fnsettings") ||
            queue.getOrNull(queueIndex)?.pluginId == tv.prism.fn.FnMusic.ID ||
            (fnActive && plugins.state.value.plugins.none { it.enabled })
        if (fnActive && inFnContext) {
            startFnRoam(restart = restart, keepCurrent = keepCurrent)
            return
        }
        if (!restart && ActiveQueue.radio && queue.isNotEmpty()) {
            playerOpen = true
            if (controller?.currentMediaItem != null && playbackState != Player.STATE_ENDED) controller?.play()
            else if (playbackState == Player.STATE_ENDED) step(1) else playAt(queueIndex)
            return
        }
        if (radioLoading) return
        leavePersonalRadar()
        radioAdvanceJob?.cancel()
        radioJob = lifecycleScope.launch {
            radioLoading = true
            radioStatus = "极光电台 正在开启…"
            try {
                val (candidates, failed) = radioCandidates()
                val local = Discovery.localSongs(library.state.value, plugins.state.value.plugins)
                val continuing = queue.getOrNull(queueIndex)?.takeIf {
                    keepCurrent && it.key == loadedKey && playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED
                }
                val current = (continuing ?: queue.getOrNull(queueIndex)?.takeIf { ActiveQueue.radio })?.let(Discovery::radioIdentity)
                val songs = Discovery.radio(local, candidates, recent = ActiveQueue.radioRecent,
                    excluded = setOfNotNull(current)).ifEmpty {
                    Discovery.radio(local, candidates, recent = ActiveQueue.radioRecent)
                }
                if (songs.isEmpty()) {
                    radioStatus = if (failed) "发现内容暂不可用；可先收藏歌曲，再试一次" else "收藏歌曲，或添加提供推荐歌单／榜单的音源后开启极光电台"
                } else {
                    radioStatus = if (failed) "发现内容暂不可用，先听熟悉的旋律" else "熟悉的旋律，穿插一些新发现"
                    radioRetryAt = 0L
                    if (continuing != null) {
                        ActiveQueue.radio = true
                        val identity = Discovery.radioIdentity(continuing)
                        ActiveQueue.radioRecent = (ActiveQueue.radioRecent.filterNot { it == identity } + identity).takeLast(80)
                        queue = listOf(continuing) + songs.filterNot { Discovery.radioIdentity(it) == Discovery.radioIdentity(continuing) }
                        queueIndex = 0
                        saveResume()
                    } else playQueue(songs, radio = true)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { radioStatus = "电台暂不可用，请稍后重试" }
            finally { radioLoading = false }
        }
    }

    internal fun ensureRadioTail(force: Boolean = false): Job? {
        if (!ActiveQueue.radio || queue.isEmpty()) return null
        if (radioJob?.isActive == true) return radioJob
        if (!force && (queue.size - queueIndex > 5 || android.os.SystemClock.elapsedRealtime() < radioRetryAt)) return null
        radioJob = lifecycleScope.launch {
            radioLoading = true
            try {
                val isFnQueue = queue.getOrNull(queueIndex)?.pluginId == tv.prism.fn.FnMusic.ID ||
                    queue.any { it.pluginId == tv.prism.fn.FnMusic.ID }
                if (isFnQueue && runCatching { tv.prism.fn.FnMusic.get(this@MainActivity).activeId != null }.getOrDefault(false)) {
                    val pendingKeys = queue.drop(queueIndex.coerceAtLeast(0)).map { it.key }.toSet()
                    val added = tv.prism.fn.FnMusic.get(this@MainActivity).roamBatch(count = 10, excludeKeys = pendingKeys)
                    if (!ActiveQueue.radio) return@launch
                    if (added.isNotEmpty()) {
                        val drop = (queueIndex - 10).coerceAtLeast(0)
                        queue = queue.drop(drop) + added
                        queueIndex -= drop
                        radioStatus = "飞牛曲库漫游中 · 无限续播"
                        saveResume()
                    } else {
                        radioStatus = "暂时没有更多可漫游曲目"
                    }
                    radioRetryAt = android.os.SystemClock.elapsedRealtime() + 20_000
                    return@launch
                }
                val (candidates, failed) = radioCandidates()
                if (!ActiveQueue.radio) return@launch
                val local = Discovery.localSongs(library.state.value, plugins.state.value.plugins)
                val pending = queue.drop(queueIndex.coerceAtLeast(0)).map(Discovery::radioIdentity).toSet()
                val added = Discovery.radio(local, candidates, recent = ActiveQueue.radioRecent, excluded = pending, limit = 30)
                if (added.isNotEmpty()) {
                    val drop = (queueIndex - 10).coerceAtLeast(0)
                    queue = queue.drop(drop) + added; queueIndex -= drop
                    radioStatus = if (failed) "发现内容暂不可用，继续收听熟悉的旋律" else "熟悉的旋律，穿插一些新发现"
                    saveResume()
                } else radioStatus = "暂时没有更多曲目，可添加音源或收藏后再试"
                radioRetryAt = android.os.SystemClock.elapsedRealtime() + 30_000
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { radioStatus = "续曲暂不可用，已保留当前队列"; radioRetryAt = android.os.SystemClock.elapsedRealtime() + 30_000 }
            finally { radioLoading = false }
        }
        return radioJob
    }

    internal fun ensurePersonalRadarTail(force: Boolean = false): Job? {
        val session = ActiveQueue.personalRadar ?: return null
        if (!session.hasMore || queue.isEmpty()) return null
        if (personalRadarJob?.isActive == true) return personalRadarJob
        val remaining = if (playMode == PlaybackMode.SHUFFLE) {
            val order = playbackIndices()
            val pos = order.indexOf(queueIndex)
            if (pos >= 0) order.size - pos else queue.size - queueIndex
        } else {
            queue.size - queueIndex
        }
        if (!force && (remaining > 3 || android.os.SystemClock.elapsedRealtime() < personalRadarRetryAt)) return null
        val plugin = plugins.state.value.plugins.firstOrNull { it.id == session.pluginId }
        if (plugin == null || !plugin.enabled || !plugin.capabilities.personalRadar ||
            plugins.accountFeedSessionRevision(plugin) != session.revision
        ) {
            reportPlayback("私人雷达已停止续播：音源配置或登录状态已变更")
            leavePersonalRadar()
            return null
        }
        personalRadarJob = lifecycleScope.launch {
            personalRadarLoading = true
            try {
                val recentWindow = if (playMode == PlaybackMode.SHUFFLE) {
                    val order = playbackIndices()
                    val pos = order.indexOf(queueIndex).coerceAtLeast(0)
                    order.drop((pos - 20).coerceAtLeast(0))
                        .mapNotNullTo(HashSet()) { queue.getOrNull(it)?.key }
                } else {
                    queue.drop((queueIndex - 20).coerceAtLeast(0)).mapTo(HashSet()) { it.key }
                }
                val added = mutableListOf<Song>()
                var currentNextPage = session.nextPage.coerceAtLeast(1)
                var currentHasMore = session.hasMore
                for (attempt in 0 until 2) {
                    if (!currentHasMore) break
                    val live = ActiveQueue.personalRadar
                    if (live == null || live.pluginId != session.pluginId || live.revision != session.revision) {
                        return@launch
                    }
                    val livePlugin = plugins.state.value.plugins.firstOrNull { it.id == session.pluginId }
                    if (livePlugin == null || !livePlugin.enabled || !livePlugin.capabilities.personalRadar ||
                        plugins.accountFeedSessionRevision(livePlugin) != session.revision
                    ) {
                        reportPlayback("私人雷达已停止续播：音源配置或登录状态已变更")
                        leavePersonalRadar()
                        return@launch
                    }
                    val batch = plugins.fetchPersonalRadarBatch(livePlugin, currentNextPage)
                    currentNextPage = (batch.loadedPage + 1).coerceAtLeast(currentNextPage + 1)
                    currentHasMore = batch.hasMore
                    batch.songs.forEach { song ->
                        if (recentWindow.add(song.key)) added += song
                    }
                    if (added.isNotEmpty()) break
                }
                val live = ActiveQueue.personalRadar
                if (live == null || live.pluginId != session.pluginId || live.revision != session.revision) {
                    return@launch
                }
                val livePlugin = plugins.state.value.plugins.firstOrNull { it.id == session.pluginId }
                if (livePlugin == null || !livePlugin.enabled || !livePlugin.capabilities.personalRadar ||
                    plugins.accountFeedSessionRevision(livePlugin) != session.revision
                ) {
                    reportPlayback("私人雷达已停止续播：音源配置或登录状态已变更")
                    leavePersonalRadar()
                    return@launch
                }
                if (added.isNotEmpty()) {
                    val batchToAppend = if (playMode == PlaybackMode.SHUFFLE) added.shuffled() else added
                    if (playMode == PlaybackMode.SHUFFLE) {
                        val order = playbackIndices()
                        val pos = order.indexOf(queueIndex)
                        if (pos > 15) {
                            val staleIndices = order.take(pos - 15)
                                .filter { it in queue.indices && it != queueIndex }
                                .distinct()
                                .sortedDescending()
                            staleIndices.forEach { removeIdx ->
                                ActiveQueue.removeAt(removeIdx)
                                if (removeIdx < queueIndex) queueIndex -= 1
                            }
                        }
                        queue = queue + batchToAppend
                    } else {
                        val drop = (queueIndex - 15).coerceAtLeast(0)
                        queue = queue.drop(drop) + batchToAppend
                        queueIndex -= drop
                    }
                    ActiveQueue.personalRadar = live.copy(nextPage = currentNextPage, hasMore = currentHasMore)
                    personalRadarRetryAt = 0L
                    saveResume()
                } else {
                    ActiveQueue.personalRadar = live.copy(nextPage = currentNextPage, hasMore = currentHasMore)
                    personalRadarRetryAt = android.os.SystemClock.elapsedRealtime() + 15_000
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                personalRadarRetryAt = android.os.SystemClock.elapsedRealtime() + 15_000
            } finally {
                personalRadarLoading = false
            }
        }
        return personalRadarJob
    }

    internal fun toggleFavorite(song: Song?, onSuccess: () -> Unit = {}, onFailure: (String) -> Unit = { status = it }) {
        if (song == null) return
        if (song.pluginId == "local" && !song.data.optBoolean("persisted")) onFailure("本地文件未获得长期授权，不能保存")
        else lifecycleScope.launch {
            try {
                if(song.pluginId==tv.prism.fn.FnMusic.ID) {
                    val fn=tv.prism.fn.FnMusic.get(this@MainActivity)
                    val enabled=!fn.isFavorite(song)
                    fn.favorite(song,enabled)
                    if(library.state.value.favorites.any { it.key==song.key }!=enabled) library.toggleFavorite(song)
                } else library.toggleFavorite(song)
                onSuccess()
            }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onFailure(e.message ?: "保存失败") }
        }
    }

    internal fun toggleSubject(pluginId: String, kind: String, item: JSONObject, sourceName: String,
                              onSuccess: (String) -> Unit = { status = it }, onFailure: (String) -> Unit = { status = it }) {
        lifecycleScope.launch {
            try {
                val subject = SavedSubject(pluginId, kind, item, sourceName)
                val wasSaved = library.state.value.subjects.any { it.key == subject.key }
                library.toggleSubject(subject)
                onSuccess(if (wasSaved) "已取消收藏" else "已收藏")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onFailure(e.message ?: "保存失败") }
        }
    }

    internal fun playAt(
        index: Int, openPlayer: Boolean = true, autoplay: Boolean = true, startAt: Long = 0L,
        autoSkip: Boolean = false, sourceSong: Song? = null, restart: Boolean = false,
        pinSource: Boolean = false,
    ) {
        val song = queue.getOrNull(index) ?: return
        val player = controller ?: run { reportPlayback("播放器未连接"); return }
        if (autoplay && activeMv != null) {
            activeMv = null
            activeMvSong = null
        }
        /* The loaded track needs no second pass: the audio is mid-phrase and its title is on
           screen, so re-picking it only moves the needle within the queue. */
        if (sourceSong == null && !restart && !autoSkip && startAt <= 0L && song.key == loadedKey &&
            playbackPhase == PlaybackPhase.Ready && ActiveQueue.attempt.accepts(player.currentMediaItem?.mediaId)) {
            resolving?.cancel()
            failedSongs.clear(); autoSkipToken++
            queueIndex = index
            if (openPlayer) playerOpen = true
            if (autoplay && !player.playWhenReady) player.play()
            reportPlayback(if (player.playWhenReady) "正在播放：${song.title}" else "已暂停：${song.title}")
            if (autoplay) lifecycleScope.launch { runCatching { library.record(song) } }
            return
        }
        /* A manual pick starts a fresh pass; an automatic skip is part of the current one. */
        if (!autoSkip) { failedSongs.clear(); autoSkipToken++ }
        val preloadedHit = preloadedNext?.takeIf {
            sourceSong == null && startAt <= 0L && !restart && it.song.key == song.key
        }
        if (openPlayer) playerOpen = true
        // Fast-path: if ExoPlayer already buffered the preloaded next item after the active track,
        // jump straight to it without resetting the player or wiping lyrics/cover.
        val preloadedIdx = if (preloadedHit != null && autoplay) player.indexOfMediaId(preloadedHit.item.mediaId) else -1
        if (preloadedHit != null && preloadedIdx > player.currentMediaItemIndex) {
            qualityNoticeJob?.cancel(); qualityNotice = ""
            recovery?.ready?.cancel(); recovery = null
            resolving?.cancel(); streamSwap?.cancel()
            qualitySwap = null; qualitySwitching = ""
            player.seekTo(preloadedIdx, 0L)
            if (!player.playWhenReady) player.play()
            adoptPreloadedTransition(preloadedHit, player.duration.coerceAtLeast(0L), expectedQueueIndex = index)
            return
        }
        val activePlugins = plugins.state.value.plugins
        val pinnedSong = if (sourceSong == null && song.pluginId != "local" && song.pluginId != tv.prism.fn.FnMusic.ID) {
            pinnedSources.resolve(song, activePlugins)
        } else null
        val usingPinned = pinnedSong != null
        val streamSong = sourceSong ?: pinnedSong ?: song
        val pinEligible = pinSource && streamSong.key != song.key
        seekHold.clear()
        streamFormat = ""
        streamFacts = AudioStreamFacts()
        auraBadgeRuntime = AuraBadgeRuntime()
        qualityNoticeJob?.cancel(); qualityNotice = ""
        playingQuality = ""
        recovery?.ready?.cancel()
        recovery = null
        ActiveQueue.source = if (streamSong.key != song.key) {
            PlayingSource(song.key, streamSong, pinEligible = pinEligible)
        } else null
        resolving?.cancel()
        streamSwap?.cancel()
        remintKey = ""
        lyricJob?.cancel()
        lyricToken++
        qualitySwap = null
        qualitySwitching = ""
        playbackDetail = ""
        playbackSuppressionReason = Player.PLAYBACK_SUPPRESSION_REASON_NONE
        playbackPhase = PlaybackPhase.Resolving
        resetStream(player)
        stallWatchdog.reset(song.key, clearRetries = true)
        if (preloadedHit?.lyricResolved != true) {
            currentLyricPayload = null
            lyricTranslating = false
            lyrics = emptyList()
            lyricStatus = LyricStatus.Loading
        }
        queueIndex = index
        /* The lyric clock starts at this song's zero; the previous song's tail must not be
           what the first lyric frames are measured against. */
        positionMs = startAt.coerceAtLeast(0L)
        durationMs = (song.durationSeconds * 1000).toLong().coerceAtLeast(0L)
        /* 校准跟着歌走，不跟着队列走；同名不同歌的 key 不同，不会继承上一首的校准。 */
        lyricCalibrationMs = LyricCalibration.load(this, song.key)
        if (preloadedHit != null) {
            playingQuality = preloadedHit.quality
            installStream(player, audioMediaItem(song, preloadedHit.source), 0L)
            player.prepare()
            loadedKey = song.key
            if (autoplay) {
                player.play()
                reportPlayback("正在播放：${song.title}")
                lifecycleScope.launch { runCatching { library.record(song) } }
            } else reportPlayback("已暂停：${song.title}")
            ActiveQueue.source = PlayingSource(song.key, preloadedHit.streamSong)
            applyPreloadedLyrics(preloadedHit)
            return
        }
        if (song.pluginId == "local") {
            try {
                val uri = Uri.parse(song.data.optString("uri"))
                require(uri.scheme == "content") { "本地文件地址无效" }
                val metadata = songMediaMetadata(song)
                installStream(player, MediaItem.Builder().setUri(uri).setMediaMetadata(metadata).build(), positionMs)
                player.prepare()
                loadedKey = song.key
                if (autoplay) player.play()
                lyricStatus = LyricStatus.Empty("本地文件暂无歌词", local = true)
                reportPlayback(when {
                    !autoplay -> "上次听到 ${clock(startAt)}，按播放继续"
                    song.data.optBoolean("persisted") -> "正在播放：${song.title}"
                    else -> "正在播放；文件授权未能长期保存"
                })
                if (autoplay && song.data.optBoolean("persisted")) lifecycleScope.launch { runCatching { library.record(song) } }
            } catch (e: Exception) {
                advanceAfterFailure(song, e.message ?: "本地文件无法读取", autoplay)
            }
            return
        }
        if (autoSourceFallback && autoplay && song.pluginId != tv.prism.fn.FnMusic.ID) {
            if (player.playWhenReady) player.pause()
            loadedKey = ""
            positionMs = startAt
            durationMs = (song.durationSeconds * 1000).toLong().coerceAtLeast(0L)
            val sources = SourceRecovery(
                plugins = plugins,
                original = song,
                primary = streamSong,
                preferred = tierFor(streamSong),
                allowCrossSource = true,
                fallbackToOriginal = usingPinned,
                onPrimaryExhausted = {
                    if (usingPinned) pinnedSources.unpin(song.key)
                },
            )
            val canPin = sourceSong == null || pinSource
            val pass = PlaybackRecovery(sources, autoplay = true, pinOnReady = canPin) {
                advanceAfterFailure(song, sources.protectionFailure ?: sources.failureDetail ?: "未找到可播放的同版本", autoplay)
            }
            recovery = pass
            continueRecovery(pass, startAt)
            return
        }
        val plugin = activePlugins.firstOrNull { it.id == streamSong.pluginId && (it.enabled || !usingPinned) }
        if (plugin == null) {
            if (usingPinned) {
                pinnedSources.unpin(song.key)
                playAt(index, openPlayer = false, autoplay = autoplay, startAt = startAt, autoSkip = autoSkip, restart = true)
                return
            }
            advanceAfterFailure(song, "所需音源已删除", autoplay)
            return
        }
        /* Resolving can take a second or longer. Leaving the previous track audible under the
           new title made the player look like it was playing the song you just picked. */
        if (autoplay && player.playWhenReady) player.pause()
        resolving = lifecycleScope.launch {
            reportPlayback("正在解析：${song.title}")
            try {
                val attempts = qualityAttempts(qualityOptions(plugin, streamSong), tierFor(streamSong))
                var resolved: JSONObject? = null
                var lastError: Exception? = null
                var resolvedTier = ""
                var protectionFailure: String? = null
                val unsupported = mutableSetOf<String>()
                for (tier in attempts) {
                    var failure: Exception? = null
                    val candidate = try {
                        plugins.mediaSource(plugin, streamSong, tier)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (e is UnsupportedAudioEncryptionException || e is QmcDecryptionException) protectionFailure = e.message
                        if (e.message?.contains("超时") == true || e.message?.contains("不支持的模块") == true) throw e
                        failure = e
                        lastError = e
                        null
                    }
                    val candidateUri = Uri.parse(candidate?.optString("url") ?: "")
                    if (candidateUri.scheme in listOf("http", "https") && !candidateUri.host.isNullOrBlank()) {
                        resolved = candidate
                        resolvedTier = tier
                        break
                    }
                    /* A thrown error may be one bad moment on the network; an answer with no URL
                       is the plugin saying it does not serve this tier. */
                    if (failure == null) unsupported += tier
                }
                val result = resolved ?: throw IllegalStateException(protectionFailure?.let { "$it；其余音质未能播放" } ?: lastError?.message ?: "插件未返回有效播放地址")
                val actualTier = result.optString("quality").ifBlank { resolvedTier }
                playingQuality = actualTier
                if (unsupported.isNotEmpty()) unsupportedTiers[streamSong.key] = unsupportedTiers[streamSong.key].orEmpty() + unsupported
                installStream(player, audioMediaItem(song, result), positionMs)
                player.prepare()
                loadedKey = song.key
                if (autoplay) {
                    player.play()
                    reportPlayback(when {
                        protectionFailure != null -> "$protectionFailure；已回退至${audioQualityLabel(actualTier)}：${song.title}"
                        attempts.firstOrNull() != resolvedTier || actualTier != resolvedTier -> "正在播放：${song.title} · 已回退至 ${audioQualityLabel(actualTier)}"
                        else -> "正在播放：${song.title}"
                    })
                    lifecycleScope.launch { runCatching { library.record(song) } }
                } else reportPlayback("上次听到 ${clock(startAt)}，按播放继续")
                ActiveQueue.source = PlayingSource(song.key, streamSong, pinEligible = pinEligible)
                loadLyrics(plugin, streamSong)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                if (usingPinned) {
                    pinnedSources.unpin(song.key)
                    ActiveQueue.source = null
                    playAt(index, openPlayer = false, autoplay = autoplay, startAt = positionMs, autoSkip = autoSkip, restart = true)
                    return@launch
                }
                advanceAfterFailure(song, e.message ?: "插件没有返回播放地址", autoplay)
            }
        }
    }

    internal fun playbackSong(): Song? {
        val song = queue.getOrNull(queueIndex) ?: return null
        return ActiveQueue.source?.takeIf { it.originalKey == song.key }?.song ?: song
    }

    /* Failures and fallback results use the menu's fixed header slot for four seconds. */
    internal fun qualityFailure(message: String) {
        qualityNoticeJob?.cancel()
        qualityNotice = message
        qualityNoticeJob = lifecycleScope.launch {
            delay(4_000)
            qualityNotice = ""
        }
    }

    // Keep the old stream until a candidate is resolved; commit its tier only after READY.
    internal fun switchQuality(tier: String) {
        val song = queue.getOrNull(queueIndex) ?: return
        val player = controller ?: return
        val streamSong = playbackSong() ?: song
        if (song.pluginId == "local" || tier.isBlank()) return
        /* 上一档还在取流时不接第二次：连按只会把上一个请求取消掉，界面看着像没反应。 */
        if (qualitySwitching.isNotBlank()) return
        if (resolving?.isActive == true) { qualityFailure("请等待当前曲目加载完成"); return }
        if (tier == playingQuality.ifBlank { tierFor(streamSong) } && player.playerError == null && player.playbackState != Player.STATE_IDLE) return
        val plugin = plugins.state.value.plugins.firstOrNull { it.id == streamSong.pluginId } ?: return
        val previousItem = ActiveQueue.attempt.item ?: return
        val previousQuality = playingQuality.ifBlank { tierFor(streamSong) }
        val pass = QualitySwitch(song.key, trustedPosition(player))
        streamSwap?.cancel()
        qualitySwap = pass
        playbackPhase = PlaybackPhase.Switching
        qualitySwitching = tier
        qualityNoticeJob?.cancel()
        qualityNotice = ""
        streamSwap = lifecycleScope.launch {
            val startedAt = android.os.SystemClock.elapsedRealtime()
            var protectionFailure: String? = null
            fun current() = qualitySwap === pass && queue.getOrNull(queueIndex)?.key == pass.songKey
            try {
                val accepted = withTimeoutOrNull(SourceRecovery.BUDGET_MS) {
                    for (attempt in qualityAttempts(qualityOptions(plugin, streamSong), tier)) {
                        if (!current()) return@withTimeoutOrNull null
                        qualitySwitching = attempt
                        var answered = false
                        val source = try {
                            withTimeoutOrNull(12_000) {
                                plugins.mediaSource(plugin, streamSong, attempt, refresh = true).also { answered = true }
                            }
                        } catch (e: UnsupportedAudioEncryptionException) {
                            protectionFailure = e.message
                            reportPlayback("$protectionFailure，正在尝试其他音质…")
                            null
                        } catch (e: QmcDecryptionException) {
                            protectionFailure = e.message
                            reportPlayback("$protectionFailure，正在尝试其他音质…")
                            null
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                          catch (e: Exception) {
                            android.util.Log.w("PrismQuality", "Resolve $attempt failed: ${e.javaClass.simpleName}")
                            null
                        }
                        val uri = Uri.parse(source?.optString("url").orEmpty())
                        if (source == null || uri.scheme !in listOf("http", "https") || uri.host.isNullOrBlank() || uri.userInfo != null) {
                            if (answered) unsupportedTiers[streamSong.key] = unsupportedTiers[streamSong.key].orEmpty() + attempt
                            continue
                        }
                        if (!current()) return@withTimeoutOrNull null
                        if (!pass.replaced) {
                            // The old song kept advancing while its replacement was resolving.
                            pass.position = trustedPosition(player)
                            recovery?.ready?.cancel(); recovery = null
                            pass.replaced = true
                        }
                        val ready = CompletableDeferred<Long>()
                        pass.ready = ready
                        var prepared = false
                        try {
                            loadedKey = ""
                            pass.mediaId = installStream(player, audioMediaItem(song, source), pass.position)
                            // prepare retains the latest play/pause intent, including presses during the swap.
                            player.prepare()
                            prepared = withTimeoutOrNull(SourceRecovery.PREPARE_MS) { ready.await(); true } == true
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                          catch (e: Exception) {
                            generateSequence(e as Throwable) { it.cause }.take(8).filterIsInstance<QmcDecryptionException>().firstOrNull()?.let { protectionFailure = it.message }
                            android.util.Log.w("PrismQuality", "Prepare $attempt failed: ${(e as? PlaybackException ?: e.cause as? PlaybackException)?.errorCode ?: e.javaClass.simpleName}")
                        } finally { if (pass.ready === ready) pass.ready = null }
                        if (!current()) return@withTimeoutOrNull null
                        if (prepared) return@withTimeoutOrNull attempt to source
                        android.util.Log.w("PrismQuality", "Rejected $attempt; trying lower tier")
                        resetStream(player, pause = false); positionMs = pass.position
                    }
                    null
                }
                if (!current()) return@launch
                if (accepted == null) {
                    if (pass.replaced) {
                        // Every lower tier failed or timed out: return to the last working stream.
                        playbackPhase = PlaybackPhase.Buffering
                        installStream(player, previousItem, pass.position)
                        player.prepare()
                        loadedKey = song.key; positionMs = pass.position
                    }
                    playingQuality = previousQuality
                    val message = protectionFailure?.let { "$it；已保留${audioQualityLabel(previousQuality)}" } ?: "${audioQualityLabel(tier)}暂不可用，已保留${audioQualityLabel(previousQuality)}"
                    qualityFailure(message); reportPlayback(message)
                    return@launch
                }
                val (resolvedTier, source) = accepted
                val actual = source.optString("quality").ifBlank { resolvedTier }
                playingQuality = actual
                if (actual != resolvedTier) unsupportedTiers[streamSong.key] = unsupportedTiers[streamSong.key].orEmpty() + resolvedTier
                songTier[song.key] = actual
                songTier[streamSong.key] = actual
                loadedKey = song.key; positionMs = pass.position
                playbackPhase = PlaybackPhase.Ready
                if (playbackActive) onAttemptActive(true)
                ActiveQueue.source = PlayingSource(song.key, streamSong)
                failedSongs.clear()
                val message = when {
                    protectionFailure != null -> "$protectionFailure；已回退至${audioQualityLabel(actual)}"
                    actual == tier -> "已切换至${audioQualityLabel(actual)}"
                    else -> "${audioQualityLabel(tier)}暂不可用，已回退至${audioQualityLabel(actual)}"
                }
                if (actual != tier || protectionFailure != null) qualityFailure(message)
                reportPlayback(message)
                android.util.Log.i("PrismQuality", "Requested $tier, accepted $actual in ${android.os.SystemClock.elapsedRealtime() - startedAt} ms")
            } finally {
                if (qualitySwap === pass) {
                    qualitySwap = null; qualitySwitching = ""
                    if (!pass.replaced && playbackPhase == PlaybackPhase.Switching) {
                        playbackPhase = if (playbackState == Player.STATE_BUFFERING) PlaybackPhase.Buffering else PlaybackPhase.Ready
                    }
                    if (queue.getOrNull(queueIndex)?.key == song.key) finishCurrentTrack()
                }
            }
        }
    }

    internal fun setAutoSourceFallback(enabled: Boolean, persist: Boolean = true) {
        autoSourceFallback = enabled
        if (persist) getSharedPreferences("playback", MODE_PRIVATE).edit().putBoolean(SourceRecovery.PREFERENCE, enabled).apply()
        if (!enabled && recovery?.sources?.allowCrossSource == true) {
            val pending = recovery?.takeIf { resolving?.isActive == true }
            recovery?.ready?.cancel()
            recovery = null
            if (pending != null) {
                resolving?.cancel()
                playAt(queueIndex, openPlayer = false, startAt = pending.position)
            }
        }
    }

    internal fun pauseRecoveryIfPending(): Boolean {
        val pass = recovery?.takeIf { resolving?.isActive == true } ?: return false
        recovery = null
        pass.ready?.cancel(); resolving?.cancel()
        resetStream(controller)
        playbackPhase = PlaybackPhase.Idle
        positionMs = pass.position
        reportPlayback("已暂停：${pass.sources.original.title}")
        return true
    }

    internal fun togglePlayback() {
        if (pauseRecoveryIfPending()) return
        val player = controller ?: run { resumePlayback(); return }
        if (playbackPhase == PlaybackPhase.Finished || playbackPhase == PlaybackPhase.Failed || !player.playWhenReady) {
            resumePlayback()
        } else player.pause()
    }

    internal fun resumePlayback() {
        val player = controller ?: run {
            if (playbackPhase == PlaybackPhase.Failed) {
                playbackPhase = PlaybackPhase.Connecting
                connect(retryPlayback = true)
            }
            return
        }
        if (resolving?.isActive == true || playbackPhase == PlaybackPhase.Switching) return
        if (queue.isEmpty()) return
        when {
            playbackPhase == PlaybackPhase.Finished || playbackState == Player.STATE_ENDED ->
                playAt(queueIndex, openPlayer = false, sourceSong = playbackSong())
            playbackPhase == PlaybackPhase.Failed || !ActiveQueue.attempt.accepts(player.currentMediaItem?.mediaId) ||
                playbackState == Player.STATE_IDLE -> playAt(queueIndex, openPlayer = false, startAt = positionMs, sourceSong = playbackSong())
            else -> player.play()
        }
    }

    internal fun seekPlayback(target: Long, player: Player? = controller) {
        if (!streamSeekable && playbackPhase == PlaybackPhase.Ready) return
        val at = target.coerceAtLeast(0L)
        if (playbackPhase == PlaybackPhase.Finished || playbackPhase == PlaybackPhase.Failed) return
        val activePlayer = player?.takeIf { ActiveQueue.attempt.accepts(it.currentMediaItem?.mediaId) }
        val origin = activePlayer?.currentPosition?.coerceAtLeast(0L) ?: positionMs
        positionMs = at
        stallWatchdog.onSeek(at, android.os.SystemClock.elapsedRealtime())
        if (resumePending >= 0) resumePending = at
        qualitySwap?.position = at
        recovery?.takeIf { resolving?.isActive == true }?.position = at
        if (activePlayer != null) {
            seekHold.begin(at, origin)
            activePlayer.seekTo(at)
        } else {
            seekHold.clear()
        }
    }

    internal fun continueRecovery(pass: PlaybackRecovery, startAt: Long) {
        resolving?.cancel()
        pass.position = startAt
        resolving = lifecycleScope.launch {
            val player = controller ?: return@launch
            val original = pass.sources.original
            fun current() = recovery === pass &&
                (autoSourceFallback || !pass.sources.allowCrossSource) &&
                queue.getOrNull(queueIndex)?.key == original.key
            var keepPlayerError = false
            val succeeded = withTimeoutOrNull(SourceRecovery.BUDGET_MS) {
                while (current()) {
                    if (pass.sources.current != null) playbackPhase = PlaybackPhase.Switching
                    reportPlayback(playbackPhase.message)
                    val stream = pass.sources.next() ?: return@withTimeoutOrNull false
                    if (!current()) return@withTimeoutOrNull false
                    val ready = CompletableDeferred<Long>()
                    pass.ready = ready
                    var started = false
                    var preparationFailure: Exception? = null
                    try {
                        pass.mediaId = installStream(player, audioMediaItem(original, stream.source), pass.position)
                        player.prepare()
                        if (pass.autoplay) player.play()
                        val duration = withTimeoutOrNull(SourceRecovery.PREPARE_MS) { ready.await() }
                        if (duration == null) {
                            preparationFailure = IllegalStateException("音频加载超时")
                        } else {
                            val actualSeconds = if (duration > 0) duration / 1000.0 else 0.0
                            started = recoveryDurationAccepted(original, stream.song, actualSeconds)
                            if (started) {
                                if (duration > 0) durationMs = duration
                            } else if (stream.song.pluginId == original.pluginId && likelyPreviewClip(original, actualSeconds)) {
                                preparationFailure = IllegalStateException("仅获取到试听片段，未找到完整版本")
                            }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                      catch (e: Exception) { preparationFailure = e }
                    finally { if (pass.ready === ready) pass.ready = null }
                    /* Abandoned mid-prepare: stop the orphan here. Letting it run leaves the
                       player on one track while the display names another. */
                    if (!current()) {
                        if (ActiveQueue.attempt.accepts(pass.mediaId)) resetStream(player)
                        return@withTimeoutOrNull false
                    }
                    if (started) {
                        positionMs = pass.position
                        playbackPhase = PlaybackPhase.Ready
                        loadedKey = original.key
                        ActiveQueue.source = PlayingSource(original.key, stream.song)
                        if (stream.song.key == original.key) {
                            pinnedSources.unpin(original.key)
                        } else if (pass.pinOnReady && sameRecording(original, stream.song)) {
                            pinnedSources.pin(original.key, stream.song)
                        }
                        playingQuality = stream.source.optString("quality").ifBlank { stream.quality }
                        pass.sources.unsupported.forEach { (key, tiers) -> unsupportedTiers[key] = unsupportedTiers[key].orEmpty() + tiers }
                        lyricCalibrationMs = LyricCalibration.load(this@MainActivity, stream.song.key)
                        loadLyrics(stream.plugin, stream.song)
                        if (playbackActive) onAttemptActive(true)
                        reportPlayback((if (pass.autoplay) "正在播放：" else "已暂停：") + original.title + when {
                            stream.song.pluginId != original.pluginId -> " · 已由${original.sourceLabel}切到${stream.song.sourceLabel}"
                            pass.sources.protectionFailure != null -> " · ${pass.sources.protectionFailure}；已回退至${audioQualityLabel(playingQuality)}"
                            pass.sources.failureDetail != null && !pass.sources.allowCrossSource -> " · 已回退至${audioQualityLabel(playingQuality)}"
                            else -> ""
                        })
                        if (pass.autoplay) lifecycleScope.launch { runCatching { library.record(original) } }
                        return@withTimeoutOrNull true
                    }
                    pass.sources.failed(preparationFailure)
                    if (!pass.sources.allowCrossSource && !pass.sources.hasRemainingCandidates() && player.playerError != null) {
                        keepPlayerError = true
                        return@withTimeoutOrNull false
                    }
                    resetStream(player, pause = pass.autoplay)
                }
                false
            } == true
            if (!succeeded && current()) {
                recovery = null
                if (keepPlayerError) {
                    clearPreload(player)
                    ActiveQueue.attempt.clear()
                    loadedKey = ""
                } else {
                    resetStream(player)
                }
                pass.onFailure()
            } else if (!succeeded && ActiveQueue.attempt.accepts(pass.mediaId)) {
                resetStream(player)
            } else if (succeeded && current()) {
                resolving = null
                finishCurrentTrack()
            }
        }
    }

    private fun nextAutoSkipIndex(): Int? {
        if (queue.isEmpty()) return null
        val order = playbackIndices()
        val current = order.indexOf(queueIndex)
        if (current < 0) return null
        val sequential = ActiveQueue.radio || playMode == PlaybackMode.SEQUENTIAL
        val candidates = order.drop(current + 1) + if (sequential) emptyList() else order.take(current)
        return candidates.firstOrNull { queue.getOrNull(it)?.key !in failedSongs }
    }

    private fun stopAutoSkipPass(song: Song, detail: String) {
        if (ActiveQueue.radio) { radioJob?.cancel(); radioRetryAt = android.os.SystemClock.elapsedRealtime() + 30_000 }
        if (ActiveQueue.personalRadar != null) {
            personalRadarJob?.cancel()
            personalRadarRetryAt = android.os.SystemClock.elapsedRealtime() + 30_000
        }
        failedSongs.clear()
        showPlaybackFailure(song, detail)
    }

    internal fun advanceAfterFailure(song: Song, detail: String, autoplay: Boolean = true) {
        if (!autoplay) {
            showPlaybackFailure(song, detail)
            return
        }
        failedSongs += song.key
        val hasCandidate = nextAutoSkipIndex() != null
        val hitFeedFailureCap = (ActiveQueue.radio || ActiveQueue.personalRadar != null) && failedSongs.size >= 5
        if (!hasCandidate || hitFeedFailureCap) {
            stopAutoSkipPass(song, detail)
            return
        }
        playbackPhase = PlaybackPhase.Switching
        reportPlayback("正在尝试下一首：${song.title}")
        val token = ++autoSkipToken
        lifecycleScope.launch {
            delay(600)
            if (token != autoSkipToken) return@launch
            val next = nextAutoSkipIndex()
            val exhaustedFeed = (ActiveQueue.radio || ActiveQueue.personalRadar != null) && failedSongs.size >= 5
            if (next != null && !exhaustedFeed) {
                playAt(next, openPlayer = false, autoSkip = true)
            } else {
                stopAutoSkipPass(song, detail)
            }
        }
    }

    private fun showPlaybackFailure(song: Song, detail: String) {
        controller?.pause()
        playing = false
        playbackPhase = PlaybackPhase.Failed
        playbackDetail = detail
        if (lyricStatus == LyricStatus.Loading && lyricJob?.isActive != true) lyricStatus = LyricStatus.Empty("暂无歌词")
        reportPlayback("播放失败：${song.title} · $detail")
    }

    internal fun loadLyrics(plugin: Plugin, song: Song) {
        lyricJob?.cancel()
        val token = ++lyricToken
        if (lyricOverrideKey != song.key) { lyricSourceOverride = null; lyricOverrideKey = song.key }
        if (lyricProbeKey != song.key) {
            lyricProbeJob?.cancel()
            lyricProbes = emptyMap()
            lyricProbeKey = ""
        }
        lyricJob = lifecycleScope.launch {
            currentLyricPayload = null
            lyricTranslating = false
            lyrics = emptyList()
            lyricSourceLabel = ""
            lyricActiveSource = ""
            lyricStatus = LyricStatus.Loading
            try {
                val externalSources = enabledExternalLyricSources()
                val override = lyricSourceOverride?.takeIf { it == LyricSources.PLUGIN || it in externalSources }
                val payload = when {
                    override == LyricSources.PLUGIN -> pluginLyric(plugin, song)
                    override != null -> when (val found = LyricSources.lookup(override, song)) {
                        is LyricLookup.Found -> found.payload
                        LyricLookup.Missing -> null
                        LyricLookup.Failed -> error("歌词源连接失败")
                    }
                    externalSources.isEmpty() -> pluginLyric(plugin, song)
                    plugin.id == tv.prism.fn.FnMusic.ID -> pluginLyric(plugin, song) ?: (LyricSources.fetchExternal(song, externalSources, preferTranslation = subLyrics) as? LyricLookup.Found)?.payload
                    else -> when (val race = headStartRace(
                        headStartMs = lyricHeadStartMs,
                        enableFallback = true,
                        primary = { primaryLyricRacer(plugin, song) },
                        fallback = { externalLyricRacer(song, externalSources) },
                    )) {
                        is RaceResult.Won -> race.value
                        is RaceResult.Exhausted -> when {
                            race.fallback is RaceOutcome.Failed -> error("歌词源连接失败")
                            race.fallback is RaceOutcome.Miss && race.primary is RaceOutcome.Failed -> error("插件歌词获取失败")
                            else -> null
                        }
                    }
                }
                if (token != lyricToken) return@launch
                if (payload == null || !payload.hasContent) {
                    currentLyricPayload = null
                    lyrics = emptyList()
                    lyricStatus = LyricStatus.Empty()
                    return@launch
                }
                publishLyric(payload, token)
                if (token == lyricToken && subLyrics &&
                    LyricSources.NETEASE in externalSources &&
                    payload.sourceId != LyricSources.NETEASE &&
                    !currentLyricsHaveTranslation()
                ) {
                    lyricTranslating = true
                    try {
                        val enriched = enrichPayloadTranslation(song, payload)
                        if (enriched !== payload && token == lyricToken) {
                            publishLyric(enriched, token)
                        }
                    } finally {
                        if (token == lyricToken) lyricTranslating = false
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { if (token == lyricToken) { currentLyricPayload = null; lyrics = emptyList(); lyricStatus = LyricStatus.Error } }
        }
    }

    internal fun currentLyricsHaveTranslation(): Boolean =
        lyrics.any { !it.translation.isNullOrBlank() || it.supportingLines.isNotEmpty() }

    private fun payloadHasTranslation(payload: LyricPayload): Boolean =
        payload.translation.isNotBlank() ||
            payload.lines().any { !it.translation.isNullOrBlank() || it.additionalLines.isNotEmpty() }

    private suspend fun enrichPayloadTranslation(song: Song, payload: LyricPayload): LyricPayload {
        if (payload.sourceId == LyricSources.NETEASE || payloadHasTranslation(payload)) return payload
        val supplemental = (LyricSources.lookup(LyricSources.NETEASE, song) as? LyricLookup.Found)?.payload
        return LyricSources.mergeSupplementalTranslation(payload, supplemental)
    }

    internal fun requestTranslationForCurrentTrack() {
        val song = playbackSong() ?: return
        val basePayload = currentLyricPayload ?: return
        if (!subLyrics || lyrics.isEmpty() || currentLyricsHaveTranslation()) return
        if (LyricSources.NETEASE !in enabledExternalLyricSources()) return
        if (lyricTranslating) return
        val expectedToken = lyricToken
        lifecycleScope.launch {
            lyricTranslating = true
            try {
                val enriched = enrichPayloadTranslation(song, basePayload)
                if (enriched !== basePayload && expectedToken == lyricToken) {
                    publishLyric(enriched, expectedToken)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep existing lyrics untouched if supplemental translation fails.
            } finally {
                if (expectedToken == lyricToken) lyricTranslating = false
            }
        }
    }

    private fun parseAuraBadgeRuntime(bundle: Bundle): AuraBadgeRuntime = AuraBadgeRuntime(
        mode = bundle.getString("mode").orEmpty(),
        dspFloatActive = bundle.getBoolean("dspFloatActive", false),
        routeLabel = bundle.getString("routeLabel").orEmpty(),
        sourceMime = bundle.getString("sourceSampleMime").orEmpty(),
        sourceCodecs = bundle.getString("sourceCodecs").orEmpty(),
        sourceSampleRateHz = bundle.getInt("sourceSampleRate", 0).coerceAtLeast(0),
        sourceChannelCount = bundle.getInt("sourceChannelCount", 0).coerceAtLeast(0),
        sourceBitrateBps = bundle.getInt("sourceBitrate", 0).coerceAtLeast(0),
        sourcePcmEncoding = bundle.getInt("sourcePcmEncoding", C.ENCODING_INVALID),
        decodedPcmEncoding = bundle.getInt("decodedPcmEncoding", C.ENCODING_INVALID),
        outputEncoding = bundle.getInt("outputEncoding", C.ENCODING_INVALID),
        outputPassthrough = bundle.getBoolean("outputPassthrough", false),
        outputOffload = bundle.getBoolean("outputOffload", false),
    )

    internal fun refreshAuraBadgeSnapshot(retryUntilOutput: Boolean = true) {
        val c = controller ?: return
        badgeSnapshotJob?.cancel()
        badgeSnapshotJob = lifecycleScope.launch {
            suspend fun pullOnce(): AuraBadgeRuntime? = runCatching {
                parseAuraBadgeRuntime(c.audioCommand(AuraCommands.snapshot)).also { runtime ->
                    auraBadgeRuntime = runtime
                    val merged = formatMergedStreamLabel(streamFacts, runtime)
                    if (merged.isNotBlank()) streamFormat = merged
                }
            }.getOrNull()

            val first = pullOnce()
            if (retryUntilOutput && first != null && first.outputEncoding == C.ENCODING_INVALID) {
                delay(450L)
                val second = pullOnce()
                if (second != null && second.outputEncoding == C.ENCODING_INVALID) {
                    delay(750L)
                    pullOnce()
                }
            }
        }
    }

    internal fun currentAudioBadges(song: Song? = playbackSong()): PlayerAudioBadges = buildPlayerAudioBadges(
        facts = streamFacts,
        catalogSpec = readySpec?.takeIf { it.first == song?.key }?.second ?: song?.data?.optJSONObject("fnSource"),
        qualityFallback = playingQuality.ifBlank { tierFor(song) },
        runtime = auraBadgeRuntime,
        durationSeconds = (durationMs / 1000.0).takeIf { it > 0.0 } ?: (song?.durationSeconds ?: 0.0),
    )

    private suspend fun publishLyric(payload: LyricPayload, token: Int) {
        val parsed = withContext(Dispatchers.Default) { payload.lines() }
        if (token != lyricToken) return
        currentLyricPayload = payload
        lyrics = parsed
        lyricSourceLabel = payload.source
        lyricActiveSource = payload.sourceId
        lyricStatus = when {
            parsed.isNotEmpty() -> LyricStatus.Ready
            payload.text.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("<") -> LyricStatus.Empty("暂无可用歌词")
            isInstrumentalLyric(payload.text) -> LyricStatus.Empty("纯音乐 · 暂无歌词")
            else -> LyricStatus.Empty()
        }
    }

    private fun isInstrumentalLyric(text: String): Boolean =
        text.trim() in setOf("纯音乐，请欣赏", "纯音乐", "Instrumental")

    private suspend fun pluginLyric(plugin: Plugin, song: Song): LyricPayload? {
        if (plugin.id == tv.prism.fn.FnMusic.ID) return tv.prism.fn.FnMusic.get(this).lyricParts(song)?.let {
            LyricPayload(it.text, translation=it.translation, romanization=it.romanization, source="飞牛音乐", sourceId=LyricSources.PLUGIN)
        }
        val supplied = song.data.optString("rawLrc").ifBlank { song.data.optString("lrc") }
        if (supplied.isNotBlank()) return LyricPayload(supplied,
            source = LyricSources.label(LyricSources.PLUGIN), sourceId = LyricSources.PLUGIN)
        if (!plugin.capabilities.has("lyric")) return null
        val result = plugins.client.call(plugin.source, plugin.variables, "getLyric", JSONArray().put(song.data), plugin.id) as? JSONObject
            ?: return null
        val rawLrc = if (result.isNull("rawLrc")) "" else result.optString("rawLrc")
        val translation = if (result.isNull("translation")) "" else result.optString("translation")
        val romanization = if (result.isNull("romanization")) "" else result.optString("romanization")
        val structured = Lyrics.parseStructured(result.optJSONArray("lines"), translation, romanization)
            .takeIf { it.isNotEmpty() }
        if (structured == null && rawLrc.isBlank()) return null
        return LyricPayload(
            text = rawLrc,
            translation = translation,
            source = LyricSources.label(LyricSources.PLUGIN),
            sourceId = LyricSources.PLUGIN,
            timedLines = structured,
            romanization = romanization,
        )
    }

    internal fun enabledExternalLyricSources(): Set<String> = buildSet {
        if (lyricLrclib) add(LyricSources.LRCLIB)
        if (lyricKugou) add(LyricSources.KUGOU)
        if (lyricNetease) add(LyricSources.NETEASE)
    }

    private fun refreshLyricSources() {
        lyricProbeJob?.cancel()
        lyricProbeKey = ""
        lyricProbes = emptyMap()
        if (lyricSourceOverride != LyricSources.PLUGIN && lyricSourceOverride !in enabledExternalLyricSources())
            lyricSourceOverride = null
        val song = playbackSong() ?: return
        val plugin = plugins.state.value.plugins.firstOrNull { it.id == song.pluginId } ?: return
        loadLyrics(plugin, song)
    }

    internal fun selectLyricSource(source: String?) {
        if (source != null && source != LyricSources.PLUGIN && source !in enabledExternalLyricSources()) return
        val song = playbackSong() ?: return
        val plugin = plugins.state.value.plugins.firstOrNull { it.id == song.pluginId } ?: return
        lyricSourceOverride = source
        lyricOverrideKey = song.key
        val cached = source?.let { id ->
            lyricProbes[id]?.takeIf { it.state == LyricProbeState.READY }?.payload
        }
        if (cached == null) { loadLyrics(plugin, song); return }
        lyricJob?.cancel()
        val token = ++lyricToken
        lyricJob = lifecycleScope.launch {
            lyrics = emptyList()
            lyricSourceLabel = ""
            lyricActiveSource = ""
            lyricStatus = LyricStatus.Loading
            publishLyric(cached, token)
        }
    }

    private fun setLyricProbe(source: String, probe: LyricProbe) {
        val song = playbackSong() ?: return
        if (lyricProbeKey != song.key) return
        lyricProbes = lyricProbes + (source to probe)
    }

    internal fun probeLyricSources() {
        val external = enabledExternalLyricSources()
        if (external.isEmpty()) return
        val song = playbackSong() ?: return
        val sameSong = lyricProbeKey == song.key
        val settled = sameSong && lyricProbes.isNotEmpty() &&
            lyricProbes.values.none { it.state == LyricProbeState.LOADING || it.state == LyricProbeState.FAILED }
        if (settled || (sameSong && lyricProbeJob?.isActive == true)) return
        lyricProbeJob?.cancel()
        lyricProbeKey = song.key
        val plugin = plugins.state.value.plugins.firstOrNull { it.id == song.pluginId }
        lyricProbes = (listOf(LyricSources.PLUGIN) + external).associateWith { id ->
            /* 重试只补没问到的源：已经拿到的结果留着，列表不会整体闪回「查询中」。 */
            (if (sameSong) lyricProbes[id]?.takeIf {
                it.state == LyricProbeState.READY || it.state == LyricProbeState.EMPTY ||
                    it.state == LyricProbeState.UNSUPPORTED
            } else null) ?: LyricProbe(LyricProbeState.LOADING)
        }
        val pending = lyricProbes.filterValues { it.state == LyricProbeState.LOADING }.keys
        lyricProbeJob = lifecycleScope.launch {
            if (LyricSources.PLUGIN in pending) launch {
                val supplied = song.data.optString("rawLrc").ifBlank { song.data.optString("lrc") }
                val payload = if (supplied.isNotBlank()) {
                    LyricPayload(supplied,
                        source = LyricSources.label(LyricSources.PLUGIN),
                        sourceId = LyricSources.PLUGIN)
                } else if (plugin != null && plugin.capabilities.has("lyric")) {
                    runCatching { pluginLyric(plugin, song) }.getOrNull()
                } else null
                setLyricProbe(
                    LyricSources.PLUGIN,
                    if (payload == null) LyricProbe(LyricProbeState.UNSUPPORTED)
                    else LyricProbe(LyricProbeState.READY, payload),
                )
            }
            external.forEach { id ->
                if (id !in pending) return@forEach
                launch {
                    val probe = when (val result = LyricSources.lookup(id, song)) {
                        is LyricLookup.Found -> LyricProbe(LyricProbeState.READY, result.payload)
                        LyricLookup.Missing -> LyricProbe(LyricProbeState.EMPTY)
                        LyricLookup.Failed -> LyricProbe(LyricProbeState.FAILED)
                    }
                    setLyricProbe(id, probe)
                }
            }
        }
    }

    /* Import goes through importMusicSheet/importMusicItem with no platform special-casing:
       a recognized link goes to its source; otherwise every source declaring import capability
       is asked in turn until one returns a song. */
    internal fun importCandidates(url: String): List<Plugin> {
        val capable = plugins.state.value.plugins.filter { it.enabled && (it.metadata.optBoolean("importSheet") || it.metadata.optBoolean("importItem")) }
        val target = MusicPlatform.identify(url)
        return capable.sortedBy { if (it.platform == target) 0 else 1 }
    }

    /* 标准协议的 importMusicSheet 只返回歌曲数组，没有歌单标题，所以留空时按音源名自动命名。 */
    internal fun autoPlaylistName(plugin: Plugin, existing: Set<String>): String {
        val base = plugin.displayName.ifBlank { plugin.name }.take(56)
        var candidate = base
        var index = 2
        while (candidate in existing) { candidate = "$base $index"; index++ }
        return candidate
    }

    /* 手机分享出来的是整段文本（「分享歌单: 名字 https://… (@网易云音乐)」），先抽出
       第一个链接再交给插件：音源识别和插件拿到的都是干净的 URL，而不是分享文案。 */
    internal fun shareUrlOf(input: String): String {
        val match = Regex("""https?://[^\s"'<>，。；：！？、（）【】]+""").find(input) ?: return input.trim()
        return match.value.trimEnd(')', '】', ']', '}', ',', '.', ';', ':', '!', '?')
    }

    internal fun importPlaylist(name: String, input: String, target: Plugin? = null): String {
        val url = shareUrlOf(input)
        require(url.isNotBlank()) { "请填写歌单或单曲链接" }
        val candidates = target?.let { listOf(it) } ?: importCandidates(url)
        require(candidates.isNotEmpty()) { "没有音源支持链接导入：请先启用支持歌单或单曲导入的音源" }
        return runContentTask("importSheet", "正在导入歌单…") { progress ->
            val reasons = mutableListOf<String>()
            try {
                for ((position, plugin) in candidates.withIndex()) {
                    progress("正在用 ${plugin.displayName} 导入…")
                    var sheet: JSONArray? = null
                    var sheetTitle = ""
                    var failure = ""
                    val methods = buildList {
                        if (plugin.metadata.optBoolean("importSheet")) add("importMusicSheet")
                        if (plugin.metadata.optBoolean("importItem")) add("importMusicItem")
                    }
                    /* 点名的音源给足预算；自动模式下靠后的只试 20s。 */
                    val budget = if (position == 0) 180_000L else 20_000L
                    for (method in methods) {
                        try {
                            val imported = plugins.client.call(plugin.source, plugin.variables, method, JSONArray().put(url), plugin.id, budget)
                            /* importMusicSheet 在 MusicFree 的类型里是 MusicItem[]，但那是历史写法
                               （它自己的 plugin.d.ts 还留着「数据结构应该是 IMusicSheetItem」的 todo）。
                               新一代插件返回整个歌单对象 {title, artwork, worksNum, musicList}，
                               BakaMusic 也按两种都收处理并写进了插件文档。只认数组的话这些音源
                               一律报「没有返回歌曲」，所以数组优先、其次取对象里的 musicList。 */
                            val tracks = when {
                                method == "importMusicItem" -> (imported as? JSONObject)?.let { JSONArray().put(it) }
                                imported is JSONArray -> imported
                                imported is JSONObject -> imported.optJSONArray("musicList")
                                else -> null
                            }
                            if (tracks != null && tracks.length() > 0) {
                                sheet = tracks
                                sheetTitle = (imported as? JSONObject)?.optString("title").orEmpty().trim()
                                break
                            }
                            failure = "插件没有返回歌曲"
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                          catch (e: Exception) { failure = e.message ?: "没有读到歌曲" }
                    }
                    val result = sheet
                    if (result == null) { reasons += "${plugin.displayName}：$failure"; continue }
                    val installed = plugins.state.value.plugins
                    val songs = (0 until result.length()).mapNotNull { i -> result.optJSONObject(i)?.let { data ->
                        val owner = installed.firstOrNull { it.name.equals(data.optString("platform"), ignoreCase = true) } ?: plugin
                        owner.song(data)
                    } }
                    if (songs.isEmpty()) { reasons += "${plugin.displayName}：歌单里没有可导入的曲目"; continue }
                    /* 超出上限的部分不能悄悄丢掉：导入前 5000 首，并把真实数量说清楚。 */
                    val kept = songs.take(5000)
                    val source = MusicPlatform.identify(url, kept.first().data.optString("source"), kept.first().data.optString("platform"), plugin.displayName)
                    /* 插件自己报的歌单名比「网易云音乐 2」有用，但用户填了名字就听用户的。 */
                    val title = name.trim().ifBlank { sheetTitle.ifBlank { autoPlaylistName(plugin, library.state.value.playlists.map { it.name }.toSet()) } }
                    library.create(title, kept, source.id)
                    /* create appends, so the list just written is the last one. Handing its id to 我的
                       is what makes an import findable instead of a number in a status line. */
                    playlistToShow = library.state.value.playlists.lastOrNull()?.id
                    val message = "已导入「$title」${kept.size} 首歌曲 · 我的 → 歌单" +
                        if (songs.size > kept.size) "（歌单共 ${songs.size} 首，超出 5000 首上限的部分未导入）" else ""
                    return@runContentTask SyncResult(message)
                }
                val detail = reasons.take(2).joinToString("；").ifBlank { "音源没有返回歌曲" }
                SyncResult("链接导入失败：$detail" + when {
                    target != null -> "；可以换个音源再试"
                    reasons.size > 2 -> "（共尝试 ${reasons.size} 个音源）"
                    else -> ""
                }, failed = true)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { SyncResult("链接导入失败：${e.message}", failed = true) }
        }
    }

    /* Written every 15 seconds and on the way out: a TV is usually stopped, not closed, so
       onStop is the one signal that reliably precedes the process going away. */
    internal fun saveResume() {
        val position = trustedPosition()
        // Snapshot on the main thread, serialise and write off it (one writer keeps saves ordered).
        val songs = queue; val index = queueIndex; val radio = ActiveQueue.radio; val recent = ActiveQueue.radioRecent
        val order = if (playMode == PlaybackMode.SHUFFLE && !radio) ActiveQueue.order.indices else emptyList()
        resumeStore.enqueueWrite(PlaybackResume(songs, index, position, radio, recent, order,
            finished = playbackPhase == PlaybackPhase.Finished))
    }

    internal fun step(direction: Int) {
        if (queue.isEmpty()) return
        if (ActiveQueue.radio) {
            if (direction < 0) { playAt((queueIndex - 1).coerceAtLeast(0), openPlayer = false); return }
            if (queueIndex < queue.lastIndex) { playAt(queueIndex + 1, openPlayer = false); return }
            if (radioAdvanceJob?.isActive == true) return
            val current = queue.getOrNull(queueIndex)?.key
            radioAdvanceJob = lifecycleScope.launch {
                reportPlayback("极光电台 正在续曲…")
                ensureRadioTail(force = true)?.join()
                if (ActiveQueue.radio && queue.getOrNull(queueIndex)?.key == current) {
                    if (queueIndex < queue.lastIndex) playAt(queueIndex + 1, openPlayer = false)
                    else reportPlayback("电台暂时没有更多曲目，请稍后重试或换一批")
                }
            }
            return
        }
        val radar = ActiveQueue.personalRadar
        if (radar != null && direction > 0) {
            val atTail = if (playMode == PlaybackMode.SHUFFLE) {
                val order = playbackIndices()
                val pos = order.indexOf(queueIndex)
                pos < 0 || pos >= order.lastIndex
            } else {
                queueIndex >= queue.lastIndex
            }
            if (atTail && radar.hasMore) {
                if (personalRadarAdvanceJob?.isActive == true) return
                val currentKey = queue.getOrNull(queueIndex)?.key
                val currentPluginId = radar.pluginId
                val currentRevision = radar.revision
                personalRadarAdvanceJob = lifecycleScope.launch {
                    reportPlayback("私人雷达 正在续曲…")
                    ensurePersonalRadarTail(force = true)?.join()
                    val active = ActiveQueue.personalRadar
                    if (active != null && active.pluginId == currentPluginId && active.revision == currentRevision &&
                        queue.getOrNull(queueIndex)?.key == currentKey
                    ) {
                        val next = if (playMode == PlaybackMode.SHUFFLE) {
                            val order = playbackIndices()
                            val pos = order.indexOf(queueIndex)
                            order.getOrNull(pos + 1)
                        } else {
                            (queueIndex + 1).takeIf { it in queue.indices }
                        }
                        if (next != null) {
                            playAt(next, openPlayer = false)
                        } else {
                            reportPlayback("私人雷达暂时没有更多曲目，请稍后重试")
                        }
                    }
                }
                return
            }
        }
        playAt(nextIndex(direction), openPlayer = false)
    }

    internal fun playbackIndices(): List<Int> =
        if (playMode == PlaybackMode.SHUFFLE && !ActiveQueue.radio) ActiveQueue.order.indices else queue.indices.toList()

    internal fun nextIndex(direction: Int): Int {
        val order = playbackIndices()
        val current = order.indexOf(queueIndex).coerceAtLeast(0)
        return order[(current + direction + order.size) % order.size]
    }

    internal fun readPlaybackMode(): PlaybackMode {
        val prefs = getSharedPreferences("playback", MODE_PRIVATE)
        val stored = prefs.all["mode"] as? String
        val mode = PlaybackMode.fromId(stored) ?: PlaybackMode.SEQUENTIAL
        if (stored != mode.id) prefs.edit().putString("mode", mode.id).apply()
        return mode
    }

    internal fun updatePreference(key: String, value: String) {
        when (key) {
            "mode" -> {
                val mode = PlaybackMode.fromId(value) ?: error("未知播放模式")
                leaveRadio()
                if (ActiveQueue.personalRadar != null &&
                    mode != PlaybackMode.SEQUENTIAL &&
                    mode != PlaybackMode.SHUFFLE
                ) {
                    leavePersonalRadar()
                    reportPlayback("已切换至${mode.label}，停止私人雷达续播")
                }
                clearPreload()
                if (mode == PlaybackMode.SHUFFLE && playMode != PlaybackMode.SHUFFLE)
                    ActiveQueue.order = ActiveQueue.order.randomized(queueIndex)
                playMode = mode
                getSharedPreferences("playback", MODE_PRIVATE).edit { putString("mode", mode.id) }
                saveResume()
            }
            "quality" -> {
                require(value in setOf("low", "standard", "high", "super", "flac", "flac24bit", "hires", "dolby", "atmos", "atmos_plus", "master", "64k", "128k", "192k", "320k", "mgg")) { "未知音质" }
                quality = value
                clearPreload()
                getSharedPreferences("playback", MODE_PRIVATE).edit().putString("quality", value).apply()
            }
            "autoSourceFallback" -> setAutoSourceFallback(value.toBooleanStrictOrNull() ?: error("开关值无效"))
            "theme" -> {
                require(value in setOf("gold", "porcelain", "mono", "glass")) { "未知主题" }
                theme = value
                getSharedPreferences("appearance", MODE_PRIVATE).edit().putString("theme", value).apply()
            }
            "miniLyrics", "playerLyrics", "immersionZoom", "reduceMotion", "subLyrics", "hideHeading", "oledPixelShift" -> {
                val enabled = value.toBooleanStrictOrNull() ?: error("开关值无效")
                val preference = when (key) {
                    "miniLyrics" -> { showMiniLyrics = enabled; "mini_lyrics" }
                    "playerLyrics" -> { showPlayerLyrics = enabled; "player_lyrics" }
                    "immersionZoom" -> { immersionZoom = enabled; "immersion_zoom" }
                    "reduceMotion" -> { reduceMotion = enabled; "reduce_motion" }
                    "hideHeading" -> { hideHeading = enabled; "hide_heading" }
                    "oledPixelShift" -> { oledPixelShift = enabled; "oled_pixel_shift" }
                    else -> { subLyrics = enabled; "sub_lyrics" }
                }
                getSharedPreferences("appearance", MODE_PRIVATE).edit().putBoolean(preference, enabled).apply()
            }
            "playerIdleEnabled" -> {
                val enabled = value.toBooleanStrictOrNull() ?: error("开关值无效")
                playerIdleEnabled = enabled
                getSharedPreferences("appearance", MODE_PRIVATE).edit()
                    .putBoolean("player_idle_enabled", enabled)
                    .putInt("player_idle_duration", playerIdleMinutes)
                    .putInt("player_idle_minutes", if (enabled) playerIdleMinutes else 0)
                    .apply()
            }
            "playerIdleMinutes" -> {
                val minutes = value.toIntOrNull() ?: error("时长无效")
                require(minutes in setOf(0, 3, 5, 10)) { "等待时长仅支持 3、5 或 10 分钟" }
                if (minutes == 0) {
                    playerIdleEnabled = false
                    getSharedPreferences("appearance", MODE_PRIVATE).edit()
                        .putBoolean("player_idle_enabled", false)
                        .putInt("player_idle_minutes", 0)
                        .apply()
                } else {
                    playerIdleMinutes = minutes
                    getSharedPreferences("appearance", MODE_PRIVATE).edit()
                        .putInt("player_idle_duration", minutes)
                        .putInt("player_idle_minutes", if (playerIdleEnabled) minutes else 0)
                        .apply()
                }
            }
            "playerIdleAction" -> {
                require(value in setOf("gallery", "immersion", "zoom_immersion", "screen_off")) { "未知护屏模式" }
                playerIdleAction = value
                getSharedPreferences("appearance", MODE_PRIVATE).edit().putString("player_idle_action", value).apply()
            }
            "partyMode" -> {
                val enabled = value.toBooleanStrictOrNull() ?: error("开关值无效")
                if (partyMode != enabled) phoneSessions.revokeRemote()
                partyMode = enabled
                if (enabled) {
                    if (ActiveQueue.radio) leaveRadio()
                    if (ActiveQueue.personalRadar != null) leavePersonalRadar()
                } else {
                    partySearches.values.forEach { it.session.cancel() }
                    partySearches.clear()
                    partyRequesters.clear()
                    partyRequesterClients.clear()
                }
                getSharedPreferences("playback", MODE_PRIVATE).edit().putBoolean("party_mode", enabled).apply()
            }
            "lyricFontLevel" -> {
                require(value in lyricFontLevels) { "未知歌词字号" }
                lyricFontLevel = value
                getSharedPreferences("appearance", MODE_PRIVATE).edit().putString("lyric_font_level", value).apply()
            }
            "githubProxy" -> {
                appUpdates.setGithubProxy(value)
            }
            "sleepTimer" -> {
                require(tv.prism.playback.SleepTimerPolicy.fromId(value) != null) { "未知睡眠定时" }
                setSleepTimer(value)
            }
            "lyricLrclib", "lyricKugou", "lyricNetease" -> {
                val enabled = value.toBooleanStrictOrNull() ?: error("开关值无效")
                val preference = when (key) {
                    "lyricLrclib" -> { lyricLrclib = enabled; "lrclib" }
                    "lyricKugou" -> { lyricKugou = enabled; "kugou" }
                    else -> { lyricNetease = enabled; "netease" }
                }
                getSharedPreferences(LyricSourcePrefs.PREFS, MODE_PRIVATE).edit().putBoolean(preference, enabled).apply()
                refreshLyricSources()
            }
            "pluginWorkerLimit" -> {
                val limit = value.toIntOrNull() ?: error("并发数无效")
                require(limit in 0..4) { "并发数应为 0～4" }
                pluginWorkerLimit = limit
                PluginWorkers.save(this, limit)
            }
            "recommendationSource", "chartSource" -> {
                val plugin = plugins.state.value.plugins.firstOrNull { it.id == value && it.enabled } ?: error("音源不存在或已停用")
                val preference = if (key == "recommendationSource") {
                    require(plugin.capabilities.recommendations) { "该音源不支持推荐" }
                    recommendationPluginId = value
                    "recommendation_plugin"
                } else {
                    require(plugin.capabilities.charts) { "该音源不支持榜单" }
                    chartPluginId = value
                    "chart_plugin"
                }
                getSharedPreferences("home", MODE_PRIVATE).edit().putString(preference, value).apply()
            }
            else -> error("未知设置项")
        }
    }

    internal fun toggleHomeShelf(id: String) {
        homeShelfHidden = if (id in homeShelfHidden) homeShelfHidden - id else homeShelfHidden + id
        getSharedPreferences("home", MODE_PRIVATE).edit()
            .putStringSet("hidden_shelves", homeShelfHidden.toHashSet()).apply()
    }

    /* After a backup restore the phone session must survive, so instead of recreate()
       the preference-backed state is read again in place. */
    internal fun reloadBackedState() {
        pinnedSources.reload()
        quality = getSharedPreferences("playback", MODE_PRIVATE).getString("quality", "standard") ?: "standard"
        setAutoSourceFallback(getSharedPreferences("playback", MODE_PRIVATE).getBoolean(SourceRecovery.PREFERENCE, false), persist = false)
        playMode = readPlaybackMode()
        theme = getSharedPreferences("appearance", MODE_PRIVATE).getString("theme", "gold") ?: "gold"
        showMiniLyrics = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("mini_lyrics", false)
        reduceMotion = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("reduce_motion", false)
        oledPixelShift = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("oled_pixel_shift", true)
        loadPlayerIdlePreferences()
        purgeLegacyDisplayPreferences()
        playerIdleAction = getSharedPreferences("appearance", MODE_PRIVATE).getString("player_idle_action", "gallery").let { if (it in setOf("gallery", "immersion", "zoom_immersion", "screen_off")) it!! else "gallery" }
        partyMode = getSharedPreferences("playback", MODE_PRIVATE).getBoolean("party_mode", false)
        if (!partyMode) {
            partySearches.values.forEach { it.session.cancel() }
            partySearches.clear()
            partyRequesters.clear()
            partyRequesterClients.clear()
        }
        lyricFontLevel = getSharedPreferences("appearance", MODE_PRIVATE).getString("lyric_font_level", "标准") ?: "标准"
        hideHeading = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("hide_heading", true)
        subLyrics = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("sub_lyrics", true)
        showPlayerLyrics = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("player_lyrics", true)
        immersionZoom = getSharedPreferences("appearance", MODE_PRIVATE).getBoolean("immersion_zoom", false)
        lyricLrclib = LyricSourcePrefs.lrclib(this)
        lyricKugou = LyricSourcePrefs.kugou(this)
        lyricNetease = LyricSourcePrefs.netease(this)
        refreshLyricSources()
        lyricCalibrationMs = playbackSong()?.let { LyricCalibration.load(this, it.key) } ?: 0L
        pluginWorkerLimit = PluginWorkers.saved(this)
        homeShelfHidden = getSharedPreferences("home", MODE_PRIVATE).getStringSet("hidden_shelves", null)?.toSet() ?: emptySet()
        recommendationPluginId = getSharedPreferences("home", MODE_PRIVATE).getString("recommendation_plugin", "") ?: ""
        chartPluginId = getSharedPreferences("home", MODE_PRIVATE).getString("chart_plugin", "") ?: ""
        searchHistory = loadSearchHistory()
        recentArtists = loadRecentArtists()
        SourcePlatforms.initialize(this)
    }

    /* History is kept per search type so 歌手 searches don't suggest 歌曲 terms.
       One JSON object under the old "history" key; a plain array there is the
       pre-type history, which belongs to 歌曲. */
    internal fun loadSearchHistory(): Map<String, List<String>> = runCatching {
        val stored = searchPreferences.getString("history", "[]") ?: "[]"
        runCatching {
            val root = JSONObject(stored)
            root.keys().asSequence().associateWith { key ->
                root.optJSONArray(key)?.let { a ->
                    (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.take(30)
                } ?: emptyList()
            }
        }.getOrElse {
            val legacy = JSONArray(stored)
            mapOf("music" to (0 until legacy.length()).map { legacy.optString(it) }.filter { it.isNotBlank() }.take(30))
        }
    }.getOrDefault(emptyMap())

    internal fun loadRecentArtists(): List<SavedSubject> = runCatching {
        val rows = JSONArray(searchPreferences.getString("recent_artists", "[]"))
        (0 until minOf(rows.length(), 8)).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            val data = row.optJSONObject("data") ?: return@mapNotNull null
            SavedSubject(row.getString("pluginId"), "artist", data, row.optString("sourceName"))
        }
    }.getOrDefault(emptyList())

    internal fun saveRecentArtists(artists: List<SavedSubject>) {
        recentArtists = artists
        val rows = JSONArray()
        artists.forEach { rows.put(JSONObject().put("pluginId", it.pluginId).put("data", it.data)
            .put("sourceName", it.sourceName)) }
        searchPreferences.edit().putString("recent_artists", rows.toString()).apply()
    }

    internal fun saveSearchHistory() {
        val root = JSONObject()
        searchHistory.forEach { (type, terms) -> root.put(type, JSONArray(terms)) }
        searchPreferences.edit().putString("history", root.toString()).apply()
    }

    private fun closePhoneSessions() {
        phoneSessions.close()
        pluginReplacements.clear()
    }

    internal fun showPluginImport(result: SyncResult) {
        status = result.message
        var bytes = pluginReplacements.sumOf { it.incoming.source.toByteArray(Charsets.UTF_8).size }
        for (replacement in result.replacements) {
            if (pluginReplacements.any { it.candidates.map { p -> p.id } == replacement.candidates.map { p -> p.id } && it.incoming.source == replacement.incoming.source }) continue
            bytes += replacement.incoming.source.toByteArray(Charsets.UTF_8).size
            if (bytes > Plugins.MAX_PENDING_SCRIPTS) { status += "；待确认文件过多，请分批导入"; break }
            pluginReplacements += replacement
        }
        if (pluginReplacements.isNotEmpty()) phoneSessions.dialogVisible = false
    }

    internal fun resolvePluginReplacement(id: String, action: String, targetId: String? = null) {
        check(!busy) { "正在处理音源，请稍后" }
        val replacement = pluginReplacements.firstOrNull { it.incoming.id == id } ?: error("替换请求已失效，请重新导入")
        pluginReplacements.remove(replacement)
        if (action == "cancel") { status = "已取消导入，保留原插件"; return }
        lifecycleScope.launch {
            busy = true
            try {
                showPluginImport(if (action == "new") plugins.installIndependent(replacement)
                    else plugins.confirmReplacement(replacement, targetId ?: replacement.candidates.single().id))
            }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { status = "替换失败：${e.message}" }
            finally { busy = false }
        }
    }

    /** A command acknowledgement is separate from the result of its asynchronous work. */
    internal fun runContentTask(key: String, message: String, block: suspend ((String) -> Unit) -> SyncResult): String {
        check(!busy && !restoringBackup && contentTasks.values.none { it.running } && pluginReplacements.isEmpty()) { "请先完成当前操作或音源替换确认" }
        val revision = ++contentTaskRevision
        contentTasks[key] = ContentTask(revision, message)
        busy = true
        lifecycleScope.launch {
            try {
                val result = block { progress ->
                    contentTasks[key] = ContentTask(revision, progress)
                    status = progress
                }
                showPluginImport(result)
                contentTasks[key] = ContentTask(revision, result.message, running = false, failed = result.failed)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) {
                val error = e.message ?: "操作失败"
                status = error
                contentTasks[key] = ContentTask(revision, error, running = false, failed = true)
            } finally { busy = false }
        }
        return JSONObject().put("ok", true).put("taskKey", key).put("taskRevision", revision).toString()
    }

    internal fun currentPhoneQualities(): List<String> {
        val stream = playbackSong() ?: return emptyList()
        val streamPlugin = plugins.state.value.plugins.firstOrNull { it.id == stream.pluginId } ?: return emptyList()
        return qualityOptions(streamPlugin, stream).filterNot { it in unsupportedTiers[stream.key].orEmpty() }
    }

    internal fun phoneSnapshot(importTarget: String, importCapableCount: Int, clientId: String = ""): String {
        val sourceState = plugins.state.value
        val libraryState = library.state.value
        val current = queue.getOrNull(queueIndex)
        val stream = playbackSong()
        val qualities = currentPhoneQualities()
        val shelves = tv.prism.ui.home.homeSectionOptions

        val currentMvSong = activeMvSong ?: current
        val mvState = if (activeMv != null) mvRemote?.read() else null
        val badges = currentAudioBadges(stream)
        val badgeList = buildList {
            if (badges.primary.isNotBlank()) add(badges.primary)
            badges.tags.forEach { add(it.label) }
        }
        val streamSpecLine = badges.tags.joinToString(" · ") { it.label }
        val activeArtwork = (stream?.artwork?.takeIf { it.isNotBlank() } ?: current?.artwork.orEmpty())
        val activeAlbum = (stream?.album?.takeIf { it.isNotBlank() } ?: current?.album.orEmpty())
        return PhoneRemoteSnapshot().apply {
            playback(
                queue = queue, queueIndex = queueIndex, order = playbackIndices(), offset = phoneQueueOffset,
                stream = stream,
                playing = mvState?.playing ?: (playing && playbackState != Player.STATE_ENDED),
                position = mvState?.position ?: positionMs,
                duration = mvState?.duration ?: durationMs,
                quality = playingQuality.ifBlank { tierFor(stream) },
                streamFormat = streamFormat, mode = playMode.id, radioActive = ActiveQueue.radio,
                streamBadges = badgeList,
                favorite = if (current?.pluginId == tv.prism.fn.FnMusic.ID) tv.prism.fn.FnMusic.get(this@MainActivity).isFavorite(current)
                    else current != null && libraryState.favorites.any { it.key == current.key },
                qualities = qualities, phase = playbackPhase,
                advancing = mvState?.advancing ?: (playbackPhase == PlaybackPhase.Ready && playbackActive && activeMv == null),
                seekable = mvState?.seekable ?: streamSeekable,
                hasMv = current != null && current.hasMv && sourceState.plugins.any { it.id == current.pluginId && it.enabled && it.capabilities.has("mvSource") },
                mvActive = activeMv != null,
                mvTitle = if (activeMv != null) currentMvSong?.title.orEmpty() else "",
                mvArtist = if (activeMv != null) currentMvSong?.artist.orEmpty() else "",
                mvSongKey = if (activeMv != null) currentMvSong?.key.orEmpty() else "",
                mvQuality = mvState?.quality.orEmpty(),
                mvLoop = mvState?.loopOne == true,
                mvSpeed = mvState?.speed ?: 1f,
                mvFill = mvState?.fillScreen == true,
                mvCanPrev = mvState?.canPrev == true,
                mvCanNext = mvState?.canNext == true,
                mvStatus = if (mvState != null) when {
                    mvState.error.isNotBlank() -> "MV 播放失败：${mvState.error}"
                    mvState.ended -> "MV 播放结束"
                    mvState.buffering -> "MV 缓冲中…"
                    mvState.playing -> "正在观看 MV"
                    else -> "MV 已暂停"
                } else "",
                partyMode = partyMode,
                clientId = clientId,
                partyRequesters = partyRequesters.toMap(),
                partyRequesterClients = partyRequesterClients.toMap(),
                personalRadarActive = ActiveQueue.personalRadar?.hasMore == true,
                personalRadarSource = ActiveQueue.personalRadar?.sourceName.orEmpty(),
                personalRadarLoading = personalRadarLoading,
                hasCover = activeArtwork.isNotBlank(),
                album = activeAlbum,
                streamSpec = streamSpecLine,
                audioPrimary = badges.primary,
                dolbyBadge = badges.dolbyCoverBadge.orEmpty(),
            )
            preferences(
                miniLyrics = showMiniLyrics, theme = theme, reduceMotion = reduceMotion,
                autoSourceFallback = autoSourceFallback, preferredQuality = quality,
                lyricFontLevel = lyricFontLevel, subLyrics = subLyrics,
                hideHeading = hideHeading, lyricLrclib = lyricLrclib, lyricKugou = lyricKugou, lyricNetease = lyricNetease,
                pluginWorkerLimit = pluginWorkerLimit, automaticWorkers = PluginWorkers.automatic(this@MainActivity),
                recommendationSource = Discovery.select(sourceState.plugins, recommendationPluginId) { it.recommendations }?.id.orEmpty(),
                chartSource = Discovery.select(sourceState.plugins, chartPluginId) { it.charts }?.id.orEmpty(),
                shelves = shelves, hiddenShelves = homeShelfHidden,
                oledPixelShift = oledPixelShift, playerIdleEnabled = playerIdleEnabled,
                playerIdleMinutes = playerIdleMinutes,
                playerIdleAction = playerIdleAction, partyMode = partyMode,
                playerLyrics = showPlayerLyrics, immersionZoom = immersionZoom,
                fnConnected = tv.prism.fn.FnMusic.get(this@MainActivity).activeId != null,
                githubProxy = if (partyMode) "" else tv.prism.updates.GitHubProxy.safeEditableValue(appUpdates.state.value.githubProxy),
                githubProxySummary = if (partyMode) "" else tv.prism.updates.GitHubProxy.displaySummary(appUpdates.state.value.githubProxy),
                sleepTimerMode = sleepTimerState.mode,
                sleepTimerLabel = sleepTimerLabel,
            )
            sources(plugins, importTarget, importCapableCount, pluginReplacements.firstOrNull(), partyMode = partyMode)
            if (partyMode) {
                val ps = partySearchFor(clientId)
                search(
                    type = "music", term = ps.term, generation = ps.session.generation,
                    running = ps.session.isRunning, hasMore = ps.nextPages.isNotEmpty(),
                    songs = ps.results, entityCount = 0,
                    currentKey = current?.key, choices = listOf("music" to "歌曲"),
                    sources = ps.sources,
                )
            } else {
                search(
                    type = searchType, term = searchTerm, generation = searchSession.generation,
                    running = searchSession.isRunning, hasMore = hasMore, songs = results, entityCount = entities.size,
                    currentKey = current?.key, choices = searchTypeChoices(sourceState.plugins.filter { it.enabled }),
                    sources = searchSources,
                )
            }
            activity(status, page, playerOpen, busy, restoringBackup, restoreMessage, restoreFailed, contentTasks)
        }.encode()
    }

    private val remoteCoverCache = object : LinkedHashMap<String, Pair<String, ByteArray>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, ByteArray>>?) = size > 8
    }
    private val remoteBrowseArtwork = object : LinkedHashMap<String, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 160
    }

    internal fun registerRemoteBrowseCover(artwork: String): String {
        val clean = artwork.trim()
        if (clean.isBlank()) return ""
        val hash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(clean.toByteArray(Charsets.UTF_8))
            .take(10)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val key = "b:$hash"
        synchronized(remoteBrowseArtwork) { remoteBrowseArtwork[key] = clean }
        return key
    }

    private val remoteCoverHttp by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    internal fun loadRemoteCover(songKey: String): Pair<String, ByteArray>? {
        val artwork = if (songKey.startsWith("b:")) {
            synchronized(remoteBrowseArtwork) { remoteBrowseArtwork[songKey] }.orEmpty()
        } else {
            val song = if (songKey.isBlank()) {
                playbackSong() ?: queue.getOrNull(queueIndex)
            } else {
                playbackSong()?.takeIf { it.key == songKey }
                    ?: queue.getOrNull(queueIndex)?.takeIf { it.key == songKey }
                    ?: queue.firstOrNull { it.key == songKey }
            } ?: return null
            song.artwork.trim()
        }
        if (artwork.isBlank()) return null
        synchronized(remoteCoverCache) { remoteCoverCache[artwork] }?.let { return it }
        val maxBytes = 2 * 1024 * 1024
        fun readBounded(input: java.io.InputStream): ByteArray? {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) return null
                out.write(buf, 0, n)
            }
            return out.toByteArray().takeIf { it.isNotEmpty() }
        }
        fun detectMime(declared: String?, bytes: ByteArray): String {
            val clean = declared?.substringBefore(';')?.trim()?.lowercase().orEmpty()
            if (clean.startsWith("image/")) return clean
            return when {
                bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                    bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "image/png"
                bytes.size >= 12 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                    bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() -> "image/webp"
                else -> "image/jpeg"
            }
        }
        val fetched: Pair<String, ByteArray>? = runCatching {
            when {
                artwork.startsWith("https://${tv.prism.fn.FnMusic.HOST}/cover/") -> {
                    val parsed = okhttp3.HttpUrl.Companion.run { artwork.toHttpUrlOrNull() } ?: return null
                    val segments = parsed.pathSegments
                    if (segments.size < 3 || segments[0] != "cover") return null
                    val response = tv.prism.fn.FnMusic.get(this).openResource(segments[1], segments[2], cover = true, largeCover = false)
                    response.use { res ->
                        if (!res.isSuccessful) return null
                        val body = res.body ?: return null
                        val bytes = body.byteStream().use(::readBounded) ?: return null
                        detectMime(res.header("Content-Type"), bytes) to bytes
                    }
                }
                artwork.startsWith("content://") -> {
                    val uri = android.net.Uri.parse(artwork)
                    val mime = contentResolver.getType(uri)
                    val bytes = contentResolver.openInputStream(uri)?.use(::readBounded) ?: return null
                    detectMime(mime, bytes) to bytes
                }
                artwork.startsWith("http://") || artwork.startsWith("https://") -> {
                    val req = okhttp3.Request.Builder().url(artwork).build()
                    remoteCoverHttp.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return null
                        val body = res.body ?: return null
                        val bytes = body.byteStream().use(::readBounded) ?: return null
                        detectMime(res.header("Content-Type"), bytes) to bytes
                    }
                }
                else -> null
            }
        }.getOrNull()
        if (fetched != null) {
            synchronized(remoteCoverCache) { remoteCoverCache[artwork] = fetched }
        }
        return fetched
    }

    internal fun phoneLyricsJson(songKey: String): String {
        val current = queue.getOrNull(queueIndex)
        val currentKey = current?.key.orEmpty()
        if (songKey.isNotBlank() && songKey != currentKey) {
            return JSONObject()
                .put("songKey", songKey)
                .put("subLyrics", subLyrics)
                .put("lines", JSONArray())
                .toString()
        }
        val lines = JSONArray()
        lyrics.take(400).forEach { line ->
            val obj = JSONObject()
                .put("t", (line.timeMs + lyricCalibrationMs).coerceAtLeast(0L))
                .put("l", line.text)
            if (line.supportingLines.isNotEmpty()) {
                obj.put("s", line.supportingLines.joinToString("\n"))
            }
            lines.put(obj)
        }
        return JSONObject()
            .put("songKey", currentKey)
            .put("subLyrics", subLyrics)
            .put("lines", lines)
            .toString()
    }

    internal fun togglePhonePlayback() = togglePlayback()

    internal fun changePhoneSearchType(type: String) {
        require(!busy) { "电视正在搜索，稍后再改筛选" }
        val choices = searchTypeChoices(plugins.state.value.plugins.filter { it.enabled })
        require(choices.any { it.first == type }) { "没有已启用的音源支持这种搜索" }
        if (searchType == type) return
        searchType = type
        searchViewModel.clearResults()
        searchViewModel.state.value.draft.takeIf { it.isNotBlank() }?.let { search(it, navigating = true) }
    }

    internal fun changePhoneSearchSource(id: String) {
        require(!busy) { "电视正在搜索，稍后再改筛选" }
        if (id.isEmpty()) {
            searchSources = emptySet()
        } else {
            val active = plugins.state.value.plugins.firstOrNull { it.id == id && it.enabled }
                ?: error("这个音源不存在或已停用")
            searchSources = if (id in searchSources) searchSources - id else searchSources + id
            selectedPlugin = active.id
        }
        searchViewModel.clearResults()
        searchViewModel.state.value.draft.takeIf { it.isNotBlank() }?.let { search(it, navigating = true) }
    }

    internal fun restorePhoneBackup(value: String) {
        check(!busy && pluginReplacements.isEmpty()) { "请先完成当前音源操作" }
        restoringBackup = true
        busy = true
        restoreFailed = false
        restoreMessage = "正在恢复曲库、音源与设置…"
        phoneSessions.closeForm()
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { LibraryBackup.apply(this@MainActivity, library, plugins, JSONObject(value)) }
                reloadBackedState()
                restoreMessage = "备份恢复完成，电视已应用曲库、音源与设置。"
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                runCatching { reloadBackedState() }
                restoreFailed = true
                restoreMessage = "恢复未完成：${error.message ?: "未知错误"}。部分数据可能已更新。"
            } finally {
                restoringBackup = false
                busy = false
                status = restoreMessage
            }
        }
    }

    /* Only offer the search types some enabled source can actually answer: a type every source
       ignores would always land on an empty list. The TV page and the phone remote both read this,
       so the two can never present a different set of choices. */
    internal fun searchTypeChoices(active: List<Plugin>): List<Pair<String, String>> =
        availableSearchTypes(active)

    /* androidx 把 ComponentActivity.dispatchKeyEvent 标成库内可见，只是不想让外部改它的
       按键分发；遥控器需要在视图之前拦媒体键与熄屏唤醒键，只能在这里接，按原意抑制。 */
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!::plugins.isInitialized) return super.dispatchKeyEvent(event)
        // Consume the whole wake press; a fresh down also recovers from a missing key-up.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) wakeKeys.remove(event.keyCode)
        if (event.keyCode in wakeKeys) {
            if (event.action == KeyEvent.ACTION_UP) wakeKeys.remove(event.keyCode)
            return true
        }
        val wakeKey = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SEARCH,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT -> true
            else -> false
        }
        if (playerScreenOff && playerOpen && wakeKey) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                wakeKeys.add(event.keyCode)
                playerScreenOff = false
            }
            return true
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (event.action == KeyEvent.ACTION_UP && event.keyCode == repeatedDirection) {
                    repeatedDirection = KeyEvent.KEYCODE_UNKNOWN
                } else if (event.action == KeyEvent.ACTION_DOWN) {
                    if (event.repeatCount == 0) {
                        repeatedDirection = KeyEvent.KEYCODE_UNKNOWN
                        lastDirectionRepeatAt = 0
                    } else {
                        repeatedDirection = event.keyCode
                        if (event.eventTime - lastDirectionRepeatAt < 65L) return true
                        lastDirectionRepeatAt = event.eventTime
                    }
                }
            }
        }
        if (activeMv != null && event.keyCode in setOf(
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
                KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND,
                KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            )) {
            dispatchWithFocusRecovery(event)
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_NEXT -> { step(1); return true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { step(-1); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { togglePlayback(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { if (!pauseRecoveryIfPending()) controller?.pause(); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { resumePlayback(); return true }
                KeyEvent.KEYCODE_SEARCH -> { page = "fnsearch"; playerOpen = false; return true }
                /* Remotes have a MENU key that long-press does not cover. The queue is the
                   thing with no other one-press door on the home page. */
                KeyEvent.KEYCODE_MENU -> {
                    dispatchWithFocusRecovery(event)
                    return true
                }
            }
        }
        if (event.keyCode == KeyEvent.KEYCODE_MENU && event.action == KeyEvent.ACTION_UP) {
            if (dispatchWithFocusRecovery(event)) return true
            if (activeMv == null && queue.isNotEmpty()) queueOpen = true
            return true
        }
        /* The TV IME can swallow the first BACK while a text field is its target, which would
           strand the press before the app's BackHandler sees it. On TV, closing it here lets the
           same press through so BACK navigates in one press; on touch/car devices, let the open
           IME consume the first BACK to dismiss itself without leaving the current page. */
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN && activeDeviceProfile.isTv) {
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
            if (imm?.isAcceptingText == true) imm.hideSoftInputFromWindow(window.decorView.windowToken, 0)
        }
        val dispatched = dispatchWithFocusRecovery(event)
        // Some TV keyboards leave BACK's release unhandled by the platform back bridge.
        // Child players/dialogs keep their handled events; only an unhandled release falls back.
        if (!dispatched && event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return dispatched
    }

    @SuppressLint("RestrictedApi") // Forward unhandled keys through ComponentActivity's dispatcher.
    internal fun dispatchWithFocusRecovery(event: KeyEvent): Boolean {
        return try {
            super.dispatchKeyEvent(event)
        } catch (e: IllegalStateException) {
            val noActiveFocus = e.message == "Event can't be processed because we do not have an active focus target."
            val detachedTarget = e.message?.contains("FocusRequester is not initialized") == true
            if (!noActiveFocus && !detachedTarget) throw e
            if (event.action == KeyEvent.ACTION_DOWN) wakeKeys.add(event.keyCode)
            if (noActiveFocus) {
                // Android can still consider the Compose view focused after its internal
                // target disappears. Reacquire view focus after the current dispatch finishes.
                val owner = currentFocus ?: window.decorView
                owner.post {
                    if (!isFinishing && !isDestroyed && owner.isAttachedToWindow && owner.hasWindowFocus()) {
                        owner.clearFocus()
                        owner.requestFocus()
                    }
                }
                focusRecovery++
                /* BACK／菜单不重放：换了上下文再做一次就串味了。 */
                if (event.action == KeyEvent.ACTION_DOWN && !replaying && event.keyCode in replayableKeys) replayKey = KeyEvent(event)
            }
            /* BACK is the one key that must never be dropped: a detail whose focused node
               was just replaced would otherwise need a second press to go back at all. */
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (swallowedBackDown != event.downTime) {
                        swallowedBackDown = event.downTime
                        onBackPressedDispatcher.onBackPressed()
                    }
                } else if (event.action == KeyEvent.ACTION_UP) {
                    val matchedDown = swallowedBackDown == event.downTime
                    swallowedBackDown = -1L
                    if (!matchedDown && !event.isCanceled) {
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
            android.util.Log.w("PrismFocus", "焦点暂不可用，忽略本次按键 ${event.keyCode}；恢复焦点=$noActiveFocus")
            true
        }
    }

    @OptIn(ExperimentalLayoutApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    override fun onDestroy() {
        radioJob?.cancel(); radioAdvanceJob?.cancel()
        personalRadarJob?.cancel(); personalRadarAdvanceJob?.cancel()
        if (::appUpdates.isInitialized) { updateJob?.cancel(); appUpdates.cancelNetwork() }
        closePhoneSessions()
        recovery?.ready?.cancel(); recovery = null
        lyricJob?.cancel(); resolving?.cancel()
        val previous = controller
        controller = null
        syncSessionQueueState(previous, Triple(false, false, false))
        previous?.removeListener(listener)
        connection?.let { MediaController.releaseFuture(it); connection = null }
        super.onDestroy()
    }
    override fun onStop() {
        repeatedDirection = KeyEvent.KEYCODE_UNKNOWN
        lastDirectionRepeatAt = 0
        playerScreenOff = false
        screenOffSettled = true
        wakeKeys.clear()
        if (::resumeStore.isInitialized && !exitingAfterResumeSave) saveResume()
        closePhoneSessions()
        super.onStop()
    }

}


internal data class BrowseSnapshot(
    val title: String, val kind: String, val item: JSONObject, val pluginId: String,
    val songs: List<Song>, val page: Int, val more: Boolean, val status: String,
    val albums: List<JSONObject>, val info: JSONObject?,
)

internal data class BrowseReturn(val page: String, val playerOpen: Boolean, val browse: BrowseSnapshot?, val focusKey: String = "", val playerMenuRow: String? = null)

internal fun clock(ms: Long) = "%d:%02d".format(ms / 60_000, (ms / 1000) % 60)

internal fun directorySize(dir: java.io.File): Long =
    dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

internal fun clearDirectory(dir: java.io.File, except: java.io.File? = null) {
    dir.listFiles()?.forEach { if (it != except) it.deleteRecursively() }
}




/**
 * Holds a committed seek target until the out-of-process `:player` MediaController settles on it,
 * preventing progress bars, clock readouts, and lyrics from snapping back to the stale pre-seek
 * position during the cross-process Binder + ExoPlayer seek window.
 */
internal class SeekHold(private val clockMs: () -> Long = android.os.SystemClock::elapsedRealtime) {
    var targetMs: Long? = null
        private set
    var originMs: Long = 0L
        private set
    var setAtMs: Long = 0L
        private set

    fun begin(target: Long, origin: Long) {
        targetMs = target.coerceAtLeast(0L)
        originMs = origin.coerceAtLeast(0L)
        setAtMs = clockMs()
    }

    fun clear() {
        targetMs = null
        originMs = 0L
        setAtMs = 0L
    }

    fun onSeekDiscontinuity(newPositionMs: Long) {
        val pending = targetMs ?: return
        if (kotlin.math.abs(newPositionMs - pending) <= DISCONTINUITY_TOLERANCE_MS) {
            clear()
        }
    }

    fun resolve(reportedMs: Long): Long {
        val pending = targetMs ?: return reportedMs
        val elapsed = (clockMs() - setAtMs).coerceAtLeast(0L)
        val settled = elapsed >= TIMEOUT_MS ||
            (kotlin.math.abs(reportedMs - pending) <= SETTLE_TOLERANCE_MS &&
                (kotlin.math.abs(originMs - pending) > SETTLE_TOLERANCE_MS || elapsed >= SHORT_SEEK_HOLD_MS))
        if (settled) {
            clear()
            return reportedMs
        }
        return pending
    }

    companion object {
        const val TIMEOUT_MS = 1_500L
        const val SETTLE_TOLERANCE_MS = 1_200L
        const val DISCONTINUITY_TOLERANCE_MS = 1_500L
        const val SHORT_SEEK_HOLD_MS = 250L
    }
}

@Composable
internal fun LoadingStatus(status: String, fontSize: Int) {
    if (status.startsWith("正在加载")) PrismLoadingSkeleton(status)
    else Text(status, color = LocalPrismColors.current.muted, fontSize = fontSize.sp)

}
