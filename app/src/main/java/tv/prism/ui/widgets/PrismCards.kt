package tv.prism.ui.widgets

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.delay
import kotlin.math.sin
import tv.prism.library.Song
import tv.prism.catalog.SearchSuggestion
import tv.prism.ui.LocalDeviceProfile

/* An irregular comb of light, not a music visualiser: it stands for the strand the station was
   folded from. When the radio stream is live on Capable hardware, a gentle ~18fps breathing drift
   keeps the comb alive without pretending to FFT-sample audio. */
private const val SPECTRUM_FPS = 18L

@Composable fun AuraSpectrum(modifier: Modifier = Modifier, active: Boolean = true) {
    val c = LocalPrismColors.current
    val tier = LocalAuraVisualTier.current
    val moving = active && LocalAuraMotion.current && LocalPlaybackActive.current && tier != AuraVisualTier.Lite
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(moving, lifecycle) {
        if (!moving) return@LaunchedEffect
        val stepMs = 1_000L / SPECTRUM_FPS
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                phase.floatValue = android.os.SystemClock.uptimeMillis() / 1_000f
                delay(stepMs)
            }
        }
    }
    Canvas(modifier) {
        val bars = 26
        val step = size.width / bars
        val barWidth = step * .52f
        val t = if (moving) phase.floatValue else 0f
        for (i in 0 until bars) {
            val n = ((i * 37 + 11) % 17) / 16f
            val baseRatio = .16f + .84f * n
            val ratio = if (moving) (baseRatio * (1f + .18f * sin(t * 2.2f + i * .55f))).coerceIn(.14f, 1f) else baseRatio
            val h = size.height * ratio
            val alpha = if (active) .28f + .5f * ratio else .1f
            drawRoundRect(
                color = c.accent.copy(alpha = alpha),
                topLeft = Offset(i * step, size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

/** One home entry for the same continuous FM session used by discovery and the player. */
@Composable fun AuraRadioCard(active: Boolean, loading: Boolean, status: String, onPlay: () -> Unit,
                             modifier: Modifier = Modifier, onLongPress: (() -> Unit)? = null) {
    val c = LocalPrismColors.current
    val tier = LocalAuraVisualTier.current
    Column(modifier.auraFocus(PrismCardShape)
        .prismOpticalSurface(PrismCardShape, c, tier)
        .tvClickable(onPlay, onLongPress).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Glyph("radio", Modifier.size(18.dp), c.accent)
            Spacer(Modifier.width(7.dp))
            Text("极光电台", color = c.foreground, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
            Text(if (loading) "准备中" else if (active) "继续收听" else "确定开启", color = c.accent, fontSize = 11.sp, maxLines = 1)
        }
        Spacer(Modifier.height(2.dp))
        if (loading) PrismSkeletonLine("电台准备中", Modifier.width(140.dp).height(15.dp))
        else Text(status.ifBlank { "熟悉的旋律，穿插一些新发现" },
            color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        AuraSpectrum(Modifier.fillMaxWidth().height(18.dp), active = active && !loading)
    }
}

@Composable
internal fun AuraHotCard(
    title: String, onOpen: () -> Unit, modifier: Modifier = Modifier,
    status: String = "", loading: Boolean = false,
) {
    val c = LocalPrismColors.current
    val tier = LocalAuraVisualTier.current
    val shape = PrismCardShape
    Row(
        modifier.auraFocus(shape)
            .prismOpticalSurface(shape, c, tier)
            .tvClickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Glyph("trendUp", Modifier.size(22.dp), c.accent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("平台热榜", color = c.foreground, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (loading && title.isBlank()) {
                PrismSkeletonLine("榜单加载中", Modifier.width(104.dp).height(13.dp))
            } else {
                Text(title.ifBlank { status }, color = c.muted, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Glyph("chevR", Modifier.size(14.dp), c.muted)
    }
}

@Composable
internal fun prismSheetCaptionHeight(): Dp = with(LocalDensity.current) { 52.sp.toDp() } + 3.dp

@Composable
internal fun RecommendationSkeleton() {
    val captionHeight = prismSheetCaptionHeight()
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 12.dp)
            .semantics { contentDescription = "正在加载内容" },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(4) { index ->
            Column(Modifier.width(132.dp).padding(6.dp)) {
                PrismSkeletonLine("", Modifier.fillMaxWidth().aspectRatio(1f))
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier.fillMaxWidth().heightIn(min = captionHeight),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    PrismSkeletonLine("", Modifier.fillMaxWidth(if (index % 2 == 0) .84f else .74f).height(14.dp))
                    PrismSkeletonLine("", Modifier.fillMaxWidth(if (index % 2 == 0) .56f else .48f).height(14.dp))
                    PrismSkeletonLine("", Modifier.fillMaxWidth(.42f).height(12.dp))
                }
            }
        }
    }
}

/* A pay hint from the source, not a lock: it says why a track may refuse to resolve without
   the listener's own Cookie. Sources that do not expose a pay flag show nothing. */
@Composable
private fun VipBadge(modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(c.accent.copy(alpha = .16f))
        .border(1.dp, c.accent.copy(alpha = .32f), RoundedCornerShape(4.dp))
        .padding(horizontal = 4.dp, vertical = 1.dp)) {
        Text("VIP", color = c.accent, fontSize = 12.sp, letterSpacing = .6.sp, maxLines = 1)
    }
}

@Composable fun PrismSongRow(song: Song, index: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    var focused by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().height(52.dp)
        .onFocusChanged { focused = it.isFocused }
        .prismRowVisual(focused = focused, cornerRadius = 8.dp)
        .tvClickable(onClick = onClick).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("%02d".format(index + 1), color = c.muted, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"), modifier = Modifier.width(35.dp))
        CoverArt(song, Modifier.size(42.dp), sampleSize = 128)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(song.title, color = c.foreground, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).focusedMarquee(focused))
                if (song.isVip) { Spacer(Modifier.width(6.dp)); VipBadge() }
            }
            Text(song.artist, color = c.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlatformIcon(song.platform, Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(song.album, color = c.muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.width(130.dp), overflow = TextOverflow.Ellipsis)
    }
}

/** One cover card on a shelf. The whole tile is the target, not a button under it. */
@Composable
fun PrismCoverCard(song: Song, index: Int, onClick: () -> Unit, modifier: Modifier = Modifier, current: Boolean = false, onLongPress: (() -> Unit)? = null) {
    val c = LocalPrismColors.current
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .width(132.dp)
            .auraFocus(PrismCardShape)
            .onFocusChanged { focused = it.isFocused }
            .clip(PrismCardShape)
            .background(if (focused) c.accent.copy(alpha = .12f) else Color.Transparent)
            .tvClickable(onClick, onLongPress)
            .padding(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            CoverArt(song, Modifier.fillMaxSize().border(0.5.dp, c.foreground.copy(alpha = .08f), RoundedCornerShape(10.dp)), 10.dp, sampleSize = 280)
            if (current) Box(
                Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(50))
                    .background(c.panel.copy(alpha = .86f))
                    .border(1.dp, c.accent.copy(alpha = .35f), RoundedCornerShape(50))
                    .padding(horizontal = 7.dp, vertical = 5.dp),
            ) { NowPlayingBars(c.accent, height = 11.dp, barWidth = 2.dp) }
        }
        Spacer(Modifier.height(8.dp))
        Text(song.title, color = c.foreground, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.focusedMarquee(focused))
        Spacer(Modifier.height(2.dp))
        Text(song.artist.ifBlank { "未知" }, color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}


/** The control 管理模式 puts in front of every row and card. Empty when unselected so the
    list still reads as a list while you browse for what to remove. */
@Composable
fun PrismCheckmark(checked: Boolean, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(size * .3f)
    Box(modifier.size(size).clip(shape)
        .background(if (checked) c.accent else Color.Transparent)
        .border(if (checked) 0.dp else 1.dp, c.muted.copy(alpha = .55f), shape),
        contentAlignment = Alignment.Center) {
        if (checked) Glyph("check", Modifier.size(size * .76f), c.onAccent)
    }
}

/** A recommended sheet: same tile as a song card, but the subtitle is the source. */
@Composable
fun PrismSheetCard(title: String, artwork: String, subtitle: String, modifier: Modifier = Modifier,
                   selected: Boolean? = null, portrait: Boolean = false, onLongPress: (() -> Unit)? = null, shelfFocused: Boolean? = null, onShelfFocusChanged: (Boolean) -> Unit = {}, artworkIcon: String? = null, compactCaption: Boolean = false, onClick: () -> Unit) {
    val c = LocalPrismColors.current
    val tier = LocalAuraVisualTier.current
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val highlighted = shelfFocused ?: focused
    val shelfBorder = when {
        shelfFocused == true || (shelfFocused != null && selected == true) -> if (tier == AuraVisualTier.Lite) {
            Modifier.border(2.dp, c.accent, PrismCardShape)
        } else {
            Modifier.border(
                1.8.dp,
                Brush.linearGradient(
                    0f to lerp(c.accent, Color.White, .26f).copy(alpha = .96f),
                    .55f to c.accent.copy(alpha = .88f),
                    1f to c.accent.copy(alpha = .65f),
                ),
                PrismCardShape,
            )
        }
        shelfFocused != null && hovered -> Modifier.border(if (tier == AuraVisualTier.Lite) 2.dp else 1.8.dp, c.accent.copy(alpha = .45f), PrismCardShape)
        selected == true -> Modifier.border(1.dp, c.accent, PrismCardShape)
        else -> Modifier
    }
    Column(
        modifier.width(132.dp)
            .then(if (shelfFocused == null) Modifier.auraFocus(PrismCardShape) else Modifier.hoverable(interaction))
            .onFocusChanged {
                if (shelfFocused == null) focused = it.isFocused else onShelfFocusChanged(it.isFocused)
            }
            .clip(PrismCardShape)
            .background(if (highlighted || selected == true) c.accent.copy(alpha = .12f) else Color.Transparent)
            .then(shelfBorder)
            .tvClickable(onClick, onLongPress)
            .padding(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            Box(Modifier.matchParentSize().clip(if (portrait) CircleShape else RoundedCornerShape(10.dp))) {
                if (artworkIcon == null) MusicArtwork(title, artwork, Modifier.matchParentSize(), sampleSize = 280)
                else Box(Modifier.matchParentSize().background(c.accent.copy(alpha = .09f)), contentAlignment = Alignment.Center) {
                    Glyph(artworkIcon, Modifier.size(34.dp), c.accent)
                }
            }
            if (selected != null) PrismCheckmark(selected, Modifier.align(Alignment.TopEnd).padding(6.dp), 22.dp)
        }
        Spacer(Modifier.height(8.dp))
        if (compactCaption) {
            Text(title, color = c.foreground, fontSize = 14.sp, lineHeight = 18.sp,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().focusedMarquee(highlighted), textAlign = TextAlign.Center)
            return@Column
        }
        // Keep the caption together; short titles leave space below the source, not between.
        val captionHeight = prismSheetCaptionHeight()
        Column(
            Modifier.fillMaxWidth().heightIn(min = if (portrait) 0.dp else captionHeight),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(title, color = c.foreground, fontSize = if (portrait) 15.sp else 14.sp,
                fontWeight = FontWeight.Medium, lineHeight = if (portrait) 20.sp else 18.sp,
                maxLines = if (portrait) 1 else 2, overflow = TextOverflow.Ellipsis,
                modifier = if (portrait) Modifier.focusedMarquee(highlighted) else Modifier)
            Text(subtitle, color = c.muted, fontSize = 12.sp, lineHeight = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Section header: name, count, and the way out. */
@Composable
fun PrismShelfHeader(
    title: String, count: Int?, action: String, onAction: () -> Unit, actionFocus: FocusRequester? = null,
    actionEdges: Modifier = Modifier, actionIcon: String? = null, primaryAction: Boolean = false,
    countUnit: String = "首",
) {
    val c = LocalPrismColors.current
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = c.foreground, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text("$count $countUnit", color = c.muted, fontSize = 12.sp)
        }
        Spacer(Modifier.weight(1f))
        /* The action sits flush against the page's clipped edge; its focus scale would push
           the ring past the clip, so keep a small inset the scale can live inside. */
        if (action.isNotBlank()) PrismAction(action, onAction, (if (actionFocus != null) Modifier.focusRequester(actionFocus) else Modifier).then(actionEdges).padding(end = 6.dp), icon = actionIcon, primary = primaryAction)
    }
}

/** Empty collection: the sentence and its way out sit together, at one fixed
    spot with one fixed padding. Each tab used to lay out its own version, so
    switching tabs made the hint jump sideways and up/down. */
@Composable
fun PrismEmptyState(hint: String, action: String? = null, onAction: (() -> Unit)? = null, actionModifier: Modifier = Modifier,
                    centered: Boolean = false) {
    val c = LocalPrismColors.current
    Column(if (centered) Modifier.fillMaxWidth().padding(top = 84.dp) else Modifier.padding(start = 6.dp, top = 4.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Text(hint, color = c.muted, fontSize = if (centered) 15.sp else 12.sp,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(if (centered) 18.dp else 10.dp))
            PrismAction(action, onAction, actionModifier, primary = centered)
        }
    }
}

/* Selected is a quiet fill, not gold: on this page gold means focus or the primary action. */
@Composable
fun PrismLibraryTab(label: String, count: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
                    onLongPress: (() -> Unit)? = null) {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(50)
    Row(modifier.height(42.dp).auraFocus(shape, 1f).clip(shape)
        .background(if (selected) c.foreground.copy(alpha = .10f) else Color.Transparent)
        .semantics { this.selected = selected }
        .tvClickable(onClick, onLongPress)
        .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = if (selected) c.foreground else c.muted, fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
        if (count > 0) Text("$count", color = if (selected) c.accent else c.muted.copy(alpha = .7f), fontSize = 11.sp, maxLines = 1)
    }
}

@Composable private fun AuraChip(text: String, modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    Box(modifier.border(1.dp, c.line.copy(alpha = .8f), RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 4.dp)) {
        Text(text, color = c.muted, fontSize = 11.sp, letterSpacing = 0.4.sp, maxLines = 1)
    }
}

@Composable
fun PrismHero(
    song: Song?, onContinue: () -> Unit,
    continueAnchor: FocusAnchor? = null,
    modifier: Modifier = Modifier,
    hasSources: Boolean = true,
    favorite: Boolean = false,
    playing: Boolean = false,
    onLongPress: (() -> Unit)? = null,
) {
    val c = LocalPrismColors.current
    val tier = LocalAuraVisualTier.current
    val motion = LocalAuraMotion.current
    val shape = RoundedCornerShape(18.dp)
    val ambience = rememberAmbience(song)
    val targetWash = remember(song?.key, ambience) {
        if (song == null) null else ambience.firstOrNull()?.let { Color(it) }
    }
    val heroWash by animateColorAsState(
        targetWash ?: Color.Transparent,
        tween(if (tier == AuraVisualTier.Lite || !motion) 0 else 650, easing = FastOutSlowInEasing),
        label = "hero wash",
    )
    /* Home keeps a rail to the right of this card, so the card is never as wide as it looks in
       a design mock. The card itself is the control. The progress rail lives in the mini
       player only; repeating it here made two bars say the same thing, so the hero says it
       with a moving note and a saved marker instead. */
    BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = 172.dp)) {
        val compact = maxWidth < 470.dp
        var focused by remember { mutableStateOf(false) }
        Box(
            (if (continueAnchor != null) Modifier.focusAnchor(continueAnchor) else Modifier)
                .fillMaxWidth().heightIn(min = 172.dp)
                /* The page clips its bounds, so any scale would push the rounded corner and the
                   focus ring past the clip edge at top-left. The ring alone must carry focus. */
                .auraFocus(shape, 1f)
                .onFocusChanged { focused = it.isFocused }
                .prismOpticalSurface(shape, c, tier, washColor = if (heroWash.alpha > .01f) heroWash else null)
                .semantics {
                    contentDescription = when {
                        song != null -> "继续播放 ${song.title}"
                        hasSources -> "探索音乐"
                        else -> "连接音乐世界"
                    }
                }
                .tvClickable(onContinue, onLongPress),
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 172.dp)
                    .padding(start = if (compact) 22.dp else 26.dp, end = 16.dp, top = 20.dp, bottom = 20.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(song?.title ?: "让音乐，有光。", color = c.foreground, fontSize = if (compact) 27.sp else 34.sp, lineHeight = if (compact) 34.sp else 42.sp,
                        fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.focusedMarquee(song != null && focused))
                    Spacer(Modifier.height(6.dp))
                    /* The source is the last word on this line, so its icon belongs right after it —
                       in the play row below the icon only repeated what the text already says. */
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            song?.let { s -> listOfNotNull(s.artist.takeIf(String::isNotBlank),
                                s.album.takeIf { it.isNotBlank() && it != s.title }, s.sourceLabel).joinToString(" · ") }
                                ?: "把喜欢的声音，留给此刻的自己。",
                            color = c.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        if (song != null) {
                            Spacer(Modifier.width(7.dp))
                            PlatformIcon(song.platform, Modifier.size(15.dp))
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    if (song != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NowPlayingBars(if (playing) c.accent else c.muted, height = 14.dp, barWidth = 2.5.dp, active = playing)
                            Spacer(Modifier.width(9.dp))
                            Text(if (playing) "正在播放" else "继续播放", color = if (playing) c.accent else c.muted, fontSize = 11.sp, letterSpacing = .4.sp)
                            if (favorite) {
                                Spacer(Modifier.weight(1f))
                                /* A saved song is a state, not a task: a filled heart says it
                                   without another focus target. Toggling stays in the player
                                   and the mini bar. */
                                Glyph("heartFilled", Modifier.size(18.dp), c.accent)
                            }
                        }
                    } else {
                        Text(if (hasSources) "探索音乐  →" else "连接音乐世界  →", color = c.accent, fontSize = 12.sp, letterSpacing = .4.sp)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(if (compact) 104.dp else 124.dp), contentAlignment = Alignment.Center) {
                    if (song != null) {
                        CoverArt(song, Modifier.fillMaxSize(.9f), 12.dp, sampleSize = 320)
                    } else {
                        AuraOrbit(Modifier.fillMaxSize())
                        AuraMark(Modifier.fillMaxSize(.8f))
                    }
                }
            }
        }
    }
}

@Composable fun AuraEmptyState(title: String, detail: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    Row(modifier.fillMaxWidth().padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        AuraMark(Modifier.size(58.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.foreground, fontSize = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text(detail, color = c.muted, fontSize = 12.sp)
        }
        Spacer(Modifier.width(20.dp))
        PrismAction(action, onAction)
    }
}

@Composable
fun PrismChartCard(title: String, artwork: String, preview: List<Song>, modifier: Modifier = Modifier, onLongPress: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = LocalPrismColors.current
    val tier = LocalAuraVisualTier.current
    Row(modifier.height(132.dp).auraFocus(PrismCardShape)
        .prismOpticalSurface(PrismCardShape, c, tier)
        .tvClickable(onClick, onLongPress).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        MusicArtwork(
            title = title,
            artwork = artwork,
            modifier = Modifier.size(76.dp).clip(RoundedCornerShape(10.dp)),
            sampleSize = 192,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("榜单", color = c.accent, fontSize = 10.sp)
            Spacer(Modifier.height(6.dp))
            Text(title, color = c.foreground, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            preview.take(3).forEachIndexed { index, song ->
                Text("${index + 1}  ${song.title} · ${song.artist}", color = c.muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun PrismQueueRow(song: Song, index: Int, current: Boolean, modifier: Modifier = Modifier, onLongPress: (() -> Unit)? = null, favorite: Boolean = false, showMv: Boolean = false, subtitle: String = song.artist, onClick: () -> Unit) {
    val c = LocalPrismColors.current
    var focused by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().height(52.dp).onFocusChanged { focused = it.isFocused }
        .prismRowVisual(focused = focused, persistentLight = if (current) .48f else 0f, cornerRadius = 8.dp)
        .tvClickable(onClick, onLongPress).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (current) Box(Modifier.width(28.dp)) { NowPlayingBars(c.accent) }
        else Text("%02d".format(index + 1), Modifier.width(28.dp), color = if (focused) c.accent else c.muted, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
        CoverArt(song, Modifier.size(38.dp), 6.dp, sampleSize = 128)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(song.title, color = if (current) c.accent else c.foreground, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).focusedMarquee(focused))
                if (showMv && song.hasMv) {
                    Spacer(Modifier.width(6.dp))
                    Row(Modifier.border(1.dp, c.accent.copy(alpha = .45f), RoundedCornerShape(3.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph("mv", Modifier.size(10.dp), c.accent)
                        Spacer(Modifier.width(2.dp))
                        Text("MV", color = c.accent, fontSize = 10.sp, letterSpacing = .3.sp)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PlatformIcon(song.platform, Modifier.size(12.dp))
                Text(subtitle, Modifier.weight(1f), color = c.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
            if (favorite) Glyph("heartFilled", Modifier.size(18.dp).semantics { contentDescription = "已收藏" }, c.accent)
        }
        Text(song.durationLabel, Modifier.width(44.dp), color = c.muted, fontSize = 11.sp, style = TextStyle(fontFeatureSettings = "tnum"), textAlign = TextAlign.End, maxLines = 1)
    }
}

/* ─────────────────────────────────────────────────────────────────────────────
   Table primitives.

   The library used to be `PrismSongRow` with no columns: a title, an artist, a
   platform icon and an album squeezed into whatever space was left. You could
   not scan down a column, which is the only reason a table exists. These three
   composables share one set of column widths so the header and the rows line up
   — the alignment is the feature, not the decoration.
   ───────────────────────────────────────────────────────────────────────────── */

private val ColIndex = 34.dp
private val ColCover = 38.dp
private val ColGap = 10.dp
private val ColFav = 26.dp
private val ColSource = 58.dp
/* 音质标签固定槽位：标签出现或消失都不挤窄标题列。 */
private val ColQuality = 46.dp
private val ColMore = 28.dp

/**
 * The head of an artist/album/playlist page: the source's own image, the name, a short
 * introduction, and the actions that belong to the subject. Text sits on a dark scrim so a
 * bright photo never swallows it, and the actions stay inside the card instead of floating
 * in a separate toolbar row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrismDetailHero(
    title: String,
    eyebrow: String,
    meta: String,
    description: String,
    artwork: String,
    modifier: Modifier = Modifier,
    portrait: Boolean = false,
    onBack: (() -> Unit)? = null,
    onActionsFocusChanged: (Boolean) -> Unit = {},
    actions: @Composable RowScope.() -> Unit,
) {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(20.dp)
    val hasArt = artwork.startsWith("http://") || artwork.startsWith("https://")
    val artSource = rememberCoverArtworkSource(artwork, sampleSize = null)
    val currentOnBack by rememberUpdatedState(onBack)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val compact = maxWidth < 640.dp
        Box(
            Modifier.fillMaxWidth()
                .then(if (compact) Modifier.heightIn(min = 248.dp) else Modifier.height(248.dp))
                .clip(shape),
        ) {
            Box(Modifier.matchParentSize().clip(shape).background(Brush.linearGradient(listOf(c.panel, c.background))))
            if (hasArt) {
                AsyncImage(
                    model = coverRequest(artSource.url, sampleSize = null, placeholderCacheKey = artSource.placeholderCacheKey),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize().graphicsLayer { alpha = .55f },
                    onError = { artSource.fallbackOnError() },
                )
            }
            Box(Modifier.matchParentSize().clip(shape).background(
                Brush.horizontalGradient(listOf(c.background.copy(alpha = .94f), c.background.copy(alpha = .72f), c.background.copy(alpha = .18f))),
            ))
            Box(Modifier.matchParentSize().clip(shape).background(
                Brush.verticalGradient(listOf(Color.Transparent, c.background.copy(alpha = .55f))),
            ))
            Box(Modifier.matchParentSize().border(1.dp,
                Brush.linearGradient(0f to c.accent.copy(alpha = .28f), .45f to Color.Transparent, 1f to Color.Transparent), shape))
            val bodyContent = @Composable { bodyMod: Modifier ->
                Column(bodyMod) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (onBack != null) {
                            Box(
                                Modifier.heightIn(min = 32.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.panel.copy(alpha = .72f))
                                    .border(1.dp, c.foreground.copy(alpha = .14f), RoundedCornerShape(999.dp))
                                    .focusProperties { canFocus = false }
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = "返回"
                                        onClick(label = "返回") { currentOnBack?.invoke(); true }
                                    }
                                    .pointerInput(Unit) { detectTapGestures { currentOnBack?.invoke() } }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Glyph("back", Modifier.size(14.dp), c.foreground)
                                    Text("返回", color = c.foreground, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        Text(eyebrow, color = c.accent, fontSize = 10.sp, letterSpacing = 2.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(title, color = c.foreground, fontSize = if (compact) 28.sp else 34.sp, lineHeight = if (compact) 34.sp else 42.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (meta.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(meta, color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (description.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(description, color = c.foreground.copy(alpha = .76f), fontSize = 12.sp, lineHeight = 18.sp,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    if (compact) {
                        Spacer(Modifier.height(16.dp))
                        FlowRow(
                            Modifier.fillMaxWidth().onFocusChanged { onActionsFocusChanged(it.hasFocus) },
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            content = actions,
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                        Row(
                            Modifier.onFocusChanged { onActionsFocusChanged(it.hasFocus) },
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            content = actions,
                        )
                    }
                }
            }
            if (compact) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 22.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    bodyContent(Modifier.weight(1f))
                }
            } else {
                Row(Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 22.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    bodyContent(Modifier.weight(1f).fillMaxHeight())
                    if (hasArt) {
                        Spacer(Modifier.width(24.dp))
                        Box(Modifier.size(150.dp).clip(if (portrait) CircleShape else RoundedCornerShape(14.dp))
                            .background(c.panel).border(1.dp, c.accent.copy(alpha = .25f), if (portrait) CircleShape else RoundedCornerShape(14.dp))) {
                            AsyncImage(
                                model = coverRequest(artSource.url, sampleSize = null, placeholderCacheKey = artSource.placeholderCacheKey),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                onError = { artSource.fallbackOnError() },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PrismPageHead(title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    val c = LocalPrismColors.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        if (maxWidth < 700.dp) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    title,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    content = trailing,
                )
            }
        } else {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.Bottom) {
                Text(
                    title,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, content = trailing)
            }
        }
    }
}

/* No duration column: on a TV the row is scanned for title, album and source, while the
   player owns elapsed/remaining time. The freed width goes to the title. */
@Composable
fun PrismTrackHeader(modifier: Modifier = Modifier, managing: Boolean = false) {
    val c = LocalPrismColors.current
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (managing) Box(Modifier.width(ColIndex)) { PrismCheckmark(false, Modifier.align(Alignment.CenterStart), 16.dp) }
        else Text("#", Modifier.width(ColIndex), color = c.muted, fontSize = 10.sp)
        Spacer(Modifier.width(ColCover + ColGap))
        Text("标题", Modifier.weight(1.5f), color = c.muted, fontSize = 10.sp)
        Text("专辑", Modifier.weight(1f), color = c.muted, fontSize = 10.sp, maxLines = 1)
        Spacer(Modifier.width(ColFav))
        Text("来源", Modifier.width(ColSource), color = c.muted, fontSize = 10.sp)
        Spacer(Modifier.width(ColQuality))
        Spacer(Modifier.width(ColMore))
    }
}

/** One row of a real table. `index` is the position in THIS list. */
@Composable
fun PrismTrackRow(song: Song, index: Int, onClick: () -> Unit, modifier: Modifier = Modifier, current: Boolean = false,
                  qualityTag: String? = null, showMv: Boolean = true, favorite: Boolean = false, onFocus: () -> Unit = {}, onLongPress: (() -> Unit)? = null,
                  selected: Boolean? = null, showAlbum: Boolean = true, highlight: String = "", showSource: Boolean = true,
                  rowHeight: Dp = 56.dp, showDuration: Boolean = false) {
    val c = LocalPrismColors.current
    val touchFirst = LocalDeviceProfile.current.touchFirst
    var focused by remember { mutableStateOf(false) }
    val rowInteraction = remember { MutableInteractionSource() }
    val rowHovered by rowInteraction.collectIsHoveredAsState()
    val lit = focused || current || selected == true
    Row(
        modifier.fillMaxWidth().height(rowHeight)
            .hoverable(rowInteraction)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .prismRowVisual(
                focused = focused,
                persistentLight = if (selected == true) .85f else if (current) .45f else 0f,
                cornerRadius = 10.dp,
            )
            .then(if (showDuration) Modifier.drawBehind {
                if (!lit) drawLine(c.line.copy(alpha = .50f),
                    Offset(46.dp.toPx(), size.height - 1f), Offset(size.width - 12.dp.toPx(), size.height - 1f),
                    strokeWidth = .5.dp.toPx())
            } else Modifier)
            .tvClickable(onClick, onLongPress)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected != null) Box(Modifier.width(ColIndex)) { PrismCheckmark(selected, Modifier.align(Alignment.CenterStart)) }
        else if (current) Box(Modifier.width(ColIndex)) { NowPlayingBars(c.accent) }
        else Text(remember(index) { (index + 1).toString().padStart(2, '0') }, Modifier.width(ColIndex), color = if (lit) c.accent else c.muted, fontSize = 11.sp, style = TextStyle(fontFeatureSettings = "tnum"))
        CoverArt(song, Modifier.size(ColCover), 8.dp, sampleSize = 128)
        Spacer(Modifier.width(ColGap))
        Column(Modifier.weight(1.5f).padding(end = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(trackMatchText(song.title, highlight, c.accent), color = c.foreground, fontSize = if (showDuration) 16.sp else 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).focusedMarquee(focused))
                if (song.isVip) { Spacer(Modifier.width(6.dp)); VipBadge() }
            }
            Text(trackMatchText(song.artist.ifBlank { "未知" }, highlight, c.accent), color = c.muted, fontSize = if (showDuration) 13.sp else 12.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showAlbum) Text(song.album.ifBlank { "—" }, Modifier.weight(1f), color = c.muted, fontSize = if (showDuration) 13.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.width(ColFav), contentAlignment = Alignment.Center) {
            if (favorite) {
                Glyph(
                    "heartFilled",
                    Modifier.size(15.dp).semantics { contentDescription = "已收藏" },
                    c.accent.copy(alpha = if (focused) 1f else .85f),
                )
            }
        }
        if (showSource) Box(Modifier.width(ColSource), contentAlignment = Alignment.CenterStart) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformIcon(song.platform, Modifier.size(18.dp))
                if (showMv && song.hasMv) {
                    Spacer(Modifier.width(5.dp))
                    Row(Modifier.border(1.dp, c.accent.copy(alpha = .45f), RoundedCornerShape(3.dp))
                        .padding(horizontal = 3.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph("mv", Modifier.size(10.dp), c.accent)
                        Spacer(Modifier.width(2.dp))
                        Text("MV", color = c.accent, fontSize = 10.sp, letterSpacing = .3.sp)
                    }
                }
            }
        }
        val tagWidth = if (showDuration) 126.dp else if (showSource) ColQuality else ColSource + ColQuality
        if (qualityTag != null) {
            Box(Modifier.width(tagWidth), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.border(1.dp, c.accent.copy(alpha = .42f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp)) {
                    Text(qualityTag, color = c.accent, fontSize = if (showDuration) 11.sp else 10.sp, letterSpacing = .4.sp, maxLines = 1)
                }
            }
        } else Spacer(Modifier.width(tagWidth))
        if (showDuration) {
            Text(remember(song) { song.durationLabel }, Modifier.width(62.dp), color = c.muted,
                fontSize = 13.sp, maxLines = 1, textAlign = TextAlign.End,
                style = TextStyle(fontFeatureSettings = "tnum"))
        }
        Box(Modifier.width(ColMore), contentAlignment = Alignment.CenterEnd) {
            if (onLongPress != null && selected == null && (touchFirst || rowHovered)) {
                val currentLongPress by rememberUpdatedState(onLongPress)
                Box(
                    Modifier.wrapContentSize(Alignment.Center, unbounded = true)
                        .size(48.dp)
                        .focusProperties { canFocus = false }
                        .clip(CircleShape)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "更多操作"
                            onClick { currentLongPress(); true }
                        }
                        .pointerInput(Unit) { detectTapGestures { currentLongPress() } },
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(
                        "more",
                        Modifier.size(16.dp),
                        if (rowHovered) c.foreground.copy(alpha = .85f) else c.muted.copy(alpha = .5f),
                    )
                }
            }
        }
    }
}

@Composable
private fun trackMatchText(value: String, term: String, accent: Color) = remember(value, term, accent) {
    buildAnnotatedString {
        append(value)
        if (term.isNotBlank()) {
            val start = value.indexOf(term, ignoreCase = true)
            if (start >= 0) addStyle(SpanStyle(color = accent), start, start + term.length)
        }
    }
}

/** A suggestion is a promise: OK starts that search, no second field to confirm. */
@Composable
fun PrismSuggestionRow(term: String, badge: String, onClick: () -> Unit, modifier: Modifier = Modifier,
                       artwork: String = "", subtitle: String = "") {
    val c = LocalPrismColors.current
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().height(if (subtitle.isNotBlank() || artwork.isNotBlank()) 54.dp else 46.dp)
            .onFocusChanged { focused = it.isFocused }
            .prismRowVisual(focused = focused, cornerRadius = 10.dp)
            .semantics { contentDescription = "$term，$badge，确定即搜索" }
            .tvClickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (artwork.isNotBlank()) Box(Modifier.size(38.dp).clip(RoundedCornerShape(6.dp)).background(c.panel)) {
            Glyph("music", Modifier.align(Alignment.Center).size(17.dp), c.muted)
            AsyncImage(coverRequest(artwork, sampleSize = 128), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else Glyph(if (badge == "历史") "history" else "search", Modifier.size(15.dp), if (focused) c.accent else c.muted)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(term, color = c.foreground, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Text(subtitle, color = c.muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(badge, color = c.muted, fontSize = 10.sp)
        Spacer(Modifier.width(12.dp))
        Text(if (focused) "确定搜索" else "", Modifier.width(52.dp), color = c.accent, fontSize = 10.sp, textAlign = TextAlign.End)
    }
}

@Composable
internal fun PrismSearchSuggestionCard(item: SearchSuggestion, type: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    val tier = LocalAuraVisualTier.current
    val imageShape = if (type == "artist") CircleShape else RoundedCornerShape(10.dp)
    var loaded by remember(item.artwork) { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .height(84.dp)
            .keepFocusVisible()
            .auraFocus(PrismCardShape, scale = 1.022f)
            .onFocusChanged { focused = it.isFocused }
            .prismOpticalSurface(PrismCardShape, c, tier)
            .tvClickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(imageShape)
                .background(c.accent.copy(alpha = .12f))
                .border(0.5.dp, c.accent.copy(alpha = .18f), imageShape),
            contentAlignment = Alignment.Center,
        ) {
            if (!loaded) Text(item.title.take(1), color = c.accent, fontSize = 24.sp, fontWeight = FontWeight.Medium)
            if (item.artwork.isNotBlank()) {
                AsyncImage(
                    model = coverRequest(item.artwork, sampleSize = 192, crossfadeMs = 140),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onSuccess = { loaded = true },
                    onError = { loaded = false },
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                item.title,
                color = c.foreground,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.focusedMarquee(focused),
            )
            Text(
                item.subtitle.ifBlank { when (type) { "artist" -> "搜索歌手作品"; "album" -> "搜索专辑"; else -> "搜索歌单" } },
                color = c.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.accent.copy(alpha = .10f))
                    .padding(horizontal = 6.dp, vertical = 1.5.dp),
            ) {
                Text(item.badge, color = c.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun HomeSourceGuide(installed: Boolean, actionModifier: Modifier, helpModifier: Modifier, onAdd: () -> Unit, onHelp: () -> Unit) {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(18.dp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(lerp(c.panel, c.glow, .06f), c.panel)), shape)
            .border(1.dp, c.line, shape).padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Spacer(Modifier.size(5.dp).background(c.accent, CircleShape))
                    Text("欢迎来到 PrismAura", color = c.accent, fontSize = 12.sp, letterSpacing = .6.sp)
                }
                Text(if (installed) "启用音源，继续听歌" else "先添加音源，开始听歌",
                    color = c.foreground, fontSize = 28.sp, letterSpacing = (-.6).sp, fontWeight = FontWeight.Medium)
                Text(if (installed) "已安装的音源均已停用，可在设置中重新启用。"
                    else "音源连接音乐服务。添加后，就能探索它提供的歌曲和歌单。",
                    color = c.muted, fontSize = 14.sp)
                Spacer(Modifier.height(3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrismAction(if (installed) "管理音源" else "添加音源", onAdd, actionModifier, primary = true)
                    PrismAction(if (installed) "查看使用指南" else "我还没有音源", onHelp, helpModifier)
                }
            }
            GuideRecordSleeve()
        }
        if (!installed) {
            Text("三步开始听歌", color = c.foreground, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GuideStep("01", "找到可信的音源", "到可信的 MusicFree 插件作者主页，复制插件或订阅地址。")
                GuideStep("02", "添加到电视", "进入设置 → 音源。长地址可以用手机扫码代填。")
                GuideStep("03", "开始探索音乐", "打开搜索，输入歌名或歌手，选中歌曲按确定播放。")
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = .65f)))
            Column(Modifier.padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("音源是什么？", color = c.accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("音源是帮 PrismAura 从音乐服务里找歌、播放歌曲的插件。添加时请用插件作者提供的地址。",
                    color = c.foreground, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
}

@Composable
private fun RowScope.GuideStep(number: String, title: String, detail: String) {
    val c = LocalPrismColors.current
    Row(Modifier.weight(1f).fillMaxHeight().background(c.panel, RoundedCornerShape(12.dp))
        .border(1.dp, c.line.copy(alpha = .75f), RoundedCornerShape(12.dp)).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(26.dp).background(lerp(c.panel, c.glow, .16f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center) {
            Text(number, color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = c.foreground, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(detail, color = c.muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun GuideRecordSleeve() {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.size(158.dp, 134.dp).clip(shape).background(c.panel)
        .border(1.dp, lerp(c.line, c.glow, .18f), shape)) {
        Canvas(Modifier.fillMaxSize()) {
            val unit = size.height / 190f
            val disc = center.copy(y = center.y - 10 * unit)
            drawRect(Brush.radialGradient(listOf(lerp(c.panel, c.glow, .24f), c.panel), disc, 132 * unit))
            for (r in listOf(70f, 87.5f)) {
                drawCircle(c.glow.copy(alpha = if (r == 70f) .33f else .2f), r * unit, center, style = Stroke(unit))
            }
            drawCircle(Brush.radialGradient(listOf(c.glow.copy(alpha = .45f), Color.Transparent), disc, 65 * unit), 65 * unit, disc)
            drawCircle(lerp(c.panel, c.line, .28f), 41.5f * unit, disc)
            for (r in 5..40 step 5) drawCircle(c.muted.copy(alpha = .22f), r * unit, disc, style = Stroke(unit))
            drawCircle(c.glow, 41.5f * unit, disc, style = Stroke(unit))
            drawCircle(Brush.radialGradient(listOf(c.accent, Color.Transparent), disc, 20 * unit), 20 * unit, disc)
            drawCircle(c.accent, 10 * unit, disc)
        }
        Text("YOUR MUSIC, YOUR WAY", Modifier.align(Alignment.Center).offset(y = 39.dp),
            color = c.accent, fontSize = 8.sp, letterSpacing = 1.sp)
    }
}
