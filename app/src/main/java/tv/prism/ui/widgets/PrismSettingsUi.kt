package tv.prism.ui.widgets

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import kotlinx.coroutines.launch
import tv.prism.updates.AppUpdateState
import tv.prism.updates.ProxyTestResult
import tv.prism.BuildConfig
import tv.prism.remote.qrCodeBitmap

/* One switch style everywhere: the whole row owns focus, OK toggles, the capsule slides. */
@Composable
internal fun PrismSwitchRow(
    label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier, description: String? = null,
) {
    val c = LocalPrismColors.current
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).keepFocusVisible().rowFocus()
        .pointerHoverIcon(PointerIcon.Hand)
        .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
        .padding(start = 14.dp, top = 8.dp, end = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = c.foreground, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp)
            if (description != null) Text(description, color = c.muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        PrismCapsule(checked)
    }
}

@Composable
internal fun PrismCapsule(checked: Boolean) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val t by animateFloatAsState(if (checked) 1f else 0f, tween(if (motion) 180 else 0), label = "capsule switch")
    Box(Modifier.size(42.dp, 22.dp).clip(RoundedCornerShape(50))
        .background(Brush.verticalGradient(listOf(
            lerp(c.foreground.copy(alpha = .09f), lerp(c.accent, Color.White, .05f), t),
            lerp(c.foreground.copy(alpha = .09f), lerp(c.accent, c.glow, if (c.isLight) .14f else .35f), t))))
        .border(1.dp, lerp(c.foreground.copy(alpha = .09f), c.accent.copy(alpha = .75f), t), RoundedCornerShape(50)),
        contentAlignment = Alignment.CenterStart) {
        Box(Modifier.padding(start = 2.dp).offset(x = 20.dp * t).size(17.dp)
            .clip(CircleShape).background(lerp(c.muted, c.onAccent, t)))
    }
}

@Composable
internal fun SettingsCard(
    title: String? = null, hint: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalPrismColors.current
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 8.dp)) {
                Text(title, Modifier.weight(1f).alignByBaseline(), color = c.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp,
                    letterSpacing = .4.sp, maxLines = 1)
                if (hint != null) Text(hint, Modifier.alignByBaseline(), color = c.muted, fontSize = 12.sp, lineHeight = 18.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val shape = RoundedCornerShape(14.dp)
        Column(Modifier.fillMaxWidth().clip(shape)
            .background(if (c.isLight) c.panel else c.foreground.copy(alpha = .04f))
            .then(if (c.isLight) Modifier.border(1.dp, c.line, shape) else Modifier)
            .padding(4.dp), content = content)
    }
}

@Composable
internal fun SettingsDivider() {
    val c = LocalPrismColors.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(if (c.isLight) c.line.copy(alpha = .6f) else c.foreground.copy(alpha = .06f)))
}

/* The whole row owns focus: left gold bar + row highlight. Read-only rows (device,
   WebView) pass no callback and are never focusable. 左右键不归行：设置页左键是回导航栏，
   行内只认 OK——所以这里没有 onLeft/onRight，别再把左键借给「改个值」。 */
