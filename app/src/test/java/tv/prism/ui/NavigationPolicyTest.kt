package tv.prism.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationPolicyTest {

    private val allPages = listOf(
        "fnmusic",
        "fncatalog",
        "fnsearch",
        "fnmine",
        "fnsettings",
        "home",
        "search",
        "library",
        "discover",
        "plugins",
    )

    @Test
    fun backFromListAlwaysFocusesActiveTab() {
        for (page in allPages) {
            assertEquals(
                "Expected FOCUS_ACTIVE_TAB for page=$page",
                RootBackAction.FOCUS_ACTIVE_TAB,
                resolveRootBackAction(
                    page = page,
                    navOnActiveTab = false,
                    nowMs = 10_000L,
                    exitArmedAtMs = 9_500L,
                ),
            )
        }
    }

    @Test
    fun backFromTopNavNavigatesUpOrExits() {
        assertEquals(
            RootBackAction.RETURN_TO_SETTINGS,
            resolveRootBackAction("fnsettings", navOnActiveTab = true, nowMs = 5_000L, exitArmedAtMs = 0L),
        )
        for (page in listOf("fncatalog", "fnmine", "fnsearch", "plugins", "home", "library", "discover", "search")) {
            assertEquals(
                "Expected RETURN_TO_HOME for page=$page",
                RootBackAction.RETURN_TO_HOME,
                resolveRootBackAction(page, navOnActiveTab = true, nowMs = 5_000L, exitArmedAtMs = 0L),
            )
        }
        assertEquals(
            RootBackAction.ARM_EXIT,
            resolveRootBackAction("fnmusic", navOnActiveTab = true, nowMs = 5_000L, exitArmedAtMs = 0L),
        )
        assertEquals(
            RootBackAction.ARM_EXIT,
            resolveRootBackAction("fnmusic", navOnActiveTab = true, nowMs = 5_000L, exitArmedAtMs = 2_999L),
        )
        assertEquals(
            RootBackAction.EXIT,
            resolveRootBackAction("fnmusic", navOnActiveTab = true, nowMs = 5_000L, exitArmedAtMs = 3_000L),
        )
        assertEquals(
            RootBackAction.EXIT,
            resolveRootBackAction("fnmusic", navOnActiveTab = true, nowMs = 5_000L, exitArmedAtMs = 4_200L),
        )
    }

    @Test
    fun miniPlayerHintsMatchFocusAndQueueState() {
        assertEquals(
            "确定 打开播放页  ·  长按 播放/暂停  ·  ↑ 回列表  ·  ↓/返回 顶部菜单",
            miniPlayerShortcutHint(focused = true, hasSong = true),
        )
        assertEquals(
            "确定 去搜索  ·  ↑ 回列表  ·  ↓/返回 顶部菜单",
            miniPlayerShortcutHint(focused = true, hasSong = false),
        )
        assertEquals(
            "列表按 ← 或顶部按 ↑ 随时进播放栏",
            miniPlayerShortcutHint(focused = false, hasSong = true),
        )
        assertEquals(
            "顶部菜单按 ↑ 随时切到底部播放栏",
            miniPlayerShortcutHint(focused = false, hasSong = false),
        )
    }
}
