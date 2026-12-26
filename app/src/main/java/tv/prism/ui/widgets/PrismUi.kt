package tv.prism.ui.widgets

import android.app.ActivityManager
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import android.graphics.LinearGradient as AndroidLinearGradient
import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint as AndroidPaint
import android.graphics.RectF as AndroidRectF
import android.graphics.Shader as AndroidShader
import android.graphics.SweepGradient as AndroidSweepGradient
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.ConfigurationCompat
import androidx.palette.graphics.Palette
import androidx.tv.material3.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import java.util.function.Consumer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI
import tv.prism.PartyRequestNotice
import tv.prism.library.Song
import tv.prism.sources.ArtworkUrls
import tv.prism.fn.FnMusic
import tv.prism.ui.LocalDeviceProfile
import tv.prism.ui.LocalPrismDensity
import tv.prism.ui.isConstrainedRamDevice
import tv.prism.ui.requestKeyboardModeIfRemote

enum class AuraVisualTier { Lite, Standard, Rich }

internal val LocalAuraVisualTier = compositionLocalOf { AuraVisualTier.Standard }

@Composable
internal fun rememberAuraVisualTier(): AuraVisualTier {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        when {
            isConstrainedRamDevice(context) || Build.VERSION.SDK_INT < 26 -> AuraVisualTier.Lite
            Build.VERSION.SDK_INT >= 31 -> AuraVisualTier.Rich
            else -> AuraVisualTier.Standard
        }
    }
}

data class PrismColors(
    val background: Color, val panel: Color, val foreground: Color, val muted: Color,
    val accent: Color, val onAccent: Color, val line: Color, val glow: Color,
    val isGlass: Boolean = false,
) {
    val isLight: Boolean = background.luminance() > .5f
    val danger: Color = if (isLight) Color(0xFFA43335) else Color(0xFFE3A098)
}

@Composable
internal fun rememberAnimatedPrismColors(theme: String, animate: Boolean): PrismColors {
    val target = prismColors(theme)
    val spec = tween<Color>(if (animate) 380 else 0, easing = FastOutSlowInEasing)
    val background by animateColorAsState(target.background, spec, label = "theme bg")
    val panel by animateColorAsState(target.panel, spec, label = "theme panel")
    val foreground by animateColorAsState(target.foreground, spec, label = "theme fg")
    val muted by animateColorAsState(target.muted, spec, label = "theme muted")
    val accent by animateColorAsState(target.accent, spec, label = "theme accent")
    val onAccent by animateColorAsState(target.onAccent, spec, label = "theme onAccent")
    val line by animateColorAsState(target.line, spec, label = "theme line")
    val glow by animateColorAsState(target.glow, spec, label = "theme glow")
    val isGlass = target.isGlass
    return remember(background, panel, foreground, muted, accent, onAccent, line, glow, isGlass) {
        PrismColors(background, panel, foreground, muted, accent, onAccent, line, glow, isGlass = isGlass)
    }
}

@Composable
fun Modifier.prismSafeDrawingPadding(
    sides: WindowInsetsSides = WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical,
    includeIme: Boolean = false,
): Modifier {
    if (LocalDeviceProfile.current.isTv) return this
    val base = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val insets = if (includeIme) base.union(WindowInsets.ime) else base
    return this.windowInsetsPadding(insets.only(sides))
}

@Composable
internal fun PrismDialog(
    onDismissRequest: () -> Unit,
    applyEdgeInsets: Boolean = true,
    content: @Composable () -> Unit,
) {
    val prismDensity = LocalPrismDensity.current
    val isTv = LocalDeviceProfile.current.isTv
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = isTv,
        ),
    ) {
        val body: @Composable () -> Unit = {
            if (applyEdgeInsets && !isTv) {
                Box(
                    Modifier.fillMaxSize().prismSafeDrawingPadding(includeIme = true),
                    contentAlignment = Alignment.Center,
                ) {
                    content()
                }
            } else {
                content()
            }
        }
        if (prismDensity != null) {
            CompositionLocalProvider(LocalDensity provides prismDensity, content = body)
        } else {
            body()
        }
    }
}

@Composable
internal fun ApplyPrismDialogWindow(
    dimAmount: Float? = null,
    blurRadius: Int = 12,
    allowBlur: Boolean = true,
) {
    val view = LocalView.current
    val tier = LocalAuraVisualTier.current
    val isTv = LocalDeviceProfile.current.isTv
    val enableBlur = allowBlur && tier == AuraVisualTier.Rich && Build.VERSION.SDK_INT >= 31 &&
        !LocalDeviceProfile.current.uhdWindow
    DisposableEffect(view, dimAmount, blurRadius, enableBlur, isTv) {
        val window = (view.parent as? DialogWindowProvider)?.window
        val original = window?.attributes?.let { WindowManager.LayoutParams().apply { copyFrom(it) } }
        if (!isTv && window != null) {
            @Suppress("DEPRECATION")
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        window?.setDimAmount(dimAmount ?: .52f)
        val manager = if (enableBlur) view.context.getSystemService(WindowManager::class.java) else null
        val listener = if (enableBlur && window != null && manager != null && Build.VERSION.SDK_INT >= 31) {
            Consumer<Boolean> { enabled ->
                if (enabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    window.attributes = window.attributes.apply { blurBehindRadius = blurRadius }
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                }
                window.setDimAmount(dimAmount ?: if (enabled) .32f else .52f)
            }.also { manager.addCrossWindowBlurEnabledListener(it) }
        } else null
        onDispose {
            if (Build.VERSION.SDK_INT >= 31 && listener != null && manager != null) {
                manager.removeCrossWindowBlurEnabledListener(listener)
            }
            if (original != null) window?.attributes = original
        }
    }
}

@Composable
internal fun rememberPrismDialogReveal(): State<Float> {
    val motion = LocalAuraMotion.current
    val animate = motion
    val reveal = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) {
        if (animate && reveal.value < 1f) {
            reveal.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
        } else {
            reveal.snapTo(1f)
        }
    }
    return reveal.asState()
}

internal fun Modifier.prismDialogMotion(progress: Float): Modifier = graphicsLayer {
    alpha = progress
    val s = .97f + .03f * progress
    scaleX = s
    scaleY = s
}

internal fun Modifier.prismDialogMotion(progress: State<Float>): Modifier = graphicsLayer {
    val p = progress.value
    alpha = p
    val s = .97f + .03f * p
    scaleX = s
    scaleY = s
}

private val PillShape = RoundedCornerShape(50)
private val GlassRimBrush = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = .44f), Color.White.copy(alpha = .15f), Color.White.copy(alpha = .28f)),
)
private val GlassHighlightRimBrush = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = .56f), Color.White.copy(alpha = .18f), Color.White.copy(alpha = .32f)),
)
private val GlassSubtleRimBrush = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = .42f), Color.White.copy(alpha = .14f), Color.White.copy(alpha = .26f)),
)