@Composable
internal fun SettingsRow(
    label: String, description: String? = null, labelDim: Boolean = false,
    modifier: Modifier = Modifier,
    onActivate: (() -> Unit)? = null,
    control: @Composable RowScope.() -> Unit,
) {
    val c = LocalPrismColors.current
    val actionable = onActivate != null
    Row(modifier.fillMaxWidth().heightIn(min = if (actionable) 56.dp else 48.dp)
        .then(if (onActivate == null) Modifier else Modifier.keepFocusVisible().rowFocus()
            .tvClickable(onActivate, role = Role.Button))
        .padding(start = 14.dp, top = 8.dp, end = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = if (labelDim) c.muted else c.foreground, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp)
            if (description != null) Text(description, color = c.muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        control()
    }
}

/* Checked state must read as a Checkbox to accessibility, not just a gold fill with a tick. */
@Composable
internal fun SettingsChip(label: String, checked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(6.dp)
    Row(modifier.auraFocus(RoundedCornerShape(10.dp), 1f, ring = c.foreground)
        .clip(RoundedCornerShape(10.dp))
        .pointerHoverIcon(PointerIcon.Hand)
        .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onClick() })
        .padding(4.dp).height(32.dp)
        .clip(shape)
        .then(if (checked) Modifier.background(Brush.verticalGradient(listOf(c.accent, lerp(c.accent, c.glow, if (c.isLight) .14f else .35f))))
            else Modifier.border(1.dp, c.foreground.copy(alpha = .10f), shape))
        .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.5.dp)) {
        if (checked) Glyph("check", Modifier.size(8.dp), c.onAccent)
        Text(label, color = if (checked) c.onAccent else c.muted, fontSize = 12.sp,
            fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
internal fun SettingsRailItem(label: String, icon: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit) {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().heightIn(min = 46.dp).auraFocus(shape, 1f)
        .clip(shape)
        .then(if (selected) Modifier.background(Brush.horizontalGradient(listOf(c.accent.copy(alpha = .17f), c.accent.copy(alpha = .05f), Color.Transparent))) else Modifier)
        .onFocusChanged {
            focused = it.isFocused
            if (focused) onFocused()
        }
        .tvClickable(onClick = onClick)
        .semantics { this.selected = selected }) {
        /* The gold bar sits where the focus ring is, so both together would read as a
           double line; when focused, the ring alone marks the item. */
        if (selected && !focused) Box(Modifier.align(Alignment.CenterStart).padding(start = 1.dp).size(2.dp, 24.dp).background(c.accent))
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glyph(icon, Modifier.size(20.dp), if (selected) c.accent else c.muted)
            Text(label, color = if (selected) c.foreground else c.muted, fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
        }
    }
}

/* Settings page actions. passive shows the button inline: focus lives on the whole
   row and the button is not its own focus stop (mouse clicks still work). */
@Composable
internal fun SettingsButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    primary: Boolean = false, icon: String? = null, passive: Boolean = false,
    leading: (@Composable () -> Unit)? = null, trailingIcon: String? = null,
    trailingRotation: Float = 0f,
) {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(9.dp)
    val contentColor = if (primary) c.onAccent else c.foreground
    Row(modifier.heightIn(min = 36.dp).then(if (passive) Modifier else Modifier.auraFocus(shape, 1f, ring = if (primary) c.foreground else null))
        .clip(shape)
        .then(if (passive) Modifier.focusProperties { canFocus = false } else Modifier)
        .background(
            when {
                primary -> c.accent
                c.isGlass -> Color.White.copy(alpha = .11f)
                else -> c.panel
            },
        )
        .then(if (c.isGlass && !primary) Modifier.border(1.dp, Color.White.copy(alpha = .28f), shape) else Modifier)
        .tvClickable(onClick = onClick, focusOnClick = !passive)
        .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            leading?.invoke()
            if (icon != null) Glyph(icon, Modifier.size(18.dp), if (primary) c.onAccent else c.muted)
            Text(label, color = contentColor, fontSize = 14.sp,
                fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
        }
        if (trailingIcon != null) {
            Spacer(Modifier.width(8.dp))
            Glyph(
                trailingIcon,
                Modifier.size(14.dp).graphicsLayer { rotationZ = trailingRotation },
                if (primary) c.onAccent else c.muted,
            )
        }
    }
}

