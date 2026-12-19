package tv.prism.ui.widgets

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import tv.prism.library.Song
import tv.prism.ui.LocalDeviceProfile
import tv.prism.ui.requestKeyboardModeIfRemote

internal enum class PrismMenuSection(val title: String) {
    COMMON("常用"), RELATED("相关"), MANAGEMENT("管理"),
}

internal data class PrismMenuAction(
    val label: String, val icon: String, val active: Boolean = false,
    val description: String = "", val navigates: Boolean = false,
    val destructive: Boolean = false, val enabled: Boolean = true,
    val keepOpen: Boolean = false,
    val section: PrismMenuSection = if (destructive) PrismMenuSection.MANAGEMENT else PrismMenuSection.COMMON,
    val run: () -> Unit,
)

@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun PrismActionMenu(
    title: String, subtitle: String = "", song: Song? = null,
    actions: List<PrismMenuAction>, onDismiss: () -> Unit, notice: String = "",
    replacement: (@Composable () -> Unit)? = null,
    onBackFromReplacement: (() -> Unit)? = null,
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val reveal = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val closeFocus = remember { FocusRequester() }
    val rowFocus = remember(actions.size) { List(actions.size) { FocusRequester() } }
    val enabledRows = actions.indices.filter { actions[it].enabled }
    val first = enabledRows.firstOrNull { !actions[it].destructive }
    val showSections = actions.map { it.section }.distinct().size > 1
    var focusedRow by remember { mutableIntStateOf(-1) }
    var previousCount by remember { mutableIntStateOf(actions.size) }
    val scroll = rememberScrollState()
    var visibleNotice by remember { mutableStateOf("") }
    LaunchedEffect(notice) {
        visibleNotice = notice
        if (notice.isNotBlank()) { delay(2200); visibleNotice = "" }
    }
    var hadReplacement by remember { mutableStateOf(false) }
    val dismiss: ((() -> Unit)?) -> Unit = { action ->
        if (!closing) {
            closing = true
            scope.launch {
                reveal.animateTo(0f, tween(if (motion) 140 else 0))
                if (action == null) onDismiss() else action()
            }
        }
    }
    fun back() {
        if (replacement != null && onBackFromReplacement != null) onBackFromReplacement()
        else dismiss(null)
    }
    // Wrap local function in a lambda so FunctionReference.equals does not drop updated captures.
    val currentBack by rememberUpdatedState<() -> Unit> { back() }
    PrismDialog(onDismissRequest = { currentBack() }, applyEdgeInsets = false) {
        ApplyPrismDialogWindow()
        val tier = LocalAuraVisualTier.current
        val deviceProfile = LocalDeviceProfile.current
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        val inputMode = LocalInputModeManager.current
        LaunchedEffect(replacement != null) {
            if (replacement != null) hadReplacement = true
            else if (hadReplacement) {
                hadReplacement = false
                if (deviceProfile.touchFirst && inputMode.inputMode == InputMode.Touch) return@LaunchedEffect
                val target = focusedRow.takeIf { it in enabledRows }?.let { rowFocus[it] } ?: closeFocus
                withFrameNanos { }
                if (!target.requestAfterScroll { }) closeFocus.requestAfterScroll { }
            }
        }
        LaunchedEffect(enabledRows, rowFocus) {
            val changed = previousCount != actions.size
            previousCount = actions.size
            if (replacement == null && !closing && focusedRow >= 0 && (changed || focusedRow !in enabledRows)) {
                repeat(2) { withFrameNanos { } }
                if (!closing && !(deviceProfile.touchFirst && inputMode.inputMode == InputMode.Touch)) {
                    (first?.let { rowFocus.getOrNull(it) } ?: closeFocus).requestFocus()
                }
            }
        }
        LaunchedEffect(windowFocused) {
            if (windowFocused && !closing && replacement == null) {
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                withFrameNanos { }
                if (deviceProfile.touchFirst && inputMode.inputMode == InputMode.Touch) return@LaunchedEffect
                if (focusedRow in enabledRows) rowFocus[focusedRow].requestAfterScroll { }
                else runCatching { (first?.let { rowFocus[it] } ?: closeFocus).requestFocus() }
            }
        }
        LaunchedEffect(Unit) {
            repeat(2) { withFrameNanos {} }
            if (closing) return@LaunchedEffect
            if (!(deviceProfile.touchFirst && inputMode.inputMode == InputMode.Touch) && focusedRow !in enabledRows) {
                runCatching { (first?.let { rowFocus[it] } ?: closeFocus).requestFocus() }
            }
            reveal.animateTo(1f, tween(if (motion) 190 else 0, easing = FastOutSlowInEasing))
        }
        Box(Modifier.fillMaxSize().onPreviewKeyEvent {
            if (it.key == Key.Menu) {
                if (it.type == KeyEventType.KeyUp) back()
                true
            } else false
        }) {
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { currentBack() } })
            BoxWithConstraints(
                Modifier.fillMaxSize().prismSafeDrawingPadding(includeIme = replacement != null),
                contentAlignment = Alignment.Center,
            ) {
                if (replacement != null) {
                    replacement()
                } else {
                    val shape = RoundedCornerShape(20.dp)
                    val cardMaxHeight = (maxHeight - 48.dp).coerceAtLeast(minOf(120.dp, (maxHeight - 16.dp).coerceAtLeast(0.dp)))
                    Column(Modifier.padding(24.dp).widthIn(max = 560.dp).fillMaxWidth().heightIn(max = cardMaxHeight).graphicsLayer {
                    val p = reveal.value
                    alpha = p
                    val s = .97f + .03f * p
                    scaleX = s
                    scaleY = s
                    translationY = (1f - p) * 28.dp.toPx()
                }.prismOpticalSurface(shape, c, tier, isDialog = true)
                    .pointerInput(Unit) { detectTapGestures {} }
                    .padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (song != null) CoverArt(song, Modifier.size(38.dp), radius = 6.dp, sampleSize = 128)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(title, color = c.foreground, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (subtitle.isNotBlank()) Text(subtitle, color = c.muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Box(Modifier.size(38.dp).focusRequester(closeFocus).focusProperties {
                            up = FocusRequester.Cancel; down = enabledRows.firstOrNull()?.let { rowFocus[it] } ?: FocusRequester.Cancel
                            left = FocusRequester.Cancel; right = FocusRequester.Cancel
                        }.onFocusChanged { if (it.isFocused) focusedRow = -1 }
                            .auraFocus(RoundedCornerShape(50), 1f).semantics { contentDescription = "关闭菜单" }
                            .tvClickable({ dismiss(null) }, { dismiss(null) }), contentAlignment = Alignment.Center) {
                            Glyph("close", Modifier.size(20.dp), c.muted)
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = .45f)))
                    val edgeFade = c.panel.copy(alpha = if (tier == AuraVisualTier.Rich) .92f else 1f)
                    val revealSpec = rememberEdgeBringIntoViewSpec(
                        topMargin = if (showSections) 36.dp else 12.dp,
                        bottomMargin = 12.dp,
                    )
                    Box(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                        @OptIn(ExperimentalFoundationApi::class)
                        CompositionLocalProvider(
                            LocalBringIntoViewSpec provides revealSpec,
                            LocalFocusRevealInScroll provides true,
                        ) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .verticalScroll(scroll)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                actions.forEachIndexed { index, action ->
                                    val at = enabledRows.indexOf(index)
                                    if (showSections && (index == 0 || action.section != actions[index - 1].section)) {
                                        if (index > 0) Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(c.line.copy(alpha = .5f)))
                                        Text(action.section.title, color = c.muted, fontSize = 11.sp,
                                            modifier = Modifier.padding(start = 12.dp, top = 1.dp, bottom = 1.dp))
                                    }
                                    ActionMenuRow(
                                        action,
                                        {
                                            focusedRow = index
                                            if (action.keepOpen) action.run() else dismiss(action.run)
                                        },
                                        Modifier.focusRequester(rowFocus[index])
                                            .onFocusChanged { if (it.isFocused) focusedRow = index }
                                            .focusProperties {
                                                canFocus = action.enabled
                                                up = enabledRows.getOrNull(at - 1)?.let { rowFocus[it] } ?: closeFocus
                                                down = enabledRows.getOrNull(at + 1)?.let { rowFocus[it] } ?: FocusRequester.Cancel
                                                left = FocusRequester.Cancel
                                                right = FocusRequester.Cancel
                                            },
                                    )
                                }
                            }
                        }
                        if (scroll.canScrollBackward) {
                            Box(
                                Modifier.align(Alignment.TopCenter).fillMaxWidth().height(12.dp)
                                    .background(Brush.verticalGradient(listOf(edgeFade, Color.Transparent))),
                            )
                        }
                        if (scroll.canScrollForward) {
                            Box(
                                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(12.dp)
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, edgeFade))),
                            )
                        }
                    }
                        Text(visibleNotice.ifBlank { "↑ ↓ 选择 · 确定执行 · 返回关闭" },
                            color = if (visibleNotice.isBlank()) c.muted else c.foreground, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().heightIn(min = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionMenuRow(action: PrismMenuAction, onClick: () -> Unit, modifier: Modifier) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val tier = LocalAuraVisualTier.current
    val press = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    val ink = if (action.destructive) c.danger else c.foreground
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).keepFocusVisible()
        .onFocusChanged { focused = it.isFocused }
        .then(if (action.enabled) Modifier.prismRowVisual(
            focused = focused,
            destructive = action.destructive,
            cornerRadius = 12.dp,
        ).tvClickable({
            if (motion) scope.launch { press.snapTo(.975f); press.animateTo(1f, tween(150)) }
            onClick()
        }) else Modifier)
        .graphicsLayer { alpha = if (action.enabled) 1f else .42f; scaleX = press.value; scaleY = press.value }
        .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(32.dp).background((if (action.destructive) ink else c.accent).copy(alpha = .10f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Glyph(action.icon, Modifier.size(20.dp), if (action.destructive) ink else c.accent)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(action.label, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (action.description.isNotBlank()) Text(action.description, color = c.muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (action.navigates) Glyph("chevR", Modifier.size(12.dp), c.muted)
        else if (action.active) Glyph("check", Modifier.size(15.dp), c.accent)
    }
}
