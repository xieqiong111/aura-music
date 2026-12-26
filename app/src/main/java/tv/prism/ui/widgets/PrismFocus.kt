package tv.prism.ui.widgets

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.FocusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.BeyondBoundsLayout
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.findNearestBeyondBoundsLayoutAncestor
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.round
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.withFrameNanos
import tv.prism.ui.LocalDeviceProfile
import tv.prism.ui.requestKeyboardModeIfRemote

/* Long titles scroll only on the focused tile: a shelf of moving text is noise, and the
   focused item is the one being read. Motion-off users get the ellipsized static version. */
@Composable
fun Modifier.focusedMarquee(active: Boolean): Modifier =
    if (active && LocalAuraMotion.current && !LocalMarqueeSuspended.current) basicMarquee(iterations = 3, initialDelayMillis = 1200, repeatDelayMillis = 1200)
    else this

/* A FocusRequester that knows whether anything is bound to it. Compose throws when a
   directional move is routed to a requester whose node has left composition, and every
   focusProperties target here points across pages, so the target has to be checked first. */
class FocusAnchor {
    val requester = FocusRequester()
    private var holders by mutableIntStateOf(0)
    val attached: Boolean get() = holders > 0
    internal fun hold() { holders += 1 }
    internal fun release() { holders -= 1 }
}

fun Modifier.focusAnchor(anchor: FocusAnchor): Modifier =
    then(FocusAnchorElement(anchor)).focusRequester(anchor.requester)

private data class FocusAnchorElement(val anchor: FocusAnchor) : ModifierNodeElement<FocusAnchorNode>() {
    override fun create() = FocusAnchorNode(anchor)
    override fun update(node: FocusAnchorNode) = node.update(anchor)
    override fun InspectorInfo.inspectableProperties() { name = "focusAnchor" }
}

private class FocusAnchorNode(private var anchor: FocusAnchor) : Modifier.Node() {
    override fun onAttach() = anchor.hold()
    override fun onDetach() = anchor.release()

    fun update(next: FocusAnchor) {
        if (anchor === next) return
        if (isAttached) anchor.release()
        anchor = next
        if (isAttached) anchor.hold()
    }
}

fun FocusAnchor?.requestIfAttached(): Boolean {
    val anchor = this ?: return false
    if (!anchor.attached) return false
    return runCatching { anchor.requester.requestFocus() }.getOrDefault(false)
}

/** Restore only after the dialog has released its window; the opener owns the return target. */
@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun RestoreFocusAfterDialog(
    open: Boolean,
    origin: FocusRequester?,
    fallback: FocusRequester?,
    enabled: Boolean = true,
) {
    val profile = LocalDeviceProfile.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val inputMode = LocalInputModeManager.current
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open, windowFocused, enabled) {
        if (open) {
            wasOpen = true
        } else if (wasOpen) {
            if (!enabled) {
                wasOpen = false
            } else if (windowFocused) {
                inputMode.requestKeyboardModeIfRemote(profile)
                if (profile.touchFirst && inputMode.inputMode == InputMode.Touch) {
                    wasOpen = false
                    return@LaunchedEffect
                }
                var restored = false
                if (origin != null) {
                    for (attempt in 0 until 4) {
                        withFrameNanos { }
                        inputMode.requestKeyboardModeIfRemote(profile)
                        if (profile.touchFirst && inputMode.inputMode == InputMode.Touch) {
                            wasOpen = false
                            return@LaunchedEffect
                        }
                        if (runCatching { origin.requestFocus() }.getOrDefault(false)) {
                            restored = true
                            break
                        }
                    }
                }
                if (!restored && fallback != null) {
                    for (attempt in 0 until 4) {
                        withFrameNanos { }
                        inputMode.requestKeyboardModeIfRemote(profile)
                        if (profile.touchFirst && inputMode.inputMode == InputMode.Touch) {
                            wasOpen = false
                            return@LaunchedEffect
                        }
                        if (runCatching { fallback.requestFocus() }.getOrDefault(false)) {
                            break
                        }
                    }
                }
                wasOpen = false
            }
        }
    }
}

