package tv.prism

import android.content.Context.MODE_PRIVATE
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.descendants
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import tv.prism.library.MusicLibrary
import tv.prism.library.Song
import tv.prism.lyrics.LyricStatus
import tv.prism.lyrics.Lyrics
import tv.prism.playback.PlaybackPhase
import tv.prism.ui.widgets.ChoicePopup
import tv.prism.ui.widgets.LocalAuraMotion
import tv.prism.ui.widgets.PrismAction
import tv.prism.ui.playback.MvPlayer
import tv.prism.playback.VideoQualityOption
import tv.prism.playback.VideoSource
import tv.prism.ui.settings.PrismInfoDialog
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import java.util.concurrent.atomic.AtomicBoolean
import tv.prism.sources.AccountEntitlement
import tv.prism.sources.AccountEntitlementStatus
import tv.prism.sources.AccountProfile
import tv.prism.sources.AccountStatus
import tv.prism.sources.Plugin
import tv.prism.sources.PluginAccountInfo
import tv.prism.sources.PluginClient
import tv.prism.sources.PluginWorkers
import tv.prism.sources.Plugins
import tv.prism.sources.PluginsState
import tv.prism.sources.cachedAccountInfo
import tv.prism.sources.clearAccountInfo
import tv.prism.sources.fetchAccountInfo
import tv.prism.sources.formatAccountId
import tv.prism.sources.formatCheckedAt
import tv.prism.sources.parsePluginAccountInfo
import tv.prism.sources.putAccountInfo
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class TvExperienceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val searchPreferencesName = "test-search-${UUID.randomUUID()}"

    private fun start(): MainActivity {
        val preferences = context.getSharedPreferences(searchPreferencesName, MODE_PRIVATE)
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        val isolateSearch = ActivityLifecycleCallback { activity, stage ->
            if (stage == Stage.PRE_ON_CREATE && activity is MainActivity) {
                activity.searchPreferences = preferences
            }
        }
        monitor.addLifecycleCallback(isolateSearch)
        return try {
            instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ) as MainActivity
        } finally {
            monitor.removeLifecycleCallback(isolateSearch)
        }
    }

    @After
    fun clearSearchPreferences() {
        instrumentation.waitForIdleSync()
        // Flush any queued history and timing writes before deleting the fixture.
        assertTrue(context.getSharedPreferences(searchPreferencesName, MODE_PRIVATE).edit().clear().commit())
        if (Build.VERSION.SDK_INT >= 24) {
            context.deleteSharedPreferences(searchPreferencesName)
        }
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo
        val found = mutableListOf<AccessibilityNodeInfo>()
        automation.rootInActiveWindow?.let(found::add)
        var index = 0
        while (index < found.size) {
            val node = found[index++]
            repeat(node.childCount) { child -> node.getChild(child)?.let(found::add) }
        }
        return found
    }

    private suspend fun <T : Any> await(label: String, timeout: Long = 6_000, find: () -> T?): T {
        try {
            return withTimeout(timeout) {
                var match = find()
                while (match == null) {
                    delay(50)
                    match = find()
                }
                match
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("Expected $label; visible " + nodes().mapNotNull {
                val text = it.text ?: it.contentDescription
                if (it.isFocused) "[$text @ ${it.className}]" else text?.toString()
            }.take(45), e)
        }
    }

    private suspend fun label(name: String, focused: Boolean = false) = await(name) {
        val all = nodes()
        val matches = all.filter { it.text?.toString() == name || it.contentDescription?.toString() == name }
        if (!focused) matches.firstOrNull() else matches.firstOrNull { label ->
            val labelBounds = Rect().also { label.getBoundsInScreen(it) }
            // Selectable rows may expose focus and click semantics on separate nodes.
            val owner = generateSequence(label) { it.parent }.firstOrNull { it.isFocusable }
            val bounds = owner?.let { Rect().also(it::getBoundsInScreen) }
            val tolerance = context.resources.displayMetrics.density.roundToInt().coerceAtLeast(1)
            owner?.isFocused == true || all.any { target ->
                if (!target.isFocused || bounds == null) false else {
                    val actual = Rect().also(target::getBoundsInScreen)
                    actual.contains(labelBounds.centerX(), labelBounds.centerY()) &&
                        abs(actual.left - bounds.left) <= tolerance && abs(actual.top - bounds.top) <= tolerance &&
                        abs(actual.right - bounds.right) <= tolerance && abs(actual.bottom - bounds.bottom) <= tolerance
                }
            }
        }
    }

    @Test fun playerKeepsLyricLayoutAndFirstRemotePressOnlyWakesControls() = runBlocking<Unit> {
        val activity = start()
        val title = "验证布局的曲目"
        val song = Song("fixture", JSONObject().put("id", "layout").put("title", title))
        val lines = Lyrics.parse("[00:00]第一句歌词\n[00:15]第二句歌词")
        suspend fun screenAwake(expected: Boolean) {
            await("player screen-awake request = $expected") {
                var requested = false
                instrumentation.runOnMainSync {
                    requested = (activity.window.decorView as ViewGroup).descendants.any {
                        it.keepScreenOn && it.windowVisibility == View.VISIBLE
                    }
                }
                true.takeIf { requested == expected }
            }
        }
        suspend fun titleX(): Int = await("player title position") {
            val height = context.resources.displayMetrics.heightPixels
            nodes().filter { it.text?.toString() == title }
                .map { node -> Rect().also { node.getBoundsInScreen(it) } }
                .firstOrNull { it.centerY() in (height * 3 / 10)..(height * 7 / 10) }?.left
        }
        fun publish(status: LyricStatus) = instrumentation.runOnMainSync {
            activity.lyricStatus = status
            activity.lyrics = if (status == LyricStatus.Ready) lines else emptyList()
        }
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.resumePending = -1
                activity.resolving?.cancel()
                activity.streamSwap?.cancel()
                activity.lyricJob?.cancel()
                activity.lyricToken++
                activity.resetStream(activity.controller)
            }
            await("initial stream detached") {
                var detached = false
                instrumentation.runOnMainSync { detached = activity.controller?.currentMediaItem == null }
                true.takeIf { detached }
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            instrumentation.runOnMainSync {
                activity.queue = listOf(song)
                activity.queueIndex = 0
                activity.reduceMotion = true
                activity.positionMs = 0
                activity.durationMs = 60_000
                activity.playbackPhase = PlaybackPhase.Ready
                activity.playbackState = androidx.media3.common.Player.STATE_READY
                activity.playbackDetail = ""
                activity.lyricStatus = LyricStatus.Loading
                activity.playerOpen = true
                activity.playing = true
            }
            label("播放进度", focused = true)
            screenAwake(true)
            instrumentation.runOnMainSync { activity.playbackPhase = PlaybackPhase.Buffering }
            screenAwake(true)
            instrumentation.runOnMainSync { activity.playbackPhase = PlaybackPhase.Ready }
            delay(250)
            val centered = titleX()
            publish(LyricStatus.Empty())
            label("暂无歌词")
            assertEquals(centered, titleX())
            publish(LyricStatus.Ready)
            label("第一句歌词")
            val left = titleX()
            assertTrue(left < centered)
            publish(LyricStatus.Loading)
            delay(350)
            assertEquals(left, titleX())
            publish(LyricStatus.Error)
            label(LyricStatus.Error.message)
            assertEquals(centered, titleX())

            await("timeout across lyric changes", 14_000) {
                true.takeIf { nodes().none { it.contentDescription == "暂停" } }
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("播放进度", focused = true)
            assertEquals(0L, activity.positionMs)
            assertEquals(0, activity.queueIndex)
            assertTrue(activity.playing)
            await("timeout after waking", 14_000) {
                true.takeIf { nodes().none { it.contentDescription == "暂停" } }
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("播放进度", focused = true)
            assertEquals(song.key, activity.queue[activity.queueIndex].key)

            instrumentation.runOnMainSync { activity.playing = false }
            screenAwake(false)
            val gallery = label("画框")
            assertTrue(gallery.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("gallery opened") {
                true.takeIf { nodes().any { it.text?.toString()?.contains("返回退出画框") == true } }
            }
            screenAwake(false)
            instrumentation.runOnMainSync { activity.playing = true }
            screenAwake(true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("播放进度", focused = true)

            instrumentation.runOnMainSync { activity.playerScreenOff = true }
            await("screen off") { true.takeIf { activity.playerScreenOff } }
            screenAwake(true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("播放进度", focused = true)
            assertFalse(activity.playerScreenOff)
            screenAwake(true)
            instrumentation.runOnMainSync { activity.playing = false }
            screenAwake(false)
            instrumentation.runOnMainSync { activity.playing = true }

            instrumentation.runOnMainSync {
                activity.playbackPhase = PlaybackPhase.Failed
                activity.playbackDetail = "验证音源原始错误信息"
            }
            label("验证音源原始错误信息")
            screenAwake(false)
            val more = label("更多")
            val moreButton = generateSequence(more) { it.parent }.first { it.isClickable }
            assertTrue(moreButton.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("更多", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("音源档位")
            assertTrue(nodes().none { it.text?.toString() == "播放错误详情" })
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            instrumentation.runOnMainSync {
                activity.playbackPhase = PlaybackPhase.Ready
                activity.playerOpen = false
            }
            screenAwake(false)
            instrumentation.runOnMainSync { activity.playerOpen = true }
            screenAwake(true)
            instrumentation.runOnMainSync { activity.moveTaskToBack(true) }
            screenAwake(false)
        } finally {
            instrumentation.runOnMainSync {
                activity.exitingAfterResumeSave = true
                activity.queue = emptyList()
                activity.queueIndex = -1
                activity.playbackPhase = PlaybackPhase.Idle
                activity.playbackDetail = ""
                activity.finish()
            }
        }
    }

    @Test fun immersionAndGallerySwitchTracksWithUpAndDownKeys() = runBlocking<Unit> {
        val activity = start()
        val first = Song("fixture", JSONObject().put("id", "skip-1").put("title", "沉浸第一首"))
        val second = Song("fixture", JSONObject().put("id", "skip-2").put("title", "沉浸第二首"))
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.resumePending = -1
                activity.resolving?.cancel()
                activity.streamSwap?.cancel()
                activity.lyricJob?.cancel()
                activity.resetStream(activity.controller)
                activity.queue = listOf(first, second)
                activity.queueIndex = 0
                activity.reduceMotion = true
                activity.positionMs = 0
                activity.durationMs = 60_000
                activity.playbackPhase = PlaybackPhase.Ready
                activity.playerOpen = true
                activity.playing = false
            }
            label("播放进度", focused = true)

            // 1. Immersion mode: center pause/resume circular emblem stays pixel-locked, then Down/Up skips tracks
            val immersionBtn = label("沉浸")
            assertTrue(immersionBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("immersion opened") {
                true.takeIf { nodes().any { it.text?.toString()?.contains("↑ ↓ 切歌") == true } }
            }
            val pausedHud = label("播放")
            val pausedBounds = Rect().also { pausedHud.getBoundsInScreen(it) }
            assertEquals("Paused HUD should be a square circular emblem", pausedBounds.width(), pausedBounds.height())
            assertTrue(nodes().none { it.text?.toString()?.contains("已暂停") == true })

            instrumentation.runOnMainSync { activity.playing = true }
            val resumedHud = label("暂停")
            val resumedBounds = Rect().also { resumedHud.getBoundsInScreen(it) }
            assertEquals("Resumed HUD should be a square circular emblem", resumedBounds.width(), resumedBounds.height())
            assertEquals("Pause and play emblems must stay horizontally centered", pausedBounds.centerX(), resumedBounds.centerX())
            assertEquals("Pause and play emblems must stay vertically centered", pausedBounds.centerY(), resumedBounds.centerY())
            assertTrue(nodes().none { it.text?.toString() == "继续播放" })

            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            await("immersion down skips to second") { true.takeIf { activity.queueIndex == 1 } }
            label("下一首")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            await("immersion up skips back to first") { true.takeIf { activity.queueIndex == 0 } }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("播放进度", focused = true)

            // 2. Ambient Gallery mode: Down -> next track, Up -> previous track
            instrumentation.runOnMainSync {
                activity.playbackPhase = PlaybackPhase.Ready
                activity.playing = false
            }
            val galleryBtn = label("画框")
            assertTrue(galleryBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("gallery opened") {
                true.takeIf { nodes().any { it.text?.toString()?.contains("返回退出画框") == true } }
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            await("gallery down skips to second") { true.takeIf { activity.queueIndex == 1 } }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            await("gallery up skips back to first") { true.takeIf { activity.queueIndex == 0 } }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("播放进度", focused = true)
        } finally {
            instrumentation.runOnMainSync {
                activity.exitingAfterResumeSave = true
                activity.queue = emptyList()
                activity.queueIndex = -1
                activity.playbackPhase = PlaybackPhase.Idle
                activity.finish()
            }
        }
    }

    @Test fun topNavigationAndPhoneFillReturnToTheirOrigin() = runBlocking<Unit> {
        val activity = start()
        context.getSharedPreferences("mv_progress", 0).edit()
            .remove("pref_fill_screen")
            .remove("pref_mv_volume_db")
            .remove("pref_mv_quality")
            .apply()
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.updatePreference("partyMode", "false")
                activity.page = "home"
            }
            val remote = label("手机遥控")
            assertTrue(generateSequence(remote) { it.parent }.first { it.isClickable }
                .performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("隐藏二维码", focused = true)
            assertTrue(instrumentation.uiAutomation.performGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            label("手机遥控", focused = true)
            val home = label("首页")
            assertTrue(generateSequence(home) { it.parent }.first { it.isClickable }.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            repeat(4) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT) }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            await("settings entered from the last tab") { true.takeIf { activity.page == "plugins" } }
            label("外观", focused = true)

            instrumentation.runOnMainSync { activity.page = "search" }
            val phone = label("手机代填搜索词")
            val button = generateSequence(phone) { it.parent }.first { it.isClickable }
            assertTrue(button.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("返回电视输入", focused = true)
            instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            label("手机代填搜索词", focused = true)

            instrumentation.runOnMainSync {
                activity.settingsViewModel.open("音源")
                activity.page = "plugins"
                activity.pluginViewModel.showAdd(true)
            }
            label("手机代填音源地址")
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun homeUpFromListeningHistoryReturnsToNavigation() = runBlocking<Unit> {
        val storage = object : ContextWrapper(context) {
            private val folder = File(context.cacheDir, "home-focus-${UUID.randomUUID()}").apply { mkdirs() }
            override fun getFilesDir() = folder
        }
        val library = MusicLibrary(storage)
        val song = Song("fixture", JSONObject().put("id", "history").put("title", "焦点验证历史"))
        library.recordListen(song, System.currentTimeMillis())
        library.record(Song("fixture", JSONObject().put("id", "recent").put("title", "焦点验证最近")))
        library.create("焦点验证首页歌单")
        val activity = start()
        context.getSharedPreferences("mv_progress", 0).edit()
            .remove("pref_fill_screen")
            .remove("pref_mv_volume_db")
            .remove("pref_mv_quality")
            .apply()
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.library = library
                activity.hideHeading = !activity.hideHeading
                activity.homeShelfHidden = emptySet()
                activity.page = "home"
            }
            val playAll = label("播放全部")
            val button = generateSequence(playAll) { it.parent }.first { it.isClickable }
            assertTrue(button.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("播放全部", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("焦点验证历史", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("焦点验证最近", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("焦点验证首页歌单", focused = true)
            label("1 个歌单")
            val downAt = android.os.SystemClock.uptimeMillis()
            repeat(18) { count ->
                instrumentation.sendKeySync(KeyEvent(
                    downAt, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP, count,
                ))
                delay(80)
            }
            instrumentation.sendKeySync(KeyEvent(
                downAt, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_UP, 0,
            ))
            label("首页", focused = true)
            assertTrue(generateSequence(label("播放全部")) { it.parent }
                .first { it.isClickable }.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            for (name in listOf("焦点验证历史", "焦点验证最近", "焦点验证首页歌单")) {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
                label(name, focused = true)
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("这个歌单里还没有歌")
            fun back() = instrumentation.uiAutomation.performGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK,
            )
            assertTrue(back())
            await("home after leaving a playlist opened on Home") { true.takeIf { activity.page == "home" } }
            label("焦点验证首页歌单", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("查看全部", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            val libraryCard = label("焦点验证首页歌单")
            assertTrue(generateSequence(libraryCard) { it.parent }.first { it.isClickable }
                .performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("这个歌单里还没有歌")
            assertTrue(back())
            label("焦点验证首页歌单", focused = true)
            await("library card restoration settled") {
                true.takeIf { activity.libraryViewModel.state.value.returningPlaylist == null }
            }
            instrumentation.runOnMainSync { activity.onBackPressedDispatcher.onBackPressed() }
            await("home after leaving the full playlist list") { true.takeIf { activity.page == "home" } }
            label("查看全部", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("焦点验证首页歌单")
            val home = generateSequence(label("首页")) { it.parent }.first { it.isClickable }
            assertTrue(home.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("home after clicking the navigation tab") { true.takeIf { activity.page == "home" } }
            label("查看全部", focused = true)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun renameCancelAndSystemBackRestoreMenuFocus() = runBlocking<Unit> {
        val activity = start()
        val storage = object : ContextWrapper(context) {
            private val folder = File(context.cacheDir, "rename-${UUID.randomUUID()}").apply { mkdirs() }
            override fun getFilesDir() = folder
        }
        val library = MusicLibrary(storage)
        library.create("焦点验证歌单")
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.library = library
                activity.libraryViewModel.open("playlists")
                activity.page = "library"
            }
            val card = label("焦点验证歌单")
            val longClick = generateSequence(card) { it.parent }.first { it.isLongClickable }
            assertTrue(longClick.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
            suspend fun openRename() {
                val rename = label("重命名歌单")
                val action = generateSequence(rename) { it.parent }.first { it.isClickable }
                assertTrue(action.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
                await("rename field") { nodes().firstOrNull { it.className == "android.widget.EditText" && it.isFocused } }
                label("手机代填歌单名称")
            }
            openRename()
            val cancel = label("取消")
            assertTrue(generateSequence(cancel) { it.parent }.first { it.isClickable }.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("重命名歌单", focused = true)
            openRename()
            instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            label("重命名歌单", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("删除歌单", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("取消", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("删除歌单", focused = true)
            assertEquals(1, library.state.value.playlists.size)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("取消", focused = true)
            assertTrue(instrumentation.uiAutomation.performGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            label("删除歌单", focused = true)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
    @Test fun settingsChoicesCancelWithoutChangingAndReturnToTheSameRow() = runBlocking<Unit> {
        val activity = start()
        context.getSharedPreferences("mv_progress", 0).edit()
            .remove("pref_fill_screen")
            .remove("pref_mv_volume_db")
            .remove("pref_mv_quality")
            .apply()
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                activity.settingsViewModel.open("播放")
                activity.page = "plugins"
            }
            val before = activity.quality
            val row = generateSequence(label("首选音质")) { it.parent }.first { it.isClickable }
            assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            label("播放", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("首选音质", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            val names = mapOf("low" to "流畅", "standard" to "标准", "high" to "高品", "super" to "无损优先")
            label(names.getValue(before), focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            assertTrue(instrumentation.uiAutomation.performGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            label("首选音质", focused = true)
            assertEquals(before, activity.quality)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label(names.getValue(before), focused = true)
            val next = if (before == "low") "standard" else "low"
            val option = generateSequence(label(names.getValue(next))) { it.parent }.first { it.isClickable }
            assertTrue(option.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("首选音质", focused = true)
            assertEquals(next, activity.quality)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            label("播放", focused = true)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun settingsChoicesHandleUnavailableAndExternalValuesWithoutMovingFocus() = runBlocking<Unit> {
        val activity = start()
        var previous: String? = null
        try {
            await("player controller") { activity.controller }
            previous = activity.quality
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                activity.quality = "removed-quality"
                activity.settingsViewModel.open("播放")
                activity.page = "plugins"
            }
            val row = generateSequence(label("首选音质")) { it.parent }.first { it.isClickable }
            assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("当前值不可用")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("当前值不可用，请重新选择")
            label("流畅", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("首选音质", focused = true)
            assertEquals("removed-quality", activity.quality)

            instrumentation.runOnMainSync { activity.updatePreference("quality", "standard") }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("标准", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("高品", focused = true)
            // A phone preference update changes the current value while the TV user browses.
            instrumentation.runOnMainSync { activity.updatePreference("quality", "super") }
            await("external selection marker") {
                nodes().firstOrNull { node -> node.text?.toString() == "无损优先" &&
                    generateSequence(node) { it.parent }.any { it.isChecked } }
            }
            label("高品", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("首选音质", focused = true)
            assertEquals("super", activity.quality)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("无损优先", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("高品", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("首选音质", focused = true)
            assertEquals("high", activity.quality)
        } finally {
            instrumentation.runOnMainSync {
                previous?.let { activity.updatePreference("quality", it) }
                activity.finish()
            }
        }
    }

    @Test fun choicePopupKeepsFocusWhenOptionsChangeAndRecoversWhenTheFocusedRowIsRemoved() = runBlocking<Unit> {
        val activity = start()
        val options = mutableStateOf(listOf("选项一", "选项二", "选项三"))
        val selected = mutableIntStateOf(0)
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    CompositionLocalProvider(LocalAuraMotion provides false) {
                        ChoicePopup(options.value, selected.intValue, { it }, {}, {}, icon = {})
                    }
                }
            }
            label("选项一", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("选项二", focused = true)
            instrumentation.runOnMainSync {
                options.value += "选项四"
                selected.intValue = 3
            }
            label("选项四")
            label("选项二", focused = true)
            instrumentation.runOnMainSync {
                options.value = options.value.take(3)
                selected.intValue = 0
            }
            await("unfocused option removed") { true.takeIf { nodes().none { it.text?.toString() == "选项四" } } }
            label("选项二", focused = true)
            instrumentation.runOnMainSync { options.value = options.value.take(1) }
            label("选项一", focused = true)
            instrumentation.runOnMainSync { options.value = emptyList() }
            label("暂无可选项 · 返回", focused = true)
            instrumentation.runOnMainSync {
                options.value = listOf("选项一", "选项二")
                selected.intValue = 1
            }
            label("选项二", focused = true)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun recommendationPickerStartsOnTheSavedSourceAndClosesWithOneConfirm() = runBlocking<Unit> {
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val original = state.value
        val previous = activity.recommendationPluginId
        val sources = listOf("第一测试音源", "第二测试音源", "第三测试音源").mapIndexed { i, name ->
            Plugin("picker-$i", "", "", JSONObject().put("platform", name)
                .put("recommendSheets", true).put("sheetInfo", true), JSONObject())
        }
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                state.value = original.copy(plugins = sources)
                activity.updatePreference("recommendationSource", sources[1].id)
                activity.settingsViewModel.open("推荐")
                activity.page = "plugins"
            }
            val row = generateSequence(label("推荐歌单")) { it.parent }.first { it.isClickable }
            assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label(sources[1].displayName, focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("推荐歌单", focused = true)
            assertEquals(sources[1].id, activity.recommendationPluginId)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label(sources[1].displayName, focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label(sources[2].displayName, focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("推荐歌单", focused = true)
            assertEquals(sources[2].id, activity.recommendationPluginId)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label(sources[2].displayName, focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("推荐歌单", focused = true)
            assertEquals(sources[2].id, activity.recommendationPluginId)
        } finally {
            instrumentation.runOnMainSync {
                state.value = original
                activity.recommendationPluginId = previous
                activity.getSharedPreferences("home", 0).edit().putString("recommendation_plugin", previous).apply()
                activity.finish()
            }
        }
    }

    @Test fun playerTopControlsRememberTheirPositionAndSubjectSearchReturnsToPlayer() = runBlocking<Unit> {
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val original = state.value
        val song = Song("missing-fixture", JSONObject().put("id", "player-nav").put("title", "播放器导航验证")
            .put("artist", "导航测试歌手").put("album", "导航测试专辑").put("mvId", "fixture-mv"))
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.resetStream(activity.controller)
                activity.resumePending = -1
                activity.reduceMotion = true
                state.value = original.copy(plugins = listOf(Plugin(song.pluginId, "", "",
                    JSONObject().put("platform", "导航测试音源").put("mvSource", true), JSONObject())))
                activity.queue = listOf(song)
                activity.queueIndex = 0
                activity.playing = false
                activity.playbackPhase = PlaybackPhase.Ready
                activity.lyrics = emptyList()
                activity.lyricStatus = LyricStatus.Empty()
                activity.page = "library"
                activity.playerOpen = true
            }
            label("播放进度", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("沉浸", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("画框", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("播放进度", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("画框", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            label("沉浸", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            label("MV", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("播放进度", focused = true)
            instrumentation.runOnMainSync { activity.queue = listOf(song.copy(data = JSONObject(song.data.toString()).apply { remove("mvId") })) }
            await("MV control removed") { true.takeIf { nodes().none { it.contentDescription?.toString() == "MV" } } }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("沉浸", focused = true)
            instrumentation.runOnMainSync { activity.queue = listOf(song) }
            label("MV")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            label("MV", focused = true)
            instrumentation.runOnMainSync { activity.queue = listOf(song.copy(data = JSONObject(song.data.toString()).apply { remove("mvId") })) }
            label("沉浸", focused = true)
            val more = generateSequence(label("更多")) { it.parent }.first { it.isClickable }
            assertTrue(more.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("更多", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("查看歌手")
            fun headerTop() = Rect().also { labelBounds ->
                nodes().first { it.text?.toString() == song.artist }.getBoundsInScreen(labelBounds)
            }.top
            val top = headerTop()
            repeat(10) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN) }
            label("极光电台")
            assertEquals(top, headerTop())
            assertTrue(nodes().none { it.text?.toString() in setOf("关闭菜单", "返回上一级") })
            val artist = generateSequence(label("查看歌手")) { it.parent }.first { it.isClickable }
            assertTrue(artist.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("artist search fallback") { true.takeIf { activity.page == "search" && !activity.playerOpen } }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await("return to player") { true.takeIf { activity.playerOpen && activity.page == "library" } }
            label("查看歌手")
            instrumentation.sendKeySync(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            delay(250)
            label("查看歌手")
            instrumentation.sendKeySync(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
            label("更多", focused = true)
            assertTrue(activity.playerOpen)
        } finally {
            instrumentation.runOnMainSync {
                state.value = original
                activity.exitingAfterResumeSave = true
                activity.queue = emptyList()
                activity.queueIndex = -1
                activity.finish()
            }
        }
    }

    private fun mvServer(available: AtomicBoolean): MockWebServer {
        val video = instrumentation.context.assets.open("mv-test.mp4").use { it.readBytes() }
        return MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (!available.get()) return MockResponse().setResponseCode(404)
                    val range = request.getHeader("Range")?.removePrefix("bytes=")
                    val first = range?.substringBefore('-')?.toIntOrNull() ?: 0
                    val last = (range?.substringAfter('-')?.toIntOrNull() ?: video.lastIndex).coerceAtMost(video.lastIndex)
                    if (first !in video.indices || last < first) return MockResponse().setResponseCode(416)
                    val response = MockResponse().setHeader("Content-Type", "video/mp4").setHeader("Accept-Ranges", "bytes")
                        .setBody(Buffer().write(video, first, last - first + 1))
                    if (range != null) response.setResponseCode(206).setHeader("Content-Range", "bytes $first-$last/${video.size}")
                    return response
                }
            }
            start()
        }
    }

    private suspend fun click(name: String) {
        val button = generateSequence(label(name)) { it.parent }.first { it.isClickable }
        assertTrue(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    @Test fun mvCanSeekDragAndReopenWithoutReturningToTheOldResumePosition() = runBlocking<Unit> {
        val server = mvServer(AtomicBoolean(true))
        val source = VideoSource(server.url("/mv.mp4").toString())
        val activity = start()
        val opened = mutableStateOf(true)
        val progressKey = "mv-reentry-${UUID.randomUUID()}"
        fun progress(): Float = nodes().firstOrNull { it.contentDescription?.toString() == "MV 播放进度" }?.rangeInfo?.current ?: -1f
        fun setProgress(value: Float) {
            val rail = nodes().first { it.contentDescription?.toString() == "MV 播放进度" }
            assertTrue(rail.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id,
                android.os.Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value) }))
        }
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.resetStream(activity.controller)
                activity.activeMv = source
                activity.setContent {
                    CompositionLocalProvider(LocalAuraMotion provides false) {
                        if (opened.value) MvPlayer(source, "MV 本地验证", "测试画面", progressKey) { activity.activeMv = null; opened.value = false }
                        else PrismAction("打开 MV", { activity.activeMv = source; opened.value = true })
                    }
                }
            }
            label("MV 播放进度", focused = true)
            label("0:30")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("播放")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_MEDIA_PLAY)
            label("暂停")
            instrumentation.runOnMainSync { assertFalse(activity.controller?.playWhenReady == true) }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_MEDIA_PAUSE)
            label("播放")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            await("10 second MV seek") { true.takeIf { progress() in .30f.. .45f } }
            setProgress(.3f)
            await("accessible MV seek") { true.takeIf { progress() in .28f.. .34f } }
            val bounds = Rect().also { nodes().first { it.contentDescription?.toString() == "MV 播放进度" }.getBoundsInScreen(it) }
            val downAt = android.os.SystemClock.uptimeMillis()
            fun pointer(action: Int, fraction: Float) {
                val event = android.view.MotionEvent.obtain(downAt, android.os.SystemClock.uptimeMillis(), action,
                    bounds.left + bounds.width() * fraction, bounds.exactCenterY(), 0)
                try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
            }
            pointer(android.view.MotionEvent.ACTION_DOWN, .3f)
            repeat(8) { pointer(android.view.MotionEvent.ACTION_MOVE, .3f + .4f * (it + 1) / 8); delay(16) }
            pointer(android.view.MotionEvent.ACTION_UP, .7f)
            await("touch MV drag") { true.takeIf { progress() in .66f.. .75f } }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("打开 MV")
            val saved = context.getSharedPreferences("mv_progress", 0).getLong(progressKey, 0)
            assertTrue(saved in 19_000..23_000)
            click("打开 MV")
            label("MV 播放进度", focused = true)
            await("reopened MV resumes") { true.takeIf { progress() in .65f.. .8f } }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("播放")
            setProgress(.4f)
            await("new MV seek after resume") { true.takeIf { progress() in .38f.. .46f } }
            await("decoded paused MV") { true.takeIf { nodes().any { it.text?.toString()?.contains("p · 已暂停") == true } } }
            delay(500)
            assertTrue(progress() in .38f.. .46f)
            instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
                File(context.cacheDir, "mv-ui-review.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
        } finally {
            instrumentation.runOnMainSync { activity.activeMv = null; activity.finish() }
            context.getSharedPreferences("mv_progress", 0).edit().remove(progressKey).apply()
            server.shutdown()
        }
    }

    @Test fun mvRetryPreparesTheSourceAgainAfterAnError() = runBlocking<Unit> {
        val available = AtomicBoolean(false)
        val server = mvServer(available)
        val source = VideoSource(server.url("/mv.mp4").toString())
        val activity = start()
        context.getSharedPreferences("mv_progress", 0).edit()
            .remove("pref_fill_screen")
            .remove("pref_mv_volume_db")
            .remove("pref_mv_quality")
            .apply()
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    CompositionLocalProvider(LocalAuraMotion provides false) {
                        MvPlayer(source, "MV 重试验证", "") {}
                    }
                }
            }
            label("MV 暂不可用")
            label("重试", focused = true)
            available.set(true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("MV 播放进度", focused = true)
            label("0:30")
            await("MV retry renders video") { true.takeIf { nodes().any { it.text?.toString()?.contains("p · 正在播放") == true } } }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            server.shutdown()
        }
    }

    @Test fun mvSupportsSpeedLoopFillAndLyricsOverlay() = runBlocking<Unit> {
        val server = mvServer(AtomicBoolean(true))
        val source = VideoSource(server.url("/mv.mp4").toString())
        val lines = Lyrics.parse("[00:00]MV 第一句歌词\n[00:15]MV 第二句歌词")
        val activity = start()
        context.getSharedPreferences("mv_progress", 0).edit()
            .remove("pref_fill_screen")
            .remove("pref_mv_volume_db")
            .remove("pref_mv_quality")
            .apply()
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.resetStream(activity.controller)
                activity.setContent {
                    CompositionLocalProvider(LocalAuraMotion provides false) {
                        MvPlayer(
                            source = source,
                            title = "MV 增强验证",
                            artist = "测试歌手",
                            lyrics = lines,
                        ) {}
                    }
                }
            }
            label("MV 播放进度", focused = true)
            await("MV lyrics off by default") { true.takeIf { nodes().none { it.text?.toString() == "MV 第一句歌词" } } }
            click("暂停")
            click("更多")
            label("音量平衡")
            await("mv menu focus") { true.takeIf { nodes().any { it.isFocused } } }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("+2 dB")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("播放倍速")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("1.25x")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("画面比例")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("铺满屏幕")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("单曲循环")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("参考歌词")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            // A real touch must read the updated toggle, including after keyboard changes.
            for (name in listOf("画面比例", "单曲循环", "参考歌词")) {
                fun state(): String? = nodes().firstOrNull { it.text?.toString() == name }?.let { node ->
                    generateSequence(node) { it.parent }.firstOrNull { it.isClickable }
                }?.let { androidx.core.view.accessibility.AccessibilityNodeInfoCompat.wrap(it).stateDescription?.toString() }
                val originalState = state()
                assertNotNull("$name should expose its current state", originalState)
                repeat(2) { index ->
                    val bounds = Rect().also { label(name).getBoundsInScreen(it) }
                    val now = android.os.SystemClock.uptimeMillis()
                    for (action in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
                        val event = android.view.MotionEvent.obtain(now, now + if (action == android.view.MotionEvent.ACTION_UP) 60 else 0,
                            action, bounds.exactCenterX(), bounds.exactCenterY(), 0).apply {
                            this.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                        }
                        try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) }
                        finally { event.recycle() }
                    }
                    await<Boolean>("$name touch ${index + 1} updates its value") {
                        true.takeIf { state()?.let { if (index == 0) it != originalState else it == originalState } == true }
                    }
                }
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("MV 第一句歌词")
            label("单曲循环")
            label("1.25x")
            label("铺满")
        } finally {
            context.getSharedPreferences("mv_progress", 0).edit()
                .remove("pref_fill_screen")
                .remove("pref_mv_volume_db")
                .remove("pref_mv_quality")
                .apply()
            instrumentation.runOnMainSync { activity.finish() }
            server.shutdown()
        }
    }

    @Test fun mvSupportsSeamlessQualitySwitching() = runBlocking<Unit> {
        val video = instrumentation.context.assets.open("mv-test.mp4").use { it.readBytes() }
        val requestedPaths = java.util.Collections.synchronizedList(mutableListOf<String>())
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    requestedPaths.add(path)
                    if (path.startsWith("/mv-primary-broken.mp4")) return MockResponse().setResponseCode(500)
                    val range = request.getHeader("Range")?.removePrefix("bytes=")
                    val first = range?.substringBefore('-')?.toIntOrNull() ?: 0
                    val last = (range?.substringAfter('-')?.toIntOrNull() ?: video.lastIndex).coerceAtMost(video.lastIndex)
                    if (first !in video.indices || last < first) return MockResponse().setResponseCode(416)
                    val response = MockResponse().setHeader("Content-Type", "video/mp4").setHeader("Accept-Ranges", "bytes")
                        .setBody(Buffer().write(video, first, last - first + 1))
                    if (range != null) response.setResponseCode(206).setHeader("Content-Range", "bytes $first-$last/${video.size}")
                    return response
                }
            }
            start()
        }
        val qualities = listOf(
            VideoQualityOption("720p", "高清 720p", 720),
            VideoQualityOption("1080p", "超清 1080p", 1080),
        )
        val activeSource = mutableStateOf(
            VideoSource(
                url = server.url("/mv-primary-broken.mp4").toString(),
                backupUrls = listOf(server.url("/mv-1080p.mp4").toString()),
                quality = "1080p",
                availableQualities = qualities,
            )
        )
        val progressKey = "mv-quality-switch-${UUID.randomUUID()}"
        val activity = start()
        fun progress(): Float = nodes().firstOrNull { it.contentDescription?.toString() == "MV 播放进度" }?.rangeInfo?.current ?: -1f
        fun setProgress(value: Float) {
            val rail = nodes().first { it.contentDescription?.toString() == "MV 播放进度" }
            assertTrue(rail.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id,
                android.os.Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value) }))
        }
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.resetStream(activity.controller)
                activity.setContent {
                    CompositionLocalProvider(LocalAuraMotion provides false) {
                        MvPlayer(
                            source = activeSource.value,
                            title = "MV 清晰度切换验证",
                            artist = "测试歌手",
                            progressKey = progressKey,
                            onSelectQuality = { q ->
                                activeSource.value = VideoSource(
                                    url = server.url("/mv-$q.mp4").toString(),
                                    quality = q,
                                    availableQualities = qualities,
                                )
                            },
                        ) {}
                    }
                }
            }
            label("MV 播放进度", focused = true)
            await("failover 1080p stream ready") { true.takeIf { nodes().any { it.text?.toString()?.contains("p · 正在播放") == true } } }
            setProgress(.4f)
            await("seek to 40% before quality switch") { true.takeIf { progress() in .36f.. .46f } }
            click("更多")
            label("音量平衡")
            await("mv menu focus") { true.takeIf { nodes().any { it.isFocused } } }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("清晰度")
            label("超清 1080p")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            label("高清 720p")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await("720p active") { true.takeIf { activeSource.value.quality == "720p" } }
            await("resumed playback after switch") { true.takeIf { requestedPaths.any { it.startsWith("/mv-720p.mp4") } && nodes().any { it.text?.toString()?.contains("p · 正在播放") == true } } }
            delay(400)
            assertTrue("Expected seamless position retention after switching quality, was ${progress()}", progress() >= .32f)
            assertTrue(requestedPaths.any { it.startsWith("/mv-primary-broken.mp4") })
            assertTrue(requestedPaths.any { it.startsWith("/mv-1080p.mp4") })
            assertTrue(requestedPaths.any { it.startsWith("/mv-720p.mp4") })
        } finally {
            context.getSharedPreferences("mv_progress", 0).edit()
                .remove(progressKey)
                .remove("pref_fill_screen")
                .remove("pref_mv_volume_db")
                .remove("pref_mv_quality")
                .apply()
            instrumentation.runOnMainSync { activity.finish() }
            server.shutdown()
        }
    }

    @Test fun detailPrimaryFocusAndExplicitDiscoverRootDoNotKeepAStalePlayerReturn() = runBlocking<Unit> {
        val activity = start()
        val plugin = Plugin("detail-fixture", "", "", JSONObject().put("platform", "详情测试音源"), JSONObject())
        val album = JSONObject().put("id", "album").put("title", "详情焦点验证")
        val song = Song(plugin.id, JSONObject().put("id", "track").put("title", "详情歌曲"))
        suspend fun showDetail() {
            instrumentation.runOnMainSync { activity.page = "home"; activity.playerOpen = true }
            label("播放进度", focused = true)
            instrumentation.runOnMainSync {
                activity.openBrowse(plugin, album, "album")
                activity.browseJob?.cancel()
                activity.browseLoading = true
            }
        }
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.resetStream(activity.controller)
                activity.resolving?.cancel()
                activity.resumePending = -1
                activity.reduceMotion = true
                activity.playing = false
                activity.playbackPhase = PlaybackPhase.Ready
                activity.queue = listOf(song)
                activity.queueIndex = 0
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            showDetail()
            label("详情焦点验证")
            assertTrue(nodes().filter { it.isFocused }.none { it.text?.toString() == "收藏" })
            instrumentation.runOnMainSync {
                activity.browseSongs = listOf(song)
                activity.browseStatus = ""
                activity.browseLoading = false
            }
            label("播放全部", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await("detail returns to its player") { true.takeIf { activity.playerOpen } }
            showDetail()
            label("详情焦点验证")
            click("发现")
            await("explicit discovery root") { true.takeIf { activity.browseItem == null && activity.browseStack.isEmpty() && !activity.playerOpen } }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await("root Back goes home") { true.takeIf { activity.page == "home" && !activity.playerOpen } }
        } finally {
            instrumentation.runOnMainSync { activity.exitingAfterResumeSave = true; activity.queue = emptyList(); activity.queueIndex = -1; activity.finish() }
        }
    }

    @Test fun subscriptionInfoHasOneCloseActionAndStartsThere() = runBlocking<Unit> {
        val activity = start()
        context.getSharedPreferences("mv_progress", 0).edit()
            .remove("pref_fill_screen")
            .remove("pref_mv_volume_db")
            .remove("pref_mv_quality")
            .apply()
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    CompositionLocalProvider(LocalAuraMotion provides false) {
                        PrismInfoDialog("订阅信息", "本地验证", {}, header = {
                            androidx.tv.material3.Text("测试订阅组")
                        }, focusClose = true) {
                            androidx.tv.material3.Text("这是一条简短的订阅说明。")
                        }
                    }
                }
            }
            label("关闭", focused = true)
            assertEquals(1, nodes().count { it.isClickable && it.contentDescription?.toString() == "关闭" })
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun cancellingImportReturnsToTheMenuThenItsOriginalTab() = runBlocking<Unit> {
        val activity = start()
        val storage = object : ContextWrapper(context) {
            private val folder = File(context.cacheDir, "import-return-${UUID.randomUUID()}").apply { mkdirs() }
            override fun getFilesDir() = folder
        }
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                activity.library = MusicLibrary(storage)
                activity.libraryViewModel.open("playlists")
                activity.page = "library"
            }
            val tab = generateSequence(label("歌单")) { it.parent }.first { it.isLongClickable }
            assertTrue(tab.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
            label("导入歌单")
            await("menu focus") { true.takeIf { nodes().any { it.isFocused } } }
            val action = generateSequence(label("导入歌单")) { it.parent }.first { it.isClickable }
            assertTrue(action.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("导入歌单或单曲")
            assertTrue(instrumentation.uiAutomation.performGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            label("导入歌单", focused = true)
            assertTrue(instrumentation.uiAutomation.performGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            label("歌单", focused = true)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun closingPlayerReturnsToTheMiniPlayerThatOpenedIt() = runBlocking<Unit> {
        val activity = start()
        context.getSharedPreferences("mv_progress", 0).edit()
            .remove("pref_fill_screen")
            .remove("pref_mv_volume_db")
            .remove("pref_mv_quality")
            .apply()
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                activity.queue = listOf(Song("fixture", JSONObject().put("id", "return").put("title", "返回入口验证")))
                activity.queueIndex = 0
                activity.playing = false
                activity.playbackPhase = PlaybackPhase.Ready
                activity.page = "home"
            }
            val opener = generateSequence(label("打开正在播放")) { it.parent }.first { it.isClickable }
            assertTrue(opener.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            await("player opened") { true.takeIf { activity.playerOpen } }
            label("更多")
            assertTrue(instrumentation.uiAutomation.performGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            label("打开正在播放", focused = true)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun firstInstallGuideRestoresFocusOnDismissAndOpensAddSource() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val original = state.value
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                activity.queue = emptyList()
                activity.queueIndex = -1
                state.value = PluginsState()
                activity.page = "home"
            }
            label("添加音源", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("我还没有音源", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("添加音源指南")
            label("我有地址，去添加", focused = true)
            assertTrue(instrumentation.uiAutomation.performGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            label("我还没有音源", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("我有地址，去添加", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            await("add source dialog opens") { true.takeIf { activity.page == "plugins" } }
            label("插件 .js 或订阅 .json 地址")
        } finally {
            instrumentation.runOnMainSync {
                state.value = original
                activity.finish()
            }
        }
    }

    @Test fun searchFilterNavigationRequiresConfirmAndSingleSelectsSource() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val original = state.value
        val sourceA = Plugin(
            "src-a", "", "module.exports={platform:'甲音源',search(){return {data:[],isEnd:true}}}",
            JSONObject().put("platform", "甲音源").put("search", true), JSONObject(),
        )
        val sourceB = Plugin(
            "src-b", "", "module.exports={platform:'乙音源',search(){return {data:[],isEnd:true}}}",
            JSONObject().put("platform", "乙音源").put("search", true), JSONObject(),
        )
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                state.value = PluginsState(plugins = listOf(sourceA, sourceB))
                activity.searchSources = emptySet()
                activity.searchType = "music"
                activity.searchViewModel.showFilters(false)
                activity.searchViewModel.setTerm("测试词")
                activity.searchViewModel.setPage(
                    tv.prism.catalog.SearchResultsPage(
                        songs = listOf(Song("src-a", JSONObject().put("id", "1").put("title", "结果首行"))),
                    ),
                )
                activity.page = "search"
                activity.focusSearchResults = true
            }
            label("结果首行", focused = true)

            // Up from song results lands on 歌曲; walking across 歌手 / 专辑 / 歌单 does NOT switch searchType.
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("歌曲", focused = true)
            for (tab in listOf("歌手", "专辑", "歌单")) {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
                label(tab, focused = true)
                assertEquals("music", activity.searchType)
            }

            // Walking left reaches 全部音源 directly to the left of 歌曲 without mutating searchType.
            for (target in listOf("专辑", "歌手", "歌曲", "全部音源")) {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
                label(target, focused = true)
            }
            assertEquals("music", activity.searchType)

            // Opening 音源 focuses 全部音源 chip (selected); short press single-selects, long press multi-selects.
            @Suppress("DEPRECATION")
            suspend fun selectedFocusedChip(name: String, minTop: Int = 0) = await("$name chip selected and focused") {
                val all = nodes()
                val tolerance = context.resources.displayMetrics.density.roundToInt().coerceAtLeast(1)
                all.filter { it.text?.toString() == name }.firstOrNull { labelNode ->
                    val labelBounds = Rect().also { labelNode.getBoundsInScreen(it) }
                    if (labelBounds.top < minTop) return@firstOrNull false
                    val owner = generateSequence(labelNode) { it.parent }.firstOrNull { it.isFocusable || it.isClickable } ?: labelNode
                    val bounds = Rect().also { owner.getBoundsInScreen(it) }
                    val ownerFocused = owner.isFocused
                    val ownerSelected = generateSequence(labelNode) { it.parent }.any { it.isChecked || it.isSelected }
                    if (ownerFocused && ownerSelected) return@firstOrNull true
                    all.any { target ->
                        if (!target.isFocused) false else {
                            val actual = Rect().also { target.getBoundsInScreen(it) }
                            val matchesBounds = actual.contains(labelBounds.centerX(), labelBounds.centerY()) &&
                                abs(actual.left - bounds.left) <= tolerance && abs(actual.top - bounds.top) <= tolerance &&
                                abs(actual.right - bounds.right) <= tolerance && abs(actual.bottom - bounds.bottom) <= tolerance
                            matchesBounds && (ownerSelected || target.isChecked || target.isSelected)
                        }
                    }
                }
            }
            val filterLinkBottom = Rect().also { label("全部音源", focused = true).getBoundsInScreen(it) }.bottom
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            selectedFocusedChip("全部音源", minTop = filterLinkBottom)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("甲音源", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            await("source A single-selected") { true.takeIf { activity.searchSources == setOf("src-a") } }
            selectedFocusedChip("甲音源")

            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("乙音源", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            await("source B switched directly") { true.takeIf { activity.searchSources == setOf("src-b") } }
            selectedFocusedChip("乙音源")

            val chipA = generateSequence(label("甲音源")) { it.parent }.first { it.isLongClickable }
            assertTrue(chipA.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
            await("source A multi-selected via long press") {
                true.takeIf { activity.searchSources == setOf("src-b", "src-a") }
            }
        } finally {
            instrumentation.runOnMainSync {
                state.value = original
                activity.exitingAfterResumeSave = true
                activity.finish()
            }
        }
    }

    @Test fun discoverChartsPreserveColumnOnUpAndKeepHorizontalPadding() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val originalPlugins = state.value
        val originalChartPlugin = activity.chartPluginId
        val chartTitles = listOf("飙升榜", "热门甲", "新歌榜", "流行榜", "热歌榜", "经典榜")
        val chartsJson = chartTitles.mapIndexed { index, title ->
            "{id:'chart-$index',title:'$title'}"
        }.joinToString(",")
        val plugin = Plugin(
            "chart-nav-fixture", "",
            "module.exports={platform:'榜单测试',getTopLists(){return [{title:'全部',data:[$chartsJson]}]},getTopListDetail(){return []}}",
            JSONObject().put("platform", "榜单测试").put("topLists", true).put("topDetail", true), JSONObject(),
        )
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                state.value = PluginsState(plugins = listOf(plugin))
                activity.chartPluginId = plugin.id
                activity.page = "discover"
            }
            activity.discoverySession.invalidateChartCache()
            activity.discoverySession.loadCharts(plugin)
            val firstCard = generateSequence(label("飙升榜")) { it.parent }.first { it.isFocusable }
            assertTrue(firstCard.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("飙升榜", focused = true)

            // Verify outer chart cards keep horizontal focus-ring breathing room inside the screen.
            val screenWidth = context.resources.displayMetrics.widthPixels
            val density = context.resources.displayMetrics.density
            val leftBounds = Rect().also { generateSequence(label("飙升榜")) { it.parent }.first { it.isFocusable }.getBoundsInScreen(it) }
            val rightBounds = Rect().also { generateSequence(label("新歌榜")) { it.parent }.first { it.isFocusable }.getBoundsInScreen(it) }
            assertTrue("Left chart edge clipped: ${leftBounds.left}", leftBounds.left >= (6f * density).roundToInt())
            assertTrue("Right chart edge clipped: ${rightBounds.right} vs $screenWidth", rightBounds.right <= screenWidth - (6f * density).roundToInt())

            // Visit col 0 on row 0, move to col 1, go down to row 1 col 1 (热歌榜), then Up back to col 1 (热门甲).
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("热门甲", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("热歌榜", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("热门甲", focused = true)
        } finally {
            instrumentation.runOnMainSync {
                state.value = originalPlugins
                activity.chartPluginId = originalChartPlugin
                activity.discoverySession.invalidateChartCache()
                activity.finish()
            }
        }
    }

    @Test fun discoverChartBackRestoresFocusToSelectedCard() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val originalPlugins = state.value
        val originalChartPlugin = activity.chartPluginId
        val originalRecommendPlugin = activity.recommendationPluginId
        val chartTitles = listOf("飙升榜", "热门甲", "新歌榜", "流行榜", "热歌榜", "经典榜")
        val chartsJson = chartTitles.mapIndexed { index, title ->
            "{id:'chart-$index',title:'$title'}"
        }.joinToString(",")
        val plugin = Plugin(
            "chart-back-fixture", "",
            """
            module.exports = {
              platform: '榜单返回测试',
              getRecommendSheetTags() { return { pinned: [{ id: 'hot', title: '热门' }], data: [] }; },
              getRecommendSheetsByTag() {
                return { data: [{ id: 'sheet-1', title: '推荐歌单一' }, { id: 'sheet-2', title: '推荐歌单二' }], isEnd: true };
              },
              getMusicSheetInfo() { return { musicList: [], isEnd: true }; },
              getTopLists() { return [{ title: '全部', data: [$chartsJson] }]; },
              async getTopListDetail(item) {
                if (item.id === 'chart-3') return { musicList: [] };
                await new Promise(r => setTimeout(r, 120));
                return { musicList: [{ id: item.id + '-s1', title: item.title + '首曲', artist: '测试歌手' }] };
              },
            };
            """.trimIndent(),
            JSONObject()
                .put("platform", "榜单返回测试")
                .put("recommendTags", true)
                .put("recommendSheets", true)
                .put("sheetInfo", true)
                .put("topLists", true)
                .put("topDetail", true),
            JSONObject(),
        )
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                state.value = PluginsState(plugins = listOf(plugin))
                activity.recommendationPluginId = plugin.id
                activity.chartPluginId = plugin.id
                activity.page = "discover"
            }
            activity.discoverySession.invalidateChartCache()
            activity.discoverySession.loadRecommendations(plugin, reset = true)
            activity.discoverySession.loadCharts(plugin)
            label("推荐歌单一")
            // Focus first recommendation card, then step down once into 音乐榜单 -> 飙升榜.
            val recCard = generateSequence(label("推荐歌单一")) { it.parent }.first { it.isFocusable }
            assertTrue(recCard.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("推荐歌单一", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("飙升榜", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("热门甲", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("热歌榜", focused = true)

            // Open a non-preloaded chart (delayed 120ms), wait for its first song to take focus, then Back.
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("热歌榜首曲", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("热歌榜", focused = true)

            // Open an empty chart (focus moves to top bar when empty), then Back must STILL restore 流行榜.
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            label("流行榜", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("榜单没有歌曲")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("流行榜", focused = true)
        } finally {
            instrumentation.runOnMainSync {
                state.value = originalPlugins
                activity.chartPluginId = originalChartPlugin
                activity.recommendationPluginId = originalRecommendPlugin
                activity.discoverySession.invalidateChartCache()
                activity.finish()
            }
        }
    }

    @Test fun searchClearHistoryReachableAndHotSearchShownWhenProvided() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val originalPlugins = state.value
        val hotPlugin = Plugin(
            "hot-fixture", "", "module.exports={platform:'热搜音源',search(){return {data:[],isEnd:true}},getHotSearch(type){return type==='music'?[{title:'热搜金曲'}]:[]}}",
            JSONObject().put("platform", "热搜音源").put("search", true).put("hotSearch", true), JSONObject(),
        )
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                activity.hotSearchCache.clear()
                state.value = PluginsState(plugins = listOf(hotPlugin))
                activity.searchSources = emptySet()
                activity.searchType = "music"
                activity.searchViewModel.showFilters(false)
                activity.searchViewModel.editDraft("")
                activity.searchViewModel.setTerm("")
                activity.searchHistory = mapOf("music" to listOf("周杰伦", "泡沫"))
                activity.saveSearchHistory()
                activity.page = "search"
            }
            label("热搜金曲")
            label("周杰伦")

            val songTab = generateSequence(label("歌曲")) { it.parent }.first { it.isFocusable }
            assertTrue(songTab.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("歌曲", focused = true)

            // Last search-type tab (歌单) moves Right directly to 清空历史 and back Left to 歌单.
            for (tab in listOf("歌手", "专辑", "歌单", "清空历史")) {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
                label(tab, focused = true)
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            label("歌单", focused = true)

            // First suggestion row also moves Right to 清空历史 and OK clears music search history.
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            await("first suggestion focused") {
                nodes().firstOrNull { it.isFocused }?.let { focused ->
                    val texts = generateSequence(focused) { null }.toList()
                    if (texts.isNotEmpty()) focused else null
                }
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("清空历史", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            await("history cleared") { true.takeIf { activity.searchHistory["music"].isNullOrEmpty() } }
            assertTrue(activity.loadSearchHistory()["music"].isNullOrEmpty())

        } finally {
            instrumentation.runOnMainSync {
                state.value = originalPlugins
                activity.hotSearchCache.clear()
                activity.exitingAfterResumeSave = true
                activity.finish()
            }
        }
    }

    @Test fun hotSearchMatchesBeforeLimitingSuggestions() = runBlocking<Unit> {
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val originalPlugins = state.value
        val hotPlugin = Plugin(
            "hot-fixture", "", "module.exports={platform:'热搜音源',search(){return {data:[],isEnd:true}},getHotSearch(type){return type==='music'?[{title:'热搜金曲'}]:[]}}",
            JSONObject().put("platform", "热搜音源").put("search", true).put("hotSearch", true), JSONObject(),
        )
        try {
            val otherHotPlugin = Plugin(
                "other-hot-fixture", "",
                """
                module.exports = {
                    platform: '另一热搜音源',
                    search() { return { data: [], isEnd: true }; },
                    getHotSearch() {
                        const items = Array.from({ length: 12 }, (_, index) => '热门歌曲 ' + index);
                        items.push({ title: '列表末尾的金曲', keyword: 'Hidden track' });
                        return items;
                    }
                };
                """.trimIndent(),
                JSONObject().put("platform", "另一热搜音源").put("search", true).put("hotSearch", true), JSONObject(),
            )
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                activity.hotSearchCache.clear()
                state.value = PluginsState(plugins = listOf(hotPlugin, otherHotPlugin))
                activity.searchType = "music"
                activity.searchViewModel.setTerm("")
                activity.page = "search"
                activity.searchSources = setOf(hotPlugin.id, otherHotPlugin.id)
                activity.searchViewModel.editDraft("列表末尾")
            }
            label("列表末尾的金曲")
            instrumentation.runOnMainSync { activity.searchViewModel.editDraft("hidden") }
            label("列表末尾的金曲")
        } finally {
            instrumentation.runOnMainSync {
                state.value = originalPlugins
                activity.hotSearchCache.clear()
                activity.finish()
            }
        }
    }

    @Test fun playbackSettingsFocusWalkDoesNotBounceOrJump() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val activity = start()
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                activity.settingsViewModel.open("播放")
                activity.page = "plugins"
            }
            val firstRow = generateSequence(label("首选音质")) { it.parent }.first { it.isFocusable }
            assertTrue(firstRow.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("首选音质", focused = true)

            fun nodeTop(text: String) = Rect().also { runBlocking { label(text) }.getBoundsInScreen(it) }.top
            val headerTopBefore = nodeTop("音质")

            // 首选音质 -> 播放失败自动换源 -> 播放模式 -> 搜索并发 are all initially visible: should not scroll yet.
            for (target in listOf("播放失败自动换源", "播放模式", "搜索并发")) {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
                label(target, focused = true)
            }
            assertEquals("Visible 搜索并发 should not jump scroll", headerTopBefore, nodeTop("音质"))

            // Walking into below-fold rows moves them monotonically upward without oscillating backwards.
            var lastTop = nodeTop("播放与搜索")
            for ((target, anchorLabel) in listOf("播放条歌词" to "歌词", "字号" to "歌词", "隐藏片头信息" to "歌词")) {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
                label(target, focused = true)
                delay(280)
                val topA = nodeTop(anchorLabel)
                delay(180)
                val topB = nodeTop(anchorLabel)
                assertEquals("Settings scroll position should stay settled after focusing $target", topA, topB)
                val currentHeader = runCatching { nodeTop("播放与搜索") }.getOrNull()
                if (currentHeader != null) {
                    assertTrue("Expected downward scroll without upward bounce", currentHeader <= lastTop)
                    lastTop = currentHeader
                }
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun artistDetailAlbumShelfPreservesExactAlbumAcrossPlayAllRoundTrip() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val activity = start()
        val plugin = Plugin("artist-focus-fixture", "", "", JSONObject().put("platform", "焦点测试音源"), JSONObject())
        val artist = JSONObject().put("id", "art-1").put("name", "焦点歌手")
        val albums = (1..12).map { i ->
            JSONObject().put("id", "alb-$i").put("title", "焦点专辑%02d".format(i))
        }
        val songs = (1..4).map { i ->
            Song(plugin.id, JSONObject().put("id", "song-$i").put("title", "热门单曲%02d".format(i)).put("artist", "焦点歌手"))
        }
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                activity.openBrowse(plugin, artist, "artist")
                activity.browseJob?.cancel()
                activity.browseAlbumJob?.cancel()
                activity.browseAlbums = albums
                activity.browseAlbumStatus = ""
                activity.browseAlbumLoading = false
                activity.browseSongs = songs
                activity.browseStatus = ""
                activity.browseLoading = false
            }
            label("播放全部", focused = true)

            // Hero -> Album shelf -> move right to 焦点专辑04
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("焦点专辑01", focused = true)
            repeat(3) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT) }
            val album4 = label("焦点专辑04", focused = true)
            val boundsBefore = Rect().also { album4.getBoundsInScreen(it) }

            // Album shelf -> Down to 热门歌曲 播放全部 -> Up back to exact 焦点专辑04 without horizontal jump
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("播放全部", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            val album4After = label("焦点专辑04", focused = true)
            val boundsAfter = Rect().also { album4After.getBoundsInScreen(it) }
            assertEquals("Album card should not shift horizontally on Down -> Up round-trip", boundsBefore.left, boundsAfter.left)

            // Album shelf -> Up back to Hero 播放全部
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("播放全部", focused = true)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun topNavDownReentersRememberedHomeFocusAndFallsBackToHero() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val storage = object : ContextWrapper(context) {
            private val folder = File(context.cacheDir, "home-reenter-${UUID.randomUUID()}").apply { mkdirs() }
            override fun getFilesDir() = folder
        }
        val library = MusicLibrary(storage)
        val heroSong = Song("fixture", JSONObject().put("id", "hero-1").put("title", "头图焦点验证曲目"))
        val song = Song("fixture", JSONObject().put("id", "hist-1").put("title", "回焦验证历史曲目"))
        library.recordListen(song, System.currentTimeMillis())
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val originalPlugins = state.value
        val fixture = Plugin("home-fixture", "", "", JSONObject().put("platform", "首页测试音源"), JSONObject())
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                state.value = PluginsState(plugins = listOf(fixture))
                activity.library = library
                activity.hideHeading = !activity.hideHeading
                activity.homeShelfHidden = emptySet()
                activity.queue = listOf(heroSong)
                activity.queueIndex = 0
                activity.page = "home"
            }
            val playAll = generateSequence(label("播放全部")) { it.parent }.first { it.isClickable }
            assertTrue(playAll.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("播放全部", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("回焦验证历史曲目", focused = true)

            // 1. Staying on 首页: focus 首页 tab then press Down restores remembered 近四周常听 card.
            val homeTab = generateSequence(label("首页")) { it.parent }.first { it.isClickable }
            assertTrue(homeTab.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("首页", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("回焦验证历史曲目", focused = true)

            // 2. Walk Up from 近四周常听 card -> 播放全部 -> Hero -> 首页 tab -> Down must land on Hero (not stale card).
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("播放全部", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("继续播放 头图焦点验证曲目", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("首页", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("继续播放 头图焦点验证曲目", focused = true)

            // 3. Move Down from Hero back to 近四周常听 card, leave 首页 to 发现 and return to 首页: Down from 首页 tab must land on Hero (not stale card or mini player).
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("回焦验证历史曲目", focused = true)
            instrumentation.runOnMainSync { activity.page = "discover" }
            label("发现")
            instrumentation.runOnMainSync { activity.page = "home" }
            val homeTabAgain = generateSequence(label("首页")) { it.parent }.first { it.isClickable }
            assertTrue(homeTabAgain.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("首页", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("继续播放 头图焦点验证曲目", focused = true)
        } finally {
            instrumentation.runOnMainSync {
                state.value = originalPlugins
                activity.exitingAfterResumeSave = true
                activity.queue = emptyList()
                activity.queueIndex = -1
                activity.finish()
            }
        }
    }

    @Test fun searchFromOtherPageAutoFocusesFirstResultRow() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val originalPlugins = state.value
        val searchPlugin = Plugin(
            "auto-focus-search", "",
            """
            module.exports = {
                platform: '落焦测试源',
                search(query) {
                    return {
                        data: [
                            { id: 'r1', title: '自动落焦首曲', artist: '测试歌手' },
                            { id: 'r2', title: '自动落焦次曲', artist: '测试歌手' }
                        ],
                        isEnd: true
                    };
                }
            };
            """.trimIndent(),
            JSONObject().put("platform", "落焦测试源").put("search", true), JSONObject(),
        )
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                state.value = PluginsState(plugins = listOf(searchPlugin))
                activity.page = "home"
                activity.searchType = "music"
                activity.searchSources = setOf(searchPlugin.id)
                activity.page = "search"
                activity.search("落焦", focusResults = true)
            }
            label("自动落焦首曲", focused = true)
            assertEquals(listOf("落焦"), activity.loadSearchHistory()["music"])
        } finally {
            instrumentation.runOnMainSync {
                state.value = originalPlugins
                activity.exitingAfterResumeSave = true
                activity.finish()
            }
        }
    }

    @Test fun topNavPreviewToLibraryPlaylistDoesNotStealFocus() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val storage = object : ContextWrapper(context) {
            private val folder = File(context.cacheDir, "library-topnav-${UUID.randomUUID()}").apply { mkdirs() }
            override fun getFilesDir() = folder
        }
        val library = MusicLibrary(storage)
        library.create(
            "顶栏测试歌单",
            listOf(Song("fixture", JSONObject().put("id", "pl-1").put("title", "歌单防抢焦测试曲").put("artist", "测试歌手"))),
        )
        val activity = start()
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                activity.library = library
                activity.libraryViewModel.open("playlists")
                activity.page = "library"
            }
            // Opening a playlist directly still lands focus on its first song.
            val playlistCard = generateSequence(label("顶栏测试歌单")) { it.parent }.first { it.isClickable }
            assertTrue(playlistCard.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("歌单防抢焦测试曲", focused = true)

            // Leave via top navigation to 首页, then walk right across 搜索 -> 我的 -> 发现.
            instrumentation.runOnMainSync { activity.page = "home" }
            val homeTab = generateSequence(label("首页")) { it.parent }.first { it.isClickable }
            assertTrue(homeTab.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("首页", focused = true)

            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("搜索", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("我的", focused = true)

            // Wait for top-bar 150ms preview to mount LibraryPage with the open playlist, plus extra frames.
            await("library preview mounted") { true.takeIf { activity.page == "library" } }
            label("歌单防抢焦测试曲")
            delay(400)
            // Focus must remain on the top-level 我的 tab, never yanked onto the playlist song.
            label("我的", focused = true)

            // User can keep walking right along the top bar to 发现.
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("发现", focused = true)
        } finally {
            instrumentation.runOnMainSync {
                activity.exitingAfterResumeSave = true
                activity.finish()
            }
        }
    }

    @Test fun accountInfoParserHandlesAliasesPartialPayloadsAndErrors() {
        val now = 1_760_000_000_000L
        val canonical = parsePluginAccountInfo(
            JSONObject()
                .put("status", "authenticated")
                .put("profile", JSONObject().put("nickname", "极光用户").put("id", 10086).put("avatar", "https://example.test/avatar.png"))
                .put("level", "Lv.9")
                .put(
                    "entitlements",
                    org.json.JSONArray()
                        .put(JSONObject().put("name", "黑胶 VIP").put("status", "active").put("expiresAt", "2026-12-31"))
                        .put(JSONObject().put("name", "无损包").put("status", "expired").put("expiresAt", 1_735_603_200L)),
                ),
            checkedAt = now,
        )
        assertEquals(AccountStatus.AUTHENTICATED, canonical.status)
        assertEquals("极光用户", canonical.profile.nickname)
        assertEquals("10086", canonical.profile.id)
        assertEquals("https://example.test/avatar.png", canonical.profile.avatar)
        assertEquals("Lv.9", canonical.level)
        assertEquals(2, canonical.entitlements.size)
        assertEquals(AccountEntitlementStatus.ACTIVE, canonical.entitlements[0].status)
        assertEquals("2026-12-31", canonical.entitlements[0].expiryDisplay())
        assertEquals(AccountEntitlementStatus.EXPIRED, canonical.entitlements[1].status)
        assertEquals(1_735_603_200_000L, canonical.entitlements[1].expiresAtMs)
        assertEquals(now, canonical.checkedAt)

        val aliased = parsePluginAccountInfo(
            JSONObject()
                .put("status", "logged_in")
                .put("name", "别名昵称")
                .put("uid", "user-1234567890abcdef")
                .put("avatar", "javascript:alert(1)")
                .put("level", 7)
                .put("memberships", org.json.JSONArray().put(JSONObject().put("title", "SVIP").put("active", true))),
            checkedAt = now,
        )
        assertEquals(AccountStatus.AUTHENTICATED, aliased.status)
        assertEquals("别名昵称", aliased.profile.nickname)
        assertEquals("user-1…cdef", formatAccountId(aliased.profile.id))
        assertEquals("", aliased.profile.avatar)
        assertEquals("Lv.7", aliased.level)
        assertEquals("SVIP", aliased.entitlements.single().name)
        assertEquals(AccountEntitlementStatus.ACTIVE, aliased.entitlements.single().status)

        val fallback = parsePluginAccountInfo(null, checkedAt = now)
        assertEquals(AccountStatus.UNKNOWN, fallback.status)
        assertTrue(fallback.message.isNotBlank())

        assertEquals("刚刚检查", formatCheckedAt(now - 15_000L, now))
        assertEquals("5 分钟前检查", formatCheckedAt(now - 5 * 60_000L, now))
    }

    @Test fun providerAccountInfoRendersStatesRefreshesAndTraversesFocus() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val server = MockWebServer()
        val callCount = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (callCount.incrementAndGet()) {
                    1 -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"authenticated","profile":{"nickname":"极光听客","id":"88001234"},"level":"Lv.9","entitlements":[{"name":"黑胶 VIP","status":"active","expiresAt":"2026-12-31"},{"name":"音乐包","status":"expired"}]}"""
                    )
                    2 -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"expired","message":"登录凭证已过期，请重新扫码"}"""
                    )
                    else -> MockResponse().setResponseCode(500).setBody("upstream unavailable")
                }
            }
        }
        server.start()
        val endpoint = server.url("/account").toString()
        val authPlugin = Plugin(
            id = "acct-ui-auth",
            url = "",
            source = """
                module.exports = {
                    platform: '账号测试音源',
                    loginQr: true,
                    userVariables: [{ key: 'cookie', name: '登录 Cookie' }],
                    getLoginSession() { return { session: 's', qrText: 'https://example.test/qr' }; },
                    pollLoginStatus() { return { state: 'pending' }; },
                    async getAccountInfo() {
                        const res = await fetch('$endpoint');
                        if (!res.ok) throw new Error('接口异常 HTTP ' + res.status);
                        return await res.json();
                    }
                };
            """.trimIndent(),
            metadata = JSONObject()
                .put("platform", "账号测试音源")
                .put("version", "2.1.0")
                .put("author", "测试作者")
                .put("search", true)
                .put("loginQr", true)
                .put("accountInfo", true)
                .put(
                    "userVariables",
                    org.json.JSONArray().put(JSONObject().put("key", "cookie").put("name", "登录 Cookie")),
                ),
            variables = JSONObject().put("cookie", "demo=1"),
        )
        val expiredRowPlugin = Plugin(
            id = "acct-ui-expired",
            url = "",
            source = "",
            metadata = JSONObject()
                .put("platform", "过期状态音源")
                .put("version", "1.0.0")
                .put("search", true)
                .put("accountInfo", true),
            variables = JSONObject(),
        )
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val originalPlugins = state.value
        try {
            await("player controller") { activity.controller }
            activity.plugins.clearAccountInfo(authPlugin.id, context)
            activity.plugins.putAccountInfo(
                expiredRowPlugin.id,
                PluginAccountInfo(
                    status = AccountStatus.EXPIRED,
                    message = "请重新登录",
                    checkedAt = System.currentTimeMillis(),
                ),
                context,
            )
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                state.value = PluginsState(plugins = listOf(authPlugin, expiredRowPlugin))
                activity.settingsViewModel.open("音源")
                activity.pluginViewModel.configure(authPlugin.id)
                activity.page = "plugins"
            }

            // 1. Auto-check populates authenticated profile, level, entitlements, and host checkedAt.
            label("极光听客")
            label("已验证登录")
            label("Lv.9")
            label("会员权益")
            label("黑胶 VIP")
            label("生效中")
            label("· 2026-12-31")
            label("音乐包")
            label("已过期")
            await("account metadata subtitle with ID and checkedAt") {
                nodes().firstOrNull { node ->
                    val t = node.text?.toString().orEmpty()
                    t.contains("ID 88001234") && t.contains("刚刚检查")
                }
            }

            // 2. Full D-pad focus traversal through PluginConfig without focus traps.
            label("刷新账号状态", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("返回音源", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("刷新账号状态", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("扫码登录", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("手动填写", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("音源信息", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("平台 · 自动识别", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            label("重置配置", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("完成", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("重置配置", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("手动填写", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("扫码登录", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            label("刷新账号状态", focused = true)

            // 3. Manual refresh transitions cleanly to Expired state and keeps focus on refresh button.
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("登录已失效")
            label("登录凭证已过期，请重新扫码")
            label("刷新账号状态", focused = true)

            // 4. Plugin/network error degrades gracefully to Unknown without losing focus.
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            label("暂时无法确认")
            await("error message displayed on unknown degradation") {
                nodes().firstOrNull { it.text?.toString()?.contains("HTTP 500") == true }
            }
            label("刷新账号状态", focused = true)

            // 5. Return to Settings -> 音源 list and verify compact status pills + installed hint + focus.
            activity.plugins.putAccountInfo(
                authPlugin.id,
                PluginAccountInfo(
                    status = AccountStatus.AUTHENTICATED,
                    profile = AccountProfile(nickname = "极光听客", id = "88001234"),
                    level = "Lv.9",
                    entitlements = listOf(AccountEntitlement("黑胶 VIP", AccountEntitlementStatus.ACTIVE, expiresAtText = "2026-12-31")),
                    checkedAt = System.currentTimeMillis(),
                ),
                context,
            )
            instrumentation.runOnMainSync { activity.pluginViewModel.configure(null) }
            label("账号测试音源")
            label("过期状态音源")
            label("极光听客")
            label("登录已失效")
            await("installed card expired summary") {
                nodes().firstOrNull { it.text?.toString()?.contains("1 个登录已失效") == true }
            }
            val authRow = generateSequence(label("账号测试音源")) { it.parent }.first { it.isFocusable }
            assertTrue(authRow.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("账号测试音源", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            label("过期状态音源", focused = true)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
            label("音源", focused = true)
        } finally {
            activity.plugins.clearAccountInfo(authPlugin.id, context)
            activity.plugins.clearAccountInfo(expiredRowPlugin.id, context)
            runCatching { server.shutdown() }
            instrumentation.runOnMainSync {
                activity.pluginViewModel.configure(null)
                state.value = originalPlugins
                activity.exitingAfterResumeSave = true
                activity.finish()
            }
        }
    }

    @Test fun fetchAccountInfoDiscardsSupersededClearedAndStaleResults() = runBlocking<Unit> {
        val originalWorkers = PluginWorkers.saved(context)
        PluginWorkers.save(context, 2)
        val rootDir = File(context.cacheDir, "acct-concurrency-${UUID.randomUUID()}").apply { mkdirs() }
        val storage = object : ContextWrapper(context) {
            private val files = File(rootDir, "files").apply { mkdirs() }
            private val cache = File(rootDir, "cache").apply { mkdirs() }
            override fun getFilesDir() = files
            override fun getCacheDir() = cache
            override fun getApplicationContext() = this
        }
        val req1Started = CountDownLatch(1)
        val req1Gate = CountDownLatch(1)
        val req3Started = CountDownLatch(1)
        val req3Gate = CountDownLatch(1)
        val req4Started = CountDownLatch(1)
        val req4Gate = CountDownLatch(1)
        val req5Started = CountDownLatch(1)
        val req5Gate = CountDownLatch(1)
        val seq = AtomicInteger(0)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (seq.incrementAndGet()) {
                    1 -> {
                        req1Started.countDown()
                        assertTrue("Timed out waiting for case 1 gate", req1Gate.await(15, TimeUnit.SECONDS))
                        MockResponse().setResponseCode(200).setBody(
                            """{"status":"authenticated","profile":{"nickname":"旧响应A","id":"1"}}"""
                        )
                    }
                    2 -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"authenticated","profile":{"nickname":"新响应B","id":"2"}}"""
                    )
                    3 -> {
                        req3Started.countDown()
                        assertTrue("Timed out waiting for case 2 gate", req3Gate.await(15, TimeUnit.SECONDS))
                        MockResponse().setResponseCode(200).setBody(
                            """{"status":"authenticated","profile":{"nickname":"清空后复活","id":"3"}}"""
                        )
                    }
                    4 -> {
                        req4Started.countDown()
                        assertTrue("Timed out waiting for case 3a gate", req4Gate.await(15, TimeUnit.SECONDS))
                        MockResponse().setResponseCode(200).setBody(
                            """{"status":"authenticated","profile":{"nickname":"旧凭据结果","id":"4"}}"""
                        )
                    }
                    else -> {
                        req5Started.countDown()
                        assertTrue("Timed out waiting for case 3b gate", req5Gate.await(15, TimeUnit.SECONDS))
                        MockResponse().setResponseCode(200).setBody(
                            """{"status":"authenticated","profile":{"nickname":"已移除音源结果","id":"5"}}"""
                        )
                    }
                }
            }
        }
        server.start()
        try {
            val endpoint = server.url("/account").toString()
            val pluginV1 = Plugin(
                id = "acct-race-1",
                url = "",
                source = """
                    module.exports = {
                        platform: '并发测试音源',
                        async getAccountInfo() {
                            const res = await fetch('$endpoint');
                            return await res.json();
                        }
                    };
                """.trimIndent(),
                metadata = JSONObject().put("platform", "并发测试音源").put("accountInfo", true),
                variables = JSONObject().put("cookie", "session=v1"),
            )
            val repository = Plugins(storage, PluginClient(context))
            val state = repository.state as MutableStateFlow<PluginsState>
            state.value = PluginsState(plugins = listOf(pluginV1))

            // Case 1: Slow old fetch A + fast new fetch B -> A completes late -> cache keeps B.
            val fetchA = async(Dispatchers.Default) { repository.fetchAccountInfo(pluginV1, storage) }
            assertTrue("Fetch A did not reach server", req1Started.await(15, TimeUnit.SECONDS))
            val resultB = repository.fetchAccountInfo(pluginV1, storage)
            assertEquals("新响应B", resultB.profile.nickname)
            assertEquals("新响应B", repository.cachedAccountInfo(pluginV1.id, storage)?.profile?.nickname)
            req1Gate.countDown()
            val resultA = fetchA.await()
            assertEquals("新响应B", resultA.profile.nickname)
            assertEquals("新响应B", repository.cachedAccountInfo(pluginV1.id, storage)?.profile?.nickname)

            // Case 2: Slow fetch + clearAccountInfo -> slow fetch completes late -> cache remains null.
            val fetchBeforeClear = async(Dispatchers.Default) { repository.fetchAccountInfo(pluginV1, storage) }
            assertTrue("Fetch before clear did not reach server", req3Started.await(15, TimeUnit.SECONDS))
            repository.clearAccountInfo(pluginV1.id, storage)
            assertNull(repository.cachedAccountInfo(pluginV1.id, storage))
            req3Gate.countDown()
            fetchBeforeClear.await()
            assertNull("Cleared cache entry must not be resurrected by late fetch", repository.cachedAccountInfo(pluginV1.id, storage))

            // Case 3a: Slow fetch + plugin credentials change -> late result with old fingerprint is discarded.
            val fetchOldCred = async(Dispatchers.Default) { repository.fetchAccountInfo(pluginV1, storage) }
            assertTrue("Fetch old credentials did not reach server", req4Started.await(15, TimeUnit.SECONDS))
            val pluginV2 = pluginV1.copy(variables = JSONObject().put("cookie", "session=v2"))
            state.value = PluginsState(plugins = listOf(pluginV2))
            req4Gate.countDown()
            fetchOldCred.await()
            assertNull("Stale credentials fetch must not write to cache", repository.cachedAccountInfo(pluginV1.id, storage))

            // Case 3b: Slow fetch + plugin removed from Plugins.state -> late result is discarded.
            val fetchBeforeRemove = async(Dispatchers.Default) { repository.fetchAccountInfo(pluginV2, storage) }
            assertTrue("Fetch before remove did not reach server", req5Started.await(15, TimeUnit.SECONDS))
            state.value = PluginsState(plugins = emptyList())
            req5Gate.countDown()
            fetchBeforeRemove.await()
            assertNull("Removed plugin fetch must not write to cache", repository.cachedAccountInfo(pluginV2.id, storage))
        } finally {
            req1Gate.countDown()
            req3Gate.countDown()
            req4Gate.countDown()
            req5Gate.countDown()
            runCatching { server.shutdown() }
            PluginWorkers.save(context, originalWorkers)
            rootDir.deleteRecursively()
        }
    }

    @Test fun trustedPositionHoldsSeekTargetUntilPlayerSettlesOrResets() = runBlocking<Unit> {
        val activity = start()
        var now = 10_000L
        var reportedPos = 12_000L
        var lastSeekTo = -1L
        val mediaItem = androidx.media3.common.MediaItem.Builder().setMediaId("seek-test-item").build()
        val fakePlayer = java.lang.reflect.Proxy.newProxyInstance(
            androidx.media3.common.Player::class.java.classLoader,
            arrayOf(androidx.media3.common.Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getCurrentMediaItem" -> mediaItem
                "getPlaybackState" -> androidx.media3.common.Player.STATE_READY
                "getCurrentPosition" -> reportedPos
                "seekTo" -> {
                    lastSeekTo = (args?.lastOrNull() as? Long) ?: -1L
                    null
                }
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    java.lang.Float.TYPE -> 0f
                    else -> null
                }
            }
        } as androidx.media3.common.Player
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.seekHold = SeekHold { now }
                tv.prism.playback.ActiveQueue.attempt.adopt(mediaItem)
                activity.resumePending = -1
                activity.playbackPhase = PlaybackPhase.Ready
                activity.playbackState = androidx.media3.common.Player.STATE_READY
                activity.streamSeekable = true
                activity.positionMs = reportedPos

                // Seek via seekPlayback while out-of-process controller still reports stale pre-seek position.
                activity.seekPlayback(75_000L, fakePlayer)
                assertEquals(75_000L, lastSeekTo)
                assertEquals(75_000L, activity.positionMs)
                now += 80L
                assertEquals(75_000L, activity.trustedPosition(fakePlayer))

                // Once player settles near target, trustedPosition releases and returns player clock.
                reportedPos = 75_150L
                assertEquals(75_150L, activity.trustedPosition(fakePlayer))
                assertNull(activity.seekHold.targetMs)

                // Seek discontinuity clears hold immediately when matching target.
                activity.seekPlayback(120_000L, fakePlayer)
                assertEquals(120_000L, lastSeekTo)
                assertEquals(120_000L, activity.trustedPosition(fakePlayer))
                val oldInfo = androidx.media3.common.Player.PositionInfo(null, 0, mediaItem, null, 0, reportedPos, reportedPos, -1, -1)
                val newInfo = androidx.media3.common.Player.PositionInfo(null, 0, mediaItem, null, 0, 120_000L, 120_000L, -1, -1)
                activity.listener.onPositionDiscontinuity(oldInfo, newInfo, androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK)
                assertNull(activity.seekHold.targetMs)

                // Track reset clears any pending seek hold immediately.
                activity.seekPlayback(90_000L, fakePlayer)
                assertEquals(90_000L, activity.seekHold.targetMs)
                activity.resetStream(null, pause = false)
                assertNull(activity.seekHold.targetMs)
            }
        } finally {
            instrumentation.runOnMainSync {
                activity.seekHold = SeekHold()
                activity.exitingAfterResumeSave = true
                activity.finish()
            }
        }
    }

    @Test fun playerLongPressActionMenuWalkDoesNotBounceOrJitter() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val activity = start()
        val state = activity.plugins.state as MutableStateFlow<PluginsState>
        val originalPlugins = state.value
        val ownerPlugin = Plugin(
            "menu-owner",
            "",
            "",
            JSONObject()
                .put("platform", "菜单主源")
                .put("mvSource", true)
                .put("search", true)
                .put("media", true),
            JSONObject(),
        )
        val altPlugin = Plugin(
            "menu-alt",
            "",
            "",
            JSONObject()
                .put("platform", "菜单备源")
                .put("search", true)
                .put("media", true),
            JSONObject(),
        )
        val song = Song(
            ownerPlugin.id,
            JSONObject()
                .put("id", "menu-song-1")
                .put("title", "长按菜单防抖测试曲")
                .put("artist", "长按测试歌手")
                .put("album", "长按测试专辑")
                .put("mvId", "mv-99")
                .put("duration", 200),
            ownerPlugin.displayName,
        )
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                activity.reduceMotion = true
                state.value = PluginsState(plugins = listOf(ownerPlugin, altPlugin))
                activity.queue = listOf(song)
                activity.queueIndex = 0
                activity.playing = false
                activity.positionMs = 0L
                activity.durationMs = 200_000L
                activity.playbackPhase = PlaybackPhase.Ready
                activity.playerOpen = true
            }
            label("播放进度", focused = true)

            // Long-press OK on the player to open TrackActionsMenu (PrismActionMenu).
            val downAt = android.os.SystemClock.uptimeMillis()
            instrumentation.sendKeySync(KeyEvent(downAt, downAt, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
            delay(android.view.ViewConfiguration.getLongPressTimeout().toLong() + 140L)
            instrumentation.sendKeySync(KeyEvent(downAt, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))

            label("观看 MV", focused = true)
            delay(200)

            fun nodeBounds(text: String): Rect = Rect().also { runBlocking { label(text) }.getBoundsInScreen(it) }
            val headerBefore = nodeBounds("长按菜单防抖测试曲")
            val commonHeaderBefore = nodeBounds("常用")
            val firstRowBefore = nodeBounds("观看 MV").top

            val downWalk = listOf("收藏歌曲", "添加到歌单", "其他音源", "歌手详情", "专辑详情", "移出播放队列")
            var lastTopAnchor = firstRowBefore
            for (target in downWalk) {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
                label(target, focused = true)
                delay(240)
                val headerNow = nodeBounds("长按菜单防抖测试曲")
                assertEquals("Action menu header top jittered on $target", headerBefore.top, headerNow.top)
                assertEquals("Action menu header bottom jittered on $target", headerBefore.bottom, headerNow.bottom)
                val topA = nodeBounds(target).top
                delay(180)
                val topB = nodeBounds(target).top
                assertEquals("Focused row $target bounced vertically after settling", topA, topB)
                val mvNode = nodes().firstOrNull { it.text?.toString() == "观看 MV" }
                if (mvNode != null) {
                    val mvTop = Rect().also { mvNode.getBoundsInScreen(it) }.top
                    assertTrue("Downward walk bounced upward: $mvTop > $lastTopAnchor on $target", mvTop <= lastTopAnchor)
                    lastTopAnchor = mvTop
                }
            }
            val bottomRowTopAtEnd = nodeBounds("移出播放队列").top
            val mvAfterDown = nodes().firstOrNull { it.text?.toString() == "观看 MV" }?.let { Rect().also(it::getBoundsInScreen).top }
            assertTrue(
                "Expected scrollable action menu to scroll during downward walk",
                mvAfterDown == null || mvAfterDown < firstRowBefore,
            )

            // Walk all the way back up: every row must settle without reversing or jittering.
            val upWalk = listOf("专辑详情", "歌手详情", "其他音源", "添加到歌单", "收藏歌曲", "观看 MV")
            var lastBottomAnchor = bottomRowTopAtEnd
            for (target in upWalk) {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
                label(target, focused = true)
                delay(240)
                val headerNow = nodeBounds("长按菜单防抖测试曲")
                assertEquals("Action menu header top jittered walking up to $target", headerBefore.top, headerNow.top)
                val topA = nodeBounds(target).top
                delay(180)
                val topB = nodeBounds(target).top
                assertEquals("Focused row $target bounced vertically walking up", topA, topB)
                val removeNode = nodes().firstOrNull { it.text?.toString() == "移出播放队列" }
                if (removeNode != null) {
                    val removeTop = Rect().also { removeNode.getBoundsInScreen(it) }.top
                    assertTrue("Upward walk bounced downward: $removeTop < $lastBottomAnchor on $target", removeTop >= lastBottomAnchor)
                    lastBottomAnchor = removeTop
                }
            }
            val commonHeaderAfter = nodeBounds("常用")
            assertEquals("常用 section header should return fully unclipped at top (scroll 0)", commonHeaderBefore.top, commonHeaderAfter.top)
            assertEquals("常用 section header height should not be clipped", commonHeaderBefore.height(), commonHeaderAfter.height())
            assertTrue("常用 section header should remain below dialog title", commonHeaderAfter.top > headerBefore.bottom)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        } finally {
            instrumentation.runOnMainSync {
                state.value = originalPlugins
                activity.exitingAfterResumeSave = true
                activity.playerOpen = false
                activity.queue = emptyList()
                activity.queueIndex = -1
                activity.finish()
            }
        }
    }

    @Test fun legacyCollidingFavoritesOpenLibraryOperateIndependentlyAndSurviveRestart() = runBlocking<Unit> {
        instrumentation.setInTouchMode(false)
        val storage = object : ContextWrapper(context) {
            private val folder = File(context.cacheDir, "legacy-collision-ui-${UUID.randomUUID()}").apply { mkdirs() }
            override fun getFilesDir() = folder
        }
        val legacyJson = JSONObject().put(
            "favorites",
            org.json.JSONArray()
                .put(
                    JSONObject().put("pluginId", "compound").put("sourceName", "旧源")
                        .put("primaryKey", org.json.JSONArray(listOf("id", "cid")))
                        .put("data", JSONObject().put("id", "same").put("cid", "c1").put("title", "旧复合1").put("artist", "歌手1"))
                )
                .put(
                    JSONObject().put("pluginId", "compound").put("sourceName", "旧源")
                        .put("primaryKey", org.json.JSONArray(listOf("id", "cid")))
                        .put("data", JSONObject().put("id", "same").put("cid", "c2").put("title", "旧复合2").put("artist", "歌手2"))
                ),
        )
        File(storage.filesDir, "music-library.json").writeText(legacyJson.toString())

        val firstActivity = start()
        try {
            await("player controller") { firstActivity.controller }
            val migratedLibrary = MusicLibrary(storage)
            instrumentation.runOnMainSync {
                firstActivity.reduceMotion = true
                firstActivity.library = migratedLibrary
                firstActivity.libraryViewModel.open("favorites")
                firstActivity.page = "library"
            }

            // 1. Opening 我的 does not crash and displays both migrated legacy favorites.
            label("旧复合1")
            label("旧复合2")

            // 2. Operating on each independently: unfavorite 旧复合1 via long-press menu; 旧复合2 stays intact.
            val firstRow = generateSequence(label("旧复合1")) { it.parent }.first { it.isClickable }
            assertTrue(firstRow.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("旧复合1", focused = true)
            val downAt = android.os.SystemClock.uptimeMillis()
            instrumentation.sendKeySync(KeyEvent(downAt, downAt, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
            delay(600)
            instrumentation.sendKeySync(KeyEvent(downAt, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
            click("取消收藏")
            // Favorite toggle updates the menu row in place ("取消收藏" -> "收藏歌曲"); close menu to inspect list.
            label("收藏歌曲")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

            await("旧复合1 removed while 旧复合2 stays") {
                true.takeIf {
                    nodes().none { it.text?.toString() == "旧复合1" } &&
                        nodes().any { it.text?.toString() == "旧复合2" }
                }
            }
            // Also operate on the second item independently (open its menu and verify it is still favorited).
            val secondRow = generateSequence(label("旧复合2")) { it.parent }.first { it.isClickable }
            assertTrue(secondRow.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
            label("旧复合2", focused = true)
            val downAt2 = android.os.SystemClock.uptimeMillis()
            instrumentation.sendKeySync(KeyEvent(downAt2, downAt2, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
            delay(600)
            instrumentation.sendKeySync(KeyEvent(downAt2, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
            label("取消收藏")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            label("旧复合2")
            assertFalse(File(storage.filesDir, "music-library.json").readText().contains("\"primaryKey\""))
        } finally {
            instrumentation.runOnMainSync {
                firstActivity.exitingAfterResumeSave = true
                firstActivity.finish()
            }
        }

        // 3. Restart into a fresh MainActivity + fresh MusicLibrary instance and confirm 旧复合2 survived.
        val secondActivity = start()
        try {
            await("restarted player controller") { secondActivity.controller }
            val reloadedLibrary = MusicLibrary(storage)
            instrumentation.runOnMainSync {
                secondActivity.reduceMotion = true
                secondActivity.library = reloadedLibrary
                secondActivity.libraryViewModel.open("favorites")
                secondActivity.page = "library"
            }
            label("旧复合2")
            assertTrue(nodes().none { it.text?.toString() == "旧复合1" })
        } finally {
            instrumentation.runOnMainSync {
                secondActivity.exitingAfterResumeSave = true
                secondActivity.finish()
            }
        }
    }

    @Test fun phoneRemoteAllowsAllDisplayedSongQualitiesIncluding96kAnd256k() = runBlocking<Unit> {
        val server = MockWebServer()
        val wav = testWave(4)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setHeader("Content-Type", "audio/wav").setBody(Buffer().write(wav))
        }
        server.start()
        val baseUrl = server.url("/").toString().trimEnd('/')
        val pluginSource = """
            module.exports = {
              platform: "CustomQuality",
              supportedQualities: ["96k", "256k", "320k"],
              getMediaSource: async (item, quality) => ({
                url: "$baseUrl/audio/" + encodeURIComponent(quality) + ".wav",
                quality: quality,
              }),
            };
        """.trimIndent()
        val plugin = Plugin(
            id = "custom-quality-${UUID.randomUUID()}",
            url = "",
            source = pluginSource,
            metadata = JSONObject()
                .put("platform", "自定义音质源")
                .put("mediaSource", true)
                .put("supportedQualities", org.json.JSONArray(listOf("96k", "256k", "320k"))),
            variables = JSONObject(),
            enabled = true,
        )
        val song = plugin.song(JSONObject().put("id", "q-song-1").put("title", "扩展音质测试曲").put("artist", "测试歌手").put("duration", 4))

        val activity = start()
        val stateField = Plugins::class.java.getDeclaredField("mutable").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = stateField.get(activity.plugins) as MutableStateFlow<PluginsState>
        val originalPlugins = state.value
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                state.value = PluginsState(listOf(plugin))
                activity.reduceMotion = true
                activity.queue = listOf(song)
                activity.queueIndex = 0
                activity.playAt(0, openPlayer = false)
            }
            await("song ready") {
                true.takeIf { activity.loadedKey == song.key && activity.playbackPhase == PlaybackPhase.Ready }
            }

            val snapshot = JSONObject(activity.phoneSnapshot("", 0))
            val displayedIds = snapshot.getJSONArray("qualities").let { arr ->
                (0 until arr.length()).map { arr.getJSONObject(it).getString("id") }
            }
            assertEquals(listOf("96k", "256k", "320k"), displayedIds)

            val commands = tv.prism.remote.PhoneRemoteCommands(
                isRestoring = { false },
                playback = tv.prism.remote.PhoneRemoteCommands.Playback(
                    toggle = {},
                    step = {},
                    favorite = {},
                    seek = {},
                    playQueueItem = { _, _ -> },
                    queuePage = {},
                    availableQualities = { activity.currentPhoneQualities() },
                    quality = { tier -> instrumentation.runOnMainSync { activity.switchQuality(tier) } },
                ),
                search = tv.prism.remote.PhoneRemoteCommands.Search(
                    start = { _, _ -> },
                    select = { _, _, _, _, _, _ -> },
                    more = {},
                    type = {},
                    source = { _, _ -> },
                    subscription = {},
                ),
                sources = tv.prism.remote.PhoneRemoteCommands.Sources(
                    plugins = activity.plugins,
                    runContentTask = { _, _, _ -> "" },
                    importPlaylist = { _, _ -> "" },
                    resolveReplacement = { _, _, _ -> },
                ),
                app = tv.prism.remote.PhoneRemoteCommands.App(
                    preference = { _, _ -> },
                    toggleMiniLyrics = {},
                    homeShelf = { _, _ -> },
                    showPlayer = {},
                    page = {},
                    backup = { "{}" },
                    restore = {},
                ),
            )

            for (tier in listOf("96k", "256k")) {
                val res = JSONObject(commands.execute("phone-test", JSONObject().put("type", "quality").put("value", tier).toString()))
                assertTrue("Expected phone quality $tier to succeed: $res", res.optBoolean("ok"))
                await("switched to $tier") {
                    true.takeIf { activity.playingQuality == tier && activity.playbackPhase == PlaybackPhase.Ready }
                }
            }
        } finally {
            instrumentation.runOnMainSync {
                activity.resetStream(activity.controller)
                state.value = originalPlugins
                activity.exitingAfterResumeSave = true
                activity.queue = emptyList()
                activity.queueIndex = -1
                activity.finish()
            }
            server.shutdown()
        }
    }

    @Test fun slowNextTrackLyricsBeyondPreloadTimeoutStillDisplayAfterAutoAdvance() = runBlocking<Unit> {
        val server = MockWebServer()
        val wav16 = testWave(16)
        val lyricRequests = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/track1.wav", "/track2.wav" -> MockResponse()
                    .setHeader("Content-Type", "audio/wav")
                    .setBody(Buffer().write(wav16))
                "/lyric2" -> {
                    lyricRequests.incrementAndGet()
                    MockResponse()
                        .setHeadersDelay(10, TimeUnit.SECONDS)
                        .setHeader("Content-Type", "text/plain; charset=utf-8")
                        .setBody("[00:00.00]十秒后到达的歌词")
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        val baseUrl = server.url("/").toString().trimEnd('/')
        val pluginSource = """
            const axios = require("axios");
            module.exports = {
              platform: "SlowLyric",
              getMediaSource: async (item) => ({
                url: "$baseUrl/" + item.id + ".wav",
              }),
              getLyric: async (item) => {
                if (item.id === "track2") {
                  const res = await axios.get("$baseUrl/lyric2");
                  return { rawLrc: String(res.data) };
                }
                return { rawLrc: "[00:00.00]第一首歌词" };
              },
            };
        """.trimIndent()
        val plugin = Plugin(
            id = "slow-lyric-${UUID.randomUUID()}",
            url = "",
            source = pluginSource,
            metadata = JSONObject()
                .put("platform", "慢歌词源")
                .put("mediaSource", true)
                .put("lyric", true),
            variables = JSONObject(),
            enabled = true,
        )
        val track1 = plugin.song(JSONObject().put("id", "track1").put("title", "第一首").put("artist", "歌手").put("duration", 16))
        val track2 = plugin.song(JSONObject().put("id", "track2").put("title", "第二首慢歌词").put("artist", "歌手").put("duration", 16))

        val activity = start()
        val stateField = Plugins::class.java.getDeclaredField("mutable").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = stateField.get(activity.plugins) as MutableStateFlow<PluginsState>
        val originalPlugins = state.value
        val originalLrclib = activity.lyricLrclib
        val originalKugou = activity.lyricKugou
        val originalNetease = activity.lyricNetease
        try {
            await("player controller") { activity.controller }
            instrumentation.runOnMainSync {
                state.value = PluginsState(listOf(plugin))
                activity.reduceMotion = true
                activity.lyricLrclib = false
                activity.lyricKugou = false
                activity.lyricNetease = false
                activity.queue = listOf(track1, track2)
                activity.queueIndex = 0
                activity.playAt(0, openPlayer = true)
            }
            await("track1 playing and preloading track2") {
                true.takeIf { activity.loadedKey == track1.key && activity.playbackPhase == PlaybackPhase.Ready && lyricRequests.get() >= 1 }
            }
            // Wait past the 8s preload lyric timeout so preload finishes its timeout path while track1 is still playing.
            delay(8_800)
            // Jump near end of track1 so ExoPlayer auto-advances into the preloaded track2 audio seamlessly.
            instrumentation.runOnMainSync { activity.seekPlayback(15_200L) }
            await("auto-advanced to track2") {
                true.takeIf { activity.loadedKey == track2.key && activity.playbackPhase == PlaybackPhase.Ready }
            }
            // After auto-advance, loadLyrics must still fetch and display the 10-second delayed lyric.
            withTimeout(18_000) {
                while (activity.lyrics.none { it.text == "十秒后到达的歌词" }) delay(200)
            }
            assertTrue("Expected track2 audio to stay ready", activity.playbackPhase == PlaybackPhase.Ready)
            assertTrue(activity.lyrics.any { it.text == "十秒后到达的歌词" })
        } finally {
            instrumentation.runOnMainSync {
                activity.resetStream(activity.controller)
                activity.lyricLrclib = originalLrclib
                activity.lyricKugou = originalKugou
                activity.lyricNetease = originalNetease
                state.value = originalPlugins
                activity.exitingAfterResumeSave = true
                activity.playerOpen = false
                activity.queue = emptyList()
                activity.queueIndex = -1
                activity.finish()
            }
            server.shutdown()
        }
    }

    @Test fun mvFallsBackToBackupAudioTrackWhenSingleVideoHasFailingPrimaryAudio() = runBlocking<Unit> {
        val video = instrumentation.context.assets.open("mv-test.mp4").use { it.readBytes() }
        val audio = testWave(5)
        val requestedAudioPaths = java.util.Collections.synchronizedList(mutableListOf<String>())
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    if (path.startsWith("/audio-")) requestedAudioPaths.add(path)
                    val bytes = when (path) {
                        "/video.mp4" -> video
                        "/audio-good.wav" -> audio
                        "/audio-bad.wav" -> return MockResponse().setResponseCode(500)
                        else -> return MockResponse().setResponseCode(404)
                    }
                    val contentType = if (path.endsWith(".mp4")) "video/mp4" else "audio/wav"
                    val range = request.getHeader("Range")?.removePrefix("bytes=")
                    val first = range?.substringBefore('-')?.toIntOrNull() ?: 0
                    val last = (range?.substringAfter('-')?.toIntOrNull() ?: bytes.lastIndex).coerceAtMost(bytes.lastIndex)
                    if (first !in bytes.indices || last < first) return MockResponse().setResponseCode(416)
                    val response = MockResponse().setHeader("Content-Type", contentType).setHeader("Accept-Ranges", "bytes")
                        .setBody(Buffer().write(bytes, first, last - first + 1))
                    if (range != null) response.setResponseCode(206).setHeader("Content-Range", "bytes $first-$last/${bytes.size}")
                    return response
                }
            }
            start()
        }
        val source = VideoSource(
            url = server.url("/video.mp4").toString(),
            backupUrls = emptyList(),
            audioUrl = server.url("/audio-bad.wav").toString(),
            backupAudioUrls = listOf(server.url("/audio-good.wav").toString()),
        )
        val activity = start()
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    CompositionLocalProvider(LocalAuraMotion provides false) {
                        MvPlayer(source, "MV 备用音轨回退验证", "测试视频", "mv-audio-fallback-${UUID.randomUUID()}") {}
                    }
                }
            }
            await("MV falls back to backup audio and starts playing") {
                true.takeIf { nodes().any { it.text?.toString()?.contains("p · 正在播放") == true } }
            }
            assertTrue("Expected failing primary audio URL to be attempted first", requestedAudioPaths.contains("/audio-bad.wav"))
            assertTrue("Expected backup audio URL to be attempted on fallback", requestedAudioPaths.contains("/audio-good.wav"))
            assertTrue(nodes().none { it.text?.toString() == "MV 暂不可用" })
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            server.shutdown()
        }
    }

    @Test fun appUpdateDialogRendersStructuredReleaseNotesAndAlerts() = runBlocking<Unit> {
        val sampleNotes = """
            > [!IMPORTANT]
            > **插件开发者请留意**：本版本起全面双向兼容 MusicFree 1.0.0 新版 `playlist` 命名协议（同时导出新旧方法时优先调用新名），并新增只读账号内容扩展接口（`getUserPlaylists` / `getDailyRecommendations` / `getPersonalRadar`）。详见 [插件协议](docs/PLUGIN_API.md)。

            ### 账号云端与个性化推荐
            - **我的 → 云端分区（TV 与手机 H5 同步）**：新增只读账号内容扩展，已登录对应音源后可直接浏览「账号歌单」「每日推荐」与「私人雷达」，未登录时自动收敛为轻量登录引导（#9）。
            - **私人雷达无限续曲**：首屏自动预热曲目，顺序与随机播放临近队尾时自动拉取下一页续曲，并按 15 首已播历史滑动窗口裁剪旧曲目。

            ### 插件生态与运行时
            - **MusicFree 1.0.0 协议双向兼容**：同时支持 `getPlaylistInfo` / `playlistItem`、`importPlaylist`、`getRecommendPlaylistTags`、`getRecommendPlaylistsByTag` 及搜索类型 `'playlist'`。
        """.trimIndent()
        val state = tv.prism.updates.AppUpdateState(
            release = tv.prism.updates.AppRelease(
                tag = "v0.11.0",
                notes = sampleNotes,
                downloadUrl = "https://example.test/${tv.prism.updates.AppUpdates.APK_NAME}",
                size = 18L * 1024 * 1024,
                sha256 = "0".repeat(64),
                pageUrl = "https://example.test/releases/latest",
                source = "GitHub",
            ),
            message = "发现新版本 v0.11.0",
        )
        val activity = start()
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    val colors = tv.prism.ui.widgets.LocalPrismColors.current
                    CompositionLocalProvider(LocalAuraMotion provides false) {
                        Box(Modifier.fillMaxSize().background(colors.background)) {
                            tv.prism.ui.widgets.AppUpdateDialog(
                                state = state,
                                fallbackPage = "https://example.test/releases/latest",
                                onCheck = {},
                                onDownload = {},
                                onInstall = {},
                                onCancel = {},
                                onSkip = {},
                                onDismiss = {},
                            )
                        }
                    }
                }
            }
            label("下载更新", focused = true)
            await("structured notes visible") {
                true.takeIf { nodes().any { it.text?.toString() == "重要提示" } }
            }
            val texts = nodes().mapNotNull { it.text?.toString() }
            assertTrue("Expected Chinese alert badge", texts.any { it == "重要提示" })
            assertTrue("Expected section heading", texts.any { it == "账号云端与个性化推荐" })
            assertTrue("Expected no raw [!IMPORTANT] tag", texts.none { it.contains("[!IMPORTANT]") })
            assertTrue("Expected no raw blockquote prefix", texts.none { it.trimStart().startsWith(">") })

            val captureName = InstrumentationRegistry.getArguments().getString("captureUpdatePreview")
            if (!captureName.isNullOrBlank()) {
                delay(300)
                val bmp = instrumentation.uiAutomation.takeScreenshot()
                if (bmp != null) {
                    val out = File(context.cacheDir, File(captureName).name)
                    out.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    private fun testWave(seconds: Int = 2): ByteArray {
        val samples = 44100 * seconds
        return java.nio.ByteBuffer.allocate(44 + samples * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + samples * 2); put("WAVEfmt ".toByteArray()); putInt(16)
            putShort(1); putShort(1); putInt(44100); putInt(88200); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(samples * 2)
            repeat(samples) { putShort((kotlin.math.sin(it * 2 * Math.PI * 440 / 44100) * 12000).toInt().toShort()) }
        }.array()
    }
}