@Composable fun AuraThemeCard(label: String, subtitle: String, colors: PrismColors, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(10.dp)
    Column(modifier.auraFocus(shape, 1f).clip(shape)
        .background(if (selected) c.accent.copy(alpha = .07f) else c.background.copy(alpha = .5f))
        .border(1.dp, if (selected) c.accent.copy(alpha = .65f) else c.line.copy(alpha = .6f), shape)
        .semantics { this.selected = selected }
        .tvClickable(onClick = onClick)
    ) {
        Box(
            Modifier.fillMaxWidth().height(86.dp).background(colors.background).drawWithCache {
                if (colors.isGlass) {
                    val baseBrush = Brush.linearGradient(
                        0f to Color(0xFF09111E),
                        .52f to Color(0xFF0D1B30),
                        1f to Color(0xFF0A1424),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                    val cyanCenter = Offset(size.width * .22f, size.height * .20f)
                    val cyanRadius = size.width * .56f
                    val cyanBrush = Brush.radialGradient(
                        listOf(Color(0xFF5BC8FF).copy(alpha = .38f), Color.Transparent),
                        center = cyanCenter,
                        radius = cyanRadius,
                    )
                    val violetCenter = Offset(size.width * .80f, size.height * .78f)
                    val violetRadius = size.width * .54f
                    val violetBrush = Brush.radialGradient(
                        listOf(Color(0xFF8B7CFF).copy(alpha = .30f), Color.Transparent),
                        center = violetCenter,
                        radius = violetRadius,
                    )
                    val cardPadX = size.width * .18f
                    val cardPadY = size.height * .18f
                    val cardSize = Size(size.width - cardPadX * 2f, size.height - cardPadY * 2f)
                    val cardTopLeft = Offset(cardPadX, cardPadY)
                    val cardRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx())
                    val cardRimBrush = Brush.linearGradient(
                        listOf(Color.White.copy(alpha = .66f), Color(0xFF7DD3FC).copy(alpha = .24f), Color.White.copy(alpha = .36f)),
                        start = cardTopLeft,
                        end = Offset(cardPadX + cardSize.width, cardPadY + cardSize.height),
                    )
                    val cardRimStroke = Stroke(1.dp.toPx())
                    onDrawBehind {
                        drawRect(baseBrush)
                        drawCircle(cyanBrush, radius = cyanRadius, center = cyanCenter)
                        drawCircle(violetBrush, radius = violetRadius, center = violetCenter)
                        drawRoundRect(
                            color = Color.White.copy(alpha = .13f),
                            topLeft = cardTopLeft,
                            size = cardSize,
                            cornerRadius = cardRadius,
                        )
                        drawRoundRect(
                            brush = cardRimBrush,
                            topLeft = cardTopLeft,
                            size = cardSize,
                            cornerRadius = cardRadius,
                            style = cardRimStroke,
                        )
                    }
                } else {
                    val glowBrush = Brush.linearGradient(
                        0f to colors.glow.copy(alpha = .24f),
                        .45f to colors.glow.copy(alpha = .06f),
                        1f to Color.Transparent,
                        start = Offset.Zero,
                        end = Offset(size.width * .84f, size.height),
                    )
                    val glowRadius = size.minDimension * .46f
                    val glowCenter = Offset(size.width / 2f, size.height / 2f)
                    val radialBrush = Brush.radialGradient(
                        listOf(colors.glow.copy(alpha = .16f), Color.Transparent),
                        center = glowCenter,
                        radius = glowRadius,
                    )
                    onDrawBehind {
                        drawRect(glowBrush)
                        drawCircle(radialBrush, radius = glowRadius, center = glowCenter)
                    }
                }
            },
        ) {
            Canvas(Modifier.align(Alignment.Center).size(26.dp)) {
                val prism = Path().apply {
                    moveTo(size.width / 2, size.height * .16f)
                    lineTo(size.width * .17f, size.height * .84f)
                    lineTo(size.width * .83f, size.height * .84f)
                    close()
                }
                drawPath(prism, colors.accent, style = Stroke(1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            Column(Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 5.dp)) {
                Box(Modifier.size(35.dp, 2.dp).background(colors.accent.copy(alpha = .34f)))
                Spacer(Modifier.height(3.dp))
                Box(Modifier.size(21.dp, 2.dp).background(colors.accent.copy(alpha = .18f)))
            }
            if (selected) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(14.dp).clip(CircleShape).background(c.accent),
                contentAlignment = Alignment.Center) {
                Glyph("check", Modifier.size(9.dp), c.onAccent)
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = c.foreground, fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Medium, maxLines = 1)
            Text(subtitle, color = c.muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 1)
        }
    }
}

@Composable
internal fun PrismConfigChoice(title: String, subtitle: String, icon: String, onClick: () -> Unit,
                               modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(12.dp)
    Row(modifier.heightIn(min = 68.dp).keepFocusVisible().auraFocus(shape, scale = 1f).clip(shape)
        .background(if (c.isLight) c.panel else c.background.copy(alpha = .55f))
        .then(if (c.isLight) Modifier.border(1.dp, c.line, shape) else Modifier)
        .tvClickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, Modifier.size(24.dp), c.accent)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = c.foreground, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Glyph("chevR", Modifier.size(16.dp), c.accent)
    }
}