/** Reveal the card plus the focus border. */
internal fun Modifier.keepFocusVisible(): Modifier = then(FocusRevealElement(includeDescendants = false))

/** Keep a form label and its focused control visible together. */
internal fun Modifier.revealRow(): Modifier = then(FocusRevealElement(includeDescendants = true))

private data class FocusRevealElement(val includeDescendants: Boolean) : ModifierNodeElement<FocusRevealNode>() {
    override fun create() = FocusRevealNode(includeDescendants)
    override fun update(node: FocusRevealNode) { node.includeDescendants = includeDescendants }
    override fun InspectorInfo.inspectableProperties() { name = "focusReveal" }
}

/** True inside a vertical scroller whose BringIntoViewSpec already pads focused items. */
internal val LocalFocusRevealInScroll = compositionLocalOf { false }

private class FocusRevealNode(var includeDescendants: Boolean) : Modifier.Node(),
    FocusEventModifierNode, LayoutAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var itemSize = IntSize.Zero
    private var focused = false
    private var scrollJob: Job? = null

    override fun onRemeasured(size: IntSize) { itemSize = size }

    override fun onFocusEvent(focusState: FocusState) {
        val active = if (includeDescendants) focusState.hasFocus else focusState.isFocused
        if (focused == active) return
        focused = active
        scrollJob?.cancel()
        scrollJob = if (active) {
            val specPadsMargin = !includeDescendants && currentValueOf(LocalFocusRevealInScroll)
            coroutineScope.launch {
                withFrameNanos { }
                bringIntoView {
                    val margin = if (specPadsMargin) 0f else with(requireDensity()) { (if (includeDescendants) 8.dp else 12.dp).toPx() }
                    Rect(-margin, -margin, itemSize.width + margin, itemSize.height + margin)
                }
            }
        } else null
    }

    override fun onDetach() {
        focused = false
        scrollJob = null
    }
}

private class BeyondBoundsCaptureHolder {
    private val attached = LinkedHashSet<BeyondBoundsCaptureNode>()
    fun attach(node: BeyondBoundsCaptureNode) {
        attached.add(node)
    }
    fun detach(node: BeyondBoundsCaptureNode) {
        attached.remove(node)
    }
    fun resolve(): BeyondBoundsLayout? =
        attached.firstOrNull { it.isAttached }?.findNearestBeyondBoundsLayoutAncestor()
}

private data class BeyondBoundsCaptureElement(
    val holder: BeyondBoundsCaptureHolder,
) : ModifierNodeElement<BeyondBoundsCaptureNode>() {
    override fun create() = BeyondBoundsCaptureNode(holder)
    override fun update(node: BeyondBoundsCaptureNode) = node.update(holder)
    override fun InspectorInfo.inspectableProperties() { name = "beyondBoundsCapture" }
}

private class BeyondBoundsCaptureNode(
    private var holder: BeyondBoundsCaptureHolder,
) : Modifier.Node() {
    override fun onAttach() = holder.attach(this)
    override fun onDetach() = holder.detach(this)

    fun update(next: BeyondBoundsCaptureHolder) {
        if (holder === next) return
        if (isAttached) holder.detach(this)
        holder = next
        if (isAttached) holder.attach(this)
    }
}

