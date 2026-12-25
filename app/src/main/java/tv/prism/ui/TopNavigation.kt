package tv.prism.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.prism.ui.widgets.AuraVisualTier
import tv.prism.ui.widgets.FocusAnchor
import tv.prism.ui.widgets.LocalAuraMotion
import tv.prism.ui.widgets.LocalAuraVisualTier
import tv.prism.ui.widgets.LocalPrismColors
import tv.prism.ui.widgets.AuraBrand
import tv.prism.ui.widgets.PrismNav
import tv.prism.ui.widgets.AuraRemotePill
import tv.prism.ui.widgets.AuraClock

@Composable
internal fun TopNavigation(
    page: String,
    navTabs: List<Pair<String, FocusRequester>>,
    pageEntryFocus: FocusAnchor?,
    onPreviewPage: (String) -> Unit,
    onEnterPage: (String) -> Unit,
    onNavFocusChanged: (Boolean) -> Unit,
    onOpenPhone: (FocusRequester) -> Unit,
    restoreHomeOnDown: Boolean,
    miniFocus: FocusRequester,
    onReenterBody: () -> Unit = {},
    onRemoteFocusChanged: (Boolean) -> Unit = {},
    partyMode: Boolean = false,
) {
    val c = LocalPrismColors.current
    val tier = LocalAuraVisualTier.current
    val motion = LocalAuraMotion.current
    val pageScope = rememberCoroutineScope()
    val remotePillFocus = remember { FocusRequester() }
    var navBarFocused by remember { mutableStateOf(false) }
    var focusedTab by remember { mutableStateOf<String?>(null) }
    var remotePillFocused by remember { mutableStateOf(false) }
    var pendingTab by remember { mutableStateOf<String?>(null) }
    var tabPreview by remember { mutableStateOf<Job?>(null) }
    val tabMetrics = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    val activeTab = focusedTab ?: page
    val activeMetric = tabMetrics[activeTab]
    var indicatorPlaced by remember { mutableStateOf(false) }
    val barLeft = remember { Animatable(0f) }
    val barWidth = remember { Animatable(0f) }
    LaunchedEffect(activeTab, activeMetric, tier, motion) {
        val (tx, tw) = activeMetric ?: return@LaunchedEffect
        val targetW = tw * .54f
        val targetLeft = tx + (tw - targetW) / 2f
        if (!indicatorPlaced || !motion) {
            barLeft.snapTo(targetLeft)
            barWidth.snapTo(targetW)
            indicatorPlaced = true
        } else {
            val glide = spring<Float>(dampingRatio = 0.86f, stiffness = 520f)
            coroutineScope {
                launch { barLeft.animateTo(targetLeft, glide) }
                launch { barWidth.animateTo(targetW, glide) }
            }
        }
    }
    fun clearTabPreview() {
        tabPreview?.cancel()
        tabPreview = null
        pendingTab = null
    }
    fun commitPage(page: String) {
        clearTabPreview()
        onEnterPage(page)
    }
    fun navModifier(index: Int): Modifier {
        val (tab, requester) = navTabs[index]
        return Modifier.focusRequester(requester)
            .onPlaced { coords -> tabMetrics[tab] = coords.positionInParent().x to coords.size.width.toFloat() }
            .onFocusChanged {
                if (it.isFocused) focusedTab = tab
                else if (focusedTab == tab) focusedTab = null
            }
            .focusProperties {
                up = miniFocus
                pageEntryFocus?.takeIf { it.attached }?.let { down = it.requester }
            }
    }

    val tabScrollState = rememberScrollState()
    val tabLabels = remember {
        mapOf(
            "fnmusic" to "首页",
            "fncatalog" to "曲库",
            "fnsearch" to "搜索",
            "fnmine" to "我的",
            "fnsettings" to "设置",
            "home" to "扩展",
            "search" to "搜索",
            "library" to "我的",
            "discover" to "发现",
            "plugins" to "设置",
        )
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 760.dp
        val showBrand = maxWidth >= 580.dp
        val showClock = maxWidth >= 620.dp
        val compactRemote = maxWidth < 520.dp
        Row(Modifier.fillMaxWidth().onFocusChanged { state ->
                navBarFocused = state.hasFocus
                if (!state.hasFocus) {
                    remotePillFocused = false
                    onRemoteFocusChanged(false)
                }
                onNavFocusChanged(state.hasFocus)
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (event.key == Key.DirectionUp) {
                    clearTabPreview()
                    runCatching { miniFocus.requestFocus() }
                    return@onPreviewKeyEvent true
                }
                if (event.key == Key.DirectionDown) {
                    if (!remotePillFocused) {
                        pendingTab?.let { commitPage(it); return@onPreviewKeyEvent true }
                        if (focusedTab == "home" && restoreHomeOnDown) {
                            commitPage("home")
                            return@onPreviewKeyEvent true
                        }
                        if (focusedTab == page) {
                            onReenterBody()
                            return@onPreviewKeyEvent true
                        }
                    } else if (pageEntryFocus?.attached != true) {
                        onReenterBody()
                        return@onPreviewKeyEvent true
                    }
                }
                val step = when (event.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> return@onPreviewKeyEvent false }
                /* The remote pill is the bar's right end but an action, not a page:
                   Left returns to the current tab without previewing; Right is a wall. */
                if (remotePillFocused) {
                    if (step < 0) navTabs.firstOrNull { it.first == page }?.second?.requestFocus()
                    return@onPreviewKeyEvent true
                }
                val index = navTabs.indexOfFirst { it.first == (focusedTab ?: page) }
                val next = navTabs.getOrNull(index + step)
                if (next == null) {
                    if (step > 0 && index == navTabs.lastIndex) {
                        pendingTab?.let(onPreviewPage)
                        clearTabPreview()
                        remotePillFocus.requestFocus()
                    }
                    return@onPreviewKeyEvent index >= 0
                }
                clearTabPreview()
                if (next.second.requestFocus()) {
                    pendingTab = next.first
                    tabPreview = pageScope.launch {
                        delay(150)
                        if (navBarFocused && focusedTab == next.first) onPreviewPage(next.first)
                        pendingTab = null
                    }
                }
                true
            }.focusGroup(), verticalAlignment = Alignment.CenterVertically) {
            if (showBrand) {
                AuraBrand(compact = compact)
                Spacer(Modifier.width(if (compact) 14.dp else 38.dp))
            }
            Box(
                modifier = if (compact) Modifier.weight(1f).horizontalScroll(tabScrollState) else Modifier,
                contentAlignment = Alignment.CenterStart,
            ) {
                Canvas(Modifier.matchParentSize()) {
                    if (!indicatorPlaced || barWidth.value <= 0f) return@Canvas
                    val barH = 2.dp.toPx()
                    val top = (size.height - 9.dp.toPx() - barH).coerceAtLeast(0f)
                    val left = barLeft.value
                    val w = barWidth.value
                    val glowH = 4.dp.toPx()
                    val glowPad = 2.dp.toPx()
                    drawRoundRect(
                        color = c.accent.copy(alpha = if (c.isLight) .18f else .24f),
                        topLeft = Offset(left - glowPad, top - (glowH - barH) / 2f),
                        size = Size(w + glowPad * 2f, glowH),
                        cornerRadius = CornerRadius(glowH / 2f),
                    )
                    drawRoundRect(
                        color = c.accent,
                        topLeft = Offset(left, top),
                        size = Size(w, barH),
                        cornerRadius = CornerRadius(barH / 2f),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    navTabs.forEachIndexed { index, (tab, _) ->
                        if (tab == "plugins" && index > 0) {
                            Spacer(Modifier.width(9.dp))
                            Box(Modifier.width(1.dp).height(13.dp).background(c.foreground.copy(alpha = .12f)))
                            Spacer(Modifier.width(9.dp))
                        }
                        PrismNav(
                            label = tabLabels[tab] ?: tab,
                            selected = page == tab,
                            onClick = { commitPage(tab) },
                            modifier = navModifier(index),
                            focused = focusedTab == tab,
                            previewed = activeTab == tab,
                            showIndicator = false,
                        )
                    }
                }
            }
            Spacer(if (compact) Modifier.width(8.dp) else Modifier.weight(1f))
            AuraRemotePill(
                Modifier.focusRequester(remotePillFocus)
                    .onFocusChanged {
                        remotePillFocused = it.isFocused
                        onRemoteFocusChanged(it.isFocused)
                    }
                    .focusProperties {
                        up = miniFocus
                        pageEntryFocus?.takeIf { it.attached }?.let { down = it.requester }
                    },
                partyMode = partyMode,
                compact = compactRemote,
                onClick = { onOpenPhone(remotePillFocus) },
            )
            if (showClock) {
                Spacer(Modifier.width(12.dp))
                Box(Modifier.width(0.5.dp).height(9.dp).background(c.foreground.copy(alpha = .12f)))
                Spacer(Modifier.width(12.dp))
                AuraClock()
            }
        }
    }
}