/** Remote-friendly release notes; downloaded content is never rendered as active HTML. */
@Composable
internal fun AppUpdateDialog(
    state: AppUpdateState, fallbackPage: String,
    onCheck: () -> Unit, onDownload: () -> Unit, onInstall: () -> Unit,
    onCancel: () -> Unit, onSkip: () -> Unit, onDismiss: () -> Unit,
    onOpenProxy: (() -> Unit)? = null,
) {
    val c = LocalPrismColors.current
    val focus = remember { FocusRequester() }
    val notesFocus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    var showQr by remember { mutableStateOf(false) }
    val release = state.release
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.checking, state.downloading, state.ready, showQr) {
        withFrameNanos { }; runCatching { focus.requestFocus() }
    }
    val toNotes = Modifier.focusProperties { up = if (release != null) notesFocus else closeFocus }
    PrismDialog(onDismissRequest = {
        if (showQr) showQr = false else { if (state.busy) onCancel(); onDismiss() }
    }) {
        ApplyPrismDialogWindow()
        val reveal = rememberPrismDialogReveal()
        val shape = RoundedCornerShape(20.dp)
        Column(Modifier.padding(horizontal = 16.dp).widthIn(max = 680.dp).fillMaxWidth().heightIn(max = 510.dp)
            .prismDialogMotion(reveal)
            .prismOpticalSurface(shape, c, isDialog = true)
            .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (release != null) "Aura Music ${release.tag}" else "检查更新", color = c.foreground, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    Text("当前 ${BuildConfig.VERSION_NAME}" + (release?.let { " · ${updateSize(it.size)} · ${it.source}" } ?: ""), color = c.muted, fontSize = 12.sp)
                }
                AuraIconButton("close", "关闭", { if (state.busy) onCancel(); onDismiss() }, Modifier.focusRequester(closeFocus).focusProperties {
                    down = if (!showQr && release != null) notesFocus else focus
                })
            }
            if (showQr) {
                val url = release?.pageUrl ?: fallbackPage
                val bitmap = remember(url) { runCatching { qrCodeBitmap(url) }.getOrNull() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = "手机下载页面二维码", modifier = Modifier.size(175.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("用手机打开下载页", color = c.foreground, fontSize = 18.sp)
                        Text("电视下载失败时，可换用手机网络下载 APK，再通过 U 盘或局域网工具安装到电视。", color = c.muted, fontSize = 13.sp)
                        Text(url, color = c.muted, fontSize = 10.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        PrismAction("返回更新说明", { showQr = false }, Modifier.focusRequester(focus).focusProperties { up = closeFocus })
                    }
                }
            } else {
                if (release != null) {
                    val blocks = remember(release.notes) { parseReleaseNoteBlocks(release.notes) }
                    Box(Modifier.fillMaxWidth().heightIn(min = 84.dp, max = 230.dp).weight(1f, fill = false)
                        .focusRequester(notesFocus).focusProperties {
                            up = closeFocus; down = focus; left = focus; right = focus
                        }
                        .auraFocus(scale = 1f).onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val delta = when (event.key) { Key.DirectionDown -> 90f; Key.DirectionUp -> -90f; else -> return@onPreviewKeyEvent false }
                            if ((delta > 0 && scroll.canScrollForward) || (delta < 0 && scroll.canScrollBackward)) {
                                scope.launch { scroll.scrollTo((scroll.value + delta.toInt()).coerceIn(0, scroll.maxValue)) }; true
                            } else false
                        }.focusable()) {
                        ReleaseNotesBody(blocks, Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 10.dp))
                    }
                }
                Text(state.message, color = c.muted, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (state.downloading) {
                    val fraction = if (state.total > 0) (state.received.toFloat() / state.total).coerceIn(0f, 1f) else 0f
                    Box(Modifier.fillMaxWidth().height(5.dp).background(c.line)) {
                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(c.accent))
                    }
                    Text(if (state.total > 0) "${(fraction * 100).toInt()}% · ${updateSize(state.received)} / ${updateSize(state.total)}"
                        else "已下载 ${updateSize(state.received)}", color = c.muted, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        state.busy -> PrismAction(if (state.downloading) "取消下载" else "取消检查", onCancel, Modifier.focusRequester(focus).then(toNotes))
                        state.ready != null -> PrismAction("安装更新", onInstall, Modifier.focusRequester(focus).then(toNotes), primary = true)
                        release != null -> PrismAction(if (state.downloadFailed) "重试下载" else "下载更新", onDownload, Modifier.focusRequester(focus).then(toNotes), primary = true)
                        else -> PrismAction("重新检查", onCheck, Modifier.focusRequester(focus).then(toNotes), primary = true)
                    }
                    if (!state.busy) {
                        PrismAction("稍后", onDismiss, toNotes)
                        if (release != null) PrismAction("跳过此版本", onSkip, toNotes)
                        if (onOpenProxy != null) PrismAction("代理设置", onOpenProxy, toNotes)
                        PrismAction("手机下载", { showQr = true }, toNotes, icon = "qr")
                    }
                }
            }
        }
    }
}

