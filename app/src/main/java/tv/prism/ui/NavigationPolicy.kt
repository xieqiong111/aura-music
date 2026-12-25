package tv.prism.ui

internal enum class RootBackAction {
    FOCUS_ACTIVE_TAB,
    RETURN_TO_SETTINGS,
    RETURN_TO_HOME,
    ARM_EXIT,
    EXIT,
}

internal fun resolveRootBackAction(
    page: String,
    navOnActiveTab: Boolean,
    nowMs: Long,
    exitArmedAtMs: Long,
    exitWindowMs: Long = 2_000L,
): RootBackAction = when {
    !navOnActiveTab -> RootBackAction.FOCUS_ACTIVE_TAB
    page == "fnsettings" -> RootBackAction.RETURN_TO_SETTINGS
    page != "fnmusic" -> RootBackAction.RETURN_TO_HOME
    exitArmedAtMs <= 0L || nowMs - exitArmedAtMs > exitWindowMs -> RootBackAction.ARM_EXIT
    else -> RootBackAction.EXIT
}

internal fun miniPlayerShortcutHint(focused: Boolean, hasSong: Boolean): String = when {
    focused && hasSong -> "确定 打开播放页  ·  长按 播放/暂停  ·  ↑ 回列表  ·  ↓/返回 顶部菜单"
    focused && !hasSong -> "确定 去搜索  ·  ↑ 回列表  ·  ↓/返回 顶部菜单"
    !focused && hasSong -> "列表按 ← 或顶部按 ↑ 随时进播放栏"
    else -> "顶部菜单按 ↑ 随时切到底部播放栏"
}
