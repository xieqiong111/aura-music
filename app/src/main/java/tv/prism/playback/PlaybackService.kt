package tv.prism.playback

import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.google.common.util.concurrent.SettableFuture
import tv.prism.audio.signal.AuraCommands
import tv.prism.audio.signal.AuraSettings
import tv.prism.audio.signal.AuraMode
import tv.prism.audio.signal.AuraSignalEngine
import tv.prism.audio.signal.RouteSwitchCoordinator
import tv.prism.audio.dsp.WavImpulse
import java.util.concurrent.Executors
import tv.prism.MainActivity
import tv.prism.ui.isConstrainedRam
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

internal const val ACTION_OPEN_PLAYER = "tv.prism.action.OPEN_PLAYER"
internal const val EXTRA_OPEN_PLAYER = "tv.prism.extra.OPEN_PLAYER"

private class PlaybackSourceConfig(val headers: Map<String, String>, val cipher: Qmc2Cipher?, val clearKey: String?)

/** Each item owns its request headers and cipher; tracks on the same CDN never share keys. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class PrismMediaSourceFactory(private val context: Context) : MediaSource.Factory {
    private val supported = DefaultMediaSourceFactory(context).supportedTypes
    private var drm: DrmSessionManagerProvider? = null
    private var errors: LoadErrorHandlingPolicy? = null
    private val clearKeyManagers = mutableMapOf<String, DefaultDrmSessionManager>()

    private fun clearKeyManager(key: String) = clearKeyManagers.getOrPut(key) { clearKeySessionManager(key) }
    fun release() { clearKeyManagers.values.forEach { it.release() }; clearKeyManagers.clear() }

    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory = apply { drm = provider }
    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory = apply { errors = policy }
    override fun getSupportedTypes(): IntArray = supported.clone()

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val config = mediaItem.localConfiguration?.tag as? PlaybackSourceConfig
        val http = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(config?.headers.orEmpty())
        val upstream: DataSource.Factory = if (mediaItem.localConfiguration?.uri?.host == tv.prism.fn.FnMusic.HOST)
            DataSource.Factory { tv.prism.fn.FnCachedSource(context) } else DefaultDataSource.Factory(context, http)
        val cipher = config?.cipher
        val dataSources = if (cipher == null) upstream else DataSource.Factory { QmcDataSource(upstream.createDataSource(), cipher) }
        val extractors = androidx.media3.extractor.DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val factory = DefaultMediaSourceFactory(dataSources, extractors)
        val clearKey = config?.clearKey
        if (clearKey == null) drm?.let(factory::setDrmSessionManagerProvider)
        else factory.setDrmSessionManagerProvider { clearKeyManager(clearKey) }
        errors?.let(factory::setLoadErrorHandlingPolicy)
        // Neither headers nor keys are included in the timeline/notification metadata.
        return factory.createMediaSource(mediaItem.buildUpon().setTag(null).build())
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class PrismSessionPlayer(
    private val rawPlayer: ExoPlayer,
    private val onExternalStep: (Int) -> Boolean,
) : ForwardingPlayer(rawPlayer) {
    private val wrappedListeners = LinkedHashMap<Player.Listener, Player.Listener>()
    private var appQueueActive = false
    private var canStepPrev = false
    private var canStepNext = false

    // Implement Player.Listener directly instead of `Player.Listener by delegate`: Kotlin interface
    // delegation skips Java `default` methods, which would turn every other Media3 callback into a no-op.
    @Suppress("DEPRECATION")
    private inner class ListenerWrapper(
        private val delegate: Player.Listener,
    ) : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) =
            delegate.onEvents(this@PrismSessionPlayer, events)

        override fun onTimelineChanged(timeline: Timeline, reason: Int) =
            delegate.onTimelineChanged(timeline, reason)

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) =
            delegate.onMediaItemTransition(mediaItem, reason)

        override fun onTracksChanged(tracks: Tracks) =
            delegate.onTracksChanged(tracks)

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) =
            delegate.onMediaMetadataChanged(mediaMetadata)

        override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) =
            delegate.onPlaylistMetadataChanged(mediaMetadata)

        override fun onIsLoadingChanged(isLoading: Boolean) =
            delegate.onIsLoadingChanged(isLoading)

        @Deprecated("Deprecated in Java")
        override fun onLoadingChanged(isLoading: Boolean) =
            delegate.onLoadingChanged(isLoading)

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) =
            delegate.onAvailableCommandsChanged(this@PrismSessionPlayer.availableCommands)

        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) =
            delegate.onTrackSelectionParametersChanged(parameters)

        @Deprecated("Deprecated in Java")
        override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) =
            delegate.onPlayerStateChanged(playWhenReady, playbackState)

        override fun onPlaybackStateChanged(playbackState: Int) =
            delegate.onPlaybackStateChanged(playbackState)

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
            delegate.onPlayWhenReadyChanged(playWhenReady, reason)

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) =
            delegate.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)

        override fun onIsPlayingChanged(isPlaying: Boolean) =
            delegate.onIsPlayingChanged(isPlaying)

        override fun onRepeatModeChanged(repeatMode: Int) =
            delegate.onRepeatModeChanged(repeatMode)

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) =
            delegate.onShuffleModeEnabledChanged(shuffleModeEnabled)

        override fun onPlayerError(error: PlaybackException) =
            delegate.onPlayerError(error)

        override fun onPlayerErrorChanged(error: PlaybackException?) =
            delegate.onPlayerErrorChanged(error)

        @Deprecated("Deprecated in Java")
        override fun onPositionDiscontinuity(reason: Int) =
            delegate.onPositionDiscontinuity(reason)

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) = delegate.onPositionDiscontinuity(oldPosition, newPosition, reason)

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) =
            delegate.onPlaybackParametersChanged(playbackParameters)

        override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) =
            delegate.onSeekBackIncrementChanged(seekBackIncrementMs)

        override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) =
            delegate.onSeekForwardIncrementChanged(seekForwardIncrementMs)

        override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) =
            delegate.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)

        override fun onAudioSessionIdChanged(audioSessionId: Int) =
            delegate.onAudioSessionIdChanged(audioSessionId)

        override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) =
            delegate.onAudioAttributesChanged(audioAttributes)

        override fun onVolumeChanged(volume: Float) =
            delegate.onVolumeChanged(volume)

        override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) =
            delegate.onSkipSilenceEnabledChanged(skipSilenceEnabled)

        override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) =
            delegate.onDeviceInfoChanged(deviceInfo)

        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) =
            delegate.onDeviceVolumeChanged(volume, muted)

        override fun onVideoSizeChanged(videoSize: VideoSize) =
            delegate.onVideoSizeChanged(videoSize)

        override fun onSurfaceSizeChanged(width: Int, height: Int) =
            delegate.onSurfaceSizeChanged(width, height)

        override fun onRenderedFirstFrame() =
            delegate.onRenderedFirstFrame()

        @Deprecated("Deprecated in Java")
        override fun onCues(cues: List<Cue>) =
            delegate.onCues(cues)

        override fun onCues(cueGroup: CueGroup) =
            delegate.onCues(cueGroup)

        override fun onMetadata(metadata: Metadata) =
            delegate.onMetadata(metadata)
    }

    override fun addListener(listener: Player.Listener) {
        if (listener in wrappedListeners) return
        val wrapper = ListenerWrapper(listener)
        wrappedListeners[listener] = wrapper
        rawPlayer.addListener(wrapper)
    }

    override fun removeListener(listener: Player.Listener) {
        val proxy = wrappedListeners.remove(listener) ?: return
        rawPlayer.removeListener(proxy)
    }

    fun updateAppQueueState(active: Boolean, prev: Boolean, next: Boolean) {
        if (appQueueActive == active && canStepPrev == prev && canStepNext == next) return
        appQueueActive = active
        canStepPrev = prev
        canStepNext = next
        val cmds = availableCommands
        wrappedListeners.keys.toList().forEach { it.onAvailableCommandsChanged(cmds) }
    }

    override fun getAvailableCommands(): Player.Commands {
        val base = super.getAvailableCommands()
        if (!appQueueActive) return base
        return base.buildUpon().apply {
            if (canStepPrev) {
                add(COMMAND_SEEK_TO_PREVIOUS)
                add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            } else {
                remove(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            }
            if (canStepNext) {
                add(COMMAND_SEEK_TO_NEXT)
                add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            } else {
                remove(COMMAND_SEEK_TO_NEXT)
                remove(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            }
        }.build()
    }

    override fun isCommandAvailable(command: Int): Boolean =
        if (!appQueueActive) super.isCommandAvailable(command) else availableCommands.contains(command)

    override fun seekToNext() {
        if (appQueueActive) {
            if (canStepNext) onExternalStep(1)
            return
        }
        super.seekToNext()
    }

    override fun seekToNextMediaItem() {
        if (appQueueActive) {
            if (canStepNext) onExternalStep(1)
            return
        }
        super.seekToNextMediaItem()
    }

    override fun seekToPrevious() {
        if (appQueueActive && canStepPrev) {
            if (onExternalStep(-1)) return
        }
        super.seekToPrevious()
    }

    override fun seekToPreviousMediaItem() {
        if (appQueueActive) {
            if (canStepPrev) onExternalStep(-1)
            return
        }
        super.seekToPreviousMediaItem()
    }
}

internal data class LoadControlProfile(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val targetBufferBytes: Int,
    val backBufferMs: Int,
)

internal fun resolveLoadControlProfile(
    totalRamBytes: Long,
    memoryClassMb: Int,
    isLowRamDevice: Boolean,
): LoadControlProfile = if (isConstrainedRam(totalRamBytes, memoryClassMb, isLowRamDevice)) {
    LoadControlProfile(
        minBufferMs = 6_000,
        maxBufferMs = 15_000,
        bufferForPlaybackMs = 500,
        bufferForPlaybackAfterRebufferMs = 2_500,
        targetBufferBytes = 6 * 1024 * 1024,
        backBufferMs = 0,
    )
} else {
    LoadControlProfile(
        minBufferMs = 12_000,
        maxBufferMs = 30_000,
        bufferForPlaybackMs = 500,
        bufferForPlaybackAfterRebufferMs = 3_000,
        targetBufferBytes = 12 * 1024 * 1024,
        // Keep one ten-second remote rewind in memory, with room for key release.
        backBufferMs = 12_000,
    )
}

/** Playback is separate from the UI so a native decoder crash does not also kill the UI. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var mediaSourceFactory: PrismMediaSourceFactory
    private val appQueueStates = LinkedHashMap<ControllerInfo, Triple<Boolean, Boolean, Boolean>>()

    private val auraHandler = Handler(Looper.getMainLooper())
    private val auraValidation = Executors.newSingleThreadExecutor()
    private var auraClosed = false
    private var audioManagerRef: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var routeCoordinator: RouteSwitchCoordinator? = null
    private var activeEngineRef: AuraSignalEngine? = null
    override fun onCreate() {
        super.onCreate()
        mediaSourceFactory = PrismMediaSourceFactory(this)
        val prefs = getSharedPreferences("aura_native_audio_v1", Context.MODE_PRIVATE)
        // The route is not known before playback. Never apply a previous device's DSP blindly.
        val boot = AuraSettings()
        var engine = AuraSignalEngine(this, boot, null)
        activeEngineRef = engine
        fun makeEnginePlayer(e: AuraSignalEngine): ExoPlayer {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            if (am != null) runCatching { am.getMemoryInfo(memInfo) }
            val profile = resolveLoadControlProfile(
                totalRamBytes = memInfo.totalMem,
                memoryClassMb = am?.memoryClass ?: 192,
                isLowRamDevice = am?.isLowRamDevice == true,
            )
            return ExoPlayer.Builder(this, e.rendererFactory())
                .setMediaSourceFactory(mediaSourceFactory)
                .setLoadControl(
                    DefaultLoadControl.Builder()
                        .setBufferDurationsMs(
                            profile.minBufferMs,
                            profile.maxBufferMs,
                            profile.bufferForPlaybackMs,
                            profile.bufferForPlaybackAfterRebufferMs,
                        )
                        .setTargetBufferBytes(profile.targetBufferBytes)
                        .setPrioritizeTimeOverSizeThresholds(false)
                        .setBackBuffer(profile.backBufferMs, false)
                        .build()
                )
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                .setHandleAudioBecomingNoisy(true).build().also(e::attach)
        }
        var player = makeEnginePlayer(engine)
        lateinit var sessionPlayer: PrismSessionPlayer
        fun syncQueueCapabilities() {
            val connected = session?.connectedControllers?.toSet().orEmpty()
            appQueueStates.keys.retainAll(connected)
            val active = appQueueStates.entries.lastOrNull { it.value.first }?.value
            if (active != null) {
                sessionPlayer.updateAppQueueState(active = true, prev = active.second, next = active.third)
            } else {
                sessionPlayer.updateAppQueueState(active = false, prev = false, next = false)
            }
        }
        fun wrap(raw: ExoPlayer) = PrismSessionPlayer(raw) { direction ->
            val liveSession = session ?: return@PrismSessionPlayer false
            val connected = liveSession.connectedControllers.toSet()
            appQueueStates.keys.retainAll(connected)
            val target = appQueueStates.entries.lastOrNull { it.value.first }?.key
            if (target == null) {
                syncQueueCapabilities()
                false
            } else {
                liveSession.sendCustomCommand(
                    target,
                    playbackSessionStepCommand,
                    Bundle().apply { putInt("direction", direction) },
                )
                true
            }
        }
        fun observe(observed: ExoPlayer) {
            observed.addAnalyticsListener(object : AnalyticsListener {
            private val window = Timeline.Window()

            private fun send(time: AnalyticsListener.EventTime, data: Bundle) {
                if (observed !== player) return
                // Use the timeline that produced the event, before crossing the process boundary.
                if (time.windowIndex !in 0 until time.timeline.windowCount) return
                val id = time.timeline.getWindow(time.windowIndex, window).mediaItem.mediaId
                data.putString("mediaId", id)
                session?.let { session ->
                    session.connectedControllers.filter { it.uid == applicationInfo.uid }.forEach {
                        session.sendCustomCommand(it, playbackAttemptCommand, data)
                    }
                }
            }

            override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
                send(eventTime, Bundle().apply {
                    putInt("state", state)
                    putLong("duration", player.duration)
                    putInt("suppressionReason", player.playbackSuppressionReason)
                })
            }

            override fun onPlaybackSuppressionReasonChanged(eventTime: AnalyticsListener.EventTime, playbackSuppressionReason: Int) {
                send(eventTime, Bundle().apply {
                    putInt("suppressionReason", playbackSuppressionReason)
                })
            }

            override fun onMediaItemTransition(eventTime: AnalyticsListener.EventTime, mediaItem: MediaItem?, reason: Int) {
                if ((reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) &&
                    mediaItem != null
                ) {
                    send(eventTime, Bundle().apply {
                        putBoolean("autoTransition", true)
                        putLong("duration", player.duration)
                    })
                }
            }

            override fun onIsPlayingChanged(eventTime: AnalyticsListener.EventTime, isPlaying: Boolean) {
                send(eventTime, Bundle().apply { putBoolean("active", isPlaying) })
            }

            override fun onPlayWhenReadyChanged(eventTime: AnalyticsListener.EventTime, playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) send(eventTime, Bundle().apply { putBoolean("pause", true) })
            }

            override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
                val causes = generateSequence(error as Throwable) { it.cause }.take(8).toList()
                send(eventTime, Bundle().apply {
                    putBundle("error", error.toBundle())
                    putString("httpCode", causes.firstNotNullOfOrNull {
                        (it as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode?.toString()
                            ?: Regex("Response code: (\\d{3})").find(it.message.orEmpty())?.groupValues?.get(1)
                    })
                    putString("protection", causes.filterIsInstance<QmcDecryptionException>().firstOrNull()?.message)
                })
            }
        })
        }
        sessionPlayer = wrap(player)
        observe(player)
        var abId: String? = null
        var abA = -1L
        var abB = -1L
        fun clearLoop() { abId=null; abA=-1; abB=-1 }
        var deviceKey: String? = null
        var revision = 0L
        fun applyConfig(next: AuraSettings, ir: WavImpulse?) {
            if (next.mode == engine.config.mode) { engine.apply(next, ir); return }
            // Recreate only the playback engine, not the MediaSession; controllers stay attached.
            // Stopping alone would leave renderer format/bitstream capability decisions cached.
            val old = player
            val oldEngine = engine
            val nextEngine = AuraSignalEngine(this, next, ir)
            nextEngine.onRoutingEvent = oldEngine.onRoutingEvent
            val replacement = makeEnginePlayer(nextEngine)
            try {
                val items = (0 until old.mediaItemCount).map { old.getMediaItemAt(it) }
                val index = old.currentMediaItemIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
                val pos = if (old.isCurrentMediaItemSeekable) old.currentPosition.coerceAtLeast(0) else C.TIME_UNSET
                val wasReady = old.playWhenReady
                val oldWasPrepared = old.playbackState != Player.STATE_IDLE
                replacement.repeatMode = old.repeatMode
                replacement.shuffleModeEnabled = old.shuffleModeEnabled
                replacement.volume = old.volume
                replacement.playbackParameters = old.playbackParameters
                if (items.isNotEmpty()) replacement.setMediaItems(items, index, pos)
                val wrapper = wrap(replacement)
                session?.setPlayer(wrapper)
                old.pause()
                player = replacement; sessionPlayer = wrapper; engine = nextEngine; activeEngineRef = nextEngine
                observe(replacement)
                syncQueueCapabilities()
                // Release old audio focus/track before asking the replacement to play.
                oldEngine.release()
                old.release()
                if (items.isNotEmpty() && oldWasPrepared) {
                    replacement.prepare(); replacement.playWhenReady = wasReady
                }
            } catch (failure: RuntimeException) {
                if (player !== replacement) {
                    nextEngine.release()
                    replacement.release()
                }
                throw failure
            }
        }
        fun profileKey() = deviceKey?.let { "route_" + it } ?: "default"
        val coordinator = RouteSwitchCoordinator(
            debounceMs = RouteSwitchCoordinator.DEFAULT_DEBOUNCE_MS,
            schedule = { delayMs, task ->
                val runnable = Runnable(task)
                auraHandler.postDelayed(runnable, delayMs)
                RouteSwitchCoordinator.Cancellable { auraHandler.removeCallbacks(runnable) }
            }
        ) { settledKey ->
            if (auraClosed || deviceKey == settledKey) return@RouteSwitchCoordinator
            deviceKey = settledKey
            val expected = ++revision
            val saved = AuraSettings.decode(prefs.getString(profileKey(), null))
                ?: AuraSettings.decode(prefs.getString("default", null)) ?: AuraSettings()
            if (saved != engine.config) {
                auraValidation.execute {
                    val prepared = runCatching {
                        saved to (if (saved.mode == AuraMode.DSP) saved.impulse(this@PlaybackService) else null)
                    }
                    auraHandler.post {
                        if (!auraClosed && revision == expected && deviceKey == settledKey) {
                            val (target, ir) = prepared.getOrElse { AuraSettings() to null }
                            runCatching { applyConfig(target, ir) }
                        }
                    }
                }
            }
        }
        routeCoordinator = coordinator
        val inspectRoute: () -> Unit = {
            if (!auraClosed) {
                val routed = engine.routed()
                if (routed != null) {
                    coordinator.onRouteObserved(engine.profileKey(routed))
                }
            }
        }
        engine.onRoutingEvent = {
            activeEngineRef?.invalidateRouteCapabilityCache()
            auraHandler.post(inspectRoute)
        }
        val am = getSystemService(AudioManager::class.java)
        if (am != null) {
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    activeEngineRef?.invalidateRouteCapabilityCache()
                    inspectRoute()
                }
                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                    activeEngineRef?.invalidateRouteCapabilityCache()
                    inspectRoute()
                }
            }
            audioManagerRef = am
            audioDeviceCallback = cb
            am.registerAudioDeviceCallback(cb, auraHandler)
        }
        fun submitConfig(args:Bundle):ListenableFuture<SessionResult> {
            val future = SettableFuture.create<SessionResult>()
            if (args.containsKey("abA") || args.containsKey("abB")) {
                // A/B is exclusive of other config writes in a single command; no partial application.
                val a=args.getLong("abA",-1); val b=args.getLong("abB",-1)
                val good=if (args.keySet()!=setOf("abA","abB")) false
                    else if(a == -1L && b == -1L) { clearLoop(); true }
                    else if(player.isCurrentMediaItemSeekable && a>=0 && b>=a && b-a>=300 && b<=player.duration) {
                        abA=a; abB=b; abId=player.currentMediaItem?.mediaId; true
                    } else false
                return Futures.immediateFuture(SessionResult(if(good) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE))
            }
            val previous = engine.config
            val targetKey = profileKey()
            val expectedRevision = revision
            // Never perform file reads/IR verification on the audio realtime thread or UI looper.
            auraValidation.execute {
                val parsed = runCatching {
                    val next = previous.changed(args)
                    val ir = if (next.mode == AuraMode.DSP) next.impulse(this) else null
                    if (ir != null) require(next.firTrim < ir.frames) { "IR 补偿超过长度" }
                    next to ir
                }
                auraHandler.post {
                    if (auraClosed || expectedRevision != revision || profileKey() != targetKey) {
                        future.set(SessionResult(SessionError.ERROR_INVALID_STATE)); return@post
                    }
                    val outcome = parsed.mapCatching { (next, ir) ->
                        applyConfig(next, ir)
                        prefs.edit().putString(targetKey, next.encode()).apply()
                        revision++
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }
                    future.set(outcome.getOrElse { SessionResult(SessionError.ERROR_BAD_VALUE, Bundle().apply {
                        putString("error", "参数无效、文件不可用或当前路由不兼容；请检查设置。")
                    }) })
                }
            }
            return future
        }
        val observeRoute = object : Runnable {
            override fun run() {
                if (auraClosed) return
                if(abId!=null) {
                    if(abId!=player.currentMediaItem?.mediaId) clearLoop()
                    else if(player.isPlaying && player.currentPosition>=abB) player.seekTo(abA)
                }
                inspectRoute()
                val nextDelay = when {
                    abId != null && player.isPlaying -> 100L
                    player.isPlaying -> 3000L
                    else -> 10000L
                }
                auraHandler.postDelayed(this, nextDelay)
            }
        }
        auraHandler.post(observeRoute)
        val callback = object : MediaSession.Callback {
            override fun onConnect(session: MediaSession, controller: ControllerInfo): MediaSession.ConnectionResult {
                val builder = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                if (controller.uid != applicationInfo.uid) return builder.build()
                val defaults = builder.build()
                return builder
                    .setAvailableSessionCommands(
                        defaults.availableSessionCommands.buildUpon()
                            .add(AuraCommands.snapshot)
                            .add(AuraCommands.configure)
                            .add(playbackQueueStateCommand)
                            .build(),
                    )
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction==AuraCommands.snapshot.customAction || customCommand.customAction==AuraCommands.configure.customAction) {
                    if (controller.uid!=applicationInfo.uid) return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                    if (customCommand.customAction==AuraCommands.snapshot.customAction)
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, engine.snapshot(player,args.getBoolean("spectrumRequested",false)).apply {
                            putLong("abA",abA); putLong("abB",abB); putLong("positionMs",player.currentPosition)
                            putLong("durationMs",player.duration); putBoolean("seekable",player.isCurrentMediaItemSeekable)
                        }))
                    return submitConfig(Bundle(args))
                }
                if (controller.uid == applicationInfo.uid && customCommand.customAction == playbackQueueStateCommand.customAction) {
                    val hasQueue = args.getBoolean("hasQueue", false)
                    val canPrev = args.getBoolean("canPrev", false)
                    val canNext = args.getBoolean("canNext", false)
                    appQueueStates.remove(controller)
                    appQueueStates[controller] = Triple(hasQueue, canPrev, canNext)
                    syncQueueCapabilities()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }

            override fun onDisconnected(session: MediaSession, controller: ControllerInfo) {
                if (appQueueStates.remove(controller) != null) {
                    val active = appQueueStates.entries.lastOrNull { it.value.first }?.value
                    if (active != null) {
                        sessionPlayer.updateAppQueueState(active = true, prev = active.second, next = active.third)
                    } else {
                        sessionPlayer.updateAppQueueState(active = false, prev = false, next = false)
                    }
                }
            }

            override fun onAddMediaItems(session: MediaSession, controller: ControllerInfo, mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> {
                val configured = mediaItems.map { item ->
                    val extras = item.mediaMetadata.extras ?: return@map item
                    val bundle = extras.getBundle("headers")
                    require((bundle?.size() ?: 0) <= 64) { "音频请求头过多" }
                    val headers = bundle?.keySet().orEmpty().mapNotNull { key ->
                        val value = bundle?.get(key) as? String
                        if (value != null && value.length <= 8192 && key.matches(Regex("[!#\\$%&'*+.^_`|~0-9A-Za-z-]+")) && !value.contains('\r') && !value.contains('\n')) key to value else null
                    }.toMap()
                    val ekey = extras.getString(QMC_EKEY_EXTRA)
                    val config = PlaybackSourceConfig(headers, ekey?.let(Qmc2Cipher::fromEkey), extras.getString(CENC_KEY_EXTRA)?.let(::clearKeyValue))
                    val publicExtras = Bundle(extras).apply { remove("headers"); remove(QMC_EKEY_EXTRA); remove(CENC_KEY_EXTRA) }
                    item.buildUpon().setTag(config)
                        .setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(publicExtras).build()).build()
                }
                return Futures.immediateFuture(configured)
            }
        }
        val sessionIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_OPEN_PLAYER
            putExtra(EXTRA_OPEN_PLAYER, true)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            sessionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(callback)
            .build()

    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session
    override fun onDestroy() {
        auraClosed = true
        routeCoordinator?.cancel()
        routeCoordinator = null
        audioDeviceCallback?.let { cb -> runCatching { audioManagerRef?.unregisterAudioDeviceCallback(cb) } }
        audioDeviceCallback = null
        audioManagerRef = null
        activeEngineRef?.release()
        activeEngineRef = null
        auraHandler.removeCallbacksAndMessages(null)
        auraValidation.shutdownNow()
        session?.run { player.release(); release() }
        session = null
        if (::mediaSourceFactory.isInitialized) mediaSourceFactory.release()
        super.onDestroy()
    }
}