@Composable
internal fun Modifier.prismOpticalSurface(
    shape: RoundedCornerShape,
    c: PrismColors,
    tier: AuraVisualTier = LocalAuraVisualTier.current,
    isDialog: Boolean = false,
    washColor: Color? = null,
    washCenterFraction: Offset = Offset(0.84f, 0.52f),
    borderTint: Color? = null,
): Modifier = this.clip(shape).then(
    remember(shape, c, tier, isDialog, washColor, washCenterFraction, borderTint) {
        Modifier.drawWithCache {
            val isLight = c.isLight
            val isGlass = c.isGlass
            val baseColor = when {
                isDialog && tier == AuraVisualTier.Rich -> c.panel.copy(alpha = if (isLight) .94f else .92f)
                else -> c.panel
            }
            val glassFillBrush = if (isGlass) {
                val baseAlpha = if (isDialog) .72f else .46f
                val topGlass = lerp(c.panel, Color.White, .22f).copy(alpha = (baseAlpha + .12f).coerceAtMost(.88f))
                val midGlass = c.panel.copy(alpha = baseAlpha)
                if (tier == AuraVisualTier.Lite) {
                    Brush.linearGradient(
                        0f to topGlass,
                        1f to midGlass,
                        start = Offset.Zero,
                        end = Offset(size.width * .9f, size.height),
                    )
                } else {
                    val lowGlass = lerp(c.panel, Color(0xFF93C5FD), .10f).copy(alpha = (baseAlpha + .04f).coerceAtMost(.82f))
                    Brush.linearGradient(
                        0f to topGlass,
                        .52f to midGlass,
                        1f to lowGlass,
                        start = Offset.Zero,
                        end = Offset(size.width * .9f, size.height),
                    )
                }
            } else null
            val washBrush = if (washColor != null) {
                val alpha = if (isLight) .12f else .17f
                Brush.radialGradient(
                    colors = listOf(washColor.copy(alpha = alpha), Color.Transparent),
                    center = Offset(size.width * washCenterFraction.x, size.height * washCenterFraction.y),
                    radius = (size.maxDimension * .58f).coerceAtLeast(1f),
                )
            } else null
            val sheenBrush = if (isGlass) null else {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isLight) .32f else .038f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = (size.height * .48f).coerceAtLeast(1f),
                )
            }
            val strokePx = 1.dp.toPx()
            val half = strokePx / 2f
            val radiusPx = (shape.topStart.toPx(size, this) - half).coerceAtLeast(0f)
            val bottomTint = borderTint ?: c.line
            val borderBrush = if (isGlass) {
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = .56f),
                    .35f to c.accent.copy(alpha = .24f),
                    .72f to c.line.copy(alpha = .22f),
                    1f to Color.White.copy(alpha = .34f),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
            } else {
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (isLight) .72f else .16f),
                    .42f to bottomTint.copy(alpha = if (isLight) .65f else .75f),
                    1f to bottomTint.copy(alpha = if (isLight) .95f else .45f),
                )
            }
            val strokeStyle = Stroke(strokePx)
            val rectSize = Size(
                (size.width - strokePx).coerceAtLeast(0f),
                (size.height - strokePx).coerceAtLeast(0f),
            )
            onDrawBehind {
                if (glassFillBrush != null) {
                    drawRect(glassFillBrush)
                } else {
                    drawRect(baseColor)
                }
                if (washBrush != null) drawRect(washBrush)
                if (sheenBrush != null) drawRect(sheenBrush)
                drawRoundRect(
                    brush = borderBrush,
                    topLeft = Offset(half, half),
                    size = rectSize,
                    cornerRadius = CornerRadius(radiusPx),
                    style = strokeStyle,
                )
            }
        }
    }
)

/* Cover colours, one palette per URL; concurrent requests share one pending task. */
private object AmbienceCache {
    private val cache = object : LinkedHashMap<String, List<Int>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Int>>?) = size > 24
    }
    private val pending = HashMap<String, Deferred<List<Int>>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Synchronized fun lookup(url: String): List<Int>? = cache[url]
    @Synchronized private fun store(url: String, colors: List<Int>) { cache[url] = colors }
    suspend fun resolve(url: String, extract: suspend () -> List<Int>): List<Int> {
        lookup(url)?.let { return it }
        val job = synchronized(this) {
            cache[url]?.let { return it }
            pending.getOrPut(url) {
                scope.async(start = CoroutineStart.LAZY) { extract().also { if (it.isNotEmpty()) store(url, it) } }
            }.also { task ->
                task.invokeOnCompletion {
                    synchronized(this@AmbienceCache) { if (pending[url] === task) pending.remove(url) }
                }
            }
        }
        job.start()
        return job.await()
    }
}

/**
 * Extract 4 quadrant average ARGB colours ordered [topLeft, bottomLeft, bottomRight, topRight]
 * so TV ambience matches the phone Apple Music-style cover-adaptive mesh backdrop.
 */