/** Mount without moving the viewport. Apply the modifier outside any nested horizontal list. */
@Composable
internal fun rememberVerticalFocusSearch(): Pair<Modifier, (Key, () -> FocusRequester?) -> Boolean> {
    val holder = remember { BeyondBoundsCaptureHolder() }
    val modifier = remember(holder) { BeyondBoundsCaptureElement(holder) }
    val request: (Key, () -> FocusRequester?) -> Boolean = remember(holder) {
        { direction, target ->
            fun focus() = target()?.let { runCatching { it.requestFocus() }.getOrDefault(false) } ?: false
            val searchDirection = when (direction) {
                Key.DirectionUp -> BeyondBoundsLayout.LayoutDirection.Above
                Key.DirectionDown -> BeyondBoundsLayout.LayoutDirection.Below
                else -> null
            }
            when {
                searchDirection == null -> false
                focus() -> true
                else -> holder.resolve()?.layout(searchDirection) {
                    when {
                        focus() -> true
                        !hasMoreContent -> false
                        else -> null
                    }
                } == true
            }
        }
    }
    return modifier to request
}

/** Edge-align focused controls in one pass with breathing margin so focus rings stay clear without double-scroll bounce. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun rememberEdgeBringIntoViewSpec(
    edgeMargin: Dp = 12.dp,
    topMargin: Dp = edgeMargin,
    bottomMargin: Dp = edgeMargin,
): BringIntoViewSpec {
    val density = LocalDensity.current
    val topMarginPx = with(density) { topMargin.toPx() }
    val bottomMarginPx = with(density) { bottomMargin.toPx() }
    return remember(topMarginPx, bottomMarginPx) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                if (containerSize <= 0f) return 0f
                val slack = (containerSize - size).coerceAtLeast(0f)
                val totalRequested = (topMarginPx + bottomMarginPx).coerceAtLeast(0f)
                val scale = if (totalRequested > slack && totalRequested > 0f) slack / totalRequested else 1f
                val top = (topMarginPx * scale).coerceAtLeast(0f)
                val bottom = (bottomMarginPx * scale).coerceAtLeast(0f)
                val leading = offset - top
                val trailing = offset + size + bottom
                val delta = when {
                    leading < 0f && trailing > containerSize -> 0f
                    leading < 0f -> leading
                    trailing > containerSize -> trailing - containerSize
                    else -> 0f
                }
                val clamped = if (size > containerSize && offset > 0f && delta > offset) offset else delta
                return round(clamped)
            }
        }
    }
}

/** A card row has one vertical reveal when entered. Child requests belong to its own axis. */
@OptIn(ExperimentalFoundationApi::class)
internal class FocusRowRevealSpec(
    private val delegate: BringIntoViewSpec,
    private val isRowFocused: () -> Boolean,
) : BringIntoViewSpec by delegate {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (isRowFocused()) 0f else delegate.calculateScrollDistance(offset, size, containerSize)
}

internal suspend fun LazyListState.revealFocusRow(index: Int, motion: Boolean) {
    val layout = layoutInfo
    val shelf = layout.visibleItemsInfo.firstOrNull { it.index == index }
    if (shelf == null) {
        if (motion) animateScrollToItem(index) else scrollToItem(index)
        return
    }
    // viewportStartOffset is -beforeContentPadding (the top clip edge) while offset 0 sits
    // right below beforeContentPadding. Reserve clearance inside both clip boundaries so card
    // focus scale, lift, and outer glow never touch the LazyColumn clip edge.
    val fallbackInset = ((layout.viewportEndOffset - layout.viewportStartOffset) * .03f).toInt().coerceIn(20, 32)
    val topInset = if (layout.beforeContentPadding > 0) layout.beforeContentPadding else fallbackInset
    val bottomInset = if (layout.afterContentPadding > 0) {
        layout.afterContentPadding.coerceAtMost(maxOf(layout.beforeContentPadding, fallbackInset))
    } else fallbackInset
    val safeStart = if (index == 0) 0 else layout.viewportStartOffset + topInset
    val safeEnd = layout.viewportEndOffset - bottomInset
    val distance = when {
        shelf.offset < safeStart -> shelf.offset - safeStart
        shelf.offset + shelf.size > safeEnd ->
            (shelf.offset + shelf.size - safeEnd)
                .coerceAtMost((shelf.offset - safeStart).coerceAtLeast(0))
        else -> 0
    }
    if (distance != 0) {
        if (motion) animateScrollBy(distance.toFloat())
        else scrollBy(distance.toFloat())
    }
}