@Composable
internal fun GitHubProxyDialog(
    currentProxy: String,
    onSave: (String) -> String?,
    onPhoneFill: (draft: String, onReturn: () -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onTest: (suspend (String) -> ProxyTestResult)? = null,
) {
    val c = LocalPrismColors.current
    val scope = rememberCoroutineScope()
    var draft by remember(currentProxy) { mutableStateOf(currentProxy) }
    var error by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ProxyTestResult?>(null) }
    val inputFocus = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { inputFocus.requestFocus() }
    }
    fun submit(value: String) {
        val message = onSave(value)
        if (message == null) onDismiss() else error = message
    }
    PrismDialog(onDismissRequest = onDismiss) {
        ApplyPrismDialogWindow()
        val reveal = rememberPrismDialogReveal()
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier.padding(horizontal = 16.dp).widthIn(max = 660.dp).fillMaxWidth()
                .prismDialogMotion(reveal)
                .prismOpticalSurface(shape, c, isDialog = true)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("GitHub 代理服务器", color = c.foreground, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    Text("仅用于检查/下载更新与 GitHub 音源，不影响飞牛 NAS", color = c.muted, fontSize = 12.sp)
                }
                AuraIconButton("close", "关闭", onDismiss)
            }
            Input(
                value = draft,
                onChange = { draft = it; error = ""; testResult = null },
                hint = "http://192.168.1.2:7890 / socks5://... / https://反代/",
                modifier = Modifier.fillMaxWidth().focusRequester(inputFocus).focusProperties { down = saveFocus },
                manualKeyboard = true,
                onSubmit = { submit(draft) },
            )
            Text(
                "支持 HTTP（http://IP:端口）、SOCKS5（socks5://IP:端口）或 HTTPS 加速反代（https://域名/）；留空为直连。",
                color = c.muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            val result = testResult
            if (result != null) {
                Text(
                    result.summary,
                    color = if (result.ok) c.accent else c.danger,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (error.isNotBlank()) {
                Text(error, color = c.danger, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrismAction("保存", { submit(draft) }, Modifier.focusRequester(saveFocus).focusProperties { up = inputFocus }, primary = true)
                if (onTest != null) {
                    PrismAction(
                        if (testing) "测试中…" else "测试连接",
                        {
                            if (!testing) {
                                testing = true
                                error = ""
                                testResult = null
                                scope.launch {
                                    try {
                                        testResult = onTest(draft)
                                    } finally {
                                        testing = false
                                    }
                                }
                            }
                        },
                        enabled = !testing,
                    )
                }
                PrismAction("扫码手机填", {
                    onPhoneFill(draft) { runCatching { inputFocus.requestFocus() } }
                }, icon = "qr")
                if (currentProxy.isNotBlank()) {
                    PrismAction("恢复直连", { submit("") })
                }
                PrismAction("取消", onDismiss)
            }
        }
    }
}

private fun updateSize(bytes: Long) = java.lang.String.format(java.util.Locale.US, "%.1f MiB", bytes / (1024.0 * 1024.0))
internal enum class ReleaseAlertKind(val label: String) {
    IMPORTANT("重要提示"),
    NOTE("说明"),
    TIP("小贴士"),
    WARNING("注意"),
    CAUTION("警示");

    fun tint(c: PrismColors): Color {
        val light = c.panel.luminance() > .5f
        return when (this) {
            IMPORTANT -> c.accent
            NOTE -> if (light) Color(0xFF2B6CB0) else Color(0xFF8AB4F8)
            TIP -> if (light) Color(0xFF2F7D4E) else Color(0xFF81C995)
            WARNING -> if (light) Color(0xFF9C6214) else Color(0xFFE6B566)
            CAUTION -> c.danger
        }
    }
}

internal sealed class ReleaseNoteBlock {
    data class Heading(val text: String, val level: Int) : ReleaseNoteBlock()
    data class Alert(val kind: ReleaseAlertKind, val lines: List<String>) : ReleaseNoteBlock()
    data class Quote(val lines: List<String>) : ReleaseNoteBlock()
    data class Bullet(val text: String) : ReleaseNoteBlock()
    data class Paragraph(val text: String) : ReleaseNoteBlock()
}

private val GITHUB_ALERT_TAG = Regex("^\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]$", RegexOption.IGNORE_CASE)
private val HEADING_PREFIX = Regex("^(#{1,6})\\s+(.+)$")
private val BULLET_PREFIX = Regex("^(?:[-*+]|\\d+[.)])\\s+(.+)$")
private val QUOTE_PREFIX = Regex("^(?:>\\s*)+")
private val IMAGE_MD = Regex("!\\[[^]]*]\\([^)]*\\)")
private val LINK_MD = Regex("\\[([^]]+)]\\([^)]*\\)")
private val BARE_URL = Regex("https?://[^\\s)）\\]】>]+")
private const val EMPTY_NOTES_FALLBACK = "此版本未提供更新说明，可在手机下载页面查看发布信息。"

internal fun parseReleaseNoteBlocks(raw: String): List<ReleaseNoteBlock> {
    val lines = raw.lines()
    val blocks = mutableListOf<ReleaseNoteBlock>()
    var i = 0
    while (i < lines.size) {
        val trimmed = lines[i].trim()
        if (trimmed.isEmpty() || trimmed.startsWith("<")) {
            i++
            continue
        }
        if (trimmed.startsWith(">")) {
            val quoted = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoted += lines[i].trim().replace(QUOTE_PREFIX, "").trim()
                i++
            }
            val firstNonBlank = quoted.indexOfFirst { it.isNotEmpty() }
            if (firstNonBlank >= 0) {
                val alertMatch = GITHUB_ALERT_TAG.matchEntire(quoted[firstNonBlank])
                if (alertMatch != null) {
                    val kind = runCatching {
                        ReleaseAlertKind.valueOf(alertMatch.groupValues[1].uppercase())
                    }.getOrDefault(ReleaseAlertKind.NOTE)
                    val body = quoted.drop(firstNonBlank + 1).filter { it.isNotEmpty() && !it.startsWith("<") }
                    if (body.isNotEmpty()) blocks += ReleaseNoteBlock.Alert(kind, body)
                } else {
                    val body = quoted.filter { it.isNotEmpty() && !it.startsWith("<") }
                    if (body.isNotEmpty()) blocks += ReleaseNoteBlock.Quote(body)
                }
            }
            continue
        }
        val heading = HEADING_PREFIX.matchEntire(trimmed)
        if (heading != null) {
            blocks += ReleaseNoteBlock.Heading(heading.groupValues[2].trim(), heading.groupValues[1].length)
            i++
            continue
        }
        val bullet = BULLET_PREFIX.matchEntire(trimmed)
        if (bullet != null) {
            blocks += ReleaseNoteBlock.Bullet(bullet.groupValues[1].trim())
            i++
            continue
        }
        blocks += ReleaseNoteBlock.Paragraph(trimmed)
        i++
    }
    return blocks.ifEmpty { listOf(ReleaseNoteBlock.Paragraph(EMPTY_NOTES_FALLBACK)) }
}