internal fun extractQuadrantPalette(pixels: IntArray, width: Int, height: Int): List<Int> {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return emptyList()
    val sums = Array(4) { LongArray(4) }
    val midX = width / 2
    val midY = height / 2
    val step = if (width >= 32 && height >= 32) 2 else 1
    var y = 0
    while (y < height) {
        val row = y * width
        val rowBottom = y >= midY
        var x = 0
        while (x < width) {
            val px = pixels[row + x]
            val q = when {
                !rowBottom && x < midX -> 0 // top-left
                rowBottom && x < midX -> 1  // bottom-left
                rowBottom -> 2              // bottom-right
                else -> 3                   // top-right
            }
            sums[q][0] += (px ushr 16) and 0xFF
            sums[q][1] += (px ushr 8) and 0xFF
            sums[q][2] += px and 0xFF
            sums[q][3] += 1L
            x += step
        }
        y += step
    }
    return sums.map { sum ->
        val n = sum[3].coerceAtLeast(1L)
        val r = (sum[0] / n).toInt().coerceIn(0, 255)
        val g = (sum[1] / n).toInt().coerceIn(0, 255)
        val b = (sum[2] / n).toInt().coerceIn(0, 255)
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}

@Composable
internal fun rememberAmbience(song: Song?): List<Int> {
    val tier = LocalAuraVisualTier.current
    val context = LocalContext.current.applicationContext
    val artwork = song?.artwork.orEmpty()
    return produceState(initialValue = AmbienceCache.lookup(artwork).orEmpty(), artwork, tier) {
        if (!artwork.startsWith("http") && !artwork.startsWith("content")) return@produceState
        value = AmbienceCache.resolve(artwork) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(artwork)
                    .size(if (tier == AuraVisualTier.Lite) 48 else 64)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .allowHardware(false)
                    .build()
                val bitmap = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                if (bitmap == null) emptyList() else {
                    val w = bitmap.width
                    val h = bitmap.height
                    val quad = if (w > 0 && h > 0 && w * h <= 64 * 64) {
                        val pixels = IntArray(w * h)
                        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                        extractQuadrantPalette(pixels, w, h)
                    } else emptyList()
                    quad.ifEmpty {
                        val palette = Palette.from(bitmap)
                            .maximumColorCount(if (tier == AuraVisualTier.Lite) 8 else 16)
                            .generate()
                        listOfNotNull(
                            palette.vibrantSwatch?.rgb, palette.mutedSwatch?.rgb, palette.darkMutedSwatch?.rgb,
                        ).ifEmpty { listOfNotNull(palette.dominantSwatch?.rgb) }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }.value
}

val LocalPrismColors = compositionLocalOf { prismColors("gold") }
val LocalAuraMotion = staticCompositionLocalOf { true }
internal val LocalMarqueeSuspended = compositionLocalOf { false }
/** Read in the focus layer so list motion doesn't invalidate the card composition. */
internal val LocalListScrolling = compositionLocalOf<() -> Boolean> { { false } }

internal val LocalPlaybackActive = staticCompositionLocalOf { false }

internal enum class PrismQrState { Loading, Waiting, Scanned, Connected, Saving, Confirmed, Expired, Failed }

private const val QR_HALO_FPS = 60L

private val QR_AURORA_STOPS = floatArrayOf(
    0.00f, 0.10f, 0.20f, 0.28f, 0.36f, 0.45f, 0.55f, 0.68f, 0.78f, 0.89f, 1.00f,
)

private val QR_SHEEN_STOPS = floatArrayOf(0.00f, 0.30f, 0.50f, 0.70f, 1.00f)

private fun qrAuroraPalette(c: PrismColors): IntArray {
    val isLight = c.isLight
    val isMono = !isLight && c.accent == c.foreground
    val troughDark = when {
        isLight -> Color(0xFF2B241A)
        isMono -> Color(0xFF1A1A1C)
        else -> Color(0xFF1D1710)
    }
    val troughMid = when {
        isLight -> Color(0xFF473A26)
        isMono -> Color(0xFF2E2E32)
        else -> Color(0xFF312516)
    }
    val warmDeep = if (isLight) c.accent else c.glow
    val warmMid = if (isLight) c.glow else c.accent
    val warmBright = lerp(warmMid, Color(0xFFFFFBF2), if (isMono) 0.55f else 0.45f)
    val crestPearl = lerp(warmMid, Color.White, if (isMono) 0.92f else 0.78f)
    val bronzeNuance = if (isMono) Color(0xFFB8B8BE) else lerp(warmDeep, Color(0xFFE6B08A), 0.32f)
    return intArrayOf(
        troughDark.toArgb(),   // 0.00 recessed dark trough (seamless wrap with 1.00)
        warmDeep.toArgb(),     // 0.10 burnished amber / silver
        warmMid.toArgb(),      // 0.20 theme signature champagne gold
        crestPearl.toArgb(),   // 0.28 incandescent warm pearl crest #1
        warmBright.toArgb(),   // 0.36 luminous highlight tail
        warmDeep.toArgb(),     // 0.45 burnished fade
        troughMid.toArgb(),    // 0.55 recessed dark trough #2
        bronzeNuance.toArgb(), // 0.68 antique copper-gold nuance
        warmBright.toArgb(),   // 0.78 luminous champagne crest #2
        warmDeep.toArgb(),     // 0.89 warm amber tail
        troughDark.toArgb(),   // 1.00 recessed dark trough
    )
}

private fun qrSheenPalette(c: PrismColors): IntArray {
    val isLight = c.isLight
    val isMono = !isLight && c.accent == c.foreground
    val warmMid = if (isLight) c.glow else c.accent
    val crestPearl = lerp(warmMid, Color.White, if (isMono) 0.90f else 0.76f)
    return intArrayOf(
        0x00FFFFFF,
        warmMid.copy(alpha = 0.09f).toArgb(),
        crestPearl.copy(alpha = 0.15f).toArgb(),
        warmMid.copy(alpha = 0.09f).toArgb(),
        0x00FFFFFF,
    )
}

/** Theme-matched orbiting liquid-light frame + periodic surface sheen for TV QR cards. */
@Composable
internal fun PrismQrFrame(
    state: PrismQrState = PrismQrState.Waiting, modifier: Modifier = Modifier,
    pulseToken: Int = 0,
    showCenterBadge: Boolean = false,
    onConfirmationFinished: (() -> Unit)? = null, content: @Composable () -> Unit,
) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val auraColors = remember(c) { qrAuroraPalette(c) }
    val sheenColors = remember(c) { qrSheenPalette(c) }
    val rim = remember { Animatable(1f) }
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(state, motion) {
        if (motion && state == PrismQrState.Waiting) {
            rim.snapTo(0f)
            rim.animateTo(1f, tween(640, easing = FastOutSlowInEasing))
        } else rim.snapTo(1f)
    }
    LaunchedEffect(state, pulseToken, motion) {
        if (motion && (state == PrismQrState.Scanned || state == PrismQrState.Connected || state == PrismQrState.Confirmed || pulseToken > 0)) {
            pulse.snapTo(0f)
            pulse.animateTo(1f, tween(780, easing = FastOutSlowInEasing))
        } else pulse.snapTo(1f)
    }
    val haloLive = motion && state in setOf(
        PrismQrState.Loading, PrismQrState.Waiting, PrismQrState.Scanned, PrismQrState.Connected, PrismQrState.Saving
    )
    val haloLiveState = rememberUpdatedState(haloLive)
    val stateHolder = rememberUpdatedState(state)
    val breathPhase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(haloLive, lifecycle) {
        if (!haloLive) return@LaunchedEffect
        val stepNanos = 1_000_000_000L / QR_HALO_FPS
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var startNanos = 0L
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    if (startNanos == 0L) startNanos = now
                    if (last == 0L || now - last >= stepNanos) {
                        last = now
                        breathPhase.floatValue = ((now - startNanos) / 1_000_000_000.0).toFloat()
                    }
                }
            }
        }
    }

    val completion = remember { Animatable(0f) }
    val onFinished by rememberUpdatedState(onConfirmationFinished)
    val veilAlphaState = animateFloatAsState(
        if (state == PrismQrState.Expired || state == PrismQrState.Failed) .66f else 0f,
        tween(if (motion) 280 else 0),
        label = "二维码失效",
    )
    val liveEmphasisState = animateFloatAsState(
        when (state) {
            PrismQrState.Scanned, PrismQrState.Connected, PrismQrState.Saving -> 1f
            PrismQrState.Confirmed -> 1.25f
            else -> 0f
        },
        tween(if (motion) 360 else 0),
        label = "二维码实况态",
    )
    LaunchedEffect(state, motion, lifecycle) {
        if (state != PrismQrState.Confirmed) completion.snapTo(0f)
        else {
            var delivered = false
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                if (motion) completion.animateTo(1f, tween((880 * (1f - completion.value)).toInt(), easing = LinearEasing))
                else completion.snapTo(1f)
                if (!delivered) {
                    delay(if (motion) 220L else 450L)
                    delivered = true
                    onFinished?.invoke()
                }
            }
        }
    }
    val isLight = c.isLight
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.drawWithCache {
        val inset = 16.dp.toPx()
        val moatInset = 10.dp.toPx()
        val ringInset = 11.5.dp.toPx()
        val moatCornerPx = 18.dp.toPx()
        val ringCornerPx = 16.5.dp.toPx()
        val moatColor = if (isLight) Color(0xFF171920) else Color(0xFF0A0C10)
        val moatW = (size.width - 2 * moatInset).coerceAtLeast(0f)
        val moatH = (size.height - 2 * moatInset).coerceAtLeast(0f)
        val ringW = (size.width - 2 * ringInset).coerceAtLeast(0f)
        val ringH = (size.height - 2 * ringInset).coerceAtLeast(0f)
        val ringRect = AndroidRectF(ringInset, ringInset, size.width - ringInset, size.height - ringInset)
        val sweepShader = AndroidSweepGradient(size.width * 0.5f, size.height * 0.5f, auraColors, QR_AURORA_STOPS)
        val sweepMatrix = AndroidMatrix()
        val auroraStrokePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.STROKE
            strokeCap = AndroidPaint.Cap.ROUND
            strokeJoin = AndroidPaint.Join.ROUND
        }
        val bloomWidthPx = 14.dp.toPx()
        val haloWidthPx = 6.dp.toPx()
        val coreWidthPx = 2.6.dp.toPx()
        val pulseStroke = Stroke(2.dp.toPx())
        val halfMin = size.minDimension * 0.5f

        onDrawBehind {
            val live = haloLiveState.value
            val curState = stateHolder.value
            val phase = breathPhase.floatValue
            val active = liveEmphasisState.value
            val breath = if (live) (0.5f + 0.5f * sin(phase * (2f * PI.toFloat() / 3.4f))) else 0.35f
            val gain = if (isLight) 0.85f else 1f
            val degPerSec = if (curState in setOf(PrismQrState.Scanned, PrismQrState.Connected, PrismQrState.Saving)) 175f else 108f
            val angleDeg = ((if (live) phase * degPerSec else 0f) + 38f) % 360f
            val introScale = if (rim.value < 1f) (0.35f + 0.65f * rim.value) else 1f

            if (ringW > 0f && ringH > 0f && moatW > 0f && moatH > 0f) {
                sweepMatrix.setRotate(angleDeg, center.x, center.y)
                sweepShader.setLocalMatrix(sweepMatrix)
                val bloomAlpha = ((0.24f + 0.10f * breath + 0.14f * active) * gain * introScale).coerceIn(0f, 0.48f)
                val haloAlpha = ((0.44f + 0.12f * breath + 0.16f * active) * gain * introScale).coerceIn(0f, 0.72f)
                val coreAlpha = ((0.94f + 0.06f * active) * introScale).coerceIn(0f, 1f)

                drawIntoCanvas { canvas ->
                    auroraStrokePaint.shader = sweepShader
                    auroraStrokePaint.strokeWidth = bloomWidthPx
                    auroraStrokePaint.alpha = (bloomAlpha * 255f).toInt()
                    canvas.nativeCanvas.drawRoundRect(ringRect, ringCornerPx, ringCornerPx, auroraStrokePaint)
                }

                // Dark obsidian moat isolates the glowing aurora ribbon from the white QR card edge.
                drawRoundRect(
                    color = moatColor,
                    topLeft = Offset(moatInset, moatInset),
                    size = Size(moatW, moatH),
                    cornerRadius = CornerRadius(moatCornerPx),
                )

                drawIntoCanvas { canvas ->
                    auroraStrokePaint.shader = sweepShader
                    auroraStrokePaint.strokeWidth = haloWidthPx
                    auroraStrokePaint.alpha = (haloAlpha * 255f).toInt()
                    canvas.nativeCanvas.drawRoundRect(ringRect, ringCornerPx, ringCornerPx, auroraStrokePaint)

                    auroraStrokePaint.strokeWidth = coreWidthPx
                    auroraStrokePaint.alpha = (coreAlpha * 255f).toInt()
                    canvas.nativeCanvas.drawRoundRect(ringRect, ringCornerPx, ringCornerPx, auroraStrokePaint)
                }
            }

            // Subtle warm ripple expanding once when a phone scans or connects.
            val p = pulse.value
            if (p > 0f && p < 1f) {
                val expand = (halfMin - inset) + (inset + 8.dp.toPx()) * p
                val rippleAlpha = (1f - p) * (1f - p) * 0.62f
                drawRoundRect(
                    color = c.accent.copy(alpha = rippleAlpha),
                    topLeft = Offset(center.x - expand, center.y - expand),
                    size = Size(expand * 2f, expand * 2f),
                    cornerRadius = CornerRadius(14.dp.toPx() + 8.dp.toPx() * p),
                    style = pulseStroke,
                )
            }
        }
    }.padding(16.dp).graphicsLayer().clip(shape)
        .drawWithCache {
            val paper = Brush.verticalGradient(listOf(lerp(Color.White, c.accent, .045f), lerp(Color.White, c.accent, .10f)))
            val check = Path().apply {
                moveTo(size.width * .31f, size.height * .52f)
                lineTo(size.width * .46f, size.height * .66f)
                lineTo(size.width * .70f, size.height * .36f)
            }
            val measure = PathMeasure().apply { setPath(check, false) }
            val segment = Path()
            val checkStroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

            val cardRect = AndroidRectF(0f, 0f, size.width, size.height)
            val cardCornerPx = 12.dp.toPx()
            val bandHalf = (size.width * 0.30f).coerceAtLeast(1f)
            val sheenShader = AndroidLinearGradient(
                -bandHalf, 0f, bandHalf, 0f,
                sheenColors, QR_SHEEN_STOPS, AndroidShader.TileMode.CLAMP,
            )
            val sheenMatrix = AndroidMatrix()
            val sheenPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
            val innerMarginShader = AndroidSweepGradient(size.width * 0.5f, size.height * 0.5f, auraColors, QR_AURORA_STOPS)
            val innerMarginMatrix = AndroidMatrix()
            val innerMarginPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                style = AndroidPaint.Style.STROKE
                strokeWidth = 2.dp.toPx()
                alpha = (0.20f * 255f).toInt()
            }

            onDrawWithContent {
                drawContent()
                val live = haloLiveState.value
                val curState = stateHolder.value
                val veilAlpha = veilAlphaState.value
                val phase = breathPhase.floatValue
                if (live && completion.value == 0f && veilAlpha == 0f && size.width > 0f) {
                    val degPerSec = if (curState in setOf(PrismQrState.Scanned, PrismQrState.Connected, PrismQrState.Saving)) 175f else 108f
                    val angleDeg = ((phase * degPerSec) + 38f) % 360f
                    innerMarginMatrix.setRotate(angleDeg, center.x, center.y)
                    innerMarginShader.setLocalMatrix(innerMarginMatrix)

                    val cycle = (phase / 3.2f) % 1f
                    val drawSheen = cycle <= 0.78f
                    if (drawSheen) {
                        val t = cycle / 0.78f
                        val tx = -size.width * 0.85f + (size.width * 2.70f) * t
                        sheenMatrix.reset()
                        sheenMatrix.postRotate(32f)
                        sheenMatrix.postTranslate(tx, size.height * 0.5f)
                        sheenShader.setLocalMatrix(sheenMatrix)
                    }

                    drawIntoCanvas { canvas ->
                        if (drawSheen) {
                            sheenPaint.shader = sheenShader
                            canvas.nativeCanvas.drawRoundRect(cardRect, cardCornerPx, cardCornerPx, sheenPaint)
                        }
                        innerMarginPaint.shader = innerMarginShader
                        canvas.nativeCanvas.drawRoundRect(cardRect, cardCornerPx, cardCornerPx, innerMarginPaint)
                    }
                }
                val elapsed = completion.value * 880f
                val cover = ((elapsed - 260f) / 240f).coerceIn(0f, 1f)
                if (cover > 0f) drawRect(paper, alpha = cover)
                val progress = ((elapsed - 500f) / 380f).coerceIn(0f, 1f)
                if (progress > 0f) {
                    segment.reset()
                    measure.getSegment(0f, measure.length * progress, segment, true)
                    drawPath(segment, Color.Black.copy(alpha = .86f), style = checkStroke)
                }
                if (veilAlpha > 0f) drawRect(Color(0xFF120E08).copy(alpha = veilAlpha))
            }
        }, contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer()) { content() }
        if (showCenterBadge) {
            val outerBadgeShape = RoundedCornerShape(9.dp)
            val innerBadgeShape = RoundedCornerShape(7.dp)
            Box(
                Modifier.size(36.dp)
                    .graphicsLayer {
                        val live = haloLiveState.value
                        val breathSigned = if (live) sin(breathPhase.floatValue * (2f * PI.toFloat() / 3.4f)) else 0f
                        val pop = if (pulse.value in 0f..1f && motion) sin(pulse.value * PI.toFloat()) else 0f
                        val s = 1f + 0.045f * breathSigned + 0.10f * pop
                        scaleX = s
                        scaleY = s
                    }
                    .clip(outerBadgeShape)
                    .background(Color.White)
                    .padding(3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.fillMaxSize()
                        .clip(innerBadgeShape)
                        .background(Color(0xFF121317))
                        .drawWithCache {
                            val borderW = 1.4.dp.toPx()
                            val halfB = borderW * 0.5f
                            val rimCorner = (7.dp.toPx() - halfB).coerceAtLeast(1f)
                            val rimRect = AndroidRectF(halfB, halfB, size.width - halfB, size.height - halfB)
                            val rimShader = AndroidSweepGradient(size.width * 0.5f, size.height * 0.5f, auraColors, QR_AURORA_STOPS)
                            val rimMatrix = AndroidMatrix()
                            val rimPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                style = AndroidPaint.Style.STROKE
                                strokeWidth = borderW
                            }
                            val onyxGlint = Brush.linearGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.09f),
                                    Color.Transparent,
                                    c.accent.copy(alpha = 0.08f),
                                ),
                            )
                            onDrawWithContent {
                                drawRect(onyxGlint)
                                drawContent()
                                val live = haloLiveState.value
                                val badgeAngle = if (live) (-breathPhase.floatValue * 120f + 140f) % 360f else 140f
                                rimMatrix.setRotate(badgeAngle, center.x, center.y)
                                rimShader.setLocalMatrix(rimMatrix)
                                rimPaint.shader = rimShader
                                rimPaint.alpha = if (live) 235 else 140
                                drawIntoCanvas { canvas ->
                                    canvas.nativeCanvas.drawRoundRect(rimRect, rimCorner, rimCorner, rimPaint)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize().padding(3.dp)) {
                        val s = size.minDimension
                        val prism = Path().apply {
                            moveTo(s * .50f, s * .24f)
                            lineTo(s * .26f, s * .70f)
                            lineTo(s * .66f, s * .70f)
                            moveTo(s * .73f, s * .70f)
                            lineTo(s * .50f, s * .24f)
                        }
                        drawPath(
                            prism,
                            Brush.linearGradient(listOf(Color(0xFFF4F0E8), Color(0xFFE8C78D))),
                            style = Stroke(s * .085f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        drawLine(
                            Color(0xFFE8C78D).copy(alpha = .72f),
                            Offset(s * .61f, s * .56f),
                            Offset(s * .85f, s * .74f),
                            s * .05f,
                            StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}

/* The marker for the track that is actually playing. Equalizer bars rather than a static
   note: the list already has one row highlighted, and this says the highlight is live. */
private const val BARS_FPS = 30L

@Composable
fun NowPlayingBars(color: Color, modifier: Modifier = Modifier, height: Dp = 14.dp, barWidth: Dp = 3.dp, active: Boolean = true) {
    /* 柱子是「还在放」的记号，不是可视化器，但它必须真的在动，否则看起来像卡住了。
       上一版把它降到 8 帧/秒步进，节奏一顿一顿，反而更像掉帧——这是用户直接反馈的问题。
       这一版换了两处做法：
       1) 柱子画一次就不动，动画只改 RenderNode 的 transform（scaleY，原点在底边）。
          改层属性不重画、不重组、不重排，只是让 GPU 挪一下已画好的像素。
       2) 用帧时钟按 BARS_FPS 步进，曲线用余弦，所以在任何帧率下看上去都在连续呼吸，
          而不是「跳一格、停一下」。 */
    val moving = LocalAuraMotion.current && LocalPlaybackActive.current && active
    val idle = floatArrayOf(.55f, 1f, .35f)
    val levels = remember { List(3) { mutableFloatStateOf(idle[it]) } }
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        val stepNanos = 1_000_000_000L / BARS_FPS
        val periods = longArrayOf(820, 1240, 660)
        val phase = doubleArrayOf(.10, .55, .82)
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last == 0L || now - last >= stepNanos) {
                    last = now
                    for (i in 0 until 3) {
                        val seconds = now / 1_000_000_000.0
                        val t = (seconds / (periods[i] / 1000.0) + phase[i]) % 1.0
                        levels[i].floatValue = (.26 + .74 * (1 - cos(2 * PI * t)) / 2).toFloat()
                    }
                }
            }
        }
    }
    Row(
        modifier.height(height).width(barWidth * 3 + 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (i in 0 until 3) {
            Box(Modifier.width(barWidth).fillMaxHeight()
                .graphicsLayer {
                    scaleY = if (moving) levels[i].floatValue else idle[i]
                    transformOrigin = TransformOrigin(.5f, 1f)
                }
                .clip(RoundedCornerShape(1.dp)).background(color))
        }
    }
}

/* 进度条只有一套语法：已播是 accent→白 的横向渐变，未播是前景 α.15，接缝散开一圈光。
   三处（播放页主轨、沉浸底条、迷你胶囊）以前各自发明了一遍，差别其实只有「谁能被聚焦」
   和「有没有缓冲」；这两个差别用参数表达，形状本身不再分叉。
   主轨额外叠的彗尾、呼吸点、扫光留在 ProgressRail 里——那是「可聚焦」这一档的加料。 */
@Composable
internal fun AuraProgress(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    height: Dp = 2.dp,
    buffered: (() -> Float)? = null,
    seam: Boolean = true,
) {
    val c = LocalPrismColors.current
    Canvas(modifier.fillMaxWidth().height(height)) {
        val y = size.height / 2f
        val end = size.width * progress().coerceIn(0f, 1f)
        drawRect(c.foreground.copy(alpha = .15f))  // 未播段要读得出「还剩多少」
        buffered?.let {
            val inHand = size.width * it().coerceIn(0f, 1f)
            if (inHand > end) drawRect(c.foreground.copy(alpha = .26f), size = Size(inHand, size.height))
        }
        if (end <= 0f) return@Canvas
        drawRect(
            Brush.horizontalGradient(
                listOf(c.accent.copy(alpha = .62f), lerp(c.accent, Color.White, .34f)),
                startX = 0f, endX = end.coerceAtLeast(1f),
            ),
            size = Size(end, size.height),
        )
        /* 接缝散开一圈光：这条线是「亮着」的，不是一个色块压在底边。 */
        if (seam) {
            val bloom = 9.dp.toPx()
            drawCircle(
                Brush.radialGradient(
                    listOf(c.accent.copy(alpha = .42f), c.accent.copy(alpha = .12f), Color.Transparent),
                    center = Offset(end, y), radius = bloom,
                ),
                radius = bloom, center = Offset(end, y),
            )
        }
    }
}

internal data class CoverArtworkSource(
    val url: String,
    val placeholderCacheKey: String?,
    val fallbackOnError: () -> Boolean,
)

@Composable
internal fun rememberCoverArtworkSource(artwork: String, sampleSize: Int?): CoverArtworkSource {
    val tier = LocalAuraVisualTier.current
    val highResUhd = LocalDeviceProfile.current.uhdWindow && tier != AuraVisualTier.Lite
    val preferred = remember(artwork, sampleSize, highResUhd) {
        when {
            sampleSize != null -> null
            highResUhd -> FnMusic.largeCoverUrl(artwork) ?: ArtworkUrls.highResOrNull(artwork)
            else -> ArtworkUrls.highResOrNull(artwork)
        }
    }
    var fellBack by remember(artwork, sampleSize, preferred) { mutableStateOf(false) }
    val usingPreferred = preferred != null && !fellBack
    return CoverArtworkSource(
        url = if (usingPreferred) preferred!! else artwork,
        placeholderCacheKey = if (usingPreferred) "$artwork#s${if (highResUhd) 192 else 128}" else null,
        fallbackOnError = {
            if (usingPreferred) {
                fellBack = true
                true
            } else {
                false
            }
        },
    )
}

internal fun uhdThumbnailPixels(sample: Int?): Int? = when (sample) {
    null -> null // Coil measures the player sleeve.
    in 1..128 -> 192
    in 129..192 -> 320
    in 193..320 -> 512
    else -> sample
}

@Composable
internal fun coverRequest(
    url: String,
    sampleSize: Int? = 280,
    crossfadeMs: Int = 180,
    placeholderCacheKey: String? = null,
): ImageRequest {
    val context = LocalContext.current
    val motion = LocalAuraMotion.current
    val rapid = LocalMarqueeSuspended.current
    val tier = LocalAuraVisualTier.current
    // Fixed pixel thumbnails were sized for 1080p. Keep list and grid decodes bounded.
    val pixels = if (LocalDeviceProfile.current.uhdWindow && tier != AuraVisualTier.Lite) uhdThumbnailPixels(sampleSize) else sampleSize
    val stillThumbnail = LocalDeviceProfile.current.uhdWindow && LocalPrismColors.current.isLight && sampleSize != null
    val fade = if (!stillThumbnail && motion && !rapid && tier != AuraVisualTier.Lite) crossfadeMs else 0
    return remember(context, url, pixels, fade, placeholderCacheKey) {
        ImageRequest.Builder(context)
            .data(url)
            .memoryCacheKey(if (pixels != null) "$url#s$pixels" else "$url#full")
            .apply {
                if (placeholderCacheKey != null) placeholderMemoryCacheKey(placeholderCacheKey)
                if (pixels != null) {
                    size(pixels)
                    precision(if (pixels <= 320) Precision.INEXACT else Precision.EXACT)
                }
                if (fade > 0) crossfade(fade) else crossfade(false)
            }
            .build()
    }
}

fun prismColors(theme: String): PrismColors = when (theme) {
    "porcelain" -> PrismColors(
        background = Color(0xFFF2F7F8), panel = Color.White,
        foreground = Color(0xFF142C36), muted = Color(0xFF4A626D),
        accent = Color(0xFF00656B), onAccent = Color.White,
        line = Color(0xFFC2D2D8), glow = Color(0xFF70B9BC),
    )
    "mono" -> PrismColors(Color(0xFF0A0A0A), Color(0xFF1A1A1A), Color(0xFFF3F3F3), Color(0xFF9A9A9A), Color(0xFFF3F3F3), Color(0xFF111111), Color(0xFF3B3B3B), Color(0xFF777777))
    "glass" -> PrismColors(
        background = Color(0xFF09111E),
        panel = Color(0xFF1A2940),
        foreground = Color(0xFFF5F8FF),
        muted = Color(0xFFA6B9D0),
        accent = Color(0xFF7DD3FC),
        onAccent = Color(0xFF071624),
        line = Color(0xFF6E90B8),
        glow = Color(0xFF60A5FA),
        isGlass = true,
    )
    else -> PrismColors(Color(0xFF08090B), Color(0xFF151619), Color(0xFFF4F0E8), Color(0xFFAAA69E), Color(0xFFE8C78D), Color(0xFF17120B), Color(0xFF333230), Color(0xFFBD863C))
}

@Composable fun AuraMark(modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    Canvas(modifier) {
        val s = size.minDimension
        val origin = center
        drawCircle(Brush.radialGradient(listOf(Color.Transparent, c.glow.copy(alpha = .34f), Color.Transparent), center = origin, radius = s * .5f), radius = s * .5f)
        drawCircle(Brush.sweepGradient(listOf(c.accent.copy(alpha = .04f), c.accent.copy(alpha = .8f), c.glow.copy(alpha = .12f), c.accent.copy(alpha = .04f))), radius = s * .34f, style = Stroke(s * .014f))
        val prism = Path().apply {
            moveTo(s * .5f, s * .29f); lineTo(s * .31f, s * .66f)
            lineTo(s * .63f, s * .66f); moveTo(s * .69f, s * .66f); lineTo(s * .5f, s * .29f)
        }
        drawPath(prism, Brush.linearGradient(listOf(c.foreground, c.accent, c.glow)), style = Stroke(s * .018f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(c.accent.copy(alpha = .55f), Offset(s * .60f, s * .57f), Offset(s * .83f, s * .72f), s * .009f, StrokeCap.Round)
    }
}

@Composable fun AuraBrand(modifier: Modifier = Modifier, compact: Boolean = false) {
    val c = LocalPrismColors.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AuraMark(Modifier.size(if (compact) 34.dp else 42.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text("PrismAura", color = c.foreground, fontSize = if (compact) 16.sp else 20.sp, fontWeight = FontWeight.Medium, letterSpacing = .3.sp)
            if (!compact) Text("极 光 音 乐", color = c.muted, fontSize = 10.sp, letterSpacing = 2.sp)
        }
    }
}

/* The room is dark and there is one light. It rakes in from the top-left corner, so every
   surface is lit along the same axis — near edge bright, far edge gone — and the floor below
   falls back into black. A flat fill reads as decoration; a directional falloff reads as
   lighting, which is the whole premise of 一道光照进房间. */
private object RoomBackdropCache {
    private val cache = object : LinkedHashMap<String, ImageBitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 4
    }

    private fun cacheKey(c: PrismColors): String =
        if (c.isGlass) "glass" else "${c.background.toArgb()}:${c.glow.toArgb()}:${c.isLight}"

    @Synchronized fun getOrCreate(c: PrismColors): ImageBitmap {
        val key = cacheKey(c)
        cache[key]?.let { return it }
        val width = 192
        val height = 108
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val w = width.toFloat()
        val h = height.toFloat()
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.DITHER_FLAG)

        canvas.drawColor(c.background.toArgb())

        if (c.isGlass) {
            paint.shader = AndroidLinearGradient(
                0f, 0f, w, h,
                intArrayOf(0xFF09111E.toInt(), 0xFF0D1B30.toInt(), 0xFF0A1424.toInt()),
                floatArrayOf(0f, .52f, 1f),
                AndroidShader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, paint)

            fun drawGlassBloom(cx: Float, cy: Float, radius: Float, argb: Int, alpha: Float) {
                paint.shader = android.graphics.RadialGradient(
                    w * cx,
                    h * cy,
                    (w * radius).coerceAtLeast(1f),
                    intArrayOf(Color(argb).copy(alpha = alpha).toArgb(), android.graphics.Color.TRANSPARENT),
                    null,
                    AndroidShader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, w, h, paint)
            }
            drawGlassBloom(.18f, .16f, .62f, 0xFF5BC8FF.toInt(), .28f)
            drawGlassBloom(.82f, .20f, .58f, 0xFF4F74F8.toInt(), .24f)
            drawGlassBloom(.26f, .86f, .56f, 0xFF8B7CFF.toInt(), .18f)
            drawGlassBloom(.80f, .84f, .52f, 0xFF38BDF8.toInt(), .16f)
            return bitmap.asImageBitmap().also { cache[key] = it }
        }

        val keyColors = if (c.isLight) {
            intArrayOf(
                c.glow.copy(alpha = .15f).toArgb(),
                Color.White.copy(alpha = .68f).toArgb(),
                android.graphics.Color.TRANSPARENT,
            )
        } else {
            intArrayOf(
                c.glow.copy(alpha = .14f).toArgb(),
                c.glow.copy(alpha = .045f).toArgb(),
                android.graphics.Color.TRANSPARENT,
            )
        }
        val keyStops = if (c.isLight) floatArrayOf(0f, .50f, 1f) else floatArrayOf(0f, .34f, 1f)
        val keyEndX = if (c.isLight) w * .86f else w * .78f
        paint.shader = AndroidLinearGradient(0f, 0f, keyEndX, h, keyColors, keyStops, AndroidShader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)

        paint.shader = android.graphics.RadialGradient(
            w * .76f,
            h * .2f,
            (w * .52f).coerceAtLeast(1f),
            intArrayOf(c.glow.copy(alpha = if (c.isLight) .036f else .075f).toArgb(), android.graphics.Color.TRANSPARENT),
            null,
            AndroidShader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)

        paint.shader = AndroidLinearGradient(
            0f,
            h * .52f,
            0f,
            h,
            intArrayOf(android.graphics.Color.TRANSPARENT, c.background.copy(alpha = .6f).toArgb()),
            null,
            AndroidShader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, h * .52f, w, h, paint)

        return bitmap.asImageBitmap().also { cache[key] = it }
    }
}

@Composable fun PrismBackground(content: @Composable BoxScope.() -> Unit) {
    val c = LocalPrismColors.current
    if (c.isLight && LocalDeviceProfile.current.uhdWindow) {
        // One opaque pass replaces a solid fill plus three translucent full-screen gradients.
        val paper = remember(c) {
            Brush.linearGradient(listOf(Color(0xFFE2F1F2), Color(0xFFFAFCFC), c.background))
        }
        Box(Modifier.fillMaxSize().background(paper), content = content)
        return
    }
    val backdrop = remember(c.isGlass, c.background, c.glow, c.isLight) { RoomBackdropCache.getOrCreate(c) }
    Box(Modifier.fillMaxSize().drawBehind {
        val dst = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
        drawImage(backdrop, dstSize = dst, filterQuality = FilterQuality.Medium)
    }, content = content)
}

@Composable fun AuraClock(modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: java.util.Locale.ROOT
    val formatter = remember(locale) { java.text.SimpleDateFormat("HH:mm", locale) }
    Text(formatter.format(java.util.Date(now)),
        modifier = modifier, color = c.foreground.copy(alpha = .76f), fontSize = 13.sp, letterSpacing = 1.2.sp,
        style = TextStyle(fontFeatureSettings = "tnum"), maxLines = 1)
}

@Composable fun AuraRemotePill(
    modifier: Modifier = Modifier,
    partyMode: Boolean = false,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val c = LocalPrismColors.current
    val shape = PillShape
    val label = if (partyMode) "聚会点歌" else "手机遥控"
    Row(modifier.height(30.dp).auraFocus(shape, 1f)
        .clip(shape)
        .then(
            if (c.isGlass) {
                Modifier
                    .border(1.dp, GlassSubtleRimBrush, shape)
                    .background(if (partyMode) c.accent.copy(alpha = .18f) else Color.White.copy(alpha = .10f))
            } else {
                Modifier
                    .border(1.dp, c.accent.copy(alpha = if (partyMode) .52f else .24f), shape)
                    .background(c.accent.copy(alpha = if (partyMode) .11f else .035f))
            },
        )
        .tvClickable(onClick = onClick)
        .then(if (compact) Modifier.semantics { contentDescription = label } else Modifier)
        .padding(horizontal = 8.5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.5.dp)) {
        Glyph(if (partyMode) "party" else "remote", Modifier.size(13.dp), if (partyMode) c.accent else c.muted)
        if (!compact) {
            Text(label, color = if (partyMode) c.accent else c.muted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

/* Disabled actions stay in place with lower opacity, so the row
   layout never shifts under the remote. */
@Composable fun PrismAction(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    primary: Boolean = false, live: Boolean = false,
    enabled: Boolean = true, onLongPress: (() -> Unit)? = null,
    icon: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailingIcon: String? = null,
    trailingRotation: Float = 0f,
    destructive: Boolean = false,
    active: Boolean = false,
) {
    val c = LocalPrismColors.current
    val highlighted = active && !primary && !destructive
    val ink = when {
        destructive -> c.danger
        primary -> c.onAccent
        highlighted -> c.accent
        else -> c.foreground
    }
    Box(modifier.heightIn(min = 42.dp)
        .then(if (enabled) Modifier.auraFocus(PillShape, scale = 1f,
            ring = if (destructive) c.danger else if (primary) c.foreground else null) else Modifier)
        .alpha(if (enabled) 1f else if (c.isLight) .56f else .42f)
        .clip(PillShape)
        .then(when {
            c.isGlass && !primary && !destructive -> Modifier.border(
                1.dp,
                if (highlighted) GlassHighlightRimBrush else GlassRimBrush,
                PillShape,
            )
            highlighted -> Modifier.border(1.dp, c.accent.copy(alpha = if (c.isLight) .55f else .38f), PillShape)
            !primary && !destructive -> Modifier.border(1.dp, c.line, PillShape)
            else -> Modifier
        })
        .background(when {
            destructive -> c.danger.copy(alpha = .12f)
            primary -> c.accent
            c.isGlass && highlighted -> c.accent.copy(alpha = .22f)
            c.isGlass -> Color.White.copy(alpha = .11f)
            highlighted -> c.accent.copy(alpha = if (c.isLight) .10f else .14f)
            c.isLight -> c.panel
            else -> c.foreground.copy(alpha = .055f)
        })
        .then(if (enabled) Modifier.tvClickable(onClick, onLongPress) else Modifier.semantics { disabled() })
        .semantics { if (active) selected = true }
        .padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (live) NowPlayingBars(if (destructive) c.danger else if (primary) c.onAccent else c.accent, height = 13.dp, barWidth = 2.5.dp)
            leading?.invoke()
            if (icon != null) Glyph(icon, Modifier.size(18.dp), if (destructive) c.danger else if (primary) c.onAccent else c.accent)
            Text(label, color = ink, fontSize = 16.sp, fontWeight = if (primary || highlighted) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
            if (trailingIcon != null) Glyph(
                trailingIcon,
                Modifier.size(15.dp).graphicsLayer { rotationZ = trailingRotation },
                if (destructive) c.danger else if (primary) c.onAccent else if (highlighted) c.accent else c.muted,
            )
        }
    }
}

/* The film mark is what separates "watch the MV" from a quality or source pill that happens to
   read "MV". Text alone was read as a badge, not an action. */
@Composable fun MvAction(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    var focused by remember { mutableStateOf(false) }
    /* Two letters, no capsule. Next to the round transport icons a framed pill read as a
       section tab; the focus ring is enough. */
    Box(modifier.size(40.dp).auraFocus(RoundedCornerShape(50), 1f)
        .onFocusChanged { focused = it.isFocused }
        .clip(RoundedCornerShape(50))
        .background(if (focused) c.accent.copy(alpha = .12f) else Color.Transparent)
        .semantics { contentDescription = "MV" }
        .tvClickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text("MV", color = if (focused) c.accent else c.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = .8.sp)
    }
}

/* A filter is not an action. It keeps footnote weight until it is open, otherwise it competes
   with the primary button sitting next to it. */
@Composable fun PrismLink(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier, active: Boolean = false,
    trailingIcon: String? = null, trailingRotation: Float = 0f,
) {
    val c = LocalPrismColors.current
    var focused by remember { mutableStateOf(false) }
    val ink = when {
        active -> c.accent
        focused -> c.foreground
        else -> c.muted
    }
    Row(modifier.heightIn(min = 36.dp)
        .auraFocus(RoundedCornerShape(8.dp), 1f)
        .onFocusChanged { focused = it.isFocused }
        .clip(RoundedCornerShape(8.dp))
        .background(if (active) c.accent.copy(alpha = .12f) else Color.Transparent)
        .semantics { selected = active }
        .tvClickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            label,
            color = ink,
            fontSize = 14.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
        if (trailingIcon != null) {
            Glyph(
                trailingIcon,
                Modifier.size(12.dp).graphicsLayer { rotationZ = trailingRotation },
                ink,
            )
        }
    }
}

@Composable internal fun PrismNav(
    label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    focused: Boolean, previewed: Boolean = selected, showIndicator: Boolean = true,
) {
    val c = LocalPrismColors.current
    val idle = c.muted
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(modifier.widthIn(min = 64.dp)
        .hoverable(interaction)
        .auraFocus(RoundedCornerShape(50), 1f)
        .clip(RoundedCornerShape(50))
        .tvClickable(onClick = onClick, focusOnClick = false)
        .semantics { this.selected = selected }
        .padding(horizontal = 18.dp, vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.width(IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = when {
                c.isLight && selected -> c.accent
                selected || focused || hovered -> c.foreground
                else -> idle
            }, fontSize = 16.sp, fontWeight = when {
                c.isLight && selected -> FontWeight.SemiBold
                selected -> FontWeight.Medium
                else -> FontWeight.Normal
            }, maxLines = 1)
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth().height(2.dp).background(if (showIndicator && previewed) c.accent else Color.Transparent, CircleShape))
        }
    }
}

/**
 * The record. Label carries the artwork when there is one; otherwise a gold plate
 * with the initial. A hairline sits just outside the disc — that offset line is the
 * whole difference between "a circle" and "a record on a plinth".
 */
private const val ORBIT_FPS = 24L

@Composable internal fun AuraOrbit(modifier: Modifier = Modifier, active: Boolean = true) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, motion, lifecycle) {
        if (active && motion) {
            val stepNanos = 1_000_000_000L / ORBIT_FPS
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var last = withFrameNanos { it }
                while (true) withFrameNanos { now ->
                    if (now - last >= stepNanos) {
                        phase.floatValue = (phase.floatValue + (now - last) / 1_000_000_000f * 4f) % 360f
                        last = now
                    }
                }
            }
        }
    }
    // Cache static radial & sweep shaders once, then rotate purely on the GPU RenderNode layer.
    Box(modifier) {
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val r = size.minDimension * .49f
            val mid = Offset(size.width * .5f, size.height * .5f)
            val halo = Brush.radialGradient(
                listOf(Color.Transparent, c.glow.copy(alpha = .18f), Color.Transparent),
                center = mid,
                radius = r,
            )
            onDrawBehind { drawCircle(halo, radius = r) }
        })
        Spacer(Modifier.fillMaxSize().graphicsLayer {
            rotationZ = phase.floatValue
        }.drawWithCache {
            val r = size.minDimension * .49f
            val mid = Offset(size.width * .5f, size.height * .5f)
            val light = Brush.sweepGradient(
                listOf(c.accent.copy(alpha = .02f), c.accent.copy(alpha = .65f), c.glow.copy(alpha = .12f), Color.Transparent, c.accent.copy(alpha = .02f)),
                mid,
            )
            val mainStroke = Stroke(1.dp.toPx())
            val outerStroke = Stroke(.5.dp.toPx())
            val outerColor = c.accent.copy(alpha = .08f)
            onDrawBehind {
                drawCircle(light, radius = r * .87f, style = mainStroke)
                drawCircle(outerColor, radius = r * .96f, style = outerStroke)
            }
        })
    }
}