/** Reveal a lazy item before retrying; leave composition changes time to attach its target. */
internal suspend fun FocusRequester.requestAfterScroll(scroll: suspend () -> Unit): Boolean {
    if (runCatching { requestFocus() }.getOrDefault(false)) return true
    return withTimeoutOrNull(1000) {
        scroll()
        repeat(8) {
            withFrameNanos { }
            if (runCatching { requestFocus() }.getOrDefault(false)) return@withTimeoutOrNull true
        }
        false
    } ?: false
}

/* A named edge may only point at a node that is still composed: when the user presses the
   key, Compose dereferences the stored requester inside moveFocus and throws
   "FocusRequester is not initialized" for a ghost — killing the whole activity, because the
   exception escapes from the key dispatch, not from our handler. Anchors know whether they
   own a node, so edges are named through these helpers: the first live candidate wins, and
   when none is alive the edge stays unnamed and the geometric search takes over. */
fun FocusProperties.upTo(vararg candidates: FocusAnchor?) {
    candidates.firstOrNull { it != null && it.attached }?.let { up = it.requester }
}

fun FocusProperties.downTo(vararg candidates: FocusAnchor?) {
    candidates.firstOrNull { it != null && it.attached }?.let { down = it.requester }
}

fun FocusProperties.leftTo(vararg candidates: FocusAnchor?) {
    candidates.firstOrNull { it != null && it.attached }?.let { left = it.requester }
}

fun FocusProperties.rightTo(vararg candidates: FocusAnchor?) {
    candidates.firstOrNull { it != null && it.attached }?.let { right = it.requester }
}

/* Remembers the last focused node in a shared slot so a later key (the mini player's Up)
   can hand focus back to the body control the remote came from. The slot may hold a
   requester whose node has left composition; the read side must tolerate that. */
@Composable
fun Modifier.rememberFocus(memory: MutableState<FocusRequester?>): Modifier {
    val requester = remember { FocusRequester() }
    return then(Modifier.focusRequester(requester).onFocusChanged { if (it.isFocused) memory.value = requester })
}

private class PointerPressLatch(var pressed: Boolean = false)

internal val PrismConfirmKeys = setOf(
    Key.DirectionCenter,
    Key.Enter,
    Key.NumPadEnter,
    Key.ButtonA,
    Key.ButtonSelect,
)