private fun sanitizeInlineMarkdown(raw: String): String = raw
    .replace(IMAGE_MD, "")
    .replace(LINK_MD, "$1")
    .replace(BARE_URL, "")
    .replace(Regex("[ \\t]{2,}"), " ")
    .trim()

private fun buildNoteInlineText(raw: String, c: PrismColors, boldColor: Color = c.foreground): AnnotatedString {
    val cleaned = sanitizeInlineMarkdown(raw)
    return buildAnnotatedString {
        var i = 0
        while (i < cleaned.length) {
            when {
                cleaned.startsWith("**", i) -> {
                    val end = cleaned.indexOf("**", i + 2)
                    if (end > i + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = boldColor)) {
                            append(cleaned.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append("**"); i += 2
                    }
                }
                cleaned[i] == '`' -> {
                    val end = cleaned.indexOf('`', i + 1)
                    if (end > i + 1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = c.foreground,
                                background = c.foreground.copy(alpha = .09f),
                            ),
                        ) {
                            append(" ${cleaned.substring(i + 1, end)} ")
                        }
                        i = end + 1
                    } else {
                        append('`'); i++
                    }
                }
                else -> {
                    val nextBold = cleaned.indexOf("**", i).let { if (it < 0) cleaned.length else it }
                    val nextCode = cleaned.indexOf('`', i).let { if (it < 0) cleaned.length else it }
                    val next = minOf(nextBold, nextCode).coerceAtLeast(i + 1)
                    append(cleaned.substring(i, next))
                    i = next
                }
            }
        }
    }
}