/* ─────────────────────────────────────────────────────────────────────────────
   Home, rebuilt to the v2 design's structure.

   The old home was a vertical stack of chips: a title, a strip of pill buttons
   for recommended playlists, then shelves of 72dp covers with a button label
   under each. Nothing was a single object you could point at, and the screen
   had no bottom edge — no mini player, so you lost the song the moment you
   left the player.

   What follows is the same three-part hero the prototype has (words / queue /
   cover), shelves made of real cover cards, and a mini player pinned to the
   bottom. Type sizes stay at the app's existing TV scale rather than the
   prototype's denser editorial scale — structure first.
   ───────────────────────────────────────────────────────────────────────────── */

/** Horizontal inset shared by the page shell and playback controls. */
val PrismPagePadding = 32.dp

@Composable
internal fun rememberSkeletonPulse(active: Boolean): State<Float> {
    val tier = LocalAuraVisualTier.current
    val motion = LocalAuraMotion.current
    val rapid = LocalMarqueeSuspended.current
    if (!active || !motion || rapid || tier == AuraVisualTier.Lite ||
        (LocalDeviceProfile.current.uhdWindow && LocalPrismColors.current.isLight)) {
        return remember { mutableFloatStateOf(.075f) }
    }
    val transition = rememberInfiniteTransition(label = "skeleton breath")
    return transition.animateFloat(
        initialValue = .055f,
        targetValue = .115f,
        animationSpec = infiniteRepeatable(
            tween(2200, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "skeleton alpha",
    )
}

@Composable
internal fun CoverArt(song: Song?, modifier: Modifier = Modifier, radius: Dp = 12.dp, sampleSize: Int? = 280) {
    MusicArtwork(
        song?.title.orEmpty(), song?.artwork.orEmpty(),
        modifier.clip(RoundedCornerShape(radius)),
        sampleSize = sampleSize,
    )
}

@Composable
internal fun MusicArtwork(title: String, artwork: String, modifier: Modifier = Modifier, sampleSize: Int? = 280) {
    val c = LocalPrismColors.current
    val rapidNavigation = LocalMarqueeSuspended.current
    val hasArtwork = artwork.startsWith("http://") || artwork.startsWith("https://") || artwork.startsWith("content://")
    val source = rememberCoverArtworkSource(artwork, sampleSize)
    var loaded by remember(artwork) { mutableStateOf(false) }
    var loadFailed by remember(artwork) { mutableStateOf(false) }
    val showMonogram = !hasArtwork || loadFailed
    val skeletonAlpha = rememberSkeletonPulse(active = hasArtwork && !loaded && !showMonogram)
    val initial = remember(title) {
        title.trim().let { if (it.isEmpty()) "♪" else String(Character.toChars(it.codePointAt(0))).uppercase(java.util.Locale.ROOT) }
    }
    val gradient = remember(c, title) {
        val tint = if (title.isEmpty() && c.isLight) c.glow
            else Color.hsv(((title.hashCode() % 360 + 360) % 360).toFloat(), .32f, .58f)
        Brush.linearGradient(listOf(lerp(c.panel, tint, .32f), c.panel))
    }
    val measure = rememberTextMeasurer(cacheSize = 1)
    Box(modifier.drawWithCache {
        val label = if (showMonogram) {
            measure.measure(initial, TextStyle(fontSize = (size.minDimension * .36f).toSp(), fontWeight = FontWeight.Medium), maxLines = 1)
        } else null
        val labelOffset = if (label != null) {
            Offset((size.width - label.size.width) / 2f, (size.height - label.size.height) / 2f)
        } else Offset.Zero
        onDrawBehind {
            if (!loaded) {
                if (label != null) {
                    drawRect(gradient)
                    drawText(label, color = c.foreground.copy(alpha = .74f), topLeft = labelOffset)
                } else {
                    // Calm tonal breathing placeholder while the real cover downloads; never flash monogram letters.
                    drawRect(c.foreground.copy(alpha = skeletonAlpha.value))
                }
            }
        }
    }) {
        if (hasArtwork && (!rapidNavigation || loaded)) {
            AsyncImage(
                model = coverRequest(source.url, sampleSize = sampleSize, placeholderCacheKey = source.placeholderCacheKey),
                contentDescription = "${title}封面",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onSuccess = {
                    loaded = true
                    loadFailed = false
                },
                onError = {
                    if (!source.fallbackOnError()) {
                        loaded = false
                        loadFailed = true
                    }
                },
            )
        }
    }
}

@Composable
internal fun PartyRequestOverlay(notice: () -> PartyRequestNotice?, hidden: () -> Boolean) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val current = notice()
    var shown by remember { mutableStateOf<PartyRequestNotice?>(null) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(current?.token) {
        if (current == null) {
            visible = false
            return@LaunchedEffect
        }
        shown = current
        visible = true
        delay(4500)
        visible = false
    }
    val item = shown
    Box(Modifier.fillMaxSize()) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible && item != null && !hidden(),
        enter = androidx.compose.animation.fadeIn(tween(if (motion) 220 else 0)),
        exit = androidx.compose.animation.fadeOut(tween(if (motion) 320 else 0)),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .prismSafeDrawingPadding(WindowInsetsSides.End + WindowInsetsSides.Bottom)
            .padding(end = 32.dp, bottom = 92.dp),
    ) {
        if (item != null) {
            val badge = when {
                item.guest.isNotBlank() && item.next -> "${item.guest} 插播下一首"
                item.guest.isNotBlank() -> "${item.guest} 点歌"
                item.next -> "插播下一首"
                else -> "新点歌"
            }
            val meta = item.artist.takeIf { it.isNotBlank() && it != "未知歌手" }.orEmpty()
            Row(
                Modifier.widthIn(min = 200.dp, max = 420.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.panel.copy(alpha = .94f))
                    .border(1.dp, c.accent.copy(alpha = .38f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(c.accent.copy(alpha = .14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph("party", Modifier.size(16.dp), c.accent)
                }
                Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(badge, color = c.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (meta.isNotEmpty()) "${item.title} · $meta" else item.title,
                        color = c.foreground,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    }
}

@Composable
internal fun BoxScope.StatusOverlay(status: () -> String, keepVisible: () -> Boolean) {
    val c = LocalPrismColors.current
    val motion = LocalAuraMotion.current
    val notice = status().takeUnless {
        it.startsWith("正在播放") || it.startsWith("正在解析") ||
            it.startsWith("已暂停") || it.startsWith("上次听到") || it == "播放完毕"
    }.orEmpty()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(notice) {
        visible = notice.isNotBlank()
        delay(4500)
        visible = false
    }
    val isError = notice.contains("失败") || notice.contains("不可用") || notice.contains("无法") || notice.contains("错误")
    androidx.compose.animation.AnimatedVisibility(
        visible = notice.isNotBlank() && (visible || keepVisible()),
        enter = androidx.compose.animation.fadeIn(tween(if (motion) 160 else 0)),
        exit = androidx.compose.animation.fadeOut(tween(if (motion) 220 else 0)),
        modifier = Modifier
            .align(Alignment.TopEnd)
            .prismSafeDrawingPadding(WindowInsetsSides.Top + WindowInsetsSides.End)
            .padding(top = 78.dp, end = 32.dp),
    ) {
        Row(
            Modifier.widthIn(max = 560.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(c.panel.copy(alpha = .95f))
                .border(1.dp, if (isError) c.danger.copy(alpha = .45f) else c.line, RoundedCornerShape(10.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (isError) c.danger else c.accent))
            Text(notice, color = c.foreground, fontSize = 12.sp, maxLines = 2)
        }
    }
}

@Composable
internal fun PrismSkeletonLine(label: String, modifier: Modifier = Modifier) {
    val c = LocalPrismColors.current
    val pulse = rememberSkeletonPulse(active = true)
    val description = if (label.isEmpty()) Modifier else Modifier.semantics { contentDescription = label }
    Box(modifier.then(description).clip(RoundedCornerShape(7.dp)).drawBehind {
        drawRect(c.foreground.copy(alpha = pulse.value))
    })
}

@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun PrismConfirmDialog(
    title: String, message: String, confirmLabel: String,
    onDismiss: () -> Unit, onConfirm: () -> Unit,
    confirmIcon: String? = null,
    destructive: Boolean = false,
) {
    val c = LocalPrismColors.current
    val cancelFocus = remember { FocusRequester() }
    val shape = RoundedCornerShape(20.dp)
    PrismDialog(onDismissRequest = onDismiss) {
        ApplyPrismDialogWindow()
        val reveal = rememberPrismDialogReveal()
        val deviceProfile = LocalDeviceProfile.current
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        val inputMode = LocalInputModeManager.current
        LaunchedEffect(windowFocused) {
            if (!windowFocused) return@LaunchedEffect
            for (attempt in 0 until 4) {
                withFrameNanos { }
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                if (deviceProfile.touchFirst && inputMode.inputMode == InputMode.Touch) return@LaunchedEffect
                if (runCatching { cancelFocus.requestFocus() }.getOrDefault(false)) break
            }
        }
        Column(
            Modifier.padding(horizontal = 16.dp).widthIn(max = 420.dp).fillMaxWidth().prismDialogMotion(reveal)
                .prismOpticalSurface(shape, c, isDialog = true)
                .focusProperties {
                    onEnter = { cancelFocus.requestFocus() }
                }
                .focusGroup()
                .padding(24.dp),
        ) {
            Text(title, color = c.foreground, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            Text(message, color = c.muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().padding(top = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                PrismAction("取消", onDismiss, Modifier.widthIn(min = 96.dp).focusRequester(cancelFocus))
                PrismAction(confirmLabel, onConfirm, Modifier.widthIn(min = 96.dp), primary = true, icon = confirmIcon, destructive = destructive)
            }
        }
    }
}

/* subtitle 为空时整行不画：只有一个动作的菜单，标题下面再补一句说明只会把弹窗撑高。 */
@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun PrismContentDialog(title: String, subtitle: String, onDismiss: () -> Unit, initialFocus: FocusRequester? = null,
                     width: Dp = 520.dp, closeFocus: FocusRequester? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalPrismColors.current
    val shape = RoundedCornerShape(20.dp)
    PrismDialog(onDismissRequest = onDismiss) {
        ApplyPrismDialogWindow()
        val reveal = rememberPrismDialogReveal()
        val deviceProfile = LocalDeviceProfile.current
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        val inputMode = LocalInputModeManager.current
        LaunchedEffect(initialFocus, windowFocused) {
            if (windowFocused && initialFocus != null) {
                withFrameNanos { }
                inputMode.requestKeyboardModeIfRemote(deviceProfile)
                if (deviceProfile.touchFirst && inputMode.inputMode == InputMode.Touch) return@LaunchedEffect
                initialFocus.requestAfterScroll { }
            }
        }
        Column(
            Modifier.padding(horizontal = 16.dp).widthIn(max = width).fillMaxWidth().prismDialogMotion(reveal)
                .prismOpticalSurface(shape, c, isDialog = true)
                .padding(26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, color = c.foreground, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotBlank()) Text(subtitle, color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                AuraIconButton("close", "关闭", onDismiss,
                    if (closeFocus != null) Modifier.focusRequester(closeFocus) else Modifier)
            }
            content()
        }
    }
}