/** Remote and pointer activation share one gesture owner, including cancellation and key release. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.tvClickable(
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    role: Role? = null,
    focusOnClick: Boolean = true,
): Modifier {
    val click by rememberUpdatedState(onClick)
    var focused by remember { mutableStateOf(false) }
    val pointerPress = remember { PointerPressLatch() }
    val selfFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val pointerPressTracker = if (focusOnClick) {
        Modifier.pointerInput(Unit) {
            try {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        when (event.type) {
                            PointerEventType.Press -> pointerPress.pressed = true
                            PointerEventType.Exit -> if (event.changes.none { it.pressed }) {
                                pointerPress.pressed = false
                            }
                            else -> Unit
                        }
                    }
                }
            } finally {
                pointerPress.pressed = false
            }
        }
    } else {
        Modifier
    }
    if (onLongPress == null) {
        return pointerHoverIcon(PointerIcon.Hand)
            .then(pointerPressTracker)
            .focusRequester(selfFocus)
            .onFocusChanged { focused = it.isFocused }
            .clickable(role = role) {
                val fromPointer = pointerPress.pressed
                pointerPress.pressed = false
                if (focusOnClick && fromPointer && !focused && inputMode.inputMode == InputMode.Keyboard) {
                    runCatching { selfFocus.requestFocus() }
                }
                click()
            }
    }
    val menu by rememberUpdatedState(onLongPress)
    var pressedAt by remember { mutableLongStateOf(0L) }
    var pressedKey by remember { mutableIntStateOf(-1) }
    var nativeLong by remember { mutableStateOf(false) }
    return pointerHoverIcon(PointerIcon.Hand)
        .then(pointerPressTracker)
        .focusRequester(selfFocus)
        .onFocusChanged {
            focused = it.isFocused
            if (!it.isFocused) {
                pressedAt = 0L
                pressedKey = -1
                nativeLong = false
            }
        }
        .onPreviewKeyEvent { event ->
            if (event.key !in PrismConfirmKeys && event.key != Key.Menu) return@onPreviewKeyEvent false
            val code = event.nativeKeyEvent.keyCode
            if (event.type == KeyEventType.KeyDown) {
                if (event.nativeKeyEvent.repeatCount == 0) {
                    pressedAt = android.os.SystemClock.uptimeMillis(); pressedKey = code; nativeLong = false
                }
                if (event.nativeKeyEvent.isLongPress) nativeLong = true
            } else if (event.type == KeyEventType.KeyUp) {
                val held = pressedKey == code && pressedAt > 0L
                val long = nativeLong || android.os.SystemClock.uptimeMillis() - pressedAt >= android.view.ViewConfiguration.getLongPressTimeout()
                pressedAt = 0L; pressedKey = -1; nativeLong = false
                if (held && !event.nativeKeyEvent.isCanceled) {
                    if (event.key == Key.Menu || long) menu() else click()
                }
            }
            true
        }
        .combinedClickable(
            role = role,
            onClick = {
                val fromPointer = pointerPress.pressed
                pointerPress.pressed = false
                if (focusOnClick && fromPointer && !focused && inputMode.inputMode == InputMode.Keyboard) {
                    runCatching { selfFocus.requestFocus() }
                }
                click()
            },
            onLongClick = {
                val fromPointer = pointerPress.pressed
                pointerPress.pressed = false
                if (focusOnClick && fromPointer && !focused && inputMode.inputMode == InputMode.Keyboard) {
                    runCatching { selfFocus.requestFocus() }
                }
                menu()
            },
        )
}

/** Wheel scroll for standalone horizontal strips NOT inside a vertical LazyColumn. */
@Composable
fun Modifier.horizontalStripWheelScroll(state: LazyListState, scope: CoroutineScope): Modifier {
    val stepPx = with(LocalDensity.current) { 64.dp.toPx() }
    return pointerInput(state, scope, stepPx) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Scroll) {
                    val delta = event.changes.firstOrNull()?.scrollDelta ?: Offset.Zero
                    if (abs(delta.x) <= 0.001f && delta.y != 0f) {
                        event.changes.forEach { it.consume() }
                        scope.launch { state.scrollBy(delta.y * stepPx) }
                    }
                }
            }
        }
    }
}

/* The ring is painted after the content, not as a border before it. A border sits underneath
   whatever background the caller adds next, so a gold ring on a gold primary pill vanished
   entirely. `ring` lets the primary button use warm white: the same light, one step up. */
private const val FOCUS_TRANSITION_MS = 110
private const val CARD_FOCUS_SCALE = 1.035f
internal val PrismCardShape = RoundedCornerShape(16.dp)

