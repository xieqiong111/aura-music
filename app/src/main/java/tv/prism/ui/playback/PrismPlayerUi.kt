package tv.prism.ui.playback

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.os.ConfigurationCompat
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import android.graphics.Bitmap
import coil.size.Size as CoilSize
import coil.transform.Transformation
import tv.prism.lyrics.LyricCue
import tv.prism.library.Song
import tv.prism.ui.LocalDeviceProfile
import tv.prism.ui.miniPlayerShortcutHint
import tv.prism.ui.widgets.ApplyPrismDialogWindow
import tv.prism.ui.widgets.PrismDialog
import tv.prism.ui.widgets.prismSafeDrawingPadding
import tv.prism.ui.widgets.AuraVisualTier
import tv.prism.ui.widgets.LocalPrismColors
import tv.prism.ui.widgets.LocalAuraMotion
import tv.prism.ui.widgets.LocalAuraVisualTier
import tv.prism.ui.widgets.PrismColors
import tv.prism.ui.widgets.PrismConfirmKeys
import tv.prism.ui.widgets.PrismPagePadding
import tv.prism.ui.widgets.auraFocus
import tv.prism.ui.widgets.CoverArt
import tv.prism.ui.widgets.prismOpticalSurface
import tv.prism.ui.widgets.prismRowVisual
import tv.prism.ui.widgets.rememberAmbience
import tv.prism.lyrics.LyricLine
import tv.prism.lyrics.LyricStatus
import tv.prism.playback.AudioBadgeChip
import tv.prism.playback.PlaybackPhase
import tv.prism.playback.PlaybackMode
import tv.prism.playback.PlayerAudioBadges
import tv.prism.playback.audioQualityLabel
import tv.prism.playback.audioStreamBadge
import tv.prism.lyrics.lineIndexAt
import tv.prism.ui.widgets.requestAfterScroll
import tv.prism.ui.widgets.AuraBrand
import tv.prism.ui.widgets.AuraOrbit
import tv.prism.ui.widgets.tvClickable
import tv.prism.ui.widgets.Glyph
import tv.prism.sources.MusicPlatform
import tv.prism.ui.widgets.PlatformIcon
import tv.prism.ui.widgets.AuraProgress
import tv.prism.lyrics.LyricCalibration
import tv.prism.lyrics.LyricProbe
import tv.prism.lyrics.LyricProbeState
import tv.prism.lyrics.LyricSources
import tv.prism.ui.widgets.LocalMarqueeSuspended
import tv.prism.ui.widgets.PrismCapsule
import tv.prism.lyrics.lyricCues
import tv.prism.ui.widgets.FocusAnchor
import tv.prism.ui.widgets.focusedMarquee
import tv.prism.ui.widgets.NowPlayingBars
import tv.prism.lyrics.LyricWord

private fun time(ms: Long): String = "%02d:%02d".format(ms / 60_000, (ms / 1000) % 60)

private const val LYRIC_GAP_EXIT_MS = 350L
private const val LYRIC_GAP_COLLAPSE_MS = 500L
private const val LYRIC_GAP_LEAD_MS = 200L // Static cue with reduced motion.
private const val LYRIC_GAP_PEAK_SCALE = 1.2f
private const val LYRIC_GAP_BREATH_MIN_SCALE = .85f
private const val LYRIC_GAP_BREATH_MAX_SCALE = 1.12f
private const val LYRIC_GAP_BREATH_HALF_CYCLE_MS = 4000L

private fun lyricGapHandoffStart(gap: LyricCue.Gap, motion: Boolean): Long =
    gap.endMs - if (motion) LYRIC_GAP_COLLAPSE_MS else LYRIC_GAP_LEAD_MS

private fun lyricGapExitStart(gap: LyricCue.Gap, motion: Boolean): Long =
    lyricGapHandoffStart(gap, motion) - if (motion) LYRIC_GAP_EXIT_MS else 0L

private fun smoothGapFraction(fraction: Float): Float {
    val t = fraction.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun lyricGapExitProgress(gap: LyricCue.Gap, position: Long): Float =
    ((position - lyricGapExitStart(gap, true)).toFloat() / LYRIC_GAP_EXIT_MS).coerceIn(0f, 1f)

private fun lyricGapFade(exit: Float) = smoothGapFraction((exit - .35f) / .65f)

private fun lyricGapScale(exit: Float): Float =
    if (exit < .35f) LYRIC_GAP_BREATH_MIN_SCALE + (LYRIC_GAP_PEAK_SCALE - LYRIC_GAP_BREATH_MIN_SCALE) *
        smoothGapFraction(exit / .35f)
    else LYRIC_GAP_PEAK_SCALE * (1f - lyricGapFade(exit))

private fun lyricGapBreathScale(gap: LyricCue.Gap, position: Long): Float {
    // End the breath at its small size so the final swell starts without a scale jump.
    val phase = (position - lyricGapExitStart(gap, true)) % (LYRIC_GAP_BREATH_HALF_CYCLE_MS * 2)
    val mix = ((1.0 - cos(phase.toDouble() * PI / LYRIC_GAP_BREATH_HALF_CYCLE_MS)) * .5).toFloat()
    return LYRIC_GAP_BREATH_MIN_SCALE + (LYRIC_GAP_BREATH_MAX_SCALE - LYRIC_GAP_BREATH_MIN_SCALE) * mix
}

private fun lyricGapDotProgress(gap: LyricCue.Gap, dot: Int, position: Long, motion: Boolean): Float {
    val finish = lyricGapExitStart(gap, motion)
    return (((position - gap.timeMs).toFloat() / (finish - gap.timeMs)) * 3f - dot).coerceIn(0f, 1f)
}

@Composable
internal fun rememberPlaybackPosition(
    songKey: String?, position: () -> Long, playing: Boolean, readPosition: () -> Long,
    frameIntervalMs: Long = 0L,
): MutableLongState {
    val readSaved by rememberUpdatedState(position)
    val readCurrent by rememberUpdatedState(readPosition)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clock = remember(songKey) {
        mutableLongStateOf(if (playing) readPosition() else position())
    }
    LaunchedEffect(songKey, playing, lifecycle, frameIntervalMs) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (playing) {
                clock.longValue = readCurrent()
                if (frameIntervalMs <= 0L) {
                    while (true) withFrameNanos { clock.longValue = readCurrent() }
                } else {
                    while (true) {
                        delay(frameIntervalMs)
                        clock.longValue = readCurrent()
                    }
                }
            } else {
                snapshotFlow { readSaved() }.collect { clock.longValue = it }
            }
        }
    }
    return clock
}

internal data class CoverBackdropPalette(
    val c1: Color,
    val c2: Color,
    val c3: Color,
    val c4: Color,
)

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f)
    val lig = l.coerceIn(0f, 1f)
    val c = (1f - kotlin.math.abs(2f * lig - 1f)) * sat
    val x = c * (1f - kotlin.math.abs(((hue / 60f) % 2f) - 1f))
    val m = lig - c / 2f
    val (r1, g1, b1) = when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color((r1 + m).coerceIn(0f, 1f), (g1 + m).coerceIn(0f, 1f), (b1 + m).coerceIn(0f, 1f))
}

private fun colorToHsl(color: Color): FloatArray {
    val r = color.red.coerceIn(0f, 1f)
    val g = color.green.coerceIn(0f, 1f)
    val b = color.blue.coerceIn(0f, 1f)
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val d = max - min
    val l = (max + min) / 2f
    if (d <= 0.0001f) return floatArrayOf(0f, 0f, l)
    val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
    val h = when (max) {
        r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
        g -> ((b - r) / d + 2f) * 60f
        else -> ((r - g) / d + 4f) * 60f
    }
    return floatArrayOf(h, s, l)
}

/**
 * Derive an Apple Music-style 4-corner gradient mesh palette from cover quadrant colours.
 * Dark themes keep luminance bounded for crisp white lyric contrast; light Porcelain blends softly.
 */
internal fun deriveCoverBackdropPalette(
    stops: List<Int>,
    fallbackAccent: Color,
    background: Color,
    isLight: Boolean,
): CoverBackdropPalette {
    val fallback = listOf(
        lerp(fallbackAccent, Color.White, .18f),
        lerp(fallbackAccent, Color.Black, .18f),
        lerp(fallbackAccent, Color.Black, .34f),
        fallbackAccent,
    )
    val raw = if (stops.size >= 4) {
        stops.take(4).map { Color(it) }
    } else if (stops.isNotEmpty()) {
        List(4) { i -> Color(stops[i % stops.size]) }
    } else {
        fallback
    }
    if (isLight) {
        return CoverBackdropPalette(
            c1 = lerp(raw[0], background, .56f),
            c2 = lerp(raw[1], background, .64f),
            c3 = lerp(raw[2], background, .68f),
            c4 = lerp(raw[3], background, .58f),
        )
    }
    fun tune(color: Color, sMul: Float, sMin: Float, sMax: Float, lMin: Float, lMax: Float): Color {
        val hsl = colorToHsl(color)
        return hslToColor(
            h = hsl[0],
            s = (hsl[1] * sMul).coerceIn(sMin, sMax),
            l = hsl[2].coerceIn(lMin, lMax),
        )
    }
    return CoverBackdropPalette(
        c1 = tune(raw[0], 1.25f, .28f, .72f, .20f, .38f),
        c2 = tune(raw[1], 1.15f, .24f, .65f, .14f, .28f),
        c3 = tune(raw[2], 1.10f, .22f, .60f, .11f, .23f),
        c4 = tune(raw[3], 1.22f, .26f, .70f, .18f, .36f),
    )
}

internal fun backdropMeshCacheKey(
    palette: CoverBackdropPalette,
    centerX: Float,
    centerY: Float,
    isLight: Boolean,
): String {
    val cx = (centerX * 100f).roundToInt()
    val cy = (centerY * 100f).roundToInt()
    return "${palette.c1.toArgb()}:${palette.c2.toArgb()}:${palette.c3.toArgb()}:${palette.c4.toArgb()}:$cx:$cy:$isLight"
}

internal fun lyricTopFadeBucket(topFade: Float, maxFade: Float, steps: Int = 8): Int {
    if (maxFade <= 0f || steps <= 0) return 0
    return ((topFade / maxFade).coerceIn(0f, 1f) * steps).roundToInt().coerceIn(0, steps)
}

private object BackdropBitmapCache {
    private val map = object : LinkedHashMap<String, ImageBitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 4
    }

    @Synchronized fun get(key: String): ImageBitmap? = map[key]
    @Synchronized fun put(key: String, bitmap: ImageBitmap) { map[key] = bitmap }
}

