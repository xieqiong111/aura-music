package tv.prism.smoke

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.Collections
import java.util.IdentityHashMap
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseSmokeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun coldStartAndTopNavigationSurviveR8() {
        ensureMultiWindowAccess()
        launchApp()
        tapNode(awaitClickableLabel("设置", timeoutMs = 8_000))
        awaitNode("settings appearance section", timeoutMs = 6_000) { nodeText(it) == "外观" }
        awaitNode("settings sources section", timeoutMs = 4_000) { nodeText(it) == "音源" }

        tapNode(awaitClickableLabel("搜索", timeoutMs = 8_000))
        awaitNode("search input", timeoutMs = 6_000) { it.className == "android.widget.EditText" }

        tapNode(awaitClickableLabel("我的", timeoutMs = 8_000))
        awaitNode("library playlists tab", timeoutMs = 6_000) { nodeText(it) == "歌单" }
        awaitNode("library recent tab", timeoutMs = 4_000) { nodeText(it) == "最近" }

        tapNode(awaitClickableLabel("发现", timeoutMs = 8_000))
        awaitNode("discover content", timeoutMs = 6_000) {
            val currentTexts = nodes().mapTo(HashSet(), ::nodeText)
            "外观" !in currentTexts &&
                nodeText(it) in setOf("音乐榜单", "榜单", "添加音源", "管理音源")
        }

        tapNode(awaitClickableLabel("首页", timeoutMs = 8_000))
        awaitNode("home content", timeoutMs = 6_000) {
            val current = nodes()
            val currentTexts = current.mapTo(HashSet(), ::nodeText)
            nodeText(it) == "首页" &&
                "外观" !in currentTexts &&
                "音乐榜单" !in currentTexts &&
                current.none { n -> n.className == "android.widget.EditText" }
        }
    }

    @Test
    fun pluginBridgeAndBackgroundMediaSessionNextSurviveR8() {
        ensureMultiWindowAccess()
        val wavBytes = silenceWav(seconds = 20)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val port = server.port
                return when {
                    path.endsWith(".js") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "application/javascript; charset=utf-8")
                        .setBody(smokePluginJs(port))

                    path.startsWith("/audio/") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "audio/wav")
                        .setBody(Buffer().write(wavBytes))

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val pluginUrl = "http://127.0.0.1:${server.port}/smoke-${System.currentTimeMillis()}.js"
        try {
            launchApp()
            tapNode(awaitClickableLabel("设置", timeoutMs = 12_000))
            tapNode(awaitClickableLabel("音源", timeoutMs = 8_000))
            val sourcesAdd = awaitClickableLabel("添加", timeoutMs = 8_000)
            tapNode(sourcesAdd)

            val editField = awaitNode("plugin address EditText", timeoutMs = 8_000) {
                it.className == "android.widget.EditText"
            }
            enterText(editField, pluginUrl)

            val dialogSubmit = awaitStableDialogSubmitAdd(timeoutMs = 6_000L)
            tapNode(dialogSubmit)

            awaitNode("imported plugin platform", timeoutMs = 15_000) {
                nodeText(it).contains("混淆验证音源")
            }

            tapNode(awaitClickableLabel("发现", timeoutMs = 8_000))
            val chartNode = awaitClickableLabel("混淆测试榜", timeoutMs = 15_000)
            tapNode(chartNode)

            val playAllNode = awaitClickableLabel("播放全部", timeoutMs = 10_000)
            tapNode(playAllNode)

            val playingSnapshot = awaitMediaSession(timeoutMs = 15_000) { section ->
                section.contains("混淆验证第一首") &&
                    isPlayingState(section) &&
                    hasSkipNextAction(section)
            }
            assertTrue(
                "Expected PLAYING media_session with 混淆验证第一首 and ACTION_SKIP_TO_NEXT, got:\n$playingSnapshot",
                playingSnapshot.isNotEmpty(),
            )

            runShell("input keyevent 3")
            SystemClock.sleep(700L)
            runShell("input keyevent 87")

            val nextSnapshot = awaitMediaSession(timeoutMs = 12_000) { section ->
                section.contains("混淆验证第二首")
            }
            assertTrue(
                "Expected background KEYCODE_MEDIA_NEXT to advance to 混淆验证第二首, got:\n$nextSnapshot",
                nextSnapshot.isNotEmpty(),
            )
        } finally {
            server.shutdown()
        }
    }

    private fun ensureMultiWindowAccess() {
        runCatching {
            val ui = instrumentation.uiAutomation
            val info = ui.serviceInfo ?: return
            val flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            if ((info.flags and flags) != flags) {
                info.flags = info.flags or flags
                ui.serviceInfo = info
            }
        }
    }

    private fun dismissSystemClingsIfPresent(currentNodes: List<AccessibilityNodeInfo>): Boolean {
        val dismiss = currentNodes.firstOrNull { node ->
            val pkg = node.packageName?.toString()
            val text = nodeText(node)
            (pkg == "com.android.systemui" || pkg == "android") &&
                text in setOf("GOT IT", "我知道了", "知道了") &&
                clickableTarget(node) != null
        } ?: return false
        tapNode(clickableTarget(dismiss) ?: dismiss)
        return true
    }

    private fun launchApp() {
        val pm = instrumentation.context.packageManager
        val intent = (pm.getLeanbackLaunchIntentForPackage(TARGET_PACKAGE)
            ?: pm.getLaunchIntentForPackage(TARGET_PACKAGE)
            ?: Intent(Intent.ACTION_MAIN).apply {
                setClassName(TARGET_PACKAGE, "$TARGET_PACKAGE.MainActivity")
            })
            .apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
        instrumentation.context.startActivity(intent)
        awaitNode("app top navigation 首页", timeoutMs = 15_000) {
            nodeText(it) == "首页"
        }
    }

    private fun enterText(initialField: AccessibilityNodeInfo, url: String) {
        tapNode(initialField)
        val focusedField = awaitNode("focused EditText", timeoutMs = 4_000) {
            it.className == "android.widget.EditText" && it.isFocused
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, url)
        }
        focusedField.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        val populatedViaA11y = runCatching {
            awaitNode("EditText text after ACTION_SET_TEXT", timeoutMs = 2_000) {
                it.className == "android.widget.EditText" && nodeText(it) == url
            }
        }.isSuccess
        if (!populatedViaA11y) {
            runShell("input text $url")
            awaitNode("EditText text after input text", timeoutMs = 4_000) {
                it.className == "android.widget.EditText" && nodeText(it) == url
            }
        }
        dismissSoftImeIfShown()
    }

    private fun isImeShown(): Boolean =
        runShell("dumpsys input_method").contains("mInputShown=true")

    private fun dismissSoftImeIfShown() {
        if (!isImeShown()) return
        runShell("input keyevent 4")
        val deadline = SystemClock.uptimeMillis() + 3_000L
        while (SystemClock.uptimeMillis() < deadline && isImeShown()) {
            SystemClock.sleep(100L)
        }
        SystemClock.sleep(200L)
    }

    private fun awaitStableDialogSubmitAdd(timeoutMs: Long = 6_000L): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var previousBounds: android.graphics.Rect? = null
        var stableSince = 0L
        while (SystemClock.uptimeMillis() < deadline) {
            val current = nodes()
            if (dismissSystemClingsIfPresent(current)) {
                previousBounds = null
                SystemClock.sleep(100L)
                continue
            }
            val cancelNode = current.firstOrNull { nodeText(it) == "取消" }
            val candidate = cancelNode?.let(::findDialogSubmitAdd)
            if (candidate != null) {
                val bounds = android.graphics.Rect()
                candidate.getBoundsInScreen(bounds)
                val now = SystemClock.uptimeMillis()
                if (!bounds.isEmpty && bounds == previousBounds) {
                    if (now - stableSince >= 200L) {
                        return candidate
                    }
                } else {
                    previousBounds = bounds
                    stableSince = now
                }
            } else {
                previousBounds = null
            }
            SystemClock.sleep(50L)
        }
        val visible = nodes().map { nodeText(it) }.filter { it.isNotBlank() }.distinct().take(20)
        error("Timed out after ${timeoutMs}ms waiting for stable dialog submit 添加 button; visible=$visible")
    }

    private fun findDialogSubmitAdd(cancelNode: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var ancestor = cancelNode.parent
        repeat(4) {
            val container = ancestor ?: return@repeat
            val candidate = allDescendants(container).firstOrNull { node ->
                nodeText(node) == "添加" && clickableTarget(node) != null
            }
            if (candidate != null) return clickableTarget(candidate)
            ancestor = container.parent
        }
        return nodes(windowIdFilter = cancelNode.windowId)
            .filter { nodeText(it) == "添加" }
            .mapNotNull(::clickableTarget)
            .lastOrNull()
    }

    private fun awaitClickableLabel(label: String, timeoutMs: Long): AccessibilityNodeInfo =
        awaitNode("clickable label '$label'", timeoutMs = timeoutMs) { node ->
            nodeText(node) == label && clickableTarget(node) != null
        }.let { clickableTarget(it) ?: it }

    private fun awaitNode(
        description: String,
        timeoutMs: Long,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            val current = nodes()
            if (dismissSystemClingsIfPresent(current)) {
                SystemClock.sleep(200L)
                continue
            }
            val match = current.firstOrNull(predicate)
            if (match != null) return match
            SystemClock.sleep(120L)
        }
        val sample = nodes().mapNotNull { nodeText(it).takeIf(String::isNotBlank) }.distinct().take(30)
        error("Timed out waiting for $description; visible texts=$sample")
    }

    private fun nodes(windowIdFilter: Int? = null): List<AccessibilityNodeInfo> {
        val roots = LinkedHashSet<AccessibilityNodeInfo>()
        val seen = Collections.newSetFromMap(IdentityHashMap<AccessibilityNodeInfo, Boolean>())
        val out = ArrayList<AccessibilityNodeInfo>()
        instrumentation.uiAutomation.windows?.forEach { window ->
            if (windowIdFilter == null || window.id == windowIdFilter) {
                window.root?.let(roots::add)
            }
        }
        instrumentation.uiAutomation.rootInActiveWindow?.let { root ->
            if (windowIdFilter == null || root.windowId == windowIdFilter) {
                roots.add(root)
            }
        }
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        roots.forEach {
            if (seen.add(it)) queue.addLast(it)
        }
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            out.add(current)
            for (i in 0 until current.childCount) {
                val child = current.getChild(i) ?: continue
                if (seen.add(child)) queue.addLast(child)
            }
        }
        return out
    }

    private fun allDescendants(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        val seen = Collections.newSetFromMap(IdentityHashMap<AccessibilityNodeInfo, Boolean>())
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        if (seen.add(root)) queue.addLast(root)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            out.add(current)
            for (i in 0 until current.childCount) {
                val child = current.getChild(i) ?: continue
                if (seen.add(child)) queue.addLast(child)
            }
        }
        return out
    }

    private fun clickableTarget(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            val bounds = Rect().also(current::getBoundsInScreen)
            if ((current.isClickable || current.isFocusable) && !bounds.isEmpty) {
                return current
            }
            current = current.parent
        }
        return null
    }

    private fun tapNode(node: AccessibilityNodeInfo) {
        val rect = Rect().also(node::getBoundsInScreen)
        if (!rect.isEmpty) {
            val downTime = SystemClock.uptimeMillis()
            val x = rect.exactCenterX()
            val y = rect.exactCenterY()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            val up = MotionEvent.obtain(downTime, downTime + 40L, MotionEvent.ACTION_UP, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            instrumentation.uiAutomation.injectInputEvent(down, true)
            SystemClock.sleep(40L)
            instrumentation.uiAutomation.injectInputEvent(up, true)
            down.recycle()
            up.recycle()
            SystemClock.sleep(150L)
        } else {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
    }

    private fun awaitMediaSession(timeoutMs: Long, predicate: (String) -> Boolean): String {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var lastSection = ""
        while (SystemClock.uptimeMillis() < deadline) {
            lastSection = extractPrismSessionSection(runShell("dumpsys media_session"))
            if (lastSection.isNotEmpty() && predicate(lastSection)) {
                return lastSection
            }
            SystemClock.sleep(250L)
        }
        return error("Timed out waiting for media_session match; last tv.prism section:\n$lastSection")
    }

    private fun extractPrismSessionSection(dump: String): String {
        val lines = dump.lines()
        val matchingBlocks = ArrayList<String>()
        var i = 0
        while (i < lines.size) {
            if (lines[i].contains("package=$TARGET_PACKAGE")) {
                val start = maxOf(0, i - 3)
                val end = minOf(lines.size, i + 28)
                matchingBlocks.add(lines.subList(start, end).joinToString("\n"))
                i = end
            } else {
                i++
            }
        }
        if (matchingBlocks.isNotEmpty()) return matchingBlocks.joinToString("\n---\n")
        i = 0
        while (i < lines.size) {
            if (lines[i].contains(TARGET_PACKAGE)) {
                val start = maxOf(0, i - 3)
                val end = minOf(lines.size, i + 28)
                matchingBlocks.add(lines.subList(start, end).joinToString("\n"))
                i = end
            } else {
                i++
            }
        }
        return matchingBlocks.joinToString("\n---\n")
    }

    private fun isPlayingState(section: String): Boolean =
        Regex("""state=(?:PLAYING(?:\(3\))?|3(?:\(PLAYING\))?)\b""").containsMatchIn(section)

    private fun hasSkipNextAction(section: String): Boolean {
        val match = Regex("""actions=(0x[0-9a-fA-F]+|\d+)""").find(section) ?: return false
        val raw = match.groupValues[1]
        val mask = if (raw.startsWith("0x", ignoreCase = true)) {
            raw.substring(2).toLongOrNull(16) ?: 0L
        } else {
            raw.toLongOrNull() ?: 0L
        }
        return (mask and ACTION_SKIP_TO_NEXT) != 0L
    }

    private fun nodeText(node: AccessibilityNodeInfo): String =
        (node.text ?: node.contentDescription)?.toString().orEmpty()

    private fun runShell(command: String): String {
        val pfd: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
            val buffer = ByteArrayOutputStream()
            input.copyTo(buffer)
            buffer.toString(Charsets.UTF_8.name())
        }
    }

    private fun smokePluginJs(port: Int): String = """
        module.exports = {
          platform: '混淆验证音源',
          version: '1.0.0',
          supportedQualities: ['standard'],
          getTopLists() {
            return [{
              title: '热榜',
              data: [{ id: 'chart-1', title: '混淆测试榜' }]
            }];
          },
          getTopListDetail() {
            return {
              isEnd: true,
              musicList: [
                { id: 't1', title: '混淆验证第一首', artist: '验证歌手' },
                { id: 't2', title: '混淆验证第二首', artist: '验证歌手' }
              ]
            };
          },
          getMediaSource(item) {
            return {
              url: 'http://127.0.0.1:$port/audio/' + item.id + '.wav',
              quality: 'standard',
              maxAge: 0
            };
          }
        };
    """.trimIndent()

    private fun silenceWav(seconds: Int): ByteArray {
        val sampleRate = 22050
        val dataSize = sampleRate * 2 * seconds
        val buf = ByteArray(44 + dataSize)
        fun putAscii(offset: Int, s: String) = s.toByteArray(Charsets.US_ASCII).copyInto(buf, offset)
        fun putInt(offset: Int, v: Int) {
            buf[offset] = (v and 0xff).toByte()
            buf[offset + 1] = ((v ushr 8) and 0xff).toByte()
            buf[offset + 2] = ((v ushr 16) and 0xff).toByte()
            buf[offset + 3] = ((v ushr 24) and 0xff).toByte()
        }
        fun putShort(offset: Int, v: Int) {
            buf[offset] = (v and 0xff).toByte()
            buf[offset + 1] = ((v ushr 8) and 0xff).toByte()
        }
        putAscii(0, "RIFF")
        putInt(4, 36 + dataSize)
        putAscii(8, "WAVE")
        putAscii(12, "fmt ")
        putInt(16, 16)
        putShort(20, 1)
        putShort(22, 1)
        putInt(24, sampleRate)
        putInt(28, sampleRate * 2)
        putShort(32, 2)
        putShort(34, 16)
        putAscii(36, "data")
        putInt(40, dataSize)
        return buf
    }

    companion object {
        private const val TARGET_PACKAGE = "music.aura.tv"
        private const val ACTION_SKIP_TO_NEXT = 0x20L
    }
}