@Composable internal fun Modifier.auraFocus(
    shape: RoundedCornerShape = PrismCardShape, scale: Float = CARD_FOCUS_SCALE, ring: Color? = null,
): Modifier {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val tier = LocalAuraVisualTier.current
    val ringColor = ring ?: c.accent
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val rapidNavigation = LocalMarqueeSuspended.current
    val listScrolling = LocalListScrolling.current
    val suppressZoom = !motion || rapidNavigation
    val scaleMs = if (suppressZoom) 0 else FOCUS_TRANSITION_MS
    val liftState = animateFloatAsState(if (focused) 1f else 0f, tween(scaleMs, easing = FastOutSlowInEasing), label = "focus lift")
    val amount = when {
        focused -> 1f
        hovered -> 0.45f
        else -> 0f
    }
    return this.hoverable(interaction)
        .onFocusChanged { focused = it.isFocused }
        .graphicsLayer {
            val zoom = if (suppressZoom || listScrolling()) 0f else liftState.value
            scaleX = 1f + (scale - 1f) * zoom
            scaleY = scaleX
            translationY = if (scale > 1f) -1.2.dp.toPx() * zoom else 0f
        }
        .drawWithCache {
            val radius = CornerRadius(shape.topStart.toPx(size, this))
            val stroke = 2.dp.toPx()
            val strokeStyle = Stroke(stroke)
            val glowStroke = 2.dp.toPx()
            val glowStyle = Stroke(glowStroke)
            val pad1 = 2.dp.toPx()
            val pad2 = 4.dp.toPx()
            val inset = stroke * 1.25f
            val insetStyle = Stroke(stroke / 2)
            val insetRadius = CornerRadius((radius.x - inset).coerceAtLeast(0f))
            val strokeSize = Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f))
            val strokeBrush = Brush.linearGradient(
                0f to lerp(ringColor, Color.White, .24f).copy(alpha = .98f),
                .55f to ringColor.copy(alpha = .92f),
                1f to ringColor.copy(alpha = .80f),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
            onDrawWithContent {
                if (amount > 0.005f) {
                    drawRoundRect(c.accent.copy(alpha = amount * .09f), cornerRadius = radius)
                }
                drawContent()
                if (amount > 0.005f) {
                    if (c.isLight) {
                        // A white separation line keeps the ring visible on a filled primary button.
                        drawRoundRect(
                            ringColor.copy(alpha = amount),
                            topLeft = Offset(stroke / 2, stroke / 2),
                            size = strokeSize,
                            cornerRadius = radius,
                            style = strokeStyle,
                        )
                        if (ring != null) {
                            drawRoundRect(
                                c.panel.copy(alpha = amount),
                                topLeft = Offset(inset, inset),
                                size = Size((size.width - 2 * inset).coerceAtLeast(0f), (size.height - 2 * inset).coerceAtLeast(0f)),
                                cornerRadius = insetRadius,
                                style = insetStyle,
                            )
                        }
                    } else if (tier == AuraVisualTier.Lite) {
                        drawRoundRect(
                            color = ringColor.copy(alpha = .15f * amount),
                            topLeft = Offset(-pad1, -pad1),
                            size = Size(size.width + pad1 * 2f, size.height + pad1 * 2f),
                            cornerRadius = CornerRadius(radius.x + pad1),
                            style = glowStyle,
                        )
                        drawRoundRect(
                            color = ringColor.copy(alpha = amount),
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = strokeSize,
                            cornerRadius = radius,
                            style = strokeStyle,
                        )
                    } else {
                        drawRoundRect(
                            color = ringColor.copy(alpha = .16f * amount),
                            topLeft = Offset(-pad1, -pad1),
                            size = Size(size.width + pad1 * 2f, size.height + pad1 * 2f),
                            cornerRadius = CornerRadius(radius.x + pad1),
                            style = glowStyle,
                        )
                        drawRoundRect(
                            color = ringColor.copy(alpha = .065f * amount),
                            topLeft = Offset(-pad2, -pad2),
                            size = Size(size.width + pad2 * 2f, size.height + pad2 * 2f),
                            cornerRadius = CornerRadius(radius.x + pad2),
                            style = glowStyle,
                        )
                        drawRoundRect(
                            brush = strokeBrush,
                            alpha = amount,
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = strokeSize,
                            cornerRadius = radius,
                            style = strokeStyle,
                        )
                    }
                }
            }
        }
}

