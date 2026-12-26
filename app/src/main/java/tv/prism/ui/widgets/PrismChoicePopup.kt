package tv.prism.ui.widgets

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import tv.prism.ui.LocalDeviceProfile
import tv.prism.ui.requestKeyboardModeIfRemote

/** Shared selection surface: focus starts on the current option; Back dismisses without choosing. */
@Composable
internal fun <T> ChoicePopup(
    options: List<T>,
    selectedIndex: Int,
    label: (T) -> String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
    description: ((T) -> String)? = null,
    checked: ((T) -> Boolean)? = null,
    icon: @Composable (T) -> Unit,
    /* The trigger's bounds, so the sheet opens under it. A Dialog owns a real window and
       reliably receives the remote on its first OK; a focusable Popup did not. */
    anchor: Rect = Rect.Zero,
) {
    val c = LocalPrismColors.current
    val currentDismiss by rememberUpdatedState(onDismiss)
    PrismDialog(onDismissRequest = onDismiss, applyEdgeInsets = false) {
        ApplyPrismDialogWindow(dimAmount = 0f, allowBlur = false)
        val reveal = rememberPrismDialogReveal()
        val profile = LocalDeviceProfile.current
        val layoutDirection = LocalLayoutDirection.current
        val safeInsets = if (!profile.isTv) WindowInsets.systemBars.union(WindowInsets.displayCutout) else null
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { currentDismiss() } })
            BoxWithConstraints(Modifier.fillMaxSize().prismSafeDrawingPadding()) {
                // Keep requesters on their rows. An external selection updates the checkmark,
                // without detaching the focused node or interrupting the user's browsing.
                val rowFocus = remember(options.size) { List(options.size) { FocusRequester() } }
                val emptyFocus = remember { FocusRequester() }
                val targetIndex = selectedIndex.takeIf { it in options.indices } ?: 0
                /* Which row actually owns the remote, not which one we asked for: the dialog
                   can report its window before its rows accept focus, and that first request is
                   sometimes dropped. Keep asking until the selected row really holds it. */
                var focusedIndex by remember { mutableIntStateOf(-1) }
                var userMoved by remember { mutableStateOf(false) }
                val windowFocused = LocalWindowInfo.current.isWindowFocused
                /* A fresh window starts in touch mode on this TV image: the first OK only
                   switches input mode and is swallowed, so put the window in keyboard mode. */
                val inputMode = LocalInputModeManager.current
                LaunchedEffect(Unit) {
                    withFrameNanos {}
                    inputMode.requestKeyboardModeIfRemote(profile)
                }
                LaunchedEffect(rowFocus, options.size, targetIndex) {
                    if (options.isEmpty()) {
                        focusedIndex = -1
                        userMoved = false
                        return@LaunchedEffect
                    }
                    if (focusedIndex !in options.indices) userMoved = false
                    repeat(30) {
                        withFrameNanos {}
                        if (userMoved || focusedIndex == targetIndex) return@LaunchedEffect
                        if (profile.touchFirst && inputMode.inputMode == InputMode.Touch) return@LaunchedEffect
                        runCatching { (rowFocus.getOrNull(targetIndex) ?: emptyFocus).requestFocus() }
                    }
                }
                LaunchedEffect(windowFocused) {
                    if (windowFocused && !userMoved && focusedIndex != targetIndex) {
                        if (profile.touchFirst && inputMode.inputMode == InputMode.Touch) return@LaunchedEffect
                        runCatching { (rowFocus.getOrNull(targetIndex) ?: emptyFocus).requestFocus() }
                    }
                }
                val density = LocalDensity.current
                val hasAnchor = anchor != Rect.Zero
                val insetLeftPx = safeInsets?.getLeft(density, layoutDirection)?.toFloat() ?: 0f
                val insetTopPx = safeInsets?.getTop(density)?.toFloat() ?: 0f
                val baseMarginPx = with(density) { 16.dp.toPx() }
                val availableWidth = (maxWidth - 32.dp).coerceAtLeast(160.dp)
                val sheetWidth = minOf(268.dp, availableWidth)
                val availableHeight = (maxHeight - 32.dp).coerceAtLeast(96.dp)
                val sheetMaxHeight = availableHeight.coerceIn(minOf(120.dp, availableHeight), 280.dp)
                val menuWidthPx = with(density) { sheetWidth.toPx() }
                val menuMaxHeightPx = with(density) { sheetMaxHeight.toPx() }
                val endPad = if (!hasAnchor) {
                    24.dp
                } else with(density) {
                    val maxEnd = (constraints.maxWidth - menuWidthPx - baseMarginPx).coerceAtLeast(0f)
                    val rawEnd = if (layoutDirection == LayoutDirection.Ltr) {
                        insetLeftPx + constraints.maxWidth - anchor.right
                    } else {
                        anchor.left - insetLeftPx
                    }
                    rawEnd.coerceIn(baseMarginPx.coerceAtMost(maxEnd), maxEnd).toDp()
                }
                val topPad = if (!hasAnchor) {
                    24.dp
                } else with(density) {
                    val maxTop = (constraints.maxHeight - menuMaxHeightPx - baseMarginPx).coerceAtLeast(0f)
                    (anchor.bottom - insetTopPx + 6.dp.toPx()).coerceIn(baseMarginPx.coerceAtMost(maxTop), maxTop).toDp()
                }
                val shape = RoundedCornerShape(14.dp)
                val revealSpec = rememberEdgeBringIntoViewSpec()
                Box(Modifier.align(Alignment.TopEnd)) {
                @OptIn(ExperimentalFoundationApi::class)
                CompositionLocalProvider(
                    LocalBringIntoViewSpec provides revealSpec,
                    LocalFocusRevealInScroll provides true,
                ) {
                    Column(
                        Modifier
                            .padding(top = topPad, end = endPad)
                            .width(sheetWidth)
                            .heightIn(max = sheetMaxHeight)
                            .prismDialogMotion(reveal)
                            .onPreviewKeyEvent { event ->
                                /* Once the user starts walking the list, stop steering the cursor. */
                                if (event.type == KeyEventType.KeyDown &&
                                    event.key in setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
                                ) userMoved = true
                                false
                            }
                            .focusGroup()
                            .prismOpticalSurface(shape, c, isDialog = true)
                            .padding(horizontal = 6.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (checked == null && options.isNotEmpty() && selectedIndex !in options.indices) {
                            Text("当前值不可用，请重新选择", color = c.muted, fontSize = 12.sp, lineHeight = 17.sp,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp))
                        }
                        if (options.isEmpty())
                            SettingsButton(
                                "暂无可选项 · 返回",
                                onDismiss,
                                Modifier.fillMaxWidth().focusRequester(emptyFocus),
                            )
                        options.forEachIndexed { index, option ->
                            val chosen = checked?.invoke(option) ?: (index == selectedIndex)
                            var focused by remember { mutableStateOf(false) }
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .keepFocusVisible()
                                    .focusRequester(rowFocus[index])
                                    .onFocusChanged {
                                        focused = it.isFocused
                                        if (it.isFocused) focusedIndex = index
                                    }
                                    .prismRowVisual(focused = focused, persistentLight = if (chosen) .55f else 0f, cornerRadius = 10.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .then(
                                        if (checked == null)
                                            Modifier.selectable(chosen, role = Role.RadioButton, onClick = { onSelect(option) })
                                        else Modifier.toggleable(chosen, role = Role.Checkbox) { onSelect(option) }
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                icon(option)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        label(option),
                                        color = c.foreground,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 20.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    description?.let { Text(it(option), color = c.muted, fontSize = 12.sp, lineHeight = 16.sp) }
                                }
                                if (chosen) Glyph("check", Modifier.size(14.dp), c.accent)
                            }
                        }
                    }
                }
            }
            }
        }
    }
}