@Composable
private fun ReleaseNotesBody(blocks: List<ReleaseNoteBlock>, modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    val bodyColor = c.foreground.copy(alpha = .86f)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is ReleaseNoteBlock.Alert -> {
                    val tint = block.kind.tint(c)
                    val cardShape = RoundedCornerShape(10.dp)
                    Row(
                        Modifier.fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(cardShape)
                            .background(tint.copy(alpha = .10f))
                            .border(1.dp, tint.copy(alpha = .28f), cardShape)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier.width(3.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(tint),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                block.kind.label,
                                color = tint,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            block.lines.forEach { line ->
                                Text(
                                    buildNoteInlineText(line, c),
                                    color = c.foreground.copy(alpha = .92f),
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                )
                            }
                        }
                    }
                }
                is ReleaseNoteBlock.Quote -> {
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier.width(2.dp)
                                .fillMaxHeight()
                                .background(c.line, RoundedCornerShape(1.dp)),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            block.lines.forEach { line ->
                                Text(
                                    buildNoteInlineText(line, c),
                                    color = c.muted,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                )
                            }
                        }
                    }
                }
                is ReleaseNoteBlock.Heading -> {
                    Text(
                        buildNoteInlineText(block.text, c),
                        color = c.foreground,
                        fontSize = if (block.level <= 2) 15.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = if (index > 0) 6.dp else 0.dp),
                    )
                }
                is ReleaseNoteBlock.Bullet -> {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            "•",
                            color = c.accent.copy(alpha = .88f),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            buildNoteInlineText(block.text, c),
                            color = bodyColor,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is ReleaseNoteBlock.Paragraph -> {
                    Text(
                        buildNoteInlineText(block.text, c),
                        color = bodyColor,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            }
        }
    }
}

internal fun readableNotes(raw: String): String = raw.lineSequence().map { line ->
    sanitizeInlineMarkdown(
        line.trim()
            .replace(QUOTE_PREFIX, "")
            .replace(Regex("^#{1,6}\\s+"), ""),
    )
        .replace("**", "")
        .replace("`", "")
}.filterNot { it.startsWith("<") || GITHUB_ALERT_TAG.matches(it) }
    .joinToString("\n")
    .replace(Regex("\n{3,}"), "\n\n")
    .trim()
    .ifBlank { EMPTY_NOTES_FALLBACK }