@Composable internal fun Modifier.rowFocus(
    destructive: Boolean = false,
    cornerRadius: Dp = 10.dp,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }
        .prismRowVisual(focused = focused, destructive = destructive, cornerRadius = cornerRadius)
}

@Composable internal fun Modifier.prismRowVisual(
    focused: Boolean,
    persistentLight: Float = 0f,
    destructive: Boolean = false,
    cornerRadius: Dp = 10.dp,
): Modifier {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val tier = LocalAuraVisualTier.current
    val rapidNavigation = LocalMarqueeSuspended.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val tint = if (destructive) c.danger else c.accent
    val targetFocus = when {
        focused -> 1f
        hovered -> 0.45f
        else -> 0f
    }
    val washTarget = maxOf(targetFocus, persistentLight)
    val instantWash = c.isLight && LocalDeviceProfile.current.uhdWindow
    val washMs = if (instantWash || !motion || rapidNavigation || focused) 0 else 110
    val washState = animateFloatAsState(washTarget, tween(washMs, easing = FastOutSlowInEasing), label = "row wash")
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    return hoverable(interaction)
        .clip(shape)
        .drawWithCache {
            val radius = CornerRadius(cornerRadius.toPx())
            val washBrush = Brush.horizontalGradient(
                colors = listOf(tint.copy(alpha = .15f), tint.copy(alpha = .10f), tint.copy(alpha = .07f)),
                startX = 0f,
                endX = size.width.coerceAtLeast(1f),
            )
            val barW = 2.5.dp.toPx()
            val barH = 18.dp.toPx().coerceAtMost(size.height * .72f)
            val barTopLeft = Offset(3.dp.toPx(), (size.height - barH) / 2f)
            val barSize = Size(barW, barH)
            val barRadius = CornerRadius(barW / 2f)
            val stroke = 2.dp.toPx()
            val strokeStyle = Stroke(stroke)
            val strokeSize = Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f))
            val borderBrush = Brush.linearGradient(
                listOf(tint.copy(alpha = .94f), tint.copy(alpha = .78f)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
            onDrawWithContent {
                val focusAmt = targetFocus
                val washAmt = if (instantWash || focused) washTarget else washState.value
                if (washAmt > 0.005f) {
                    if (c.isLight || tier == AuraVisualTier.Lite) {
                        drawRoundRect(tint.copy(alpha = (if (c.isLight) .085f else .11f) * washAmt), cornerRadius = radius)
                    } else {
                        drawRoundRect(brush = washBrush, alpha = washAmt, cornerRadius = radius)
                    }
                }
                drawContent()
                if (focusAmt <= 0.005f) return@onDrawWithContent
                /* The bar lives inside the row's left padding so focused text never shifts —
                   focusable and read-only rows in one card must stay aligned. */
                drawRoundRect(
                    color = tint.copy(alpha = focusAmt),
                    topLeft = barTopLeft,
                    size = barSize,
                    cornerRadius = barRadius,
                )
                if (instantWash || tier == AuraVisualTier.Lite) {
                    drawRoundRect(
                        color = tint.copy(alpha = .90f * focusAmt),
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = strokeSize,
                        cornerRadius = radius,
                        style = strokeStyle,
                    )
                } else {
                    drawRoundRect(
                        brush = borderBrush,
                        alpha = focusAmt,
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = strokeSize,
                        cornerRadius = radius,
                        style = strokeStyle,
                    )
                }
            }
        }
}

/**
 * Guarantees unique Compose LazyList item keys while keeping unique items' keys unchanged.
 * Prevents IllegalArgumentException crashes when third-party plugins or migrated lists contain duplicate ids.
 */
internal fun <T> uniqueComposeKeys(items: List<T>, baseKey: (T) -> String): List<String> {
    val seen = HashMap<String, Int>(items.size)
    return items.map { item ->
        val base = baseKey(item)
        val count = seen[base] ?: 0
        seen[base] = count + 1
        if (count == 0) base else "$base#$count"
    }
}