private fun renderBackdropMeshBitmap(
    palette: CoverBackdropPalette,
    centerX: Float,
    centerY: Float,
    isLight: Boolean,
    width: Int = 192,
    height: Int = 108,
): ImageBitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val w = width.toFloat()
    val h = height.toFloat()
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.DITHER_FLAG)

    paint.shader = android.graphics.LinearGradient(
        0f, 0f, w, h,
        intArrayOf(palette.c2.toArgb(), palette.c3.toArgb()),
        null,
        android.graphics.Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, w, h, paint)

    val positions = FloatArray(8) { i -> if (i < 7) i / 6.5f else 1f }
    fun drawCornerGlow(color: Color, alpha: Float, cx: Float, cy: Float, radius: Float) {
        val colors = IntArray(8) { i ->
            if (i < 7) {
                val f = i / 6.5f
                color.copy(alpha = (alpha * exp(-2.9f * f * f)).coerceIn(0f, 1f)).toArgb()
            } else {
                android.graphics.Color.TRANSPARENT
            }
        }
        paint.shader = android.graphics.RadialGradient(
            w * cx,
            h * cy,
            (w * radius).coerceAtLeast(1f),
            colors,
            positions,
            android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    val scale = if (isLight) .62f else 1f
    drawCornerGlow(palette.c1, .92f * scale, .20f, .18f, .64f)
    drawCornerGlow(palette.c4, .82f * scale, .84f, .24f, .58f)
    drawCornerGlow(palette.c2, .80f * scale, .26f, .84f, .62f)
    drawCornerGlow(palette.c3, .78f * scale, .82f, .86f, .60f)
    drawCornerGlow(palette.c1, .28f * scale, centerX, centerY, .36f)
    return bitmap.asImageBitmap()
}

@Composable
private fun AuraAmbience(song: Song?, centerX: Float, centerY: Float, modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val raw = rememberAmbience(song)
    val artwork = song?.artwork.orEmpty()
    var previous by remember { mutableStateOf("" to emptyList<Int>()) }
    LaunchedEffect(artwork, raw) {
        when {
            raw.isNotEmpty() -> previous = artwork to raw
            previous.first != artwork -> previous = "" to emptyList()
        }
    }
    val stops = if (raw.isNotEmpty()) raw
        else previous.second.takeIf { previous.first == artwork }.orEmpty()
    val isLight = c.isLight
    val palette = remember(stops, c.accent, c.background, isLight) {
        deriveCoverBackdropPalette(stops, c.accent, c.background, isLight)
    }
    if (isLight && LocalDeviceProfile.current.uhdWindow) {
        // A single local wash leaves the lyric side clean. No per-frame palette animation.
        val color = lerp(palette.c1, c.accent, .12f)
        Spacer(modifier.drawWithCache {
            val radius = size.width * .42f
            val center = Offset(size.width * centerX, size.height * centerY)
            val wash = Brush.radialGradient(listOf(color.copy(alpha = .40f), Color.Transparent), center, radius)
            onDrawBehind { drawCircle(wash, radius, center) }
        })
        return
    }
    val key = remember(palette, centerX, centerY, isLight) {
        backdropMeshCacheKey(palette, centerX, centerY, isLight)
    }
    var currentBitmap by remember { mutableStateOf(BackdropBitmapCache.get(key)) }
    var previousBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    val crossfade = remember { Animatable(1f) }
    LaunchedEffect(key, motion) {
        val target = BackdropBitmapCache.get(key) ?: withContext(Dispatchers.Default) {
            renderBackdropMeshBitmap(palette, centerX, centerY, isLight)
        }.also { BackdropBitmapCache.put(key, it) }
        val active = currentBitmap
        if (active != null && active !== target && motion) {
            previousBitmap = active
            currentBitmap = target
            crossfade.snapTo(0f)
            crossfade.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
            previousBitmap = null
        } else {
            previousBitmap = null
            currentBitmap = target
            crossfade.snapTo(1f)
        }
    }
    Canvas(modifier) {
        val cur = currentBitmap
        if (cur == null) {
            drawRect(palette.c2)
            return@Canvas
        }
        val dst = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
        val prev = previousBitmap
        val progress = crossfade.value
        if (prev != null && progress < 1f) {
            drawImage(prev, dstSize = dst, filterQuality = FilterQuality.Medium)
            drawImage(cur, dstSize = dst, alpha = progress, filterQuality = FilterQuality.Medium)
        } else {
            drawImage(cur, dstSize = dst, filterQuality = FilterQuality.Medium)
        }
    }
}

internal data class LyricSizes(val text: Int, val line: Int, val support: Int)

/* 熄屏稳定后整个播放页会离场（黑屏下不再合成），醒回来是一次全新的组合。入场镜头若
   跟着再来一遍，封面就会从屏幕中间飞回左边——用户看到的是「位置被重置了」。
   入场只属于本次启动的第一次进入播放页。 */
private object SleeveEntrance { var done = false }

internal fun lyricSizes(level: String, immersion: Boolean, zoomed: Boolean = false): LyricSizes {
    val base = when (level) {
        "小" -> if (immersion) LyricSizes(38, 48, 15) else LyricSizes(28, 37, 12)
        "大" -> if (immersion) LyricSizes(68, 84, 22) else LyricSizes(46, 60, 17)
        "特大" -> if (immersion) LyricSizes(80, 98, 24) else LyricSizes(54, 70, 19)
        else -> if (immersion) LyricSizes(54, 68, 19) else LyricSizes(38, 52, 15)
    }
    if (!zoomed) return base
    return LyricSizes(
        text = (base.text * 1.28f).toInt().coerceAtMost(104),
        line = (base.line * 1.28f).toInt().coerceAtMost(124),
        support = (base.support * 1.22f).toInt().coerceAtMost(30),
    )
}

/* 模糊封面只当氛围，不当画面。遮罩改用轻盈纵向渐层，保留封面自适应背景的鲜活色彩层次。 */
private fun coverScrim(colors: PrismColors): Brush {
    return if (colors.isLight) {
        Brush.horizontalGradient(listOf(.78f, .90f, .97f).map { colors.background.copy(alpha = it) })
    } else {
        val base = Color(0xFF080A0E)
        Brush.verticalGradient(listOf(base.copy(alpha = .14f), base.copy(alpha = .24f), base.copy(alpha = .46f)))
    }
}

/* Ceiling on sampled colours before they become light: 0.16 keeps lyrics above 5.9:1 on
   any cover, where the raw sample lands at 4.3:1. */

/* A night-time sleeve samples to a near-black blue; used as-is the light equals the room and
   disappears. Lift it to a floor before drawing, keeping the hue. */
/* A sleeve that averages out to grey still has a hue; pushing saturation is what keeps the
   light from reading as "the blurred photo got brighter". */
private fun vivid(c: Color, k: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    hsv[1] = (hsv[1] * k).coerceAtMost(1f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private fun liftTo(c: Color, floor: Float): Color {
    if (c.luminance() >= floor) return c
    fun at(k: Float) = Color(
        (c.red * k).coerceAtMost(1f), (c.green * k).coerceAtMost(1f), (c.blue * k).coerceAtMost(1f),
    )
    var lo = 0f
    var hi = 8f
    repeat(16) {
        val m = (lo + hi) / 2f
        if (at(m).luminance() > floor) hi = m else lo = m
    }
    return at(lo)
}
private fun dimTo(c: Color, ceiling: Float = .16f): Color {
    if (c.luminance() <= ceiling) return c
    var lo = 0f
    var hi = 1f
    repeat(12) {
        val m = (lo + hi) / 2f
        if (Color(c.red * m, c.green * m, c.blue * m).luminance() > ceiling) hi = m else lo = m
    }
    return Color(c.red * lo, c.green * lo, c.blue * lo)
}

internal val lyricFontLevels = listOf("小", "标准", "大", "特大")

private enum class PlayerVisualMode { Standard, Immersion, ZoomImmersion, Gallery }

private val oledShiftOrbit = listOf(
    0.dp to 0.dp,
    3.dp to (-2).dp,
    4.dp to 1.dp,
    2.dp to 4.dp,
    (-2).dp to 4.dp,
    (-4).dp to 1.dp,
    (-3).dp to (-3).dp,
    0.dp to (-4).dp,
)

@Composable
private fun rememberOledPixelShift(enabled: Boolean, motion: Boolean): Pair<Dp, Dp> {
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(enabled) {
        if (!enabled) {
            step = 0
            return@LaunchedEffect
        }
        while (true) {
            delay(60_000L)
            step = (step + 1) % oledShiftOrbit.size
        }
    }
    val target = if (enabled) oledShiftOrbit[step] else (0.dp to 0.dp)
    val duration = if (motion) 3000 else 0
    val x by animateDpAsState(target.first, tween(duration, easing = FastOutSlowInEasing), label = "oled shift x")
    val y by animateDpAsState(target.second, tween(duration, easing = FastOutSlowInEasing), label = "oled shift y")
    return x to y
}

private fun calibrationText(ms: Long): String =
    if (ms == 0L) "0.0s" else "%+.1fs".format(ms / 1000f)

private val EditorialEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

internal data class DolbyBadgePalette(
    val bgTop: Color,
    val bgBottom: Color,
    val border: Color,
    val emblem: Color,
    val text: Color,
)

internal fun dolbyBadgePalette(coverTint: Color): DolbyBadgePalette {
    val lift = if (coverTint.luminance() < 0.25f) 0.74f else 0.24f
    val emblem = lerp(coverTint, Color(0xFFFFFAF0), lift)
    val bgTop = lerp(Color(0xFF141210), coverTint, 0.34f).copy(alpha = 0.85f)
    val bgBottom = lerp(Color(0xFF0A0908), coverTint, 0.20f).copy(alpha = 0.78f)
    val border = emblem.copy(alpha = 0.58f)
    val text = lerp(Color(0xFFFAF6EE), emblem, 0.18f)
    return DolbyBadgePalette(bgTop, bgBottom, border, emblem, text)
}

@Composable
private fun DolbyCoverBadge(label: String, tint: Color, modifier: Modifier = Modifier) {
    val palette = dolbyBadgePalette(tint)
    val emblemColor by rememberUpdatedState(palette.emblem)
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom)))
            .border(1.dp, palette.border, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.size(width = 16.dp, height = 10.dp).drawWithCache {
            val w = size.width
            val h = size.height
            val r = h * 0.5f
            val bar = (w * 0.42f - r).coerceAtLeast(1f)
            val leftD = Path().apply {
                moveTo(0f, 0f)
                lineTo(bar, 0f)
                arcTo(Rect(bar - r, 0f, bar + r, h), -90f, 180f, false)
                lineTo(0f, h)
                close()
            }
            val rightD = Path().apply {
                moveTo(w, 0f)
                lineTo(w - bar, 0f)
                arcTo(Rect(w - bar - r, 0f, w - bar + r, h), -90f, -180f, false)
                lineTo(w, h)
                close()
            }
            onDrawBehind {
                drawPath(leftD, emblemColor)
                drawPath(rightD, emblemColor)
            }
        })
        Spacer(Modifier.width(5.dp))
        Text(
            label,
            color = palette.text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = .4.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun CoverPlate(song: Song?, modifier: Modifier = Modifier, dolbyBadge: String? = null, playing: Boolean = true) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val isLight = c.isLight
    val shape = RoundedCornerShape(14.dp)
    val ambience = rememberAmbience(song)
    val rawGlow = remember(ambience, c) {
        ambience.firstOrNull()?.let { Color(it) } ?: c.accent
    }
    val animGlow by animateColorAsState(
        rawGlow,
        tween(if (motion) 520 else 0, easing = EditorialEaseOut),
        label = "cover glow",
    )
    var lastKey by remember { mutableStateOf(song?.key) }
    val swap = remember { Animatable(1f) }
    LaunchedEffect(song?.key) {
        val currentKey = song?.key
        if (currentKey != lastKey) {
            lastKey = currentKey
            if (motion) {
                swap.snapTo(0f)
                swap.animateTo(1f, tween(280, easing = EditorialEaseOut))
            } else {
                swap.snapTo(1f)
            }
        }
    }
    val playScale by animateFloatAsState(
        if (playing) 1f else .965f,
        tween(if (motion) 320 else 0, easing = EditorialEaseOut),
        label = "cover play scale",
    )
    val glowModifier = Modifier.drawWithCache {
        val radius = size.maxDimension * .76f
        val centerPt = Offset(size.width * .5f, size.height * .56f)
        val brush = Brush.radialGradient(
            colors = listOf(animGlow.copy(alpha = if (isLight) .14f else .26f), Color.Transparent),
            center = centerPt,
            radius = radius,
        )
        onDrawBehind { drawCircle(brush, radius = radius, center = centerPt) }
    }
    val rimBorder = Modifier.border(
        1.dp,
        Brush.linearGradient(
            0f to Color.White.copy(alpha = if (isLight) .55f else .22f),
            .45f to c.foreground.copy(alpha = .08f),
            1f to Color.Transparent,
        ),
        shape,
    )
    Box(
        modifier.then(glowModifier)
            .graphicsLayer {
                val p = swap.value
                alpha = .40f + .60f * p
                val s = (.96f + .04f * p) * playScale
                scaleX = s
                scaleY = s
                translationY = (1f - p) * 6.dp.toPx()
            }
            .clip(shape)
            .then(rimBorder),
    ) {
        CoverArt(song, Modifier.fillMaxSize(), 14.dp, sampleSize = null)
        if (!dolbyBadge.isNullOrBlank()) {
            DolbyCoverBadge(
                dolbyBadge,
                animGlow,
                Modifier.align(Alignment.TopStart).padding(10.dp),
            )
        }
    }
}

@Composable
internal fun PrismPlayer(
    song: Song?, lyrics: List<LyricLine>, lyricStatus: LyricStatus, position: () -> Long, duration: Long,
    playing: Boolean, playMode: PlaybackMode, favorite: Boolean, quality: String, playingQuality: String,
    queueIndex: Int, queueSize: Int, phase: PlaybackPhase, playbackDetail: String,
    streamFormat: String,
    audioBadges: PlayerAudioBadges = PlayerAudioBadges(""),
    streamSeekable: Boolean,
    hasMv: Boolean,
    mvResolving: Boolean = false,
    mvError: String = "",
    mvOpen: Boolean = false,
    overlayOpen: Boolean = false,
    readPosition: () -> Long,
    onScreenOff: () -> Unit,
    onBack: () -> Unit, onPlay: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit,
    onShuffle: () -> Unit, onFavorite: () -> Unit, onQueue: () -> Unit, onMv: () -> Unit,
    onModeStep: (Int) -> Unit = {},
    onRadioMenu: () -> Unit = {},
    onRadioToggle: () -> Unit = {},
    radioActive: Boolean = false,
    radioLoading: Boolean = false,
    personalRadarActive: Boolean = false,
    onSeek: (Long) -> Unit,
    onSongMenu: (Song, FocusRequester) -> Unit,
    onArtist: (() -> Unit)? = null,
    onAlbum: (() -> Unit)? = null,
    onOtherSources: (() -> Unit)? = null,
    tiers: List<String> = emptyList(),
    ladder: List<String> = emptyList(),
    qualityEnabled: Boolean = true,
    qualitySwitching: String = "",
    qualityNotice: String = "",
    onSelectQuality: (String) -> Unit = {},
    lyricFontLevel: String = "标准",
    onLyricFontLevel: (String) -> Unit = {},
    hideHeading: Boolean = true, onHideHeading: (Boolean) -> Unit = {},
    showLyrics: Boolean = true, onShowLyrics: (Boolean) -> Unit = {},
    immersionZoom: Boolean = false, onImmersionZoom: (Boolean) -> Unit = {},
    subLyrics: Boolean = true,
    lyricTranslating: Boolean = false,
    onSubLyrics: (Boolean) -> Unit = {},
    lyricSource: String = "",
    lyricSourceLabel: String = "",
    lyricActiveSource: String = "",
    lyricLrclib: Boolean = false,
    lyricKugou: Boolean = false,
    lyricNetease: Boolean = false,
    onToggleNeteaseLyrics: ((Boolean) -> Unit)? = null,
    lyricProbes: Map<String, LyricProbe> = emptyMap(),
    onProbeLyrics: () -> Unit = {},
    onLyricSource: (String?) -> Unit = {},
    lyricOffsetMs: Long = 0L,
    visible: Boolean = true,
    onLyricCalibration: (Long) -> Unit = {},
    playbackSource: Song? = null,
    /* Returning from 歌手/专辑 opened in the more menu restores that menu on the same row. */
    menuStartRow: String? = null,
    onMenuStartConsumed: () -> Unit = {},
    oledPixelShift: Boolean = true,
    playerIdleMinutes: Int = 0,
    playerIdleAction: String = "gallery",
    sleepTimerLabel: String = "关闭",
    onSleepTimerStep: (Int) -> Unit = {},
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val deviceProfile = LocalDeviceProfile.current
    val isTv = deviceProfile.isTv
    val playingTier = playingQuality.ifBlank { quality }
    val currentSeek by rememberUpdatedState(onSeek)
    val currentReadPosition by rememberUpdatedState(readPosition)
    val currentSavedPosition by rememberUpdatedState(position)
    val currentPlayingVisible by rememberUpdatedState(playing && visible)
    val artistName = song?.artist.orEmpty().takeIf { it.isNotBlank() && it != "未知歌手" }
    val albumName = song?.album.orEmpty().takeIf { it.isNotBlank() }
    val sourceSong = playbackSource ?: song
    val stream = streamFormat
    val hasSubLyrics = remember(lyrics) { lyrics.any { it.supportingLines.isNotEmpty() } }
    /* Show the actual decoded stream badge (e.g. "FLAC 24/96") once ExoPlayer reports it; fall back to tier label while resolving. */
    val qualityText = remember(stream, audioBadges.primary, playingTier) {
        audioBadges.primary.ifBlank { audioStreamBadge(stream).ifBlank { audioQualityLabel(playingTier) } }
    }

    var visualMode by remember { mutableStateOf(PlayerVisualMode.Standard) }
    val fullVisual = visualMode != PlayerVisualMode.Standard
    val immersive = visualMode == PlayerVisualMode.Immersion || visualMode == PlayerVisualMode.ZoomImmersion
    val zoomImmersive = visualMode == PlayerVisualMode.ZoomImmersion
    val gallery = visualMode == PlayerVisualMode.Gallery
    var menuOpen by remember { mutableStateOf(menuStartRow != null) }
    var menuRow by remember { mutableStateOf(menuStartRow) }
    var pendingMenuAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val popupOpen = overlayOpen
    var controlsVisible by remember { mutableStateOf(true) }
    var pointerSeen by remember { mutableStateOf(false) }
    val showQuietBack = !isTv || pointerSeen
    var hint by remember { mutableStateOf("") }
    var wakeKey by remember { mutableStateOf<Key?>(null) }
    var progressFocused by remember { mutableStateOf(false) }
    var playFocused by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    BackHandler(enabled = visible && fullVisual && !mvOpen && !popupOpen && !menuOpen) {
        visualMode = PlayerVisualMode.Standard
        interaction++
    }
    var l2Tick by remember { mutableIntStateOf(0) }
    var l2Level by remember { mutableIntStateOf(0) }
    var l2Bar by remember { mutableStateOf(true) }
    var skipToken by remember { mutableIntStateOf(0) }
    var skipNotice by remember(visualMode) { mutableStateOf<Triple<Int, String, String>?>(null) }
    LaunchedEffect(skipNotice?.first) {
        if (skipNotice != null) {
            delay(1_500L)
            skipNotice = null
        }
    }
    val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val seekControlsFocused = visible && !popupOpen && !menuOpen && !mvOpen &&
        windowFocused &&
        (if (fullVisual) l2Bar else controlsVisible && progressFocused)
    val supportsSeek = streamSeekable && duration > 0
    val canSeek = seekControlsFocused && supportsSeek && phase != PlaybackPhase.Failed && phase != PlaybackPhase.Finished
    val explainUnavailable = seekControlsFocused && !supportsSeek && phase == PlaybackPhase.Ready
    var seekNotice by remember(song?.key, visualMode, explainUnavailable) { mutableIntStateOf(0) }
    LaunchedEffect(seekNotice) {
        if (seekNotice > 0) {
            delay(2_000)
            seekNotice = 0
        }
    }
    var seekKey by remember(song?.key, visualMode, canSeek) { mutableStateOf<Key?>(null) }
    var repeatingSeek by remember(seekKey, song?.key, visualMode, canSeek) { mutableStateOf(false) }
    var draggingRail by remember(song?.key, visualMode, supportsSeek) { mutableStateOf(false) }
    val seekHint = when {
        repeatingSeek || draggingRail -> "松开跳转"
        seekNotice > 0 -> "当前音源暂不支持跳转"
        else -> ""
    }
    val preview = remember(song?.key, visualMode) { mutableStateOf<Long?>(null) }
    LaunchedEffect(canSeek) {
        if (!canSeek && !draggingRail) preview.value = null
    }

    val parkFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val prevFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    val railFocus = remember { FocusRequester() }
    val favFocus = remember { FocusRequester() }
    val otherSourceFocus = remember { FocusRequester() }
    val queueFocus = remember { FocusRequester() }
    val dotsFocus = remember { FocusRequester() }
    val mvFocus = remember { FocusRequester() }
    val lyricsFocus = remember { FocusRequester() }
    val translateFocus = remember { FocusRequester() }
    val immersiveFocus = remember { FocusRequester() }
    val zoomImmersiveFocus = remember { FocusRequester() }
    val galleryFocus = remember { FocusRequester() }
    var topControl by remember { mutableStateOf("immersive") }
    val l2Focus = remember { FocusRequester() }
    var toggleFeedbackToken by remember { mutableIntStateOf(0) }
    var toggleFeedback by remember { mutableStateOf<Triple<Int, String, Boolean>?>(null) }
    var wasTranslating by remember { mutableStateOf(false) }
    fun showToggleFeedback(message: String, isActive: Boolean) {
        toggleFeedbackToken++
        toggleFeedback = Triple(toggleFeedbackToken, message, isActive)
    }
    LaunchedEffect(toggleFeedback?.first) {
        if (toggleFeedback != null) {
            delay(2_600L)
            toggleFeedback = null
        }
    }
    LaunchedEffect(lyricTranslating, hasSubLyrics, subLyrics) {
        if (wasTranslating && !lyricTranslating && subLyrics) {
            showToggleFeedback(translationFinishMessage(hasSubLyrics), isActive = hasSubLyrics)
        }
        wasTranslating = lyricTranslating
    }
    LaunchedEffect(topControl, subLyrics, hasSubLyrics, lyricTranslating, lyricNetease, showLyrics) {
        when (topControl) {
            "translate" -> hint = when {
                lyricTranslating -> "翻译歌词 · 正在匹配译文…"
                hasSubLyrics && subLyrics -> "翻译歌词 · 已显示，按确定隐藏"
                hasSubLyrics -> "翻译歌词 · 已隐藏，按确定显示"
                subLyrics && !lyricNetease -> "翻译歌词 · 已开启（当前曲目暂无译文，可在 ⋯ → 歌词 开启网易云补译）"
                subLyrics -> "翻译歌词 · 已开启（当前曲目暂无译文）"
                else -> "翻译歌词 · 已关闭，按确定开启"
            }
            "lyrics" -> hint = if (showLyrics) "歌词 · 已开启，按确定关闭" else "歌词 · 已关闭，按确定开启"
        }
    }

    // Use 60fps playhead only when word-by-word karaoke or lyric waiting dots are on screen;
    // throttle to 200ms in AmbientGallery or idle views to save TV CPU & Binder wakeups.
    val hasWordLyrics = remember(lyrics) { lyrics.any { !it.words.isNullOrEmpty() } }
    val uhd = deviceProfile.uhdWindow
    val scrubbing = draggingRail || seekKey != null
    val playheadIntervalMs = when {
        scrubbing -> 200L
        gallery -> if (l2Bar) 100L else 250L
        hasWordLyrics -> if (uhd) 33L else 0L
        lyrics.isNotEmpty() -> if (uhd) 66L else 32L
        controlsVisible || l2Bar -> 100L
        else -> 250L
    }
    val rawLyricPosition = rememberPlaybackPosition(
        song?.key, position, playing && visible, readPosition, frameIntervalMs = playheadIntervalMs,
    )
    // Commit seek and update the UI clock synchronously on the exact same frame so clearing
    // preview (or tapping any seek rail) never flashes the pre-seek position before the next poll.
    val commitSeek: (Long) -> Unit = { target ->
        val clamped = target.coerceAtLeast(0L)
        currentSeek(clamped)
        rawLyricPosition.longValue = if (currentPlayingVisible) currentReadPosition() else currentSavedPosition()
    }
    val transportClock = remember(rawLyricPosition, preview) {
        derivedStateOf { preview.value ?: rawLyricPosition.longValue }
    }
    // Calibration affects lyric timing only; transport controls use the playback clock.
    val lyricPosition = remember(rawLyricPosition, lyricOffsetMs) {
        derivedStateOf { rawLyricPosition.longValue - lyricOffsetMs }
    }
    val active by remember(lyrics, lyricPosition) {
        derivedStateOf(structuralEqualityPolicy()) { lyrics.lineIndexAt(lyricPosition.value) }
    }
    val lyricPending = lyricStatus == LyricStatus.Loading
    val hasLyrics = lyrics.isNotEmpty()
    var lastSettledHadLyrics by remember { mutableStateOf(false) }
    if (!lyricPending) {
        SideEffect { lastSettledHadLyrics = hasLyrics }
    }
    val showLyricPane = showLyrics && (if (lyricPending) lastSettledHadLyrics else hasLyrics)

    val idleTimeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        10_000L, containsIcons = true, containsText = true, containsControls = true,
    ) ?: 10_000L
    val transportMessage = when {
        phase == PlaybackPhase.Failed -> "播放失败 · 按播放重试" + if (onOtherSources != null) "，或点右侧换源" else ""
        mvResolving -> "正在解析 MV…"
        mvError.isNotBlank() -> mvError
        playbackDetail.isNotBlank() -> playbackDetail
        else -> phase.message
    }
    val needsAttention = phase.holdControls

    LaunchedEffect(interaction, playing, visualMode, menuOpen, mvOpen, popupOpen, needsAttention, mvError, idleTimeout, visible, seekKey, draggingRail) {
        controlsVisible = true
        if (visible && playing && !fullVisual && !menuOpen && !mvOpen && !popupOpen && !needsAttention && seekKey == null && !draggingRail) {
            delay(idleTimeout)
            controlsVisible = false
        }
    }
    // Optional OLED / living-room auto-protection after sustained playback with no remote input.
    LaunchedEffect(interaction, playing, visualMode, playerIdleMinutes, playerIdleAction, menuOpen, mvOpen, popupOpen, needsAttention, visible, seekKey, draggingRail) {
        if (playerIdleMinutes <= 0 || !visible || !playing || fullVisual || menuOpen || mvOpen || popupOpen || needsAttention || seekKey != null || draggingRail) {
            return@LaunchedEffect
        }
        delay(playerIdleMinutes * 60_000L)
        when (playerIdleAction) {
            "immersion" -> visualMode = PlayerVisualMode.Immersion
            "zoom_immersion" -> visualMode = PlayerVisualMode.ZoomImmersion
            "screen_off" -> onScreenOff()
            else -> visualMode = PlayerVisualMode.Gallery
        }
    }
    val controlsAlpha = animateFloatAsState(
        if (controlsVisible) 1f else 0f, tween(if (motion) 350 else 0), label = "player chrome",
    )
    // Reveal the cover centrally before moving it beside the lyrics.
    val entrance = remember { Animatable(if (motion && !SleeveEntrance.done) 0f else 1f) }
    LaunchedEffect(motion) {
        if (motion && entrance.value < 1f) {
            delay(120)
            entrance.animateTo(1f, keyframes {
                durationMillis = 1180
                0f at 0
                .40f at 430
                1f at 1180
            })
        } else entrance.snapTo(1f)
        SleeveEntrance.done = true
    }

    /* A menu restored after 歌手/专辑 should close back onto the menu button, not the rail. */
    var lastControl by remember { mutableStateOf(if (menuStartRow != null) dotsFocus else railFocus) }
    var restoringControl by remember { mutableStateOf(false) }
    var menuWasOpen by remember { mutableStateOf(menuOpen) }
    LaunchedEffect(menuStartRow, visible) {
        // The marker is written while leaving for details. Consume it on return,
        // never in the outgoing player's final animation frame.
        if (menuStartRow != null && visible) {
            menuRow = menuStartRow
            lastControl = dotsFocus
            menuOpen = true
            onMenuStartConsumed()
        }
    }
    LaunchedEffect(menuOpen) {
        if (menuOpen) {
            menuWasOpen = true
            lastControl = dotsFocus
        } else if (menuWasOpen) {
            menuWasOpen = false
            lastControl = dotsFocus
        }
    }
    fun rememberControl(target: FocusRequester) = Modifier.onFocusChanged {
        if (it.isFocused && !restoringControl && visible && controlsVisible && !menuOpen && !mvOpen && !popupOpen && windowFocused) {
            lastControl = target
        }
    }

    LaunchedEffect(visualMode) {
        if (fullVisual) {
            // Wait for the immersion/gallery focus target to attach.
            repeat(4) {
                withFrameNanos { }
                if (runCatching { l2Focus.requestFocus(); true }.getOrDefault(false)) return@LaunchedEffect
            }
        }
    }
    LaunchedEffect(menuOpen, windowFocused, pendingMenuAction) {
        if (!menuOpen && windowFocused) {
            val action = pendingMenuAction ?: return@LaunchedEffect
            withFrameNanos { }
            pendingMenuAction = null
            action()
        }
    }
    LaunchedEffect(hasMv, visible, mvOpen, popupOpen, menuOpen, visualMode, controlsVisible, windowFocused) {
        if (!hasMv) {
            if (topControl == "mv") topControl = "immersive"
            if (lastControl == mvFocus) {
                lastControl = immersiveFocus
                if (visible && !mvOpen && !popupOpen && !menuOpen && !fullVisual && controlsVisible && windowFocused) {
                    withFrameNanos { }
                    immersiveFocus.requestAfterScroll { }
                }
            }
        }
    }
    LaunchedEffect(mvOpen, popupOpen, controlsVisible, visualMode, menuOpen, visible, windowFocused) {
        if (!visible || mvOpen || popupOpen || menuOpen || fullVisual || !windowFocused) return@LaunchedEffect
        if (!controlsVisible) {
            parkFocus.requestAfterScroll { }
            return@LaunchedEffect
        }
        val target = if (!hasMv && lastControl == mvFocus) immersiveFocus else lastControl
        restoringControl = true
        try {
            withFrameNanos { }
            if (!target.requestAfterScroll { }) railFocus.requestAfterScroll { }
        } finally {
            restoringControl = false
        }
    }
    val immersionPaused = !playing && !phase.loading && !phase.holdControls
    LaunchedEffect(visualMode, l2Tick, immersionPaused, needsAttention, idleTimeout, popupOpen, visible, seekKey) {
        if (!fullVisual || !visible) return@LaunchedEffect
        l2Bar = true
        l2Level = 0
        if (immersionPaused || needsAttention || popupOpen || seekKey != null) return@LaunchedEffect
        delay(idleTimeout)
        l2Bar = false
        l2Level = 1
        delay(5000)
        l2Level = 2
    }
    fun stepPreview(key: Key) {
        val step = if (key == Key.DirectionLeft) -10_000L else 10_000L
        preview.value = ((preview.value ?: readPosition()) + step).coerceIn(0, duration)
    }
    LaunchedEffect(seekKey, preview) {
        val key = seekKey ?: return@LaunchedEffect
        delay(android.view.ViewConfiguration.getLongPressTimeout().toLong())
        while (seekKey == key) {
            repeatingSeek = true
            stepPreview(key)
            delay(200)
        }
    }

    val chromeEnabled = visible && controlsVisible && !fullVisual && !menuOpen && !mvOpen && !popupOpen
    val songControl = when {
        !chromeEnabled -> null
        progressFocused -> railFocus
        playFocused -> playFocus
        else -> null
    }
    var confirmKey by remember(song?.key, songControl) { mutableStateOf<Key?>(null) }
    LaunchedEffect(confirmKey, song?.key, songControl) {
        if (confirmKey == null || song == null || songControl == null) return@LaunchedEffect
        delay(android.view.ViewConfiguration.getLongPressTimeout().toLong())
        confirmKey = null
        onSongMenu(song, songControl)
    }
    val playAction = when {
        phase == PlaybackPhase.Failed -> "重试"
        playing -> "暂停"
        else -> "播放"
    }
    val controlSemantics = if (chromeEnabled) Modifier else Modifier.clearAndSetSemantics { }
    val controlFocus = Modifier.focusProperties { canFocus = chromeEnabled }
    val sizes = lyricSizes(lyricFontLevel, immersion = false)
    val immersionSizes = lyricSizes(lyricFontLevel, immersion = true, zoomed = zoomImmersive)
    val padX = PrismPagePadding
    val padTop = 18.dp
    val layoutDirection = LocalLayoutDirection.current
    val safeInsets = if (!isTv) WindowInsets.systemBars.union(WindowInsets.displayCutout) else null
    val topChromeInsets = if (safeInsets != null) {
        Modifier.windowInsetsPadding(safeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
    } else Modifier
    val bottomChromeInsets = if (safeInsets != null) {
        Modifier.windowInsetsPadding(safeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
    } else Modifier
    val safePad = safeInsets?.asPaddingValues()
    val insetStart = safePad?.calculateStartPadding(layoutDirection) ?: 0.dp
    val insetEnd = safePad?.calculateEndPadding(layoutDirection) ?: 0.dp
    val insetTop = safePad?.calculateTopPadding() ?: 0.dp
    val insetBottom = safePad?.calculateBottomPadding() ?: 0.dp

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .then(if (visible && playing && (phase == PlaybackPhase.Ready || phase.loading)) Modifier.keepScreenOn() else Modifier)
            .pointerInput(visible, mvOpen, popupOpen, menuOpen) {
                if (!visible || mvOpen || popupOpen || menuOpen) return@pointerInput
                val thresholdPx = 8.dp.toPx()
                var lastHoverAnchor: Offset? = null
                var lastHoverRenewMs = 0L
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.type != PointerType.Touch } && !pointerSeen) {
                            pointerSeen = true
                        }
                        if (event.type == PointerEventType.Exit) {
                            lastHoverAnchor = null
                            continue
                        }
                        if (event.type != PointerEventType.Move) continue
                        val change = event.changes.firstOrNull {
                            !it.isConsumed && !it.pressed && it.type != PointerType.Touch
                        } ?: continue
                        val pos = change.position
                        val anchor = lastHoverAnchor
                        if (anchor == null) {
                            lastHoverAnchor = pos
                            continue
                        }
                        if ((pos - anchor).getDistance() <= thresholdPx) continue
                        lastHoverAnchor = pos
                        val now = android.os.SystemClock.uptimeMillis()
                        if (visualMode != PlayerVisualMode.Standard) {
                            if (!l2Bar || l2Level > 0) {
                                l2Bar = true
                                l2Level = 0
                                l2Tick++
                                lastHoverRenewMs = now
                            } else if (now - lastHoverRenewMs >= 500L) {
                                l2Tick++
                                lastHoverRenewMs = now
                            }
                        } else {
                            if (!controlsVisible) {
                                controlsVisible = true
                                interaction++
                                lastHoverRenewMs = now
                            } else if (now - lastHoverRenewMs >= 500L) {
                                interaction++
                                lastHoverRenewMs = now
                            }
                        }
                    }
                }
            }
            .focusRequester(parkFocus)
            .onPreviewKeyEvent { event ->
                if (wakeKey == event.key) {
                    if (event.type == KeyEventType.KeyUp) wakeKey = null
                    return@onPreviewKeyEvent true
                }
                if (event.key == Key.Back || event.key == Key.Escape) {
                    if (!visible || mvOpen || popupOpen || menuOpen) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyUp && !event.nativeKeyEvent.isCanceled) {
                        if (fullVisual) { visualMode = PlayerVisualMode.Standard; interaction++ } else onBack()
                    }
                    return@onPreviewKeyEvent true
                }
                if (fullVisual && visible && !mvOpen && !popupOpen && !menuOpen &&
                    (event.key == Key.DirectionUp || event.key == Key.DirectionDown)) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        l2Bar = true
                        l2Tick++
                        if (event.key == Key.DirectionUp) {
                            if (queueSize > 1) {
                                onPrevious()
                                skipNotice = Triple(++skipToken, "prev", "上一首")
                            } else {
                                skipNotice = Triple(++skipToken, "prev", "当前队列仅有一首曲目")
                            }
                        } else {
                            if (queueSize > 1 || radioActive || personalRadarActive) {
                                onNext()
                                skipNotice = Triple(++skipToken, "next", "下一首")
                            } else {
                                skipNotice = Triple(++skipToken, "next", "当前队列仅有一首曲目")
                            }
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (!draggingRail && seekControlsFocused && (if (fullVisual) l2Bar else progressFocused) &&
                    (event.key == Key.DirectionLeft || event.key == Key.DirectionRight)) {
                    if (!canSeek) {
                        if (explainUnavailable && event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            seekNotice++
                            if (fullVisual) l2Tick++ else interaction++
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        stepPreview(event.key)
                        seekKey = event.key
                    } else if (event.type == KeyEventType.KeyUp && seekKey == event.key) {
                        if (!event.nativeKeyEvent.isCanceled) preview.value?.let(commitSeek)
                        seekKey = null
                        preview.value = null
                    }
                    return@onPreviewKeyEvent true
                }
                // Focus callbacks run before recomposition. Never let the old song control
                // consume the first press on the button the user has just moved to.
                if (songControl != null && (progressFocused || playFocused) &&
                    event.key in PrismConfirmKeys) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        interaction++
                        confirmKey = event.key
                    } else if (event.type == KeyEventType.KeyUp && confirmKey == event.key) {
                        confirmKey = null
                        if (!event.nativeKeyEvent.isCanceled) onPlay()
                    }
                    return@onPreviewKeyEvent true
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val navigation = event.key in PrismConfirmKeys || event.key in setOf(
                    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight,
                    Key.Tab, Key.Spacebar,
                )
                if (navigation && (if (fullVisual) !l2Bar else !controlsVisible)) {
                    wakeKey = event.key
                    if (fullVisual) {
                        l2Bar = true
                        l2Tick++
                    } else {
                        controlsVisible = true
                        interaction++
                    }
                    return@onPreviewKeyEvent true
                }
                if (fullVisual) {
                    l2Tick++
                    when {
                        event.key == Key.DirectionLeft || event.key == Key.DirectionRight -> true
                        event.key == Key.DirectionUp || event.key == Key.DirectionDown -> true
                        event.key in PrismConfirmKeys -> {
                            onPlay(); wakeKey = event.key; true
                        }
                        else -> false
                    }
                } else {
                    if (controlsVisible) interaction++
                    false
                }
            }
            .focusable(),
    ) {
        val w = maxWidth
        val h = maxHeight
        val innerW = if (insetStart == 0.dp && insetEnd == 0.dp) w else (w - insetStart - insetEnd).coerceAtLeast(240.dp)
        val innerH = if (insetTop == 0.dp && insetBottom == 0.dp) h else (h - insetTop - insetBottom).coerceAtLeast(180.dp)
        val compactHeight = innerH < 520.dp
        val narrowChrome = innerW < 600.dp
        val effPadX = if (narrowChrome) 16.dp else padX
        val effPadTop = if (compactHeight) 10.dp else padTop
        val effPadBottom = if (compactHeight) 12.dp else 20.dp
        val centeredCover = !showLyricPane
        val topChromeReserve = effPadTop + (if (deviceProfile.touchFirst) 48.dp else 44.dp) + 8.dp
        val bottomChromeReserve = 114.dp + effPadBottom
        val stageTop = insetTop + topChromeReserve
        val stageBottom = h - insetBottom - bottomChromeReserve
        val stageH = (stageBottom - stageTop).coerceAtLeast(120.dp)
        val hasExtraBadges = audioBadges.tags.isNotEmpty()
        val identityGap = when {
            compactHeight -> if (hasExtraBadges) 6.dp else 8.dp
            hasExtraBadges -> 11.dp
            else -> 14.dp
        }
        val sleeveBig = if (compactHeight) {
            minOf(innerW * .29f, (stageH - 12.dp).coerceAtLeast(112.dp))
        } else {
            minOf(innerW * .29f, innerH * .50f)
        }
        val sleeveSmall = when {
            compactHeight -> minOf(
                innerW * .292f,
                (stageH - (if (hasExtraBadges) 86.dp else 74.dp) - identityGap).coerceAtLeast(94.dp),
            )
            hasExtraBadges -> minOf(innerW * .292f, innerH * .47f)
            else -> minOf(innerW * .292f, innerH * .49f)
        }
        // Reserve measured title height without changing the column width.
        val columnWidth = if (compactHeight) {
            minOf(innerW * .30f, maxOf(sleeveSmall + 8.dp, 180.dp))
        } else {
            minOf(innerW * .30f, innerH * .52f)
        }
        val identityTop = when {
            compactHeight -> stageTop
            hasExtraBadges -> insetTop + innerH * .11f
            else -> insetTop + innerH * .12f
        }
        val artSize by animateDpAsState(
            if (centeredCover) sleeveBig else sleeveSmall,
            tween(if (motion) 460 else 0, easing = FastOutSlowInEasing), label = "sleeve",
        )
        val textMax = minOf(innerW * .33f, 420.dp)
        val title = song?.title ?: "音乐，即将响起"
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val centeredTitleStyle = TextStyle(fontSize = 27.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium)
        val lockupText = remember(measurer, density, title, artistName, qualityText, sourceSong?.platform != null, textMax) {
            with(density) {
                val constraints = Constraints(maxWidth = textMax.roundToPx())
                val titleWidth = measurer.measure(title, centeredTitleStyle, maxLines = 2, constraints = constraints).size.width
                val artistWidth = artistName?.let {
                    measurer.measure(it, TextStyle(fontSize = 13.sp), maxLines = 1, constraints = constraints).size.width
                } ?: 0
                val pillWidth = if (qualityText.isNotBlank()) {
                    measurer.measure(qualityText, TextStyle(fontSize = 11.sp), maxLines = 1, constraints = constraints).size.width +
                        (if (sourceSong?.platform != null) 44.dp else 26.dp).roundToPx()
                } else 0
                maxOf(titleWidth.toDp(), artistWidth.toDp(), pillWidth.toDp(), 168.dp).coerceAtMost(textMax)
            }
        }
        val identityMargin = insetStart + innerW * .10f
        val layoutFraction by animateFloatAsState(
            if (centeredCover) 1f else 0f,
            tween(if (motion) 460 else 0, easing = FastOutSlowInEasing), label = "cover layout",
        )
        val centerX = (insetStart + (innerW - (sleeveBig + 40.dp + lockupText)) / 2).coerceAtLeast(insetStart + 16.dp)
        val identityX = identityMargin + (centerX - identityMargin) * layoutFraction
        val identityY by animateDpAsState(
            if (centeredCover) {
                if (compactHeight) stageTop + ((stageH - sleeveBig) / 2).coerceAtLeast(0.dp)
                else insetTop + innerH * .44f - sleeveBig / 2
            } else identityTop,
            tween(if (motion) 460 else 0, easing = FastOutSlowInEasing), label = "identity y",
        )
        val freeLeft = identityMargin + columnWidth
        val freeRight = w - insetEnd - effPadX
        val freeWidth = (freeRight - freeLeft).coerceAtLeast(160.dp)
        val lyricWidth = minOf(freeWidth * .94f, innerW * .56f)
        val lyricLeft = freeLeft + (freeWidth - lyricWidth) / 2
        val porcelain4k = deviceProfile.uhdWindow && c.isLight
        val lyricTop = if (compactHeight) stageTop else insetTop + innerH * (if (porcelain4k) .135f else .16f)
        val lyricHeight = if (compactHeight) stageH else innerH * (if (porcelain4k) .61f else .62f)

        // UHD porcelain uses the sampled sleeve colour alone, avoiding a second decode and full-screen scrim.
        Box(Modifier.fillMaxSize().background(c.background))
        val artUrl = song?.artwork.orEmpty()
        if (!porcelain4k && (artUrl.startsWith("http") || artUrl.startsWith("content"))) {
            /* 换歌时上一张先留在原地，新图解码完再换上，避免中间闪一帧黑。 */
            var wash by remember { mutableStateOf<Painter?>(null) }
            val context = LocalContext.current
            val backdrop = remember(context, artUrl) {
                ImageRequest.Builder(context).data(artUrl).size(64)
                    .allowHardware(false).transformations(CoverBlur).build()
            }
            AsyncImage(
                backdrop, null,
                Modifier.fillMaxSize().graphicsLayer { alpha = .32f },
                contentScale = ContentScale.Crop,
                placeholder = wash,
                onSuccess = { wash = it.painter },
            )
            val scrim = remember(c) { coverScrim(c) }
            Box(Modifier.fillMaxSize().background(scrim))
        }
        AuraAmbience(
            song,
            centerX = (identityX + artSize / 2) / w,
            centerY = (identityY + artSize / 2) / h,
            modifier = Modifier.fillMaxSize(),
        )

        Row(
            Modifier.fillMaxWidth()
                .then(topChromeInsets)
                .padding(start = effPadX, end = effPadX, top = effPadTop, bottom = effPadTop)
                .graphicsLayer { alpha = controlsAlpha.value }.then(controlSemantics),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showQuietBack) {
                PlayerQuietBackButton(
                    onClick = onBack,
                    enabled = chromeEnabled,
                )
                Spacer(Modifier.width(if (narrowChrome) 6.dp else 8.dp))
            }
            AuraBrand()
            if (!narrowChrome) {
                Spacer(Modifier.width(18.dp))
                Text("正在聆听", color = c.muted, fontSize = 12.sp)
            }
            if (queueSize > 0) {
                Spacer(Modifier.width(if (narrowChrome) 8.dp else 10.dp))
                Text(
                    "%02d / %d".format(queueIndex + 1, queueSize),
                    color = c.muted.copy(alpha = .7f),
                    fontSize = 11.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
            Spacer(Modifier.weight(1f))
            if (hasMv) {
                PlayerIcon("mv", if (mvResolving) "正在解析 MV" else "MV", { onMv() },
                    Modifier.focusRequester(mvFocus).then(rememberControl(mvFocus)).then(controlFocus)
                        .focusProperties { left = FocusRequester.Cancel; down = railFocus; right = lyricsFocus },
                    onFocused = { topControl = "mv"; hint = "观看 MV" },
                    text = if (mvResolving) "…" else "MV")
                Spacer(Modifier.width(if (narrowChrome) 6.dp else 10.dp))
            }
            PlayerIcon(
                "lyric",
                if (showLyrics) "关闭歌词" else "开启歌词",
                {
                    val next = !showLyrics
                    interaction++
                    onShowLyrics(next)
                    hint = if (next) "歌词 · 已开启，按确定关闭" else "歌词 · 已关闭，按确定开启"
                    showToggleFeedback(
                        if (next) "播放页歌词 · 已开启" else "播放页歌词 · 已关闭，仅展示大封面",
                        isActive = next,
                    )
                },
                Modifier.focusRequester(lyricsFocus).then(rememberControl(lyricsFocus)).then(controlFocus)
                    .focusProperties {
                        down = railFocus
                        left = if (hasMv) mvFocus else FocusRequester.Cancel
                        right = translateFocus
                    },
                active = showLyrics,
                onFocused = {
                    topControl = "lyrics"
                    hint = if (showLyrics) "歌词 · 已开启，按确定关闭" else "歌词 · 已关闭，按确定开启"
                },
                text = "词",
            )
            Spacer(Modifier.width(if (narrowChrome) 6.dp else 10.dp))
            PlayerIcon(
                "layers",
                if (subLyrics) "隐藏翻译歌词" else "显示翻译歌词",
                {
                    val next = !subLyrics
                    interaction++
                    onSubLyrics(next)
                    val matching = next && !hasSubLyrics && lyricNetease
                    hint = translationFeedbackMessage(next, hasSubLyrics, matching, lyricNetease)
                    showToggleFeedback(hint, isActive = next)
                },
                Modifier.focusRequester(translateFocus).then(rememberControl(translateFocus)).then(controlFocus)
                    .focusProperties {
                        down = railFocus
                        left = lyricsFocus
                        right = immersiveFocus
                    },
                active = subLyrics,
                onFocused = {
                    topControl = "translate"
                    hint = when {
                        lyricTranslating -> "翻译歌词 · 正在匹配译文…"
                        hasSubLyrics && subLyrics -> "翻译歌词 · 已显示，按确定隐藏"
                        hasSubLyrics -> "翻译歌词 · 已隐藏，按确定显示"
                        subLyrics && !lyricNetease -> "翻译歌词 · 已开启（当前曲目暂无译文，可在 ⋯ → 歌词 开启网易云补译）"
                        subLyrics -> "翻译歌词 · 已开启（当前曲目暂无译文）"
                        else -> "翻译歌词 · 已关闭，按确定开启"
                    }
                },
                text = if (lyricTranslating) "…" else "译",
            )
            Spacer(Modifier.width(if (narrowChrome) 6.dp else 10.dp))
            PlayerIcon("immersion", "沉浸", {
                visualMode = if (immersionZoom) PlayerVisualMode.ZoomImmersion else PlayerVisualMode.Immersion
                interaction++
            },
                Modifier.focusRequester(immersiveFocus).then(rememberControl(immersiveFocus)).then(controlFocus)
                    .focusProperties {
                        down = railFocus
                        left = translateFocus
                        right = zoomImmersiveFocus
                    },
                onFocused = { topControl = "immersive"; hint = "沉浸播放 · 纯享居中歌词" })
            Spacer(Modifier.width(if (narrowChrome) 6.dp else 10.dp))
            PlayerIcon("expand", "放大沉浸", {
                onImmersionZoom(true)
                visualMode = PlayerVisualMode.ZoomImmersion
                interaction++
            },
                Modifier.focusRequester(zoomImmersiveFocus).then(rememberControl(zoomImmersiveFocus)).then(controlFocus)
                    .focusProperties {
                        down = railFocus
                        left = immersiveFocus
                        right = galleryFocus
                    },
                active = immersionZoom,
                onFocused = { topControl = "zoomImmersive"; hint = "放大沉浸 · 超大歌词与放大封面" })
            Spacer(Modifier.width(if (narrowChrome) 6.dp else 10.dp))
            PlayerIcon("gallery", "画框", { visualMode = PlayerVisualMode.Gallery; interaction++ },
                Modifier.focusRequester(galleryFocus).then(rememberControl(galleryFocus)).then(controlFocus)
                    .focusProperties { down = railFocus; left = zoomImmersiveFocus; right = FocusRequester.Cancel },
                onFocused = { topControl = "gallery"; hint = "氛围画框 · 客厅时钟与封面" })
        }

        val textAlpha: () -> Float = {
            val settle = ((entrance.value - .44f) / .56f).coerceIn(0f, 1f)
            (settle * settle * (3f - 2f * settle) * 1.3f).coerceIn(0f, 1f)
        }

        val sleeveMotion = Modifier.graphicsLayer {
            val appear = (entrance.value / .40f).coerceIn(0f, 1f)
            val settle = ((entrance.value - .40f) / .60f).coerceIn(0f, 1f)
            val eased = settle * settle * (3f - 2f * settle)
            translationX = (w / 2 - (identityX + artSize / 2)).toPx() * (1f - eased)
            translationY = (h / 2 - (identityY + artSize / 2)).toPx() * (1f - eased)
            val s = .94f + .06f * appear
            scaleX = s
            scaleY = s
            alpha = appear
        }

        Box(Modifier.offset(x = identityX, y = identityY).size(artSize).then(sleeveMotion)) {
            CoverPlate(song, Modifier.fillMaxSize(), dolbyBadge = audioBadges.dolbyCoverBadge, playing = playing)
        }
        if (centeredCover) {
            Box(
                Modifier.offset(x = identityX + artSize + 40.dp, y = identityY)
                    .width(lockupText).height(artSize),
                contentAlignment = Alignment.CenterStart,
            ) {
                IdentityText(
                    title = title, artistName = artistName, stream = qualityText,
                    tags = audioBadges.tags,
                    platform = sourceSong?.platform,
                    status = if (lyricPending) "" else lyricStatus.message,
                    stacked = true, textAlpha = textAlpha,
                )
            }
        } else {
            IdentityText(
                title = title, artistName = artistName, stream = qualityText,
                tags = audioBadges.tags,
                platform = sourceSong?.platform, status = "", stacked = false, textAlpha = textAlpha,
                modifier = Modifier.offset(x = identityX, y = identityY + artSize + identityGap).width(columnWidth),
            )
        }

        if (showLyricPane) {
            RollingLyrics(
                lyrics, active, lyricStatus, lyricPosition,
                sizes.text, sizes.line, sizes.support, subLyrics,
                Modifier.offset(x = lyricLeft, y = lyricTop).width(lyricWidth).height(lyricHeight)
                    .graphicsLayer {
                        val settle = ((entrance.value - .44f) / .56f).coerceIn(0f, 1f)
                        val eased = settle * settle * (3f - 2f * settle)
                        alpha = eased
                        translationX = 14.dp.toPx() * (1f - eased)
                        translationY = 18.dp.toPx() * (1f - eased)
                    },
                centered = true, fade = if (porcelain4k) .15f else .20f, animateLoading = !fullVisual,
            )
        }

        val currentDuration by rememberUpdatedState(duration)
        val currentChromeEnabled by rememberUpdatedState(chromeEnabled)
        val currentSupportsSeek by rememberUpdatedState(supportsSeek)
        LaunchedEffect(chromeEnabled, supportsSeek) {
            if ((!chromeEnabled || !supportsSeek) && draggingRail) {
                draggingRail = false
                preview.value = null
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .graphicsLayer { alpha = controlsAlpha.value }.then(controlSemantics)
                .then(bottomChromeInsets)
                .padding(start = effPadX, end = effPadX, bottom = effPadBottom),
        ) {
                Box(Modifier.fillMaxWidth().height(26.dp).focusRequester(railFocus).then(rememberControl(railFocus)).then(controlFocus)
                    .then(if (chromeEnabled && supportsSeek) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                    .onFocusChanged {
                        progressFocused = it.isFocused
                    }
                    .pointerInput(duration, chromeEnabled, supportsSeek) {
                        detectTapGestures {
                            if (chromeEnabled && supportsSeek && duration > 0 && seekKey == null && size.width > 0) {
                                interaction++
                                commitSeek((duration * (it.x / size.width).coerceIn(0f, 1f)).toLong())
                            }
                        }
                    }
                    .pointerInput(song?.key, visualMode) {
                        try {
                            detectHorizontalDragGestures(
                                onDragStart = { startOffset ->
                                    val dur = currentDuration
                                    if (currentChromeEnabled && currentSupportsSeek && dur > 0L && seekKey == null && size.width > 0) {
                                        draggingRail = true
                                        interaction++
                                        val fraction = (startOffset.x / size.width).coerceIn(0f, 1f)
                                        preview.value = (dur * fraction).toLong()
                                    }
                                },
                                onHorizontalDrag = { change, _ ->
                                    if (draggingRail) {
                                        val dur = currentDuration
                                        if (!currentChromeEnabled || !currentSupportsSeek || dur <= 0L || seekKey != null || size.width <= 0) {
                                            draggingRail = false
                                            preview.value = null
                                        } else {
                                            change.consume()
                                            val fraction = (change.position.x / size.width).coerceIn(0f, 1f)
                                            preview.value = (dur * fraction).toLong()
                                        }
                                    }
                                },
                                onDragEnd = {
                                    if (draggingRail) {
                                        val target = preview.value
                                        val dur = currentDuration
                                        if (target != null && currentChromeEnabled && currentSupportsSeek && dur > 0L && seekKey == null) {
                                            commitSeek(target.coerceIn(0L, dur))
                                        }
                                        draggingRail = false
                                        preview.value = null
                                        interaction++
                                    }
                                },
                                onDragCancel = {
                                    if (draggingRail) {
                                        draggingRail = false
                                        preview.value = null
                                        interaction++
                                    }
                                },
                            )
                        } finally {
                            if (draggingRail) {
                                draggingRail = false
                                preview.value = null
                            }
                        }
                    }
                    .focusProperties {
                        down = playFocus
                        up = when {
                            topControl == "mv" && hasMv -> mvFocus
                            topControl == "lyrics" -> lyricsFocus
                            topControl == "translate" -> translateFocus
                            topControl == "zoomImmersive" -> zoomImmersiveFocus
                            topControl == "gallery" -> galleryFocus
                            else -> immersiveFocus
                        }
                    }
                    .semantics {
                        contentDescription = "播放进度"
                        if (duration > 0) stateDescription = "${time(position().coerceAtLeast(0L))} / ${time(duration)}"
                        onClick(label = playAction) { onPlay(); true }
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            if (duration > 0) (position().toFloat() / duration).coerceIn(0f, 1f) else 0f, 0f..1f,
                        )
                        setProgress { v ->
                            if (chromeEnabled && streamSeekable && duration > 0) { commitSeek((duration * v.coerceIn(0f, 1f)).toLong()); true } else false
                        }
                    }
                    .focusable(),
            ) {
                ProgressRail(
                    progress = { if (duration > 0) (transportClock.value.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                    focused = progressFocused,
                    scrubbing = scrubbing,
                    playing = playing && visible && controlsVisible,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ClockText(transportClock, duration, forward = true)
                Text(
                    transportMessage.ifBlank {
                        if (draggingRail) seekHint else if (!progressFocused) hint else seekHint.ifBlank {
                            if (supportsSeek) "← → 调进度 · 确定$playAction" else "确定$playAction"
                        }
                    },
                    color = if (transportMessage.isNotBlank()) c.foreground else if (c.isLight) c.accent else c.accent.copy(alpha = .72f),
                    fontSize = 11.sp, letterSpacing = 1.1.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                )
                ClockText(transportClock, duration, forward = false)
            }
            if (phase == PlaybackPhase.Failed && playbackDetail.isNotBlank()) {
                Text(playbackDetail, color = c.muted, fontSize = 12.sp, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            }
            val showFailedSourceAction = phase == PlaybackPhase.Failed && onOtherSources != null
            val favButton = @Composable {
                PlayerIcon(
                    if (favorite) "heartFilled" else "heart",
                    if (favorite) "取消收藏" else "收藏",
                    onFavorite,
                    active = favorite,
                    modifier = Modifier.focusRequester(favFocus).then(rememberControl(favFocus)).then(controlFocus)
                        .focusProperties { right = prevFocus; up = railFocus },
                    onFocused = { hint = if (favorite) "取消收藏" else "收藏" },
                )
            }
            val transportCluster = @Composable { spacing: Dp ->
                Row(horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically) {
                    PlayerIcon("prev", "上一首", onPrevious,
                        modifier = Modifier.focusRequester(prevFocus).then(rememberControl(prevFocus)).then(controlFocus)
                            .focusProperties { left = favFocus; right = playFocus; up = railFocus },
                        onFocused = { hint = "上一首" })
                    PlayButton(playing, onPlay,
                        Modifier.focusRequester(playFocus).then(rememberControl(playFocus)).then(controlFocus)
                            .onFocusChanged { playFocused = it.isFocused }
                            .focusProperties { left = prevFocus; right = nextFocus; up = railFocus },
                        onFocused = { hint = if (playing) "暂停" else "播放" })
                    PlayerIcon("next", "下一首", onNext,
                        modifier = Modifier.focusRequester(nextFocus).then(rememberControl(nextFocus)).then(controlFocus)
                            .focusProperties {
                                left = playFocus
                                right = if (showFailedSourceAction) otherSourceFocus else queueFocus
                                up = railFocus
                            },
                        onFocused = { hint = "下一首" })
                }
            }
            val utilityCluster = @Composable { spacing: Dp ->
                Row(horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically) {
                    if (showFailedSourceAction) {
                        PlayerIcon("layers", "其他音源", { interaction++; onOtherSources?.invoke() },
                            modifier = Modifier.focusRequester(otherSourceFocus).then(rememberControl(otherSourceFocus)).then(controlFocus)
                                .focusProperties { left = nextFocus; right = queueFocus; up = railFocus },
                            onFocused = { hint = "其他音源 · 切换可播放来源" },
                            text = if (narrowChrome) null else "换源")
                    }
                    PlayerIcon("list", "接下来播放", onQueue,
                        modifier = Modifier.focusRequester(queueFocus).then(rememberControl(queueFocus)).then(controlFocus)
                            .focusProperties {
                                left = if (showFailedSourceAction) otherSourceFocus else nextFocus
                                right = dotsFocus
                                up = railFocus
                            },
                        onFocused = { hint = "接下来播放 · 查看队列" })
                    MoreDots(
                        onClick = { interaction++; menuRow = null; menuOpen = true },
                        modifier = Modifier.focusRequester(dotsFocus).then(rememberControl(dotsFocus)).then(controlFocus)
                            .focusProperties { left = queueFocus; up = railFocus }
                            .onFocusChanged { if (it.isFocused) hint = "更多 · 歌手、专辑、音质与歌词" },
                    )
                }
            }
            if (narrowChrome) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    favButton()
                    transportCluster(8.dp)
                    utilityCluster(6.dp)
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        favButton()
                    }
                    transportCluster(14.dp)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        utilityCluster(10.dp)
                    }
                }
            }
        }

        if (!controlsVisible && !fullVisual) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures { controlsVisible = true; interaction++ }
            })
        }

        // Read animation values in graphicsLayer to avoid frame-by-frame recomposition.
        val roomDim = remember { Animatable(0f) }
        LaunchedEffect(fullVisual, motion) {
            val target = if (fullVisual) .62f else 0f
            if (motion) roomDim.animateTo(target, tween(620, easing = FastOutSlowInEasing)) else roomDim.snapTo(target)
        }
        if (roomDim.value > 0.001f) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = roomDim.value }.background(Color.Black))
        }

        AnimatedVisibility(
            visible = immersive,
            enter = fadeIn(tween(if (motion) 200 else 0, easing = LinearEasing)) +
                scaleIn(tween(if (motion) 620 else 0, easing = FastOutSlowInEasing), initialScale = .968f),
            exit = fadeOut(tween(if (motion) 260 else 0)) +
                scaleOut(tween(if (motion) 300 else 0, easing = FastOutSlowInEasing), targetScale = 1.025f),
        ) {
            Immersion(
                song = song, lyrics = lyrics, lyricStatus = lyricStatus, showLyricPane = showLyricPane,
                clock = transportClock, lyricClock = lyricPosition, duration = duration,
                active = active, sizes = immersionSizes, subLyrics = subLyrics, playing = playing, phase = phase,
                audioBadges = audioBadges,
                level = l2Level, barVisible = l2Bar, motion = motion, focus = l2Focus,
                canSeek = supportsSeek, onSeek = commitSeek,
                onPlay = onPlay, onInteraction = { l2Bar = true; l2Level = 0; l2Tick++ }, seekHint = seekHint,
                message = transportMessage,
                skipHud = skipNotice?.let { it.second to it.third },
                oledPixelShift = oledPixelShift && visible,
                onExit = { visualMode = PlayerVisualMode.Standard; interaction++ },
                showQuietBack = showQuietBack,
                zoomed = zoomImmersive,
                lyricsEnabled = showLyrics,
            )
        }

        AnimatedVisibility(
            visible = gallery,
            enter = fadeIn(tween(if (motion) 260 else 0, easing = LinearEasing)) +
                scaleIn(tween(if (motion) 620 else 0, easing = FastOutSlowInEasing), initialScale = .976f),
            exit = fadeOut(tween(if (motion) 240 else 0)) +
                scaleOut(tween(if (motion) 280 else 0, easing = FastOutSlowInEasing), targetScale = 1.018f),
        ) {
            AmbientGallery(
                song = song, lyrics = lyrics, active = active, subLyrics = subLyrics,
                clock = transportClock, duration = duration,
                playing = playing, phase = phase,
                level = l2Level, barVisible = l2Bar, motion = motion, focus = l2Focus,
                canSeek = supportsSeek, onSeek = commitSeek,
                onPlay = onPlay, onInteraction = { l2Bar = true; l2Level = 0; l2Tick++ }, seekHint = seekHint,
                message = transportMessage,
                skipHud = skipNotice?.let { it.second to it.third },
                oledPixelShift = oledPixelShift && visible,
                onExit = { visualMode = PlayerVisualMode.Standard; interaction++ },
                showQuietBack = showQuietBack,
                zoomed = zoomImmersive,
                lyricsEnabled = showLyrics,
            )
        }

        // Dedicated non-focusable feedback pill for top-bar toggles (e.g. 译 / 词).
        var lastToggleFeedback by remember { mutableStateOf<Triple<Int, String, Boolean>?>(null) }
        if (toggleFeedback != null) lastToggleFeedback = toggleFeedback
        AnimatedVisibility(
            visible = toggleFeedback != null && !fullVisual && !menuOpen,
            enter = fadeIn(tween(if (motion) 150 else 0)) + slideInVertically(tween(if (motion) 180 else 0)) { -it / 3 },
            exit = fadeOut(tween(if (motion) 200 else 0)) + slideOutVertically(tween(if (motion) 180 else 0)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter)
                .then(topChromeInsets)
                .padding(top = effPadTop + (if (deviceProfile.touchFirst) 56.dp else 52.dp), start = 24.dp, end = 24.dp)
                .focusProperties { canFocus = false },
        ) {
            val shown = toggleFeedback ?: lastToggleFeedback ?: return@AnimatedVisibility
            val dotColor = if (shown.third) c.accent else c.muted.copy(alpha = .75f)
            Row(
                Modifier.playbackHudGlassSurface(RoundedCornerShape(50), c, LocalAuraVisualTier.current)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                Text(
                    shown.second,
                    color = c.foreground.copy(alpha = .94f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (menuOpen) {
            PlayerMenu(
                song = song,
                artistName = artistName, albumName = albumName,
                sourceLabel = sourceSong?.sourceLabel.orEmpty(), stream = stream, playingTier = playingTier,
                platform = sourceSong?.platform,
                ladder = ladder, tiers = tiers,
                qualityEnabled = qualityEnabled, qualitySwitching = qualitySwitching, qualityNotice = qualityNotice,
                playMode = playMode, radioActive = radioActive, radioLoading = radioLoading,
                canArtist = artistName != null && onArtist != null, canAlbum = albumName != null && onAlbum != null,
                hideHeading = hideHeading, onHideHeading = onHideHeading,
                fontLevel = lyricFontLevel, subLyrics = subLyrics, hasSubLyrics = hasSubLyrics,
                showLyrics = showLyrics, onShowLyrics = onShowLyrics,
                immersionZoom = immersionZoom, onImmersionZoom = onImmersionZoom,
                lyricTranslating = lyricTranslating, offsetMs = lyricOffsetMs,
                lyricSource = lyricSource, lyricSourceLabel = lyricSourceLabel,
                lyricActiveSource = lyricActiveSource,
                lrclibEnabled = lyricLrclib, kugouEnabled = lyricKugou, neteaseEnabled = lyricNetease,
                onToggleNetease = onToggleNeteaseLyrics,
                lyricStatus = lyricStatus, probes = lyricProbes, onProbe = onProbeLyrics,
                onLyricSource = onLyricSource,
                canCalibrate = lyrics.isNotEmpty(),
                startRowId = menuRow,
                onClose = { action -> pendingMenuAction = action; menuOpen = false; menuRow = null },
                onQuality = { onSelectQuality(it) },
                onSongActions = song?.let { currentSong -> { onSongMenu(currentSong, dotsFocus) } },
                onArtist = { onArtist?.invoke() }, onAlbum = { onAlbum?.invoke() },
                onOtherSources = onOtherSources,
                onMv = if (hasMv) onMv else null,
                onFontLevel = onLyricFontLevel, onSubLyrics = onSubLyrics, onCalibration = onLyricCalibration,
                onMode = onShuffle, onModeStep = onModeStep, onRadio = onRadioToggle,
                sleepTimerLabel = sleepTimerLabel, onSleepTimerStep = onSleepTimerStep,
            )
        }
    }
}

@Composable
private fun PlayerQuietBackButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    contentDescription: String = "返回",
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val tier = LocalAuraVisualTier.current
    val hitSize = if (LocalDeviceProfile.current.touchFirst) 48.dp else 44.dp
    val currentOnClick by rememberUpdatedState(onClick)
    val hoverInteraction = remember { MutableInteractionSource() }
    val hovered by hoverInteraction.collectIsHoveredAsState()
    val hoverAmt by animateFloatAsState(
        if (enabled && hovered) 1f else 0f,
        tween(if (tier == AuraVisualTier.Lite || !motion) 0 else 140, easing = FastOutSlowInEasing),
        label = "quiet back hover",
    )
    Box(
        modifier
            .size(hitSize)
            .focusProperties { canFocus = false }
            .clip(CircleShape)
            .background(c.accent.copy(alpha = .12f * hoverAmt))
            .then(if (hoverAmt > .005f) Modifier.border(1.dp, c.accent.copy(alpha = .38f * hoverAmt), CircleShape) else Modifier)
            .then(
                if (enabled) {
                    Modifier.hoverable(hoverInteraction)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .semantics(mergeDescendants = true) {
                            this.contentDescription = contentDescription
                            onClick { currentOnClick(); true }
                        }
                        .pointerInput(Unit) { detectTapGestures { currentOnClick() } }
                } else {
                    Modifier.clearAndSetSemantics { }
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(
            "back",
            Modifier.size(20.dp),
            lerp(c.muted.copy(alpha = .7f), c.accent, hoverAmt),
        )
    }
}

@Composable
private fun ClockText(clock: State<Long>, duration: Long, forward: Boolean) {
    val c = LocalPrismColors.current
    val seconds by remember(clock, duration, forward) {
        derivedStateOf(structuralEqualityPolicy()) { (if (forward) clock.value.coerceAtLeast(0) else duration) / 1000 }
    }
    Text(time(seconds * 1000), color = c.muted, fontSize = 11.sp, style = TextStyle(fontFeatureSettings = "tnum"))
}

@Composable
private fun MoreDots(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = if (LocalDeviceProfile.current.touchFirst) 48.dp else 44.dp,
    enabled: Boolean = true,
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val tier = LocalAuraVisualTier.current
    var focused by remember { mutableStateOf(false) }
    val hoverInteraction = remember { MutableInteractionSource() }
    val hovered by hoverInteraction.collectIsHoveredAsState()
    val targetFocus = when {
        !enabled -> 0f
        focused -> 1f
        hovered -> 0.45f
        else -> 0f
    }
    val animMs = if (tier == AuraVisualTier.Lite || !motion) 0 else 150
    val focusAmt by animateFloatAsState(targetFocus, tween(animMs, easing = FastOutSlowInEasing), label = "dots focus")
    val press = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val idleAlpha = if (c.isLight) .42f else .15f
    Box(
        modifier.size(size)
            .then(if (!enabled) Modifier.focusProperties { canFocus = false } else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer {
                val lift = if (tier != AuraVisualTier.Lite && motion) 1f + .06f * focusAmt else 1f
                scaleX = lift * press.value
                scaleY = lift * press.value
            }
            .clip(CircleShape)
            .background(c.accent.copy(alpha = .16f * focusAmt))
            .border((1f + focusAmt).dp, c.accent.copy(alpha = idleAlpha + (1f - idleAlpha) * focusAmt), CircleShape)
            .then(
                if (enabled) {
                    Modifier.hoverable(hoverInteraction)
                        .semantics { contentDescription = "更多" }
                        .tvClickable({
                            if (motion && tier != AuraVisualTier.Lite) {
                                scope.launch {
                                    press.snapTo(.93f)
                                    press.animateTo(1f, spring(dampingRatio = .6f, stiffness = Spring.StiffnessMediumLow))
                                }
                            }
                            onClick()
                        })
                } else {
                    Modifier.clearAndSetSemantics { }
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        val dotColor = lerp(c.muted, c.accent, focusAmt)
        Canvas(Modifier.size(18.dp)) {
            val r = this.size.minDimension * .085f
            val cy = this.size.height / 2f
            listOf(.18f, .5f, .82f).forEach { f ->
                drawCircle(dotColor, radius = r, center = Offset(this.size.width * f, cy))
            }
        }
    }
}

@Composable
private fun PlayerIcon(
    icon: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    active: Boolean = false, onFocused: () -> Unit = {},
    text: String? = null,
    size: Dp = if (LocalDeviceProfile.current.touchFirst) 48.dp else 44.dp,
    enabled: Boolean = true,
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val tier = LocalAuraVisualTier.current
    var focused by remember { mutableStateOf(false) }
    val hoverInteraction = remember { MutableInteractionSource() }
    val hovered by hoverInteraction.collectIsHoveredAsState()
    val targetFocus = when {
        !enabled -> 0f
        focused -> 1f
        hovered -> 0.45f
        else -> 0f
    }
    val animMs = if (tier == AuraVisualTier.Lite || !motion) 0 else 150
    val focusAmt by animateFloatAsState(targetFocus, tween(animMs, easing = FastOutSlowInEasing), label = "icon focus")
    val press = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val heartScale = remember { Animatable(1f) }
    val heartRing = remember { Animatable(0f) }
    var pendingHeartBurst by remember { mutableStateOf(false) }
    var pendingUnfavorite by remember { mutableStateOf(false) }
    LaunchedEffect(pendingHeartBurst) {
        if (pendingHeartBurst) {
            delay(1500)
            pendingHeartBurst = false
        }
    }
    LaunchedEffect(pendingUnfavorite) {
        if (pendingUnfavorite) {
            delay(1500)
            pendingUnfavorite = false
        }
    }
    LaunchedEffect(icon) {
        if (icon == "heartFilled" && pendingHeartBurst && motion && tier != AuraVisualTier.Lite) {
            pendingHeartBurst = false
            pendingUnfavorite = false
            launch {
                heartScale.snapTo(0.72f)
                heartScale.animateTo(1.32f, tween(135, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
                heartScale.animateTo(0.93f, tween(95, easing = FastOutSlowInEasing))
                heartScale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
            }
            launch {
                heartRing.snapTo(0f)
                heartRing.animateTo(1f, tween(440, easing = EaseOutCubic))
            }
        } else if (icon == "heart" && pendingUnfavorite && motion && tier != AuraVisualTier.Lite) {
            pendingUnfavorite = false
            pendingHeartBurst = false
            launch {
                heartScale.snapTo(0.86f)
                heartScale.animateTo(1f, tween(150, easing = FastOutSlowInEasing))
            }
        } else {
            if (icon != "heartFilled") pendingHeartBurst = false
            if (icon != "heart") pendingUnfavorite = false
        }
    }
    /* The gold hairline has to sit a step darker on porcelain or it disappears into the paper. */
    val idleAlpha = if (c.isLight) .42f else .15f
    val bgColor = when {
        c.isGlass && focused -> Color.White.copy(alpha = .20f)
        c.isGlass && active -> Color.White.copy(alpha = .17f)
        c.isGlass -> Color.White.copy(alpha = .09f)
        active && c.isLight -> c.accent.copy(alpha = if (focused) .28f else .16f)
        active -> c.accent.copy(alpha = if (focused) .34f else .20f)
        else -> c.accent.copy(alpha = .14f * focusAmt)
    }
    val borderAlpha = if (active) maxOf(.68f, idleAlpha + (1f - idleAlpha) * focusAmt)
        else idleAlpha + (1f - idleAlpha) * focusAmt
    val borderColor = if (c.isGlass) {
        Color.White.copy(alpha = if (focused) .68f else if (active) .52f else .24f)
    } else {
        c.accent.copy(alpha = borderAlpha)
    }
    Box(
        modifier.size(size)
            .then(if (!enabled) Modifier.focusProperties { canFocus = false } else Modifier)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused && enabled) onFocused() }
            .drawBehind {
                val p = heartRing.value
                if (p > .005f && p < .995f) {
                    val baseR = this.size.minDimension / 2f
                    val ringR = baseR * (.85f + .93f * p)
                    val ringAlpha = .68f * (1f - p) * (1f - p)
                    val strokeW = (1.8f - 1.1f * p).coerceAtLeast(.5f).dp.toPx()
                    drawCircle(
                        c.accent.copy(alpha = ringAlpha),
                        radius = ringR,
                        style = Stroke(strokeW),
                    )
                    val sparkAlpha = .82f * (1f - p)
                    val sparkStart = baseR * .92f
                    val sparkAngles = floatArrayOf(15f, 75f, 135f, 195f, 255f, 315f)
                    for (i in sparkAngles.indices) {
                        val rad = sparkAngles[i] * (PI.toFloat() / 180f)
                        val sparkEnd = baseR * (1.55f + if (i % 2 == 0) .12f else 0f)
                        val dist = sparkStart + (sparkEnd - sparkStart) * p
                        val dotR = (if (i % 2 == 0) 1.7f else 1.25f).dp.toPx() * (1f - .55f * p)
                        drawCircle(
                            c.accent.copy(alpha = sparkAlpha),
                            radius = dotR,
                            center = Offset(center.x + cos(rad) * dist, center.y + sin(rad) * dist),
                        )
                    }
                }
            }
            .graphicsLayer {
                val lift = if (tier != AuraVisualTier.Lite && motion) 1f + .06f * focusAmt else 1f
                val total = lift * press.value
                scaleX = total
                scaleY = total
            }
            .clip(CircleShape)
            .background(bgColor)
            .border((1f + focusAmt).dp, borderColor, CircleShape)
            .then(
                if (enabled) {
                    Modifier.hoverable(hoverInteraction)
                        .semantics { contentDescription = label; selected = active }
                        .tvClickable({
                            if (icon == "heart") {
                                pendingHeartBurst = true
                                pendingUnfavorite = false
                            } else if (icon == "heartFilled") {
                                pendingUnfavorite = true
                                pendingHeartBurst = false
                            }
                            if (motion && tier != AuraVisualTier.Lite) {
                                scope.launch {
                                    press.snapTo(if (icon.startsWith("heart")) .96f else .93f)
                                    press.animateTo(1f, spring(dampingRatio = .6f, stiffness = Spring.StiffnessMediumLow))
                                }
                            }
                            onClick()
                        })
                } else {
                    Modifier.clearAndSetSemantics { }
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (text != null) {
            /* Two letters read as "this is a video", which a screen-with-a-play glyph does not
               at 20dp — it reads as "fullscreen" next to the real fullscreen mark. The disc and
               the focus ring are shared with the icon buttons so the row stays one rhythm. */
            val labelColor = if (active) c.accent else lerp(c.muted.copy(alpha = .68f), c.foreground, focusAmt)
            Text(text, color = labelColor, fontSize = 11.5f.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium, letterSpacing = .9.sp, maxLines = 1)
            if (active) {
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = 5.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(c.accent),
                )
            }
        } else {
            val glyphColor = if (icon == "heartFilled" || active) c.accent else lerp(c.muted, c.accent, focusAmt)
            val glyphModifier = Modifier.size(if (icon.startsWith("heart")) 19.dp else 20.dp).let { base ->
                if (icon.startsWith("heart")) {
                    base.graphicsLayer {
                        scaleX = heartScale.value
                        scaleY = heartScale.value
                    }
                } else {
                    base
                }
            }
            Glyph(icon, glyphModifier, glyphColor)
        }
    }
}

internal fun translationFeedbackMessage(
    enabled: Boolean,
    hasSubLyrics: Boolean,
    translating: Boolean,
    neteaseEnabled: Boolean,
): String = when {
    !enabled -> "翻译歌词 · 已关闭"
    hasSubLyrics -> "翻译歌词 · 已开启"
    translating -> "翻译歌词 · 已开启，正在匹配译文…"
    !neteaseEnabled -> "翻译歌词 · 已开启（当前曲目无译文，可在 ⋯→歌词 开启网易云补译）"
    else -> "翻译歌词 · 已开启（当前曲目暂无可用译文）"
}

internal fun translationFinishMessage(hasSubLyrics: Boolean): String =
    if (hasSubLyrics) "翻译歌词 · 已匹配并显示译文" else "翻译歌词 · 未找到该曲目的译文"

internal fun playbackStatusGlyph(paused: Boolean): String = if (paused) "play" else "pause"

@Composable
private fun PlayButton(playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val tier = LocalAuraVisualTier.current
    var focused by remember { mutableStateOf(false) }
    val hoverInteraction = remember { MutableInteractionSource() }
    val hovered by hoverInteraction.collectIsHoveredAsState()
    val targetFocus = when {
        focused -> 1f
        hovered -> 0.45f
        else -> 0f
    }
    val animMs = if (!motion) 0 else 160
    val focusAmt by animateFloatAsState(targetFocus, tween(animMs, easing = FastOutSlowInEasing), label = "play focus")
    val press = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val breatheActive = focused && playing && tier != AuraVisualTier.Lite && motion
    val breathState: State<Float>? = if (breatheActive) {
        rememberInfiniteTransition(label = "play breath").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "play breath phase",
        )
    } else null
    val ringWidth = (1.3f + .9f * focusAmt).dp
    val ringColor = lerp(c.accent.copy(alpha = .46f), lerp(c.accent, c.foreground, .28f), focusAmt)
    val iconColor = if (c.isLight) c.onAccent else lerp(c.foreground, c.accent, focusAmt)
    val iconFadeMs = if (motion) 140 else 0
    Box(
        modifier.size(58.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .hoverable(hoverInteraction)
            .semantics { contentDescription = if (playing) "暂停" else "播放" }
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .drawBehind {
                // Read breathing animation inside draw phase so 60-120fps pulses never recompose.
                val breathPhase = breathState?.value ?: 0f
                val haloAlpha = when {
                    c.isLight -> focusAmt * (.86f + .12f * breathPhase)
                    breatheActive -> .28f + .16f * breathPhase
                    else -> .34f * focusAmt
                }
                val haloScale = if (breatheActive) 1f + .045f * breathPhase else 1f
                if (haloAlpha > .005f) {
                    drawCircle(
                        c.accent.copy(alpha = haloAlpha),
                        radius = (size.minDimension / 2f) * haloScale,
                        style = Stroke(2.2.dp.toPx()),
                    )
                }
            }
            .clip(CircleShape)
            .clickable(onClick = {
                if (motion) {
                    scope.launch {
                        press.snapTo(.91f)
                        press.animateTo(1f, spring(dampingRatio = .6f, stiffness = Spring.StiffnessMediumLow))
                    }
                }
                onClick()
            }),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(52.dp)
                .graphicsLayer {
                    scaleX = press.value
                    scaleY = press.value
                }
                .clip(CircleShape)
                .drawBehind {
                    if (c.isLight) {
                        drawCircle(c.accent)
                        return@drawBehind
                    }
                    drawCircle(c.accent.copy(alpha = .08f * (1f - focusAmt)))
                    if (focusAmt > .005f) {
                        drawCircle(
                            Brush.radialGradient(
                                listOf(c.accent.copy(alpha = .28f * focusAmt), c.accent.copy(alpha = .14f * focusAmt)),
                            ),
                        )
                    }
                }
                .border(ringWidth, ringColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(
                targetState = playing,
                animationSpec = tween(iconFadeMs),
                label = "play icon",
            ) { isPlaying ->
                Glyph(if (isPlaying) "pause" else "play", Modifier.size(20.dp), iconColor)
            }
        }
    }
}

/* The pill says what is playing; the platform glyph is the whole "from". The ⋯ menu carries
   the source in words, so the room stays quiet. */
@Composable
private fun StreamPill(platform: MusicPlatform?, text: String) {
    val c = LocalPrismColors.current
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(c.accent.copy(alpha = .07f))
            .border(1.dp, c.accent.copy(alpha = .24f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (platform != null) {
            PlatformIcon(platform, Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, color = c.accent, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AudioSpecLine(tags: List<AudioBadgeChip>, modifier: Modifier = Modifier) {
    if (tags.isEmpty()) return
    val c = LocalPrismColors.current
    Text(
        tags.joinToString("  ·  ") { it.label },
        color = c.muted.copy(alpha = .84f),
        fontSize = 11.sp,
        style = TextStyle(fontFeatureSettings = "tnum"),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/* stacked = nothing beside the sleeve, so the words sit in a column of their own and centre
   themselves; inline = the words hang under a corner-placed sleeve and stay left-aligned. */
@Composable
private fun IdentityText(
    title: String, artistName: String?, stream: String,
    tags: List<AudioBadgeChip> = emptyList(),
    platform: MusicPlatform?, status: String, stacked: Boolean,
    textAlpha: () -> Float, modifier: Modifier = Modifier,
) {
    val c = LocalPrismColors.current
    Column(modifier.graphicsLayer { alpha = textAlpha() }) {
        if (stacked) {
            Text(
                title, color = c.foreground, fontSize = 27.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (artistName != null) {
                Spacer(Modifier.height(9.dp))
                Text(
                    artistName, color = c.muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(16.dp))
            StreamPill(platform, stream)
            if (tags.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                AudioSpecLine(tags)
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Text(status, color = c.muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } else {
            /* 左对齐，贴住封面的左边线：这块是偏轴的（封面在左、歌词在右），居中会多出一条
               自己的轴线；而且歌名一变长，居中会把参差的边左右推，左对齐只有右端在变。 */
            Text(
                title, color = c.foreground, fontSize = 22.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (artistName != null || stream.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (artistName != null) {
                        Text(
                            artistName, color = c.muted, fontSize = 12.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    StreamPill(platform, stream)
                }
            }
            if (tags.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                AudioSpecLine(tags, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Immersion(
    song: Song?, lyrics: List<LyricLine>, lyricStatus: LyricStatus, showLyricPane: Boolean,
    clock: State<Long>, lyricClock: State<Long>, duration: Long,
    active: Int, sizes: LyricSizes, subLyrics: Boolean, playing: Boolean, phase: PlaybackPhase,
    audioBadges: PlayerAudioBadges = PlayerAudioBadges(""),
    level: Int, barVisible: Boolean, motion: Boolean, focus: FocusRequester, onPlay: () -> Unit,
    onInteraction: () -> Unit, seekHint: String, message: String,
    canSeek: Boolean = false, onSeek: (Long) -> Unit = {},
    skipHud: Pair<String, String>? = null,
    oledPixelShift: Boolean = true,
    onExit: () -> Unit = {},
    showQuietBack: Boolean = false,
    zoomed: Boolean = false,
    lyricsEnabled: Boolean = true,
) {
    val c = LocalPrismColors.current
    val deviceProfile = LocalDeviceProfile.current
    val touchFirst = deviceProfile.touchFirst
    val isTv = deviceProfile.isTv
    val safeInsets = if (!isTv) WindowInsets.systemBars.union(WindowInsets.displayCutout) else null
    val topChromeInsets = if (safeInsets != null) {
        Modifier.windowInsetsPadding(safeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
    } else Modifier
    val bottomChromeInsets = if (safeInsets != null) {
        Modifier.windowInsetsPadding(safeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
    } else Modifier
    val isLight = c.isLight
    val (shiftX, shiftY) = rememberOledPixelShift(oledPixelShift, motion)
    val showLyricNote = !showLyricPane && lyricStatus != LyricStatus.Loading
    // Gently spotlight the top-left track title for 3s when a new track starts in dimmed immersion.
    var trackSpotlight by remember { mutableStateOf(false) }
    var lastImmersionKey by remember { mutableStateOf(song?.key) }
    LaunchedEffect(song?.key) {
        val currentKey = song?.key
        if (currentKey != null && lastImmersionKey != null && currentKey != lastImmersionKey) {
            trackSpotlight = true
            delay(3_000)
            trackSpotlight = false
        }
        lastImmersionKey = currentKey
    }
    val identityAlpha by animateFloatAsState(
        if (level > 1 && !trackSpotlight) .38f else 1f,
        tween(if (motion) 900 else 0),
        label = "immersion identity",
    )
    val enter = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { if (motion) enter.animateTo(1f, tween(820, easing = LinearEasing)) }
    fun beat(from: Float, to: Float) =
        ((enter.value - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

    val rawPaused = !playing && !phase.loading && !phase.holdControls
    var paused by remember(song?.key) { mutableStateOf(false) }
    LaunchedEffect(song?.key, rawPaused) {
        if (rawPaused) {
            delay(180) // Absorb transient false-pause frame during Media3 track transition.
            paused = true
        } else {
            paused = false
        }
    }

    var prevPaused by remember(song?.key) { mutableStateOf(paused) }
    var stateHud by remember(song?.key) { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(song?.key, paused) {
        if (paused != prevPaused) {
            prevPaused = paused
            if (!paused) {
                stateHud = "play" to ""
                delay(1_000)
                stateHud = null
            } else {
                stateHud = null
            }
        }
    }

    /* The light *is* the cover: three clamped radials plus a vignette, on from the first frame
       whether or not the lyrics have landed. Nothing about the room waits for the text. */
    val wash = rememberAmbience(song)
    val backdropPalette = remember(wash, c.accent, c.background, isLight) {
        deriveCoverBackdropPalette(wash, c.accent, c.background, isLight)
    }
    val lamp = remember { Animatable(0f) }
    LaunchedEffect(showLyricNote, motion) {
        if (showLyricNote) {
            delay(if (motion) 320 else 0)
            lamp.animateTo(1f, tween(if (motion) 700 else 0))
        } else lamp.animateTo(0f, tween(if (motion) 260 else 0))
    }
    val breathPhase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(showLyricNote, motion, playing) {
        if (!showLyricNote || !motion || !playing) return@LaunchedEffect
        val stepNanos = 1_000_000_000L / 30L
        var start = 0L
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (start == 0L) start = now
                if (last == 0L || now - last >= stepNanos) {
                    last = now
                    breathPhase.floatValue = ((now - start) / 1_000_000_000f) * (2f * PI.toFloat() / 8f)
                }
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(c.background)
            .focusRequester(focus).focusable()
            .pointerInput(Unit) { detectTapGestures { onInteraction() } },
    ) {
        // Apple Music-style 4-quadrant adaptive gradient mesh backdrop cached once per track palette.
        Spacer(Modifier.fillMaxSize().drawWithCache {
            fun makeGlow(color: Color, alpha: Float, cx: Float, cy: Float, r: Float) =
                Brush.radialGradient(
                    listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * .46f), Color.Transparent),
                    center = Offset(size.width * cx, size.height * cy), radius = size.width * r,
                )
            val glowGain = if (isLight) .62f else 1f
            val base = Brush.linearGradient(
                listOf(backdropPalette.c2, backdropPalette.c3),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
            val g0 = makeGlow(backdropPalette.c1, .92f * glowGain, .20f, .18f, .64f)
            val g1 = makeGlow(backdropPalette.c4, .82f * glowGain, .84f, .24f, .58f)
            val g2 = makeGlow(backdropPalette.c2, .80f * glowGain, .26f, .84f, .62f)
            val g3 = makeGlow(backdropPalette.c3, .76f * glowGain, .82f, .86f, .60f)
            onDrawBehind {
                drawRect(base)
                drawRect(g0)
                drawRect(g1)
                drawRect(g2)
                drawRect(g3)
            }
        })
        if (lamp.value > 0f) {
            Canvas(Modifier.fillMaxSize()) {
                val pulse = if (motion && playing) sin(breathPhase.floatValue) else 0f
                val centre = Offset(size.width * .5f, size.height * .45f)
                val r = size.minDimension * .34f * (1f + .035f * pulse)
                val warm = lerp(if (isLight) c.accent else Color(0xFFF0D9A8), c.accent, .35f)
                val tail = exp(-5.6f)
                val peakAlpha = (if (isLight) .30f else .75f) * lamp.value * (1f + .06f * pulse)
                val stops = List(13) { i ->
                    val t = i / 12f
                    warm.copy(alpha = (((exp(-5.6f * t * t) - tail) / (1f - tail)) * peakAlpha).coerceIn(0f, 1f))
                }
                drawCircle(Brush.radialGradient(stops, center = centre, radius = r), radius = r, center = centre)
            }
        }
        /* Vignette on the lyric column only: theme-aware so porcelain gets a soft warm paper veil
           instead of a muddy black cloud. */
        Spacer(Modifier.align(Alignment.Center).fillMaxWidth(.86f).fillMaxHeight(.66f).drawWithCache {
            val scrimBase = if (isLight) c.background else Color.Black
            val scrimPeak = if (isLight) .52f else .44f
            val mid = Offset(size.width * .5f, size.height * .5f)
            val vignette = Brush.radialGradient(
                (0..6).map { i ->
                    val t = i / 6f
                    scrimBase.copy(alpha = scrimPeak * (1f - t) * (1f - t))
                },
                center = mid, radius = size.minDimension * .62f,
            )
            onDrawBehind {
                val guard = 1f - .55f * lamp.value
                if (guard > 0.01f) drawRect(vignette, alpha = guard)
            }
        })

        val meta = song?.artist.orEmpty().takeIf { it.isNotBlank() && it != "未知歌手" }.orEmpty()
        val barAlpha by animateFloatAsState(
            if (barVisible) 1f else 0f,
            tween(if (motion) 260 else 0, easing = FastOutSlowInEasing),
            label = "immersion bar alpha",
        )
        Box(Modifier.fillMaxSize().graphicsLayer {
            translationX = shiftX.toPx()
            translationY = shiftY.toPx()
        }) {
        Row(
            Modifier.align(Alignment.TopStart)
                .then(topChromeInsets)
                .padding(start = 32.dp, top = 24.dp)
                .fillMaxWidth(.72f)
                .graphicsLayer { alpha = identityAlpha * beat(.55f, 1f) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showQuietBack) {
                PlayerQuietBackButton(
                    onClick = onExit,
                    enabled = barVisible,
                    modifier = Modifier.graphicsLayer { alpha = barAlpha },
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                song?.title.orEmpty(), color = c.foreground.copy(alpha = .84f), fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(3.dp).clip(CircleShape).background(c.foreground.copy(alpha = .28f)))
                Spacer(Modifier.width(12.dp))
                Text(meta, color = c.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val immersionBadge = listOfNotNull(
                audioBadges.dolbyCoverBadge,
                audioBadges.primary.takeIf { it.isNotBlank() },
            ).distinct().joinToString(" · ")
            if (immersionBadge.isNotBlank()) {
                Spacer(Modifier.width(12.dp))
                Text(
                    immersionBadge,
                    color = c.accent.copy(alpha = .78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(c.accent.copy(alpha = .08f))
                        .border(1.dp, c.accent.copy(alpha = .22f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }

        if (showLyricNote) {
            // Ambient centered breathing artwork companion when there are no lyrics / lyrics closed.
            BoxWithConstraints(
                Modifier.align(Alignment.Center).fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val artDim = if (zoomed) {
                    minOf(maxWidth * .36f, maxHeight * .54f).coerceIn(220.dp, 340.dp)
                } else {
                    168.dp
                }
                Column(
                    Modifier.offset(y = (-12).dp).graphicsLayer {
                        val a = lamp.value
                        val pulse = if (motion && playing) 1f + .022f * sin(breathPhase.floatValue) else 1f
                        alpha = a
                        scaleX = (.94f + .06f * a) * pulse
                        scaleY = (.94f + .06f * a) * pulse
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (song != null) {
                        Box(
                            Modifier.size(artDim).clip(RoundedCornerShape(if (zoomed) 24.dp else 20.dp))
                                .border(1.dp, c.accent.copy(alpha = .28f), RoundedCornerShape(if (zoomed) 24.dp else 20.dp))
                        ) {
                            CoverArt(song, Modifier.fillMaxSize(), radius = if (zoomed) 24.dp else 20.dp, sampleSize = null)
                        }
                    }
                    if (lyricsEnabled) {
                        Text(
                            lyricStatus.message.ifBlank { "暂无歌词" },
                            color = c.muted, fontSize = 13.sp, letterSpacing = 1.6.sp,
                        )
                    }
                }
            }
        } else if (showLyricPane) {
            RollingLyrics(
                lyrics, active, lyricStatus, lyricClock,
                sizes.text, sizes.line, sizes.support, subLyrics,
                Modifier.align(Alignment.Center)
                    .fillMaxWidth(if (zoomed) .88f else .72f)
                    .fillMaxHeight(if (zoomed) .78f else .62f)
                    .graphicsLayer {
                        val e = beat(.16f, 1f)
                        alpha = e
                        translationY = 24.dp.toPx() * (1f - e)
                    },
                centered = true, fade = .36f,
            )
        }

        val barRailAlpha by animateFloatAsState(
            if (level > 1) 0f else 1f,
            tween(if (motion) 420 else 0, easing = FastOutSlowInEasing),
            label = "immersion rail alpha",
        )
        val barMetaAlpha by animateFloatAsState(
            if (level > 0) 0f else 1f,
            tween(if (motion) 300 else 0, easing = FastOutSlowInEasing),
            label = "immersion meta alpha",
        )
        val barHeight by animateDpAsState(
            if (barVisible) 3.dp else 2.dp,
            tween(if (motion) 240 else 0),
            label = "immersion bar height",
        )
        val barMessage = seekHint.ifEmpty { message }
        val bottomHint = when {
            barMessage.isNotEmpty() -> barMessage
            touchFirst -> if (canSeek) "点按进度条跳转 · 左上角退出沉浸" else "轻点唤醒 · 左上角退出沉浸"
            canSeek -> "确定${if (paused) "播放" else "暂停"} · ↑ ↓ 切歌 · ← → 调进度"
            else -> "确定${if (paused) "播放" else "暂停"} · ↑ ↓ 切歌 · 返回退出沉浸"
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .then(bottomChromeInsets)
                .padding(start = 32.dp, end = 32.dp, bottom = 24.dp)
                .graphicsLayer { alpha = barRailAlpha * beat(.34f, 1f) },
        ) {
            Box(
                Modifier.fillMaxWidth().height(18.dp)
                    .then(if (barVisible && canSeek) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                    .pointerInput(canSeek, duration, barVisible) {
                        detectTapGestures {
                            if (barVisible && canSeek && duration > 0 && size.width > 0) {
                                onSeek((duration * (it.x / size.width).coerceIn(0f, 1f)).toLong())
                            } else onInteraction()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                AuraProgress(
                    progress = { if (duration > 0) (clock.value.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                    height = barHeight,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp).graphicsLayer { alpha = barMetaAlpha },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Glyph(playbackStatusGlyph(paused), Modifier.size(11.dp), c.accent.copy(alpha = .85f))
                    ClockText(clock, duration, forward = true)
                }
                Text(
                    if (barVisible) bottomHint else "",
                    color = if (barMessage.isNotEmpty()) c.accent else c.muted.copy(alpha = .75f),
                    fontSize = 11.sp,
                    letterSpacing = 1.1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                )
                ClockText(clock, duration, forward = false)
            }
        }

        // Calm center status indicator: pure-icon translucent circle when paused/resuming
        // (pixel-locked at center) or glass text pill when skipping tracks (does not capture focus).
        val activeHud = skipHud ?: if (paused) ("play" to "") else stateHud
        var lastHud by remember { mutableStateOf<Pair<String, String>?>(null) }
        if (activeHud != null) lastHud = activeHud
        AnimatedVisibility(
            visible = activeHud != null,
            enter = fadeIn(tween(if (motion) 160 else 0)) + scaleIn(tween(if (motion) 180 else 0), initialScale = .92f),
            exit = fadeOut(tween(if (motion) 220 else 0)) + scaleOut(tween(if (motion) 200 else 0), targetScale = .96f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val shown = activeHud ?: lastHud ?: ("play" to "")
            PlaybackCenterHud(
                icon = shown.first,
                label = shown.second,
                contentDescription = if (shown.second.isBlank()) (if (paused) "播放" else "暂停") else null,
                onClick = onPlay,
            )
        }
        }
    }
}

private val GlassHudFillBrush = Brush.linearGradient(
    listOf(Color(0xA6142338), Color(0x800B1626)),
)
private val GlassHudRimBrush = Brush.linearGradient(
    listOf(Color.White.copy(alpha = .52f), Color(0xFF7DD3FC).copy(alpha = .20f), Color.White.copy(alpha = .28f)),
)

private fun Modifier.playbackHudGlassSurface(shape: Shape, c: PrismColors, tier: AuraVisualTier): Modifier {
    if (c.isGlass) {
        return if (tier == AuraVisualTier.Lite) {
            this.clip(shape)
                .background(Color(0xB30F1D30), shape)
                .border(1.dp, Color.White.copy(alpha = .32f), shape)
        } else {
            this.clip(shape)
                .background(GlassHudFillBrush, shape)
                .border(1.dp, GlassHudRimBrush, shape)
        }
    }
    val isLight = c.panel.luminance() > .5f
    val fill = if (isLight) c.panel.copy(alpha = .72f) else c.panel.copy(alpha = .50f)
    if (tier == AuraVisualTier.Lite) {
        val border = if (isLight) c.line.copy(alpha = .58f) else Color.White.copy(alpha = .16f)
        return this.clip(shape).background(fill, shape).border(1.dp, border, shape)
    }
    val sheen = Brush.verticalGradient(
        if (isLight) listOf(Color.White.copy(alpha = .40f), Color.Transparent)
        else listOf(Color.White.copy(alpha = .10f), Color.Transparent),
    )
    val rim = Brush.verticalGradient(
        if (isLight) listOf(Color.White.copy(alpha = .70f), c.line.copy(alpha = .42f))
        else listOf(Color.White.copy(alpha = .20f), Color.White.copy(alpha = .08f)),
    )
    return this.clip(shape)
        .background(fill, shape)
        .background(sheen, shape)
        .border(1.dp, rim, shape)
}

/**
 * Shared centered playback status HUD for Song Playback (Immersion / AmbientGallery) and MV Playback:
 * - Pure-icon circular emblem (`label.isBlank()`): fixed `72.dp` translucent circle with centered `28.dp`
 *   accent glyph so pause/play swaps stay pixel-locked at dead center with zero horizontal shift.
 * - Translucent glass pill (`label.isNotBlank()`): same light glass material with `30.dp` accent ring
 *   icon + `14.sp` text for feedback that requires wording (track skip, seek, speed, aspect, etc.).
 */
@Composable
internal fun PlaybackCenterHud(
    icon: String,
    label: String = "",
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = LocalPrismColors.current
    val tier = LocalAuraVisualTier.current
    val interactiveModifier = Modifier
        .then(
            if (contentDescription != null) {
                Modifier.clearAndSetSemantics {
                    this.contentDescription = contentDescription
                    if (onClick != null) onClick { onClick(); true }
                }
            } else Modifier
        )
        .then(
            if (onClick != null) {
                Modifier.pointerHoverIcon(PointerIcon.Hand)
                    .pointerInput(onClick) { detectTapGestures { onClick() } }
            } else Modifier
        )

    if (label.isBlank()) {
        Box(
            modifier
                .size(72.dp)
                .playbackHudGlassSurface(CircleShape, c, tier)
                .then(interactiveModifier),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(icon, Modifier.size(28.dp), c.accent)
        }
    } else {
        val pillShape = RoundedCornerShape(50)
        Row(
            modifier
                .playbackHudGlassSurface(pillShape, c, tier)
                .then(interactiveModifier)
                .padding(start = 10.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(30.dp)
                    .clip(CircleShape)
                    .background(c.accent.copy(alpha = .12f))
                    .border(1.2.dp, c.accent.copy(alpha = .58f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Glyph(icon, Modifier.size(14.dp), c.accent)
            }
            Text(label, color = c.foreground.copy(alpha = .94f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/* Living-room gallery clock mode: bridges the gap between scrolling lyrics and full screen-off. */
@Composable
private fun AmbientGallery(
    song: Song?, lyrics: List<LyricLine>, active: Int, subLyrics: Boolean = true,
    clock: State<Long>, duration: Long,
    playing: Boolean, phase: PlaybackPhase,
    level: Int, barVisible: Boolean, motion: Boolean, focus: FocusRequester,
    onPlay: () -> Unit, onInteraction: () -> Unit, seekHint: String, message: String,
    canSeek: Boolean = false, onSeek: (Long) -> Unit = {},
    skipHud: Pair<String, String>? = null,
    oledPixelShift: Boolean = true,
    onExit: () -> Unit = {},
    showQuietBack: Boolean = false,
    zoomed: Boolean = false,
    lyricsEnabled: Boolean = true,
) {
    val c = LocalPrismColors.current
    val deviceProfile = LocalDeviceProfile.current
    val touchFirst = deviceProfile.touchFirst
    val isTv = deviceProfile.isTv
    val safeInsets = if (!isTv) WindowInsets.systemBars.union(WindowInsets.displayCutout) else null
    val topChromeInsets = if (safeInsets != null) {
        Modifier.windowInsetsPadding(safeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
    } else Modifier
    val bottomChromeInsets = if (safeInsets != null) {
        Modifier.windowInsetsPadding(safeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
    } else Modifier
    val horizontalChromeInsets = if (safeInsets != null) {
        Modifier.windowInsetsPadding(safeInsets.only(WindowInsetsSides.Horizontal))
    } else Modifier
    val isLight = c.isLight
    val (shiftX, shiftY) = rememberOledPixelShift(oledPixelShift, motion)
    val enter = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { if (motion) enter.animateTo(1f, tween(780, easing = FastOutSlowInEasing)) }

    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = System.currentTimeMillis()
            nowMs = current
            // Align ticks to the next minute boundary so the clock updates precisely on :00.
            val waitMs = (60_000L - (current % 60_000L)).coerceIn(1_000L, 60_000L)
            delay(waitMs)
        }
    }
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: java.util.Locale.CHINA
    val timeFormatter = remember(locale) { java.text.SimpleDateFormat("HH:mm", locale) }
    val dateFormatter = remember(locale) { java.text.SimpleDateFormat("M月d日 · EEEE", locale) }
    val timeText = remember(nowMs, timeFormatter) { timeFormatter.format(java.util.Date(nowMs)) }
    val dateText = remember(nowMs, dateFormatter) { dateFormatter.format(java.util.Date(nowMs)) }

    var trackSpotlight by remember { mutableStateOf(false) }
    var lastSongKey by remember { mutableStateOf(song?.key) }
    LaunchedEffect(song?.key) {
        val currentKey = song?.key
        if (currentKey != null && lastSongKey != null && currentKey != lastSongKey) {
            trackSpotlight = true
            delay(3_200)
            trackSpotlight = false
        }
        lastSongKey = currentKey
    }
    val galleryDimAlpha by animateFloatAsState(
        if (level > 1 && !trackSpotlight) .74f else 1f,
        tween(if (motion) 1100 else 0),
        label = "gallery dim",
    )

    val rawPaused = !playing && !phase.loading && !phase.holdControls
    var paused by remember(song?.key) { mutableStateOf(false) }
    LaunchedEffect(song?.key, rawPaused) {
        if (rawPaused) {
            delay(180) // Absorb transient false-pause frame during Media3 track transition.
            paused = true
        } else {
            paused = false
        }
    }
    var prevPaused by remember(song?.key) { mutableStateOf(paused) }
    var stateHud by remember(song?.key) { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(song?.key, paused) {
        if (paused != prevPaused) {
            prevPaused = paused
            if (!paused) {
                stateHud = "play" to ""
                delay(1_000)
                stateHud = null
            } else {
                stateHud = null
            }
        }
    }

    val wash = rememberAmbience(song)
    val light = remember(wash, isLight) {
        val base = wash.map {
            val raw = Color(it)
            if (isLight) lerp(raw, c.background, .62f) else dimTo(raw, .13f)
        }.ifEmpty {
            if (isLight) listOf(lerp(c.accent, c.background, .68f), lerp(c.accent, Color.White, .72f))
            else listOf(dimTo(c.accent, .13f), dimTo(lerp(c.accent, Color.Black, .55f), .10f))
        }
        List(2) { base[it % base.size] }
    }
    val artistName = song?.artist.orEmpty().takeIf { it.isNotBlank() && it != "未知歌手" }.orEmpty()
    val currentLyric = lyrics.getOrNull(active)?.text.orEmpty().trim()

    BoxWithConstraints(
        Modifier.fillMaxSize().background(if (isLight) c.background else Color(0xFF060709))
            .focusRequester(focus).focusable()
            .pointerInput(Unit) { detectTapGestures { onInteraction() } },
    ) {
        val w = maxWidth
        val h = maxHeight
        val artSize = minOf(w * .24f, h * .44f)

        // Quiet low-saturation gallery wall wash (cached once per song).
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val gain = if (isLight) .44f else .82f
            val rightWash = Brush.radialGradient(
                listOf(light[0].copy(alpha = .42f * gain), Color.Transparent),
                center = Offset(size.width * .68f, size.height * .46f),
                radius = size.width * .56f,
            )
            val leftWash = Brush.radialGradient(
                listOf(light[1].copy(alpha = .28f * gain), Color.Transparent),
                center = Offset(size.width * .24f, size.height * .54f),
                radius = size.width * .52f,
            )
            onDrawBehind {
                drawRect(rightWash)
                drawRect(leftWash)
            }
        })

        // Foreground shifted smoothly every minute when OLED pixel shift is enabled.
        val barAlpha by animateFloatAsState(
            if (barVisible) 1f else 0f,
            tween(if (motion) 260 else 0, easing = FastOutSlowInEasing),
            label = "gallery bar alpha",
        )
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = shiftX.toPx()
                translationY = shiftY.toPx()
                alpha = enter.value
            },
        ) {
            if (showQuietBack) {
                PlayerQuietBackButton(
                    onClick = onExit,
                    enabled = barVisible,
                    modifier = Modifier.align(Alignment.TopStart)
                        .then(topChromeInsets)
                        .padding(start = 32.dp, top = 24.dp)
                        .graphicsLayer { alpha = barAlpha },
                )
            }
            val compactGallery = w < 760.dp
            val clockScale = if (!compactGallery) 1f else (w / 760.dp).coerceIn(0.45f, 1f)
            Row(
                Modifier.align(Alignment.Center)
                    .then(horizontalChromeInsets)
                    .fillMaxWidth(.84f)
                    .offset(y = (-14).dp)
                    .graphicsLayer { alpha = galleryDimAlpha },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (!compactGallery) 56.dp else (56.dp * clockScale).coerceAtLeast(20.dp)),
            ) {
                // Left column: low-glare architectural living-room clock + subtle lyric whisper.
                Column(
                    Modifier.weight(1.15f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        timeText,
                        color = c.foreground.copy(alpha = if (isLight) .84f else .88f),
                        fontSize = if (!compactGallery) 112.sp else (112f * clockScale).sp,
                        lineHeight = if (!compactGallery) 116.sp else (116f * clockScale).sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = if (!compactGallery) 3.sp else (3f * clockScale).sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(if (!compactGallery) 10.dp else (10.dp * clockScale).coerceAtLeast(4.dp)))
                    Text(
                        dateText,
                        color = c.muted.copy(alpha = .82f),
                        fontSize = if (!compactGallery) 18.sp else (18f * clockScale).coerceAtLeast(13f).sp,
                        letterSpacing = 1.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(if (!compactGallery) 28.dp else (28.dp * clockScale).coerceAtLeast(10.dp)))
                    Box(Modifier.width(42.dp).height(1.dp).background(c.accent.copy(alpha = .32f)))
                    Spacer(Modifier.height(if (!compactGallery) 18.dp else (18.dp * clockScale).coerceAtLeast(8.dp)))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        NowPlayingBars(
                            color = c.accent.copy(alpha = .78f),
                            height = 12.dp,
                            barWidth = 2.5.dp,
                            active = playing,
                        )
                        Text(
                            song?.title.orEmpty().ifBlank { "等待播放" },
                            color = c.foreground.copy(alpha = .86f),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (artistName.isNotBlank()) {
                            Text("·", color = c.muted.copy(alpha = .45f), fontSize = 15.sp)
                            Text(
                                artistName,
                                color = c.muted.copy(alpha = .82f),
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // Fixed-height lyric whisper slot so the architectural clock never shifts vertically
                    // on pause/resume or instrumental breaks, with gentle line-to-line dissolve.
                    Box(
                        Modifier.fillMaxWidth().padding(top = 10.dp).height(22.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Crossfade(
                            targetState = currentLyric,
                            animationSpec = tween(if (motion) 380 else 0, easing = FastOutSlowInEasing),
                            label = "gallery lyric whisper",
                        ) { line ->
                            if (line.isNotBlank()) {
                                Text(
                                    line,
                                    color = c.muted.copy(alpha = if (playing) .58f else .38f),
                                    fontSize = 13.sp,
                                    letterSpacing = .6.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    val currentSubLyric = if (subLyrics) {
                        lyrics.getOrNull(active)?.let { it.translation ?: it.supportingLines.firstOrNull() }.orEmpty()
                    } else ""
                    Box(
                        Modifier.fillMaxWidth().padding(top = 4.dp).height(18.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Crossfade(
                            targetState = currentSubLyric,
                            animationSpec = tween(if (motion) 380 else 0, easing = FastOutSlowInEasing),
                            label = "gallery lyric translation",
                        ) { trans ->
                            if (trans.isNotBlank()) {
                                Text(
                                    trans,
                                    color = c.muted.copy(alpha = if (playing) .44f else .28f),
                                    fontSize = 11.sp,
                                    letterSpacing = .4.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Right column: framed square artwork with subtle vinyl-halo plinth.
                Box(
                    Modifier.size(artSize + 36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AuraOrbit(
                        Modifier.fillMaxSize().alpha(if (isLight) .55f else .85f),
                        active = playing && motion,
                    )
                    Box(
                        Modifier.size(artSize)
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.panel.copy(alpha = .45f))
                            .border(1.dp, c.accent.copy(alpha = .24f), RoundedCornerShape(18.dp))
                            .padding(6.dp),
                    ) {
                        CoverArt(song, Modifier.fillMaxSize(), radius = 13.dp, sampleSize = null)
                    }
                }
            }

            // Quiet bottom progress + wake hint (fades smoothly across levels 0 -> 1 -> 2).
            val galleryRailAlpha by animateFloatAsState(
                if (level > 1) 0f else 1f,
                tween(if (motion) 420 else 0, easing = FastOutSlowInEasing),
                label = "gallery rail alpha",
            )
            val galleryMetaAlpha by animateFloatAsState(
                if (level > 0) 0f else 1f,
                tween(if (motion) 300 else 0, easing = FastOutSlowInEasing),
                label = "gallery meta alpha",
            )
            val galleryBarHeight by animateDpAsState(
                if (barVisible) 3.dp else 2.dp,
                tween(if (motion) 240 else 0),
                label = "gallery bar height",
            )
            val barMessage = seekHint.ifEmpty { message }
            val bottomHint = when {
                barMessage.isNotEmpty() -> barMessage
                touchFirst -> if (canSeek) "点按进度条跳转 · 左上角返回" else "轻点唤醒 · 左上角返回"
                canSeek -> "确定${if (paused) "播放" else "暂停"} · ↑ ↓ 切歌 · ← → 调进度 · 返回退出画框"
                else -> "确定${if (paused) "播放" else "暂停"} · ↑ ↓ 切歌 · 返回退出画框"
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .then(bottomChromeInsets)
                    .padding(start = 32.dp, end = 32.dp, bottom = 24.dp)
                    .graphicsLayer { alpha = galleryRailAlpha },
            ) {
                Box(
                    Modifier.fillMaxWidth().height(18.dp)
                        .then(if (barVisible && canSeek) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                        .pointerInput(canSeek, duration, barVisible) {
                            detectTapGestures {
                                if (barVisible && canSeek && duration > 0 && size.width > 0) {
                                    onSeek((duration * (it.x / size.width).coerceIn(0f, 1f)).toLong())
                                } else onInteraction()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    AuraProgress(
                        progress = { if (duration > 0) (clock.value.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                        height = galleryBarHeight,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp).graphicsLayer { alpha = galleryMetaAlpha },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Glyph(playbackStatusGlyph(paused), Modifier.size(11.dp), c.accent.copy(alpha = .85f))
                        ClockText(clock, duration, forward = true)
                    }
                    Text(
                        if (barVisible) bottomHint else "",
                        color = if (barMessage.isNotEmpty()) c.accent else c.muted.copy(alpha = .75f),
                        fontSize = 11.sp,
                        letterSpacing = 1.1.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                    )
                    ClockText(clock, duration, forward = false)
                }
            }

            // Calm center pause / resume emblem or track-skip glass pill.
            val activeHud = skipHud ?: if (paused) ("play" to "") else stateHud
            var lastHud by remember { mutableStateOf<Pair<String, String>?>(null) }
            if (activeHud != null) lastHud = activeHud
            AnimatedVisibility(
                visible = activeHud != null,
                enter = fadeIn(tween(if (motion) 160 else 0)) + scaleIn(tween(if (motion) 180 else 0), initialScale = .92f),
                exit = fadeOut(tween(if (motion) 220 else 0)) + scaleOut(tween(if (motion) 200 else 0), targetScale = .96f),
                modifier = Modifier.align(Alignment.Center),
            ) {
                val shown = activeHud ?: lastHud ?: ("play" to "")
                PlaybackCenterHud(
                    icon = shown.first,
                    label = shown.second,
                    contentDescription = if (shown.second.isBlank()) (if (paused) "播放" else "暂停") else null,
                    onClick = onPlay,
                )
            }
        }
    }
}

/* 一行只做一件事，控件形状说出是哪件：Step = 左右键改值（‹ v ›），Open = OK 进下一层（›），
   Toggle = 开关（胶囊），Select = 单选（确定即生效，不画箭头）。 */
private enum class RowKind { Step, Open, Toggle, Select }

internal const val LYRIC_HEADING_HINT = "略过开头重复的歌名和歌手"

private data class MenuEntry(
    /* 行的身份。列表按能力增减行，位置不再稳定，按键只能按身份分发。 */
    val id: String,
    val label: String, val value: String, val dim: Boolean, val kind: RowKind,
    val on: Boolean = false, val icon: String = "",
    /* 步进行在两端是走不动的。箭头按方向单独画：没有下一档就不画那个箭头，
       比「画着箭头但按了没反应」诚实。 */
    val canUp: Boolean = true, val canDown: Boolean = true,
    /* 这一行为什么不能动。放在行尾当理由，不靠用户猜。 */
    val note: String = "",
    val group: Int = 0,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayerMenu(
    song: Song?,
    artistName: String?, albumName: String?, sourceLabel: String, stream: String, playingTier: String,
    platform: MusicPlatform?,
    ladder: List<String>, tiers: List<String>,
    qualityEnabled: Boolean, qualitySwitching: String, qualityNotice: String,
    playMode: PlaybackMode, radioActive: Boolean, radioLoading: Boolean,
    canArtist: Boolean, canAlbum: Boolean,
    hideHeading: Boolean, onHideHeading: (Boolean) -> Unit,
    fontLevel: String, subLyrics: Boolean, hasSubLyrics: Boolean = false,
    showLyrics: Boolean = true, onShowLyrics: (Boolean) -> Unit = {},
    immersionZoom: Boolean = false, onImmersionZoom: (Boolean) -> Unit = {},
    lyricTranslating: Boolean = false, offsetMs: Long, canCalibrate: Boolean,
    lyricSource: String, lyricSourceLabel: String, lyricActiveSource: String,
    lrclibEnabled: Boolean, kugouEnabled: Boolean, neteaseEnabled: Boolean,
    onToggleNetease: ((Boolean) -> Unit)? = null,
    lyricStatus: LyricStatus, probes: Map<String, LyricProbe>, onProbe: () -> Unit,
    onLyricSource: (String?) -> Unit,
    onClose: ((() -> Unit)?) -> Unit, onQuality: (String) -> Unit,
    onSongActions: (() -> Unit)? = null,
    onArtist: () -> Unit, onAlbum: () -> Unit,
    onOtherSources: (() -> Unit)?, onMv: (() -> Unit)? = null,
    onFontLevel: (String) -> Unit, onSubLyrics: (Boolean) -> Unit, onCalibration: (Long) -> Unit,
    onMode: () -> Unit, onModeStep: (Int) -> Unit, onRadio: () -> Unit,
    sleepTimerLabel: String = "关闭", onSleepTimerStep: (Int) -> Unit = {},
    startRowId: String? = null,
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val tier = LocalAuraVisualTier.current
    val animateMenu = motion && tier != AuraVisualTier.Lite
    var level by remember { mutableIntStateOf(1) }
    val informationHeight = with(LocalDensity.current) { 32.sp.toDp() }
    var row by remember { mutableIntStateOf(0) }
    // Returning from lyric settings restores the parent row.
    var parentRow by remember { mutableIntStateOf(0) }
    var sourceRow by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(2) { withFrameNanos { } }; runCatching { focus.requestFocus() } }
    val enter = remember { Animatable(if (animateMenu) 0f else 1f) }
    LaunchedEffect(Unit) { if (animateMenu) enter.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
    var closing by remember { mutableStateOf(false) }
    var afterClose by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun dismiss(action: (() -> Unit)? = null) {
        if (!closing) { afterClose = action; closing = true }
    }
    fun back() {
        when (level) {
            2 -> { level = 1; row = parentRow }
            3 -> { level = 2; row = sourceRow }
            else -> dismiss()
        }
    }
    LaunchedEffect(closing) {
        if (closing) {
            if (animateMenu) enter.animateTo(0f, tween(150))
            onClose(afterClose)
        }
    }

    /* Exclude tiers already found unavailable for this song. 被过滤掉的那一档不再出现在
       步进里 —— 能滚到的每一档都真的能播，比「滚过去才发现不支持」少一次失望。 */
    val rungs = ladder.ifEmpty { tiers }
    val usable = if (qualityEnabled) rungs.filter { tiers.isEmpty() || it in tiers } else emptyList()
    val current = playingTier.ifBlank { usable.lastOrNull().orEmpty() }
    val at = usable.indexOfFirst { it == current }
    /* 当前播放的档位可能不在这首歌的可用列表里（音源回退过一档）。那时两个方向都还能换，
       取那一侧最近的一档；否则按位置判断两端。 */
    val canUp = if (at < 0) usable.isNotEmpty() else at < usable.lastIndex
    val canDown = if (at < 0) usable.isNotEmpty() else at > 0
    /* 取流途中把箭头收掉：这一段按键确实不生效，画着箭头等于承诺下一次按下会动。
       行本身不压灰 —— 「切换中…」要是灰色的，看起来像失败了。 */
    val stepping = qualitySwitching.isNotBlank()
    val qualityNote = when {
        stepping -> audioQualityLabel(qualitySwitching)
        !qualityEnabled -> "本地文件"
        usable.isEmpty() -> "本音源未提供音质"
        usable.size < 2 -> "仅此一档"
        else -> ""
    }
    val qualityValue = when {
        stepping -> "切换中…"
        current.isBlank() -> "—"
        else -> audioQualityLabel(current)
    }

    /* 拿不到的歌手/专辑直接不出这一行：一行灰字既没有信息量，也挡着下面的入口。
       头部本来就在显示歌手和专辑名，删掉这两行不丢信息。 */
    val level1 = buildList {
        add(MenuEntry("quality", "音源档位", qualityValue, !stepping && !canUp && !canDown, RowKind.Step,
            icon = "fader", canUp = canUp && !stepping, canDown = canDown && !stepping, note = qualityNote, group = 0))
        if (song != null && onSongActions != null) {
            add(MenuEntry("songActions", "添加到歌单 / 更多", "", false, RowKind.Open, icon = "plus", group = 1))
        }
        if (canArtist) add(MenuEntry("artist", "查看歌手", "", false, RowKind.Open, icon = "artist", group = 1))
        if (canAlbum) add(MenuEntry("album", "查看专辑", "", false, RowKind.Open, icon = "album", group = 1))
        if (onOtherSources != null) add(MenuEntry("sources", "其他音源", "", false, RowKind.Open, icon = "layers", group = 1))
        if (onMv != null) add(MenuEntry("mv", "观看 MV", "", false, RowKind.Open, icon = "mv", group = 1))
        add(MenuEntry("lyric", "歌词", if (showLyrics) fontLevel else "已关闭", false, RowKind.Open, icon = "lyric", group = 2))
        add(MenuEntry("immersionZoom", "放大沉浸式", "", false, RowKind.Toggle, on = immersionZoom, icon = "expand", group = 2))
        /* 播放模式是行内步进（左右键直接切模式），和音频质量一样，不是二级菜单。 */
        add(MenuEntry("mode", "播放模式", playMode.label, false, RowKind.Step, icon = when (playMode) {
            PlaybackMode.SEQUENTIAL -> "list"
            PlaybackMode.REPEAT_ALL -> "repeat"
            PlaybackMode.REPEAT_ONE -> "repeatOne"
            PlaybackMode.SHUFFLE -> "shuffle"
        }, group = 2))
        add(MenuEntry("sleepTimer", "睡眠定时", sleepTimerLabel, false, RowKind.Step,
            icon = "history", canUp = true, canDown = true, group = 2))
        add(MenuEntry("radio", "极光电台", if (radioLoading) "准备中" else "", radioLoading, RowKind.Toggle,
            on = radioActive, icon = "radio", group = 2))
    }
    /* Coming back from 歌手/专辑 should land on the row that opened it, not row one. */
    LaunchedEffect(startRowId) {
        val index = level1.indexOfFirst { it.id == startRowId }
        if (index >= 0) row = index
    }
    val level2 = buildList {
        add(MenuEntry("showLyrics", "显示歌词", "", false, RowKind.Toggle, on = showLyrics,
            note = "关闭后播放页与沉浸模式仅展示大封面", icon = "lyric"))
        add(MenuEntry("font", "字号", fontLevel, false, RowKind.Step, icon = "fontSize"))
        add(MenuEntry("heading", "隐藏片头信息", "", false, RowKind.Toggle, on = hideHeading, icon = "eyeOff"))
        add(MenuEntry("sub", "翻译与注音", "", false, RowKind.Toggle, on = subLyrics,
            note = when {
                lyricTranslating -> "正在匹配译文…"
                hasSubLyrics -> "当前曲目含翻译/注音"
                !neteaseEnabled -> "暂无译文 · 可开启下方网易云补译"
                else -> "当前词源未提供翻译"
            }, icon = "layers"))
        if (onToggleNetease != null) {
            add(MenuEntry("neteaseFallback", "网易云补译", "", false, RowKind.Toggle, on = neteaseEnabled,
                note = "无译文时自动补全中文翻译", icon = "lyric"))
        }
        val currentSource = lyricSourceLabel.ifBlank {
            if (lyricSource.isBlank()) "自动" else LyricSources.label(lyricSource)
        }
        val stateNote = when (lyricStatus) {
            LyricStatus.Loading -> "加载中…"
            LyricStatus.Ready -> "已加载"
            LyricStatus.Error -> "加载失败"
            is LyricStatus.Empty -> "暂无歌词"
        }
        if (lrclibEnabled || kugouEnabled || neteaseEnabled)
            add(MenuEntry("source", "歌词来源", currentSource, false, RowKind.Open,
            note = stateNote, icon = "list"))
        /* 没有歌词就没有可校准的东西，这一行不出现。 */
        if (canCalibrate) add(MenuEntry("calibrate", "时间校准", calibrationText(offsetMs), false, RowKind.Step, icon = "history"))
    }
    /* 打开来源列表时才请求，每行说清自己处在哪一步：查询中、可用、无结果、连接失败。
       「使用中」是选择，不是可进入的入口，所以这些行一律不画 ›。 */
    val enabledSources = buildList {
        if (lrclibEnabled) add(LyricSources.LRCLIB to "LRCLIB")
        if (kugouEnabled) add(LyricSources.KUGOU to "酷狗音乐")
        if (neteaseEnabled) add(LyricSources.NETEASE to "网易云音乐")
    }
    val settled = probes.isNotEmpty() && probes.values.none { it.state == LyricProbeState.LOADING }
    /* 固定顺序，结果回来也不重排，否则行位置和焦点都会跳；最佳来源只用文案标出。 */
    val bestId = if (settled) {
        enabledSources.map { it.first }
            .filter { probes[it]?.state == LyricProbeState.READY }
            .maxByOrNull { probes[it]?.payload?.score ?: Int.MIN_VALUE }
    } else null
    val activeId = lyricSource.ifBlank { lyricActiveSource }
    val level3 = buildList {
        if (lyricSource.isNotBlank()) add(MenuEntry("restore", "恢复自动选择", "",
            false, RowKind.Select, icon = "lyric", note = "插件优先"))
        fun addSource(id: String, name: String) {
            val state = probes[id]?.state ?: LyricProbeState.LOADING
            add(MenuEntry(id, name, when {
                activeId == id -> "使用中"
                state == LyricProbeState.LOADING -> "查询中…"
                state == LyricProbeState.READY && id == bestId -> "最佳匹配"
                state == LyricProbeState.READY -> "可用"
                state == LyricProbeState.EMPTY -> "无结果"
                state == LyricProbeState.FAILED -> "连接失败"
                else -> "不支持歌词"
            }, state == LyricProbeState.EMPTY || state == LyricProbeState.UNSUPPORTED,
                RowKind.Select, icon = "layers",
                note = if (state == LyricProbeState.FAILED) "按确定重试" else ""))
        }
        addSource(LyricSources.PLUGIN, "音源插件")
        enabledSources.forEach { (id, name) -> addSource(id, name) }
    }
    val rows = when (level) { 1 -> level1; 2 -> level2; else -> level3 }
    val index = row.coerceIn(0, rows.lastIndex)
    val scrollState = rememberScrollState()
    val rowRequesters = remember(level, rows.size) { List(rows.size) { BringIntoViewRequester() } }
    LaunchedEffect(level, index, rows.size) {
        withFrameNanos { }
        when (index) {
            0 -> scrollState.animateScrollTo(0)
            rows.lastIndex -> {
                rowRequesters.getOrNull(index)?.bringIntoView()
                if (scrollState.maxValue > scrollState.value) {
                    scrollState.animateScrollTo(scrollState.maxValue)
                }
            }
            else -> rowRequesters.getOrNull(index)?.bringIntoView()
        }
    }

    fun stepFont(dir: Int) {
        val options = lyricFontLevels
        val i = options.indexOf(fontLevel).coerceAtLeast(0)
        onFontLevel(options[(i + dir).coerceIn(0, options.lastIndex)])
    }

    fun stepQuality(dir: Int) {
        /* 正在取流时不接受第二次按键：连按只会把上一个请求取消掉，用户看到的是「按了没动静」。 */
        if (!qualityEnabled || qualitySwitching.isNotBlank() || usable.isEmpty()) return
        val here = usable.indexOfFirst { it == current }
        val next = if (here >= 0) usable.getOrNull(here + dir)
                   else if (dir > 0) usable.firstOrNull { it != current } else usable.lastOrNull { it != current }
        if (next != null && next != current) onQuality(next)
    }

    fun activate(at: Int) {
        val entry = rows[at]
        /* 置灰的行用确定键也不该有动作 —— 箭头可以不动，回车更不该假装能动。 */
        if (entry.dim) return
        when (entry.id) {
            "quality" -> if (qualityEnabled && qualitySwitching.isBlank() && usable.size > 1) {
                val here = usable.indexOfFirst { it == current }
                val next = if (here >= 0) usable[(here + 1) % usable.size] else usable.firstOrNull { it != current }
                if (next != null && next != current) onQuality(next)
            }
            "songActions" -> dismiss(onSongActions)
            "artist" -> dismiss(onArtist)
            "album" -> dismiss(onAlbum)
            "sources" -> dismiss(onOtherSources)
            "mv" -> dismiss(onMv)
            "lyric" -> { parentRow = at; level = 2; row = 0 }
            "immersionZoom" -> onImmersionZoom(!immersionZoom)
            "showLyrics" -> onShowLyrics(!showLyrics)
            "mode" -> onMode()
            "sleepTimer" -> onSleepTimerStep(1)
            "radio" -> if (!radioLoading) onRadio()
            "font" -> {
                val i = lyricFontLevels.indexOf(fontLevel).coerceAtLeast(0)
                onFontLevel(lyricFontLevels[(i + 1) % lyricFontLevels.size])
            }
            "heading" -> onHideHeading(!hideHeading)
            "sub" -> onSubLyrics(!subLyrics)
            "neteaseFallback" -> onToggleNetease?.invoke(!neteaseEnabled)
            "source" -> { sourceRow = at; onProbe(); level = 3; row = 0 }
            /* 选源是最后一步：切换后收起菜单，回歌词页看效果。 */
            "restore" -> { onLyricSource(null); dismiss() }
            /* 连接失败说明「这次没问到」，不是「这首歌没有」：
               确定键先重试一轮，不切源也不收起菜单。 */
            "plugin", "lrclib", "kugou", "netease" ->
                if (probes[entry.id]?.state == LyricProbeState.FAILED) onProbe()
                else { onLyricSource(entry.id); dismiss() }
            "calibrate" -> onCalibration((offsetMs + 100).coerceIn(-LyricCalibration.LIMIT_MS, LyricCalibration.LIMIT_MS))
        }
    }

    fun adjustRow(at: Int, dir: Int) {
        val entry = rows.getOrNull(at) ?: return
        if (entry.dim) return
        when (entry.id) {
            "quality" -> stepQuality(dir)
            "mode" -> onModeStep(dir)
            "sleepTimer" -> onSleepTimerStep(dir)
            "radio" -> if (!radioLoading && (dir > 0) != radioActive) onRadio()
            "font" -> stepFont(dir)
            "showLyrics" -> onShowLyrics(dir > 0)
            "immersionZoom" -> onImmersionZoom(dir > 0)
            "heading" -> onHideHeading(dir > 0)
            "sub" -> onSubLyrics(dir > 0)
            "neteaseFallback" -> onToggleNetease?.invoke(dir > 0)
            "calibrate" -> onCalibration((offsetMs + dir * 100L).coerceIn(-LyricCalibration.LIMIT_MS, LyricCalibration.LIMIT_MS))
            /* 画了 › 的行，右键就该和确定键做同一件事：那个箭头的含义
               就是「往右能进去」。只有确定能进的行，不该有箭头。 */
            "songActions", "artist", "album", "lyric", "source", "sources", "mv", "error" -> if (dir > 0) activate(at)
            /* 别的行不认左右：一级页按左不该把整个面板收掉——那和
               「退出」是两件事，却被同一个键做了。 */
            else -> Unit
        }
    }

    // Gesture handlers survive recomposition; each tap must use the current menu values.
    val currentActivate by rememberUpdatedState<(Int) -> Unit> { activate(it) }
    val currentAdjust by rememberUpdatedState<(Int, Int) -> Unit> { at, dir -> adjustRow(at, dir) }
    val currentBack by rememberUpdatedState<() -> Unit> { back() }
    val currentDismiss by rememberUpdatedState<(() -> Unit) -> Unit> { dismiss(it) }

    PrismDialog(onDismissRequest = { currentBack() }, applyEdgeInsets = false) {
        ApplyPrismDialogWindow(dimAmount = .22f)
        val menuShape = RoundedCornerShape(18.dp)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { alpha = enter.value }
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .26f))))
                    .pointerInput(Unit) { detectTapGestures { currentDismiss {} } },
            )
            Column(
                Modifier.align(Alignment.CenterEnd)
                    .prismSafeDrawingPadding(WindowInsetsSides.Vertical + WindowInsetsSides.End)
                    .padding(start = 16.dp, end = if (maxWidth >= 500.dp) 32.dp else 16.dp, top = 20.dp, bottom = 24.dp)
                    .widthIn(max = 452.dp)
                    .fillMaxWidth()
                    .heightIn(max = (maxHeight - 44.dp).coerceAtLeast(240.dp))
                    .graphicsLayer {
                        alpha = enter.value
                        translationY = 22.dp.toPx() * (1f - enter.value)
                    }
                    .prismOpticalSurface(menuShape, c, tier, isDialog = true)
                    .focusRequester(focus)
                    .onPreviewKeyEvent { event ->
                        if (closing) return@onPreviewKeyEvent true
                        if (event.key == Key.Back || event.key == Key.Escape) {
                            if (event.type == KeyEventType.KeyUp && !event.nativeKeyEvent.isCanceled) back()
                            return@onPreviewKeyEvent true
                        }
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            event.key == Key.DirectionUp -> { row = (index - 1).coerceAtLeast(0); true }
                            event.key == Key.DirectionDown -> { row = (index + 1).coerceAtMost(rows.lastIndex); true }
                            event.key == Key.DirectionLeft -> { adjustRow(index, -1); true }
                            /* 歌词那条曾经在这里硬编码 index == 3 抢在 adjust 前面，
                               现在所有 Open 行都由 adjust 统一按 OK 处理。 */
                            event.key == Key.DirectionRight -> { adjustRow(index, 1); true }
                            event.key in PrismConfirmKeys -> { activate(index); true }
                            else -> false
                        }
                    }
                    .focusable().padding(4.dp),
            ) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 4.dp)) {
                    if (level == 1) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (song != null) CoverArt(song, Modifier.size(38.dp), radius = 8.dp, sampleSize = 128)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    song?.title?.ifBlank { artistName ?: "未知歌曲" } ?: (artistName ?: "未知歌手"),
                                    color = c.foreground,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                // Feedback replaces a fixed metadata slot instead of moving any focus row.
                                Box(Modifier.fillMaxWidth().height(informationHeight), contentAlignment = Alignment.CenterStart) {
                                    if (qualityNotice.isNotBlank()) {
                                        Text(
                                            qualityNotice,
                                            color = c.accent.copy(alpha = .86f),
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    } else Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (platform != null) {
                                                PlatformIcon(platform, Modifier.size(13.dp))
                                                Spacer(Modifier.width(5.dp))
                                            }
                                            val artist = artistName?.takeIf { it.isNotBlank() }
                                            val extraMeta = listOfNotNull(
                                                albumName?.takeIf { it.isNotBlank() }?.let { "《$it》" },
                                                sourceLabel.takeIf { it.isNotBlank() },
                                            ).joinToString(" · ")
                                            if (artist != null) {
                                                Text(
                                                    artist,
                                                    color = c.muted,
                                                    fontSize = 12.sp,
                                                    lineHeight = 16.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (extraMeta.isNotBlank()) {
                                                    Text(
                                                        " · $extraMeta",
                                                        color = c.muted,
                                                        fontSize = 12.sp,
                                                        lineHeight = 16.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                }
                                            } else {
                                                Text(
                                                    extraMeta.ifBlank { "未知信息" },
                                                    color = c.muted,
                                                    fontSize = 12.sp,
                                                    lineHeight = 16.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Text(
                                            "输入：${stream.ifBlank { "读取中…" }}",
                                            color = c.muted.copy(alpha = .85f),
                                            fontSize = 11.5.sp,
                                            lineHeight = 15.sp,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            PlaybackMenuHeaderIcon(
                                icon = "close",
                                description = "关闭菜单",
                                color = c.muted,
                                onClick = { currentDismiss {} },
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.foreground.copy(alpha = .09f)))
                    } else {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PlaybackMenuHeaderIcon(
                                icon = "back",
                                description = "返回上一级",
                                color = c.foreground,
                                onClick = { currentBack() },
                            )
                            Text(
                                if (level == 3) "歌词 · 来源" else "歌词",
                                color = c.foreground,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            PlaybackMenuHeaderIcon(
                                icon = "close",
                                description = "关闭菜单",
                                color = c.muted,
                                onClick = { currentDismiss {} },
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.foreground.copy(alpha = .09f)))
                    }
                }
                val edgeFade = if (c.isGlass) Color.Transparent else c.panel.copy(alpha = if (tier == AuraVisualTier.Rich) .92f else 1f)
                Box(Modifier.weight(1f, fill = false)) {
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(scrollState).padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        rows.forEachIndexed { i, entry ->
                            if (i > 0 && entry.group != rows[i - 1].group) {
                                Box(
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
                                        .height(1.dp).background(c.foreground.copy(alpha = .08f)),
                                )
                            }
                            val on = i == index
                            /* ‹ › stays quiet until the row has focus: the brackets are the
                               affordability, not decoration on every line. */
                            val mark = when {
                                entry.dim -> .2f
                                on -> .85f
                                else -> .28f
                            }
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(horizontal = 4.dp)
                                    .semantics(mergeDescendants = true) {
                                        role = if (entry.kind == RowKind.Toggle) androidx.compose.ui.semantics.Role.Switch else androidx.compose.ui.semantics.Role.Button
                                        stateDescription = if (entry.kind == RowKind.Toggle) {
                                            if (entry.on) "已开启" else "已关闭"
                                        } else listOf(entry.value, entry.note).filter { it.isNotBlank() }.joinToString("，")
                                        if (entry.dim) disabled()
                                        else onClick(label = entry.label) { row = i; activate(i); true }
                                    }
                                    .graphicsLayer {
                                        val gap = .5f * i / rows.lastIndex.coerceAtLeast(1)
                                        val a = ((enter.value - gap) / (1f - gap)).coerceIn(0f, 1f)
                                        alpha = a
                                        translationY = 12.dp.toPx() * (1f - a)
                                    }
                                    .bringIntoViewRequester(rowRequesters[i])
                                    .prismRowVisual(focused = on, cornerRadius = 10.dp)
                                    .then(if (!entry.dim) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                                    .pointerInput(i, entry.id, entry.dim) { if (!entry.dim) detectTapGestures { row = i; currentActivate(i) } }
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (entry.icon.isNotEmpty()) {
                                    Box(
                                        Modifier.size(28.dp).clip(RoundedCornerShape(8.dp))
                                            .background(if (entry.dim) c.foreground.copy(alpha = .04f) else c.accent.copy(alpha = if (on) .18f else .10f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Glyph(entry.icon, Modifier.size(17.dp),
                                            if (entry.dim) c.muted.copy(alpha = .35f) else c.accent.copy(alpha = if (on) 1f else .84f))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                }
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        entry.label, color = if (entry.dim) c.muted.copy(alpha = .4f) else c.foreground,
                                        fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                                    )
                                    if (entry.id == "heading") Text(LYRIC_HEADING_HINT, color = c.muted,
                                        fontSize = 12.sp, lineHeight = 16.sp)
                                }
                                val settle = when {
                                    entry.dim -> c.muted.copy(alpha = .4f)
                                    on || (entry.kind == RowKind.Toggle && entry.on) || entry.value == "使用中" -> c.accent
                                    else -> c.muted
                                }
                                if (entry.kind == RowKind.Toggle) {
                                    if (entry.value.isNotEmpty()) {
                                        Text(entry.value, color = settle, fontSize = 14.sp, maxLines = 1)
                                        Spacer(Modifier.width(12.dp))
                                    }
                                    PrismCapsule(entry.on)
                                } else if (entry.kind == RowKind.Step) {
                                    if (entry.canDown) {
                                        PlaybackMenuStepArrow(
                                            symbol = "‹",
                                            description = "${entry.label} 减小",
                                            color = c.accent.copy(alpha = mark),
                                            enabled = !entry.dim,
                                            key = i to entry.id,
                                            onStep = { row = i; currentAdjust(i, -1) },
                                        )
                                        Spacer(Modifier.width(2.dp))
                                    }
                                    if (entry.value.isNotEmpty()) {
                                        Text(entry.value, color = settle, fontSize = 14.sp, maxLines = 1)
                                    }
                                    if (entry.note.isNotEmpty()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(entry.note, color = c.muted.copy(alpha = .5f), fontSize = 12.sp, maxLines = 1)
                                    }
                                    if (entry.canUp) {
                                        Spacer(Modifier.width(2.dp))
                                        PlaybackMenuStepArrow(
                                            symbol = "›",
                                            description = "${entry.label} 增大",
                                            color = c.accent.copy(alpha = mark),
                                            enabled = !entry.dim,
                                            key = i to entry.id,
                                            onStep = { row = i; currentAdjust(i, 1) },
                                        )
                                    }
                                } else {
                                    /* 打开类行：没东西可进时不画 ›，否则那个箭头就是在承诺一件不会发生的事。 */
                                    val upArrow = entry.kind == RowKind.Open && !entry.dim
                                    if (entry.value.isNotEmpty()) {
                                        Text(entry.value, color = settle, fontSize = 14.sp, maxLines = 1)
                                    }
                                    if (entry.note.isNotEmpty()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(entry.note, color = c.muted.copy(alpha = .5f), fontSize = 12.sp, maxLines = 1)
                                    }
                                    if (upArrow) {
                                        Spacer(Modifier.width(10.dp))
                                        Text("›", color = c.accent.copy(alpha = mark), fontSize = 18.sp)
                                    }
                                }
                            }
                        }
                    }
                    if (scrollState.canScrollBackward) {
                        Box(
                            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(14.dp)
                                .background(Brush.verticalGradient(listOf(edgeFade, Color.Transparent))),
                        )
                    }
                    if (scrollState.canScrollForward) {
                        Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(14.dp)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, edgeFade))),
                        )
                    }
                }
                Text("↑ ↓ 选择 · ← → 调整 · 确定执行 · 返回${if (level == 1) "关闭" else "上一级"}",
                    color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 5.dp))
            }
        }
    }
}

/** Shared non-focusable touch/pointer icon button for playback menu headers. */
@Composable
internal fun PlaybackMenuHeaderIcon(
    icon: String,
    description: String,
    color: Color,
    onClick: () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    Box(
        Modifier.size(36.dp)
            .clip(CircleShape)
            .focusProperties { canFocus = false }
            .pointerHoverIcon(PointerIcon.Hand)
            .semantics {
                contentDescription = description
                onClick(label = description) { currentOnClick(); true }
            }
            .pointerInput(Unit) { detectTapGestures { currentOnClick() } },
        contentAlignment = Alignment.Center,
    ) {
        Glyph(icon, Modifier.size(18.dp), color)
    }
}

/** Shared non-focusable touch/pointer hit target for horizontal stepper arrows in playback menus. */
@Composable
internal fun PlaybackMenuStepArrow(
    symbol: String,
    description: String,
    color: Color,
    enabled: Boolean,
    key: Any?,
    onStep: () -> Unit,
) {
    val currentStep by rememberUpdatedState(onStep)
    Box(
        Modifier.sizeIn(minWidth = 34.dp, minHeight = 34.dp)
            .clip(RoundedCornerShape(8.dp))
            .focusProperties { canFocus = false }
            .semantics(mergeDescendants = true) {
                contentDescription = description
                if (enabled) onClick(label = description) { currentStep(); true }
            }
            .then(
                if (enabled) {
                    Modifier.pointerHoverIcon(PointerIcon.Hand)
                        .pointerInput(key, enabled) { detectTapGestures { currentStep() } }
                } else Modifier
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, color = color, fontSize = 18.sp)
    }
}

private val EaseOutCubic = Easing { t -> 1f - (1f - t) * (1f - t) * (1f - t) }
private val EaseInQuad = Easing { t -> t * t }

@Composable
internal fun PrismScreenOff(
    active: Boolean = true,
    keepAwake: Boolean, motion: Boolean, settled: Boolean, onWake: () -> Unit,
) {
    val window = (LocalContext.current as? Activity)?.window
    val focus = remember { FocusRequester() }
    val wake by rememberUpdatedState(onWake)
    val currentActive by rememberUpdatedState(active)
    val touchFirst = LocalDeviceProfile.current.touchFirst
    val ember = remember { Animatable(0f) }
    val entryBrightness = remember { window?.attributes?.screenBrightness }

    DisposableEffect(window, entryBrightness) {
        onDispose {
            if (window != null && entryBrightness != null) {
                window.attributes = window.attributes.apply { screenBrightness = entryBrightness }
            }
        }
    }
    LaunchedEffect(active) {
        if (active) {
            withFrameNanos { }
            focus.requestFocus()
        } else if (window != null && entryBrightness != null) {
            window.attributes = window.attributes.apply { screenBrightness = entryBrightness }
        }
    }
    /* Wait briefly for the descending black curtain to take hold before lighting the bedside lamp,
       and fade the ember smoothly when waking so it never snaps off. */
    LaunchedEffect(active, motion) {
        if (!active) {
            if (motion) ember.animateTo(0f, tween(180, easing = EaseOutCubic)) else ember.snapTo(0f)
        } else {
            if (motion) {
                delay(180)
                ember.animateTo(1f, tween(680, easing = EaseOutCubic))
            } else ember.snapTo(1f)
        }
    }
    LaunchedEffect(active, settled, motion) {
        if (!active || !settled) return@LaunchedEffect
        delay(2000)
        if (motion) ember.animateTo(0f, tween(1700, easing = EaseInQuad)) else ember.snapTo(0f)
        if (window != null) window.attributes = window.attributes.apply { screenBrightness = 0f }
    }
    val colors = LocalPrismColors.current
    // Even if the app uses the porcelain light theme, screen-off draws on pure black and needs bright warm gold legibility.
    val accent = if (colors.background.luminance() > .5f) Color(0xFFE8C78D) else colors.accent
    BoxWithConstraints(Modifier.fillMaxSize()
        .then(if (keepAwake) Modifier.keepScreenOn() else Modifier)
        .focusRequester(focus)
        .focusProperties { canFocus = active }
        .focusable()
        .pointerInput(Unit) { detectTapGestures { if (currentActive) wake() } }) {
        /* 呼吸：灯亮着就应该有起伏。9 秒一轮、幅度只有几个百分点——看得见「活着」，
           看不出在「闪」。相位只写在 draw 里读，所以不重组。 */
        val breath = remember { mutableFloatStateOf(0f) }
        LaunchedEffect(motion, active) {
            if (!motion) return@LaunchedEffect
            var start = 0L
            var lit = false
            while (true) {
                withFrameNanos { now ->
                    if (start == 0L) start = now
                    breath.floatValue = ((now - start) / 1_000_000_000f) * (2f * PI.toFloat() / 9f)
                }
                if (ember.value > 0f) lit = true else if (lit || !active) break
            }
        }
        /* 半径收在 0.24 屏高：铺到 0.32 时它不再是灯，而是一块背景板；提示语跟着灯心走，
           不再甩到屏幕下方另起一行。 */
        val glowR = maxHeight * .26f
        Canvas(Modifier.fillMaxSize()) {
            val a = ember.value
            if (a <= 0f) return@Canvas
            val pulse = if (motion) sin(breath.floatValue) else 0f
            /* One gradient from core to edge. Two overlapping gradients — a bright disc
               inside a wider halo — is what left the ring: the inner stop fell to a level
               brighter than the halo under it. 往下压一点，它就是洒在屋里的一片暖光，
               而不是悬在空中的一颗球。 */
            val r = size.height * .26f * (1f + .035f * pulse)
            val warm = Color(0xFFF0D9A8)
            val tail = exp(-5.2f)
            val stops = (0..30).map { i ->
                val t = i / 30f
                val g = (exp(-5.2f * t * t) - tail) / (1f - tail)
                lerp(warm, accent, (t / .62f).coerceIn(0f, 1f))
                    .copy(alpha = (g * .84f * a * (1f + .07f * pulse)).coerceIn(0f, 1f))
            }
            scale(1f, .84f, pivot = center) {
                drawCircle(Brush.radialGradient(stops, center = center, radius = r), radius = r, center = center)
            }
        }
        Text(
            if (touchFirst) "播放继续 · 轻点屏幕亮屏" else "播放继续 · 确定或返回亮屏",
            color = accent.copy(alpha = .58f),
            fontSize = 13.sp, letterSpacing = 1.4.sp,
            modifier = Modifier.align(Alignment.Center).offset(y = glowR * .76f)
                .graphicsLayer { alpha = ember.value * (.88f + .12f * sin(breath.floatValue)) },
        )
    }
}

@Composable
private fun RollingLyrics(
    lyrics: List<LyricLine>, active: Int, status: LyricStatus, position: State<Long>,
    textSp: Int, lineSp: Int, supportSp: Int, subLyrics: Boolean,
    modifier: Modifier = Modifier, centered: Boolean = false, fade: Float = .12f,
    animateLoading: Boolean = true,
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val tier = LocalAuraVisualTier.current
    if (lyrics.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            if (status == LyricStatus.Loading) PrismLoadingSkeleton("歌词加载中", motion && animateLoading)
            else Text(status.message.ifBlank { "暂无歌词" }, color = c.muted, fontSize = if (centered) 20.sp else 15.sp,
                textAlign = TextAlign.Center, maxLines = 8, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    val cues = remember(lyrics) { lyricCues(lyrics) }
    val firstLineCueIndex = if (cues.first() is LyricCue.Gap) 1 else 0
    val playingCueIndex by remember(cues, position) {
        derivedStateOf(structuralEqualityPolicy()) {
            val found = cues.binarySearch { it.timeMs.compareTo(position.value) }
            (if (found >= 0) found else -found - 2).coerceAtLeast(0)
        }
    }
    val targetIndex by remember(cues, position, motion) {
        derivedStateOf(structuralEqualityPolicy()) {
            val gap = cues[playingCueIndex] as? LyricCue.Gap
            // Let the dots grow and hold in place. Move the lyrics only as they shrink away.
            if (gap != null && position.value >= lyricGapHandoffStart(gap, motion)) playingCueIndex + 1
            else playingCueIndex
        }
    }
    val inGap = cues[playingCueIndex] is LyricCue.Gap
    val atOpening = targetIndex <= firstLineCueIndex
    // New lyrics get their own scroll state instead of inheriting the previous song's index.
    val state = remember(lyrics) { LazyListState(firstVisibleItemIndex = if (atOpening) 0 else targetIndex) }
    val cut = remember(lyrics) { Animatable(0f) }
    var previousTarget by remember(lyrics) { mutableStateOf(targetIndex) }
    val lyricsFadeModifier = if (tier == AuraVisualTier.Lite || LocalDeviceProfile.current.uhdWindow) {
        modifier.clipToBounds().graphicsLayer { alpha = cut.value }
    } else {
        modifier.clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = cut.value }
            .drawWithCache {
                val steps = 8
                val masks = Array(steps + 1) { bucket ->
                    if (bucket == 0) {
                        Brush.verticalGradient(
                            0f to Color.Black, 1f - fade to Color.Black, 1f to Color.Transparent,
                        )
                    } else {
                        val top = fade * (bucket.toFloat() / steps)
                        Brush.verticalGradient(
                            0f to Color.Transparent, top to Color.Black, 1f - fade to Color.Black, 1f to Color.Transparent,
                        )
                    }
                }
                onDrawWithContent {
                    drawContent()
                    // At the start the upcoming lines are the preview, including the top row.
                    // Introduce the top fade only as lyrics actually scroll offscreen.
                    val topFade = if (state.firstVisibleItemIndex > 0) fade
                        else (state.firstVisibleItemScrollOffset / size.height.coerceAtLeast(1f)).coerceAtMost(fade)
                    drawRect(masks[lyricTopFadeBucket(topFade, fade, steps)], blendMode = BlendMode.DstIn)
                }
            }
    }
    BoxWithConstraints(lyricsFadeModifier) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            // The start boundary holds the first rows in place until their measured
            // centres pass mid-screen. Bottom padding lets the final row settle there too.
            contentPadding = PaddingValues(top = 8.dp, bottom = maxHeight / 2),
            userScrollEnabled = false,
        ) {
            itemsIndexed(cues, key = { _, cue -> when (cue) {
                is LyricCue.Line -> "line-${cue.index}"
                is LyricCue.Gap -> "gap-${cue.endMs}"
            } }) { index, cue ->
                when (cue) {
                    is LyricCue.Line -> Box(Modifier.padding(vertical = if (centered) 10.dp else 6.dp)) {
                        RollingLyricRow(lyrics[cue.index], cue.index, active, position, textSp, lineSp,
                            supportSp, subLyrics, centered, cues[targetIndex], cues[playingCueIndex])
                    }
                    is LyricCue.Gap -> AnimatedVisibility(
                        visible = index == playingCueIndex,
                        enter = expandVertically(tween(if (motion) 400 else 0), expandFrom = Alignment.CenterVertically) +
                            fadeIn(tween(if (motion) 240 else 0)),
                        // The playhead completes the exit inside the row, ahead of the vocal.
                        exit = ExitTransition.None,
                    ) {
                        LyricWaitingDots(cue, position, textSp, lineSp, centered)
                    }
                }
            }
        }
        LaunchedEffect(targetIndex, lyrics, textSp, lineSp, subLyrics, maxHeight, motion) {
            while (state.layoutInfo.viewportSize.height == 0) withFrameNanos { }
            withFrameNanos { }
            val previous = previousTarget
            val sequential = targetIndex == previous + 1
            // Seek jumps fade briefly; consecutive lines scroll normally.
            val jump = abs(targetIndex - previous) > 1
            previousTarget = targetIndex
            if (jump && motion) cut.animateTo(.06f, tween(90, easing = LinearEasing))
            // Keep the intro dots and first line at the top, including when seeking back.
            if (atOpening) {
                if (state.firstVisibleItemIndex != 0 || state.firstVisibleItemScrollOffset != 0) {
                    state.scrollToItem(0)
                }
                cut.animateTo(1f, tween(if (motion) 240 else 0, easing = FastOutSlowInEasing))
                return@LaunchedEffect
            }
            if (state.layoutInfo.visibleItemsInfo.none { it.index == targetIndex }) {
                state.scrollToItem(targetIndex)
                withFrameNanos { }
            }
            val info = state.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == targetIndex } ?: return@LaunchedEffect
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            val delta = item.offset + item.size / 2f - center
            val gapResizing = inGap || cues.getOrNull(previous) is LyricCue.Gap
            if (motion && (sequential || gapResizing)) {
                val handoffGap = if (cues[targetIndex] is LyricCue.Line)
                    (cues[playingCueIndex] as? LyricCue.Gap) ?: (cues.getOrNull(previous) as? LyricCue.Gap)
                    else null
                val scrollMs = handoffGap?.let {
                    (it.endMs - position.value).coerceIn(0L, LYRIC_GAP_COLLAPSE_MS).toInt()
                } ?: 620
                cut.snapTo(1f)
                // Expansion/collapse changes row heights during the scroll. Re-read the layout
                // each frame so the target finishes at the centre instead of drifting afterward.
                state.scroll {
                    var previousFraction = 0f
                    animate(0f, 1f, animationSpec = tween(scrollMs, easing = EditorialEaseOut)) { fraction, _ ->
                        val layout = state.layoutInfo
                        layout.visibleItemsInfo.firstOrNull { it.index == targetIndex }?.let { target ->
                            val error = target.offset + target.size / 2f -
                                (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
                            val portion = (fraction - previousFraction) / (1f - previousFraction).coerceAtLeast(.00001f)
                            scrollBy(error * portion.coerceIn(0f, 1f))
                        }
                        previousFraction = fraction
                    }
                }
            } else {
                state.scrollBy(delta)
                // This effect owns both fades, so a cancelled seek cannot leave lyrics dimmed.
                cut.animateTo(1f, tween(if (motion) 240 else 0, easing = FastOutSlowInEasing))
            }
        }
    }
}

@Composable
internal fun PrismLoadingSkeleton(label: String, animate: Boolean = LocalAuraMotion.current) {
    val c = LocalPrismColors.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val phase = remember { Animatable(0f) }
    val shine = remember(c.foreground) {
        Brush.horizontalGradient(listOf(Color.Transparent, c.foreground.copy(alpha = .16f), Color.Transparent))
    }
    LaunchedEffect(animate, lifecycle) {
        if (animate) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            phase.snapTo(0f)
            phase.animateTo(1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart))
        }
    }
    Column(
        Modifier.widthIn(max = 340.dp).fillMaxWidth(.8f).semantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        listOf(.72f, .92f, .54f).forEach { width ->
            Box(Modifier.fillMaxWidth(width).height(14.dp).clip(RoundedCornerShape(7.dp))
                .background(c.foreground.copy(alpha = .075f))) {
                if (animate) Box(Modifier.fillMaxSize().graphicsLayer {
                    // Cache only this small strip. A frame changes its transform, not its
                    // gradient, layout or text. The parent clips it to the rounded placeholder.
                    compositingStrategy = CompositingStrategy.Offscreen
                    translationX = (phase.value * 2f - 1f) * size.width
                }.background(shine))
            }
        }
    }
}

@Composable
private fun LyricWaitingDots(
    gap: LyricCue.Gap, position: State<Long>, textSp: Int, lineSp: Int, centered: Boolean,
) {
    val color = LocalPrismColors.current.foreground
    val motion = LocalAuraMotion.current
    val density = LocalDensity.current
    val radius = with(density) { (textSp.sp.toPx() * .10f).coerceIn(6.dp.toPx(), 8.dp.toPx()) }
    val step = radius * 3f
    val height = with(density) { lineSp.sp.toDp() } + if (centered) 20.dp else 12.dp
    val exit = remember(gap, position, motion) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (motion) lyricGapExitProgress(gap, position.value)
            else if (position.value >= lyricGapExitStart(gap, false)) 1f else 0f
        }
    }
    val collapse = remember(exit, gap, position, motion) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (motion) smoothGapFraction((position.value - lyricGapHandoffStart(gap, true)).toFloat() / LYRIC_GAP_COLLAPSE_MS)
            else exit.value
        }
    }
    Canvas(Modifier.fillMaxWidth().layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val remainingHeight = (child.height * (1f - collapse.value)).roundToInt()
        layout(child.width, remainingHeight) {
            child.placeRelative(0, (remainingHeight - child.height) / 2)
        }
    }.graphicsLayer {
        val scale = when {
            !motion -> if (collapse.value < 1f) 1f else 0f
            exit.value > 0f -> lyricGapScale(exit.value)
            else -> lyricGapBreathScale(gap, position.value)
        }
        scaleX = scale; scaleY = scale; alpha = 1f - lyricGapFade(exit.value)
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(
            if (centered) .5f else ((radius + step) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f), .5f)
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }.height(height).semantics {
        contentDescription = if (gap.timeMs == 0L) "即将开唱" else "间奏"
    }) {
        // Use the existing calibrated playhead: pausing, seeking and lyric offsets all agree.
        // Only drawing observes the per-frame position; the list is not rebuilt for each dot.
        val start = if (centered) center.x - step else radius
        repeat(3) { dot ->
            val fill = lyricGapDotProgress(gap, dot, position.value, motion)
            drawCircle(color.copy(alpha = .25f + .75f * fill), radius, Offset(start + step * dot, center.y))
        }
    }
}

@Composable
private fun RollingLyricRow(
    line: LyricLine, index: Int, active: Int, position: State<Long>,
    textSp: Int, lineSp: Int, supportSp: Int, subLyrics: Boolean, centered: Boolean,
    focusCue: LyricCue, playingCue: LyricCue,
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val inGap = playingCue is LyricCue.Gap
    val stage = (focusCue as? LyricCue.Line)?.index ?: (active + 1).coerceAtLeast(0)
    val current = index == stage && focusCue is LyricCue.Line && active >= 0 && !inGap
    val settleMs = if (!motion) 0 else if (inGap) LYRIC_GAP_COLLAPSE_MS.toInt() else 620
    val size = textSp.sp
    val leading = lineSp.sp
    val distance = abs(index - stage)
    val targetScale = when {
        current -> 1f
        distance == 1 -> .86f
        distance == 2 -> .80f
        else -> .75f
    }
    val scale = animateFloatAsState(targetScale, tween(settleMs, easing = EditorialEaseOut), label = "lyric scale")
    val opacity = animateFloatAsState(when {
        current -> 1f
        c.isLight && index < stage -> when (distance) { 1 -> .52f; 2 -> .36f; else -> .26f }
        index < stage -> when (distance) { 1 -> .30f; 2 -> .18f; else -> .12f }
        distance == 1 -> if (c.isLight) .68f else .42f
        distance == 2 -> if (c.isLight) .48f else .25f
        else -> if (c.isLight) .34f else .16f
    }, tween(settleMs, easing = EditorialEaseOut), label = "lyric opacity")
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Column(Modifier.fillMaxWidth().graphicsLayer {
        scaleX = scale.value; scaleY = scale.value; alpha = opacity.value
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (centered) .5f else 0f, .5f)
    }, horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        if (current) {
            ActiveLyricText(line, position, size, leading, align)
        }
        else Text(line.text, color = c.foreground, fontSize = size, lineHeight = leading,
            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = align, modifier = Modifier.fillMaxWidth())
        if (subLyrics) line.supportingLines.takeIf { it.isNotEmpty() }?.let { supporting ->
            Text(supporting.joinToString("\n"), color = c.foreground.copy(alpha = if (c.isLight) .82f else .66f),
                fontSize = supportSp.sp, lineHeight = (supportSp + 5).sp, maxLines = 3,
                overflow = TextOverflow.Ellipsis, textAlign = align,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}

@Composable
private fun ActiveLyricText(line: LyricLine, position: State<Long>, textSize: TextUnit, lineHeight: TextUnit, align: TextAlign) {
    LyricText(line, { position.value }, Modifier.fillMaxWidth(), textSize, lineHeight, align)
}

/* One target, one verdict: this capsule says what is playing and opens the player. Every
   transport button that used to live here split focus into five stops for one job. */
@Composable
fun PrismMiniPlayer(
    song: Song?, playing: Boolean, progress: () -> Float, lyrics: List<LyricLine>, lyricPosition: () -> Long, showLyric: Boolean,
    onOpen: () -> Unit, onToggle: () -> Unit,
    openFocus: FocusRequester,
    upTarget: FocusAnchor? = null,
    upMemory: MutableState<FocusRequester?>? = null,
    upRestore: (() -> Boolean)? = null,
    onDownToNav: (() -> Unit)? = null,
    playbackSource: Song? = null,
    visible: Boolean = true,
    playbackMessage: String = "",
) {
    val readLyricPosition by rememberUpdatedState(lyricPosition)
    val line by remember(lyrics, showLyric, visible) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (showLyric && visible) lyrics.lineIndexAt(readLyricPosition()) else -1
        }
    }
    val lyric = lyrics.getOrNull(line)?.text.orEmpty()
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    var focused by remember { mutableStateOf(false) }
    val lightState = animateFloatAsState(if (focused) 1f else 0f, tween(if (motion) 180 else 0), label = "capsule light")
    val shape = RoundedCornerShape(50)
    val toPageEntry = Modifier.focusProperties { upTarget?.takeIf { it.attached }?.let { up = it.requester } }
    val upMemoryRoute = Modifier.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
            if (upRestore?.invoke() == true) return@onPreviewKeyEvent true
            val target = upMemory?.value
            if (target != null && runCatching { target.requestFocus() }.getOrDefault(false)) return@onPreviewKeyEvent true
        }
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && onDownToNav != null) {
            onDownToNav.invoke()
            return@onPreviewKeyEvent true
        }
        false
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showHint = maxWidth >= 760.dp
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f, fill = false).widthIn(max = if (showLyric) 520.dp else 300.dp).fillMaxWidth().height(48.dp)
                .graphicsLayer { translationY = -2.dp.toPx() * lightState.value }
                .drawWithCache {
                    val stroke = if (c.isLight) 2.dp.toPx() else 1.dp.toPx()
                    val strokeStyle = Stroke(stroke)
                    val ringStyle = Stroke(2.dp.toPx())
                    val ringCorner = CornerRadius(size.height / 2f)
                    val strokeSize = Size(size.width - stroke, size.height - stroke)
                    val pads = FloatArray(3) { i -> 2.dp.toPx() * (i + 1) }
                    onDrawWithContent {
                        drawContent()
                        val light = lightState.value
                        if (light <= 0f) return@onDrawWithContent
                        drawRoundRect(
                            c.accent.copy(alpha = if (c.isLight) light else .5f * light),
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = strokeSize,
                            cornerRadius = ringCorner,
                            style = strokeStyle,
                        )
                        /* Focus is light, not a border: three fading rings outside the shape read
                           as the capsule warming up rather than being outlined. */
                        for (k in 1..3) {
                            val pad = pads[k - 1]
                            drawRoundRect(
                                c.accent.copy(alpha = .07f * light / k),
                                topLeft = Offset(-pad, -pad),
                                size = Size(size.width + pad * 2, size.height + pad * 2),
                                cornerRadius = CornerRadius(ringCorner.x + pad),
                                style = ringStyle,
                            )
                        }
                    }
                }
                .focusRequester(openFocus).then(toPageEntry)
                .onFocusChanged { focused = it.isFocused }
                /* No menu of its own: the Menu key must not fall through to 暂停. */
                .onPreviewKeyEvent { it.key == Key.Menu && it.type == KeyEventType.KeyDown }
                .then(upMemoryRoute)
                .clip(shape)
                .then(
                    if (c.isGlass) {
                        Modifier.drawWithCache {
                            val rimPx = 1.dp.toPx()
                            val rimHalf = rimPx / 2f
                            val capsuleCorner = CornerRadius(size.height / 2f)
                            val rimSize = Size(
                                (size.width - rimPx).coerceAtLeast(0f),
                                (size.height - rimPx).coerceAtLeast(0f),
                            )
                            val rimStroke = Stroke(rimPx)
                            val glassFill = Brush.verticalGradient(
                                0f to lerp(c.panel, Color.White, .20f).copy(alpha = .68f),
                                .55f to c.panel.copy(alpha = .58f),
                                1f to lerp(c.panel, Color(0xFF93C5FD), .08f).copy(alpha = .60f),
                            )
                            val glassRim = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = .48f),
                                    Color.White.copy(alpha = .15f),
                                    Color.White.copy(alpha = .30f),
                                ),
                            )
                            onDrawBehind {
                                drawRoundRect(glassFill, cornerRadius = capsuleCorner)
                                drawRoundRect(
                                    glassRim,
                                    topLeft = Offset(rimHalf, rimHalf),
                                    size = rimSize,
                                    cornerRadius = capsuleCorner,
                                    style = rimStroke,
                                )
                            }
                        }
                    } else {
                        Modifier
                            .background(c.panel.copy(alpha = .97f))
                            .then(if (c.isLight) Modifier.border(1.dp, c.line, shape) else Modifier)
                    },
                )
                .semantics { contentDescription = if (song == null) "搜索音乐" else "打开正在播放" }
                .tvClickable(onOpen, if (song == null) null else onToggle),
        ) {
            Row(
                Modifier.fillMaxSize().padding(start = 6.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(song, Modifier.size(36.dp), 18.dp, sampleSize = 128)
                Spacer(Modifier.width(12.dp))
                if (song == null) {
                    Text("此刻，适合听点什么？", color = c.foreground, fontSize = 14.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                } else if (playbackMessage.isEmpty() && showLyric && lyric.isNotBlank()) {
                    Text(
                        lyric, color = c.foreground.copy(alpha = .92f), fontSize = 14.sp, maxLines = 1,
                        modifier = Modifier.weight(1f).focusedMarquee(focused),
                    )
                } else {
                    Column(Modifier.weight(1f)) {
                        Text(song.title, color = c.foreground, fontSize = 14.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(
                            playbackMessage.ifBlank { song.artist.ifBlank { (playbackSource ?: song).sourceLabel } },
                            color = c.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (song != null) {
                    Spacer(Modifier.width(12.dp))
                    NowPlayingBars(c.accent, Modifier.height(13.dp), barWidth = 2.5.dp, active = playing)
                    Spacer(Modifier.width(10.dp))
                    Glyph("chevR", Modifier.size(11.dp).graphicsLayer { alpha = .28f + .62f * lightState.value }, c.accent)
                }
            }
            AuraProgress(progress = progress, height = 2.dp, modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp))
        }
        if (showHint) {
            Spacer(Modifier.weight(1f))
            Text(
                miniPlayerShortcutHint(focused, song != null),
                color = c.muted.copy(alpha = if (focused) .82f else .56f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        }
    }
}

/* 一条直轨，但让它有生命：未播段是可数的短刻度（还没录上去的音轨），已播段是实心金线，
   线尾拖一小段彗尾，接缝一颗会呼吸的点，播放时还有一道很淡的光沿已播段扫过去。
   这些都是叠加在「播到哪了」之上的细部，读数永远优先——所以轨道本体始终是平直的。 */
@Composable
internal fun ProgressRail(progress: () -> Float, focused: Boolean, playing: Boolean, modifier: Modifier = Modifier,
    buffered: (() -> Float)? = null, scrubbing: Boolean = false,
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    // Isolate playhead invalidations from the artwork. No perpetual sweep during scrubbing, Lite tier, or UHD playback.
    if (scrubbing || LocalDeviceProfile.current.uhdWindow || LocalAuraVisualTier.current == AuraVisualTier.Lite || !motion) {
        Spacer(modifier.fillMaxHeight().graphicsLayer().drawWithCache {
            val width = (if (focused || scrubbing) 3.dp else 2.dp).toPx()
            val radius = (if (focused || scrubbing) 6.dp else 4.dp).toPx()
            val track = c.foreground.copy(alpha = if (c.isLight) .18f else .22f)
            val cached = c.foreground.copy(alpha = .36f)
            onDrawBehind {
                val y = size.height / 2f
                val start = Offset(0f, y)
                val head = Offset(size.width * progress().coerceIn(0f, 1f), y)
                drawLine(track, start, Offset(size.width, y), width, StrokeCap.Round)
                buffered?.let { read ->
                    val end = size.width * read().coerceIn(0f, 1f)
                    if (end > head.x) drawLine(cached, head, Offset(end, y), width, StrokeCap.Round)
                }
                drawLine(c.accent, start, head, width, StrokeCap.Round)
                drawCircle(c.accent, radius, head)
            }
        })
        return
    }
    val thickState = animateDpAsState(if (focused) 3.dp else 2.dp, tween(if (motion) 180 else 0), label = "rail thickness")
    val knobState = animateDpAsState(if (focused) 13.dp else 7.dp, tween(if (motion) 180 else 0), label = "rail knob")
    val cycle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(motion, playing) {
        if (!motion || !playing) return@LaunchedEffect
        val stepNanos = 1_000_000_000L / 20L
        val periodNanos = 5_600_000_000f
        var start = 0L
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (start == 0L) start = now
                if (last == 0L || now - last >= stepNanos) {
                    last = now
                    cycle.floatValue = ((now - start) / periodNanos) % 1f
                }
            }
        }
    }
    Spacer(modifier.fillMaxHeight().graphicsLayer().drawWithCache {
        val tickDash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx()))
        val playedColors = if (c.isLight) listOf(c.accent, lerp(c.accent, c.glow, .22f))
            else listOf(c.accent.copy(alpha = .85f), lerp(c.accent, Color.White, .32f))
        val tailColors = listOf(Color.Transparent, c.foreground.copy(alpha = .22f))
        val sweepColors = listOf(Color.Transparent, Color.White.copy(alpha = .12f), Color.Transparent)
        val glowColors = listOf(c.accent.copy(alpha = .34f), c.accent.copy(alpha = .10f), Color.Transparent)
        val tailLen = 52.dp.toPx()
        onDrawBehind {
            val y = size.height / 2f
            // The controller already supplies a continuous playhead. Observe it in drawing,
            // without recomposing this component or repeatedly retargeting a lagging tween.
            val end = size.width * progress().coerceIn(0f, 1f)
            val w = thickState.value.toPx()
            val cVal = cycle.floatValue
            buffered?.let { read ->
                val available = size.width * read().coerceIn(0f, 1f)
                if (available > end) drawLine(c.foreground.copy(alpha = .25f), Offset(end, y), Offset(available, y), w, StrokeCap.Round)
            }
            val breath = 1f + .16f * sin(cVal * 4f * PI.toFloat())

            drawLine(
                c.foreground.copy(alpha = if (c.isLight) .32f else if (focused) .24f else .16f),
                Offset(end, y), Offset(size.width, y), w * .8f, StrokeCap.Round,
                pathEffect = tickDash,
            )
            if (end > .5f) {
                drawLine(
                    Brush.horizontalGradient(playedColors, startX = 0f, endX = end.coerceAtLeast(1f)),
                    Offset(0f, y), Offset(end, y), w, StrokeCap.Round,
                )
                // 彗尾：端头后面一小段更亮，眼睛先落在这里
                if (end > tailLen) {
                    drawLine(
                        Brush.horizontalGradient(tailColors, startX = end - tailLen, endX = end),
                        Offset(end - tailLen, y), Offset(end, y), w, StrokeCap.Round,
                    )
                }
                // 扫光：只在播放时，且只在已经播过的那一段里走，不越过接缝
                if (motion && playing && end > w * 8) {
                    val band = size.width * .07f
                    val x = end * (cVal * 1.3f - .15f)
                    clipRect(0f, y - w * 2.2f, end, y + w * 2.2f) {
                        drawRect(
                            Brush.horizontalGradient(sweepColors, startX = x - band, endX = x + band),
                            topLeft = Offset(0f, y - w * 2.2f), size = Size(end, w * 4.4f),
                        )
                    }
                }
            }
            val glowR = knobState.value.toPx() * (if (focused) 1.9f else 1.5f) * breath
            drawCircle(
                Brush.radialGradient(glowColors, center = Offset(end, y), radius = glowR),
                radius = glowR, center = Offset(end, y),
            )
            drawCircle(c.foreground, radius = knobState.value.toPx() / 2f, center = Offset(end, y))
        }
    })
}

internal fun lyricWordProgress(word: LyricWord, nextStart: Long?, position: Long, previousEnd: Long? = null): Float {
    val end = word.endMs ?: nextStart ?: (word.startMs + 400)
    val gap = previousEnd?.let { word.startMs - it }
    val lead = if (gap != null && gap in 1L..180L)
        minOf(gap, 100L, (end - word.startMs).coerceAtLeast(0) / 10) else 0L
    val visualStart = word.startMs - lead
    return ((position - visualStart).toFloat() / (end - visualStart).coerceAtLeast(1)).coerceIn(0f, 1f)
}

private data class LyricRegion(val word: Int, val rect: Rect, val before: Float, val width: Float, val rtl: Boolean)

/** Keep shaping and accessibility in Text; only the paint mask changes with playback. */
@Composable
internal fun LyricText(
    line: LyricLine, position: () -> Long, modifier: Modifier = Modifier,
    fontSize: TextUnit = 26.sp, lineHeight: TextUnit = 35.sp, textAlign: TextAlign = TextAlign.Start,
) {
    val colors = LocalPrismColors.current
    val uhd = LocalDeviceProfile.current.uhdWindow
    val tier = LocalAuraVisualTier.current
    val playback = rememberUpdatedState(position)
    val words = line.words.orEmpty()
    val text = remember(line) { if (words.isEmpty()) line.text else words.joinToString("") { it.text } }
    var layout by remember(text, fontSize, lineHeight) { mutableStateOf<TextLayoutResult?>(null) }
    val fontPx = with(LocalDensity.current) { fontSize.toPx() }
    val regions = remember(words, layout) {
        val measured = layout
        if (measured == null) emptyList() else buildList {
            var offset = 0
            words.forEachIndexed { index, word ->
                val boxes = (offset until offset + word.text.length).groupBy {
                    measured.getLineForOffset(it) to measured.getBidiRunDirection(it)
                }.map { (direction, offsets) ->
                    val bounds = offsets.map { measured.getBoundingBox(it) }
                    Rect(bounds.minOf { it.left }, bounds.minOf { it.top },
                        bounds.maxOf { it.right }, bounds.maxOf { it.bottom }) to direction.second
                }
                val width = boxes.sumOf { it.first.width.toDouble() }.toFloat()
                var before = 0f
                boxes.forEach { (rect, direction) ->
                    if (width > 0f) add(LyricRegion(index, rect, before, width, direction == ResolvedTextDirection.Rtl))
                    before += rect.width
                }
                offset += word.text.length
            }
        }
    }
    val paint = remember(regions, words, colors, fontPx, uhd, tier) {
        if (words.isEmpty()) Modifier
        else Modifier.drawWithCache {
            val sung = if (colors.isLight) colors.accent else colors.foreground
            val halo = if (colors.isLight || uhd || tier == AuraVisualTier.Lite) Shadow.None
                else Shadow(sung.copy(alpha = .14f), Offset.Zero, minOf(fontPx * .12f, 8f))
            val completed = Path()
            val fadeColors = listOf(sung, sung.copy(alpha = 0f))
            val feather = fontPx * .24f
            onDrawWithContent {
                drawContent()
                val measured = layout ?: return@onDrawWithContent
                val now = playback.value()
                completed.rewind()
                var hasCompleted = false
                regions.forEach { region ->
                    val word = words[region.word]
                    val progress = lyricWordProgress(word, words.getOrNull(region.word + 1)?.startMs, now, words.getOrNull(region.word - 1)?.endMs)
                    val filled = (progress * region.width - region.before).coerceIn(0f, region.rect.width)
                    if (filled >= region.rect.width) {
                        completed.addRect(region.rect)
                        hasCompleted = true
                    }
                }
                if (hasCompleted) {
                    clipPath(completed) { drawText(measured, color = sung, shadow = halo) }
                }
                regions.forEach { region ->
                    val word = words[region.word]
                    val end = word.endMs ?: words.getOrNull(region.word + 1)?.startMs
                    if (end != null && now >= end) return@forEach
                    val progress = lyricWordProgress(word, end, now, words.getOrNull(region.word - 1)?.endMs)
                    val filled = (progress * region.width - region.before).coerceIn(0f, region.rect.width)
                    if (filled <= 0f) return@forEach
                    val edge = if (region.rtl) region.rect.right - filled else region.rect.left + filled
                    val direction = if (region.rtl) -1f else 1f
                    val brush = Brush.linearGradient(
                        fadeColors,
                        Offset(edge - feather * direction, 0f), Offset(edge + feather * direction, 0f),
                    )
                    clipRect(region.rect.left, region.rect.top, region.rect.right, region.rect.bottom) {
                        drawText(measured, brush = brush, alpha = 1f, shadow = halo)
                    }
                }
            }
        }
    }
    val resting = when {
        colors.isLight -> .76f
        colors.background == androidx.compose.ui.graphics.Color(0xFF0A0A0A) -> .34f
        else -> .48f
    }
    Text(text, color = colors.foreground.copy(alpha = if (words.isEmpty()) 1f else resting),
        fontSize = fontSize, lineHeight = lineHeight, fontWeight = FontWeight.SemiBold,
        textAlign = textAlign,
        onTextLayout = { layout = it }, modifier = if (words.isEmpty()) modifier else modifier.then(paint))
}

/** Runs on Coil's transformation dispatcher and caches a small, software-rendered backdrop. */
internal object CoverBlur : Transformation {
    override val cacheKey = "prism-cover-blur-64-v1"

    override suspend fun transform(input: Bitmap, size: CoilSize): Bitmap {
        val width = input.width
        val height = input.height
        val pixels = IntArray(width * height)
        val horizontal = IntArray(pixels.size)
        input.getPixels(pixels, 0, width, 0, 0, width, height)
        val radius = 6

        fun blur(source: IntArray, target: IntArray, alongRows: Boolean) {
            val samples = radius * 2 + 1
            for (y in 0 until height) for (x in 0 until width) {
                var alpha = 0
                var red = 0
                var green = 0
                var blue = 0
                for (delta in -radius..radius) {
                    val sx = if (alongRows) (x + delta).coerceIn(0, width - 1) else x
                    val sy = if (alongRows) y else (y + delta).coerceIn(0, height - 1)
                    val pixel = source[sy * width + sx]
                    alpha += pixel ushr 24
                    red += pixel ushr 16 and 255
                    green += pixel ushr 8 and 255
                    blue += pixel and 255
                }
                target[y * width + x] = (alpha / samples shl 24) or (red / samples shl 16) or
                    (green / samples shl 8) or (blue / samples)
            }
        }

        blur(pixels, horizontal, alongRows = true)
        blur(horizontal, pixels, alongRows = false)
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}
