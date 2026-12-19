package tv.prism.ui

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import android.view.InputDevice
import android.view.WindowManager
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs

data class DeviceProfile(
    val isTv: Boolean = true,
    val touchFirst: Boolean = false,
    val uhdWindow: Boolean = false,
)

internal const val LOW_RAM_THRESHOLD_BYTES = 2_500L * 1024L * 1024L

internal fun isConstrainedRam(
    totalRamBytes: Long,
    memoryClassMb: Int,
    isLowRamDevice: Boolean,
): Boolean = when {
    isLowRamDevice -> true
    totalRamBytes > 0L -> totalRamBytes <= LOW_RAM_THRESHOLD_BYTES || memoryClassMb < 128
    else -> memoryClassMb <= 192
}

internal fun isConstrainedRamDevice(context: Context): Boolean {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
    val memInfo = ActivityManager.MemoryInfo()
    runCatching { am.getMemoryInfo(memInfo) }
    return isConstrainedRam(
        totalRamBytes = memInfo.totalMem,
        memoryClassMb = am.memoryClass,
        isLowRamDevice = am.isLowRamDevice,
    )
}

val LocalDeviceProfile = compositionLocalOf { DeviceProfile() }
val LocalPrismDensity = compositionLocalOf<Density?> { null }

fun hasPhysicalTouchscreen(
    context: Context,
    config: Configuration = context.resources.configuration,
): Boolean {
    if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)) return false
    if (config.touchscreen != Configuration.TOUCHSCREEN_FINGER) return false
    return InputDevice.getDeviceIds().any { id ->
        val dev = InputDevice.getDevice(id)
        dev != null && !dev.isVirtual &&
            (dev.sources and InputDevice.SOURCE_TOUCHSCREEN) == InputDevice.SOURCE_TOUCHSCREEN
    }
}

// ① HarmonyOS 智慧屏具备 FEATURE_LEANBACK 或 UI_MODE_TYPE_TELEVISION 且无物理触摸屏，稳定走 TV 分支；
// ② 无物理触摸屏的纯旋钮非 AAOS 改装车机盒（UI_MODE_TYPE_NORMAL）会归入 TV/遥控分支（1.0x 原生密度），属预期取舍。
fun isTelevisionDevice(
    context: Context,
    config: Configuration = context.resources.configuration,
): Boolean {
    val uiType = config.uiMode and Configuration.UI_MODE_TYPE_MASK
    if (uiType == Configuration.UI_MODE_TYPE_CAR) return false
    return uiType == Configuration.UI_MODE_TYPE_TELEVISION ||
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        !hasPhysicalTouchscreen(context, config)
}

fun resolveDeviceProfile(
    context: Context,
    config: Configuration = context.resources.configuration,
): DeviceProfile {
    val isTv = isTelevisionDevice(context, config)
    return DeviceProfile(
        isTv = isTv,
        touchFirst = !isTv && hasPhysicalTouchscreen(context, config),
    )
}

// 读取物理整屏真实像素（旋转/分屏不变）：API 30+ 用 WindowManager.maximumWindowMetrics.bounds；
// API 23~29 用 @Suppress("DEPRECATION") defaultDisplay.getRealMetrics(DisplayMetrics())，兜底 resources.displayMetrics。
fun physicalDisplayPixels(context: Context): IntSize {
    val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    if (wm != null) {
        val size = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = wm.maximumWindowMetrics.bounds
                IntSize(bounds.width(), bounds.height())
            } else {
                val dm = DisplayMetrics()
                @Suppress("DEPRECATION")
                wm.defaultDisplay?.getRealMetrics(dm)
                IntSize(dm.widthPixels, dm.heightPixels)
            }
        }.getOrNull()
        if (size != null && size.width > 0 && size.height > 0) {
            return size
        }
    }
    val fallback = context.resources.displayMetrics
    return IntSize(fallback.widthPixels, fallback.heightPixels)
}

internal fun IntSize.isUhdWindow(): Boolean =
    maxOf(width, height) >= 3840 && minOf(width, height) >= 2160

// 物理整屏只升不降下限补偿（目标最大逻辑画布 1024×576dp，扣车机约 36dp 系统栏后净高对齐 540dp）：
// 非 4K TV 直通 baseDensity，4K 电视按实际窗口补偿低密度；手机与 600×960dp 平板保持 baseDensity 不变；
// 160/240dpi 车机以及 >1024×576dp 的大尺寸平板（如 1920×1200@240dpi、2560×1600@320dpi）会统一放大至 1024×576dp 画布基准。
fun resolveEffectiveDensity(
    context: Context,
    profile: DeviceProfile,
    baseDensity: Density,
    displayPixels: IntSize = physicalDisplayPixels(context),
): Density {
    if (profile.isTv && !displayPixels.isUhdWindow()) return baseDensity
    val longPx = maxOf(displayPixels.width, displayPixels.height).toFloat()
    val shortPx = minOf(displayPixels.width, displayPixels.height).toFloat()
    if (longPx <= 0f || shortPx <= 0f) return baseDensity
    val floor = minOf(longPx / 1024f, shortPx / 576f)
    return Density(maxOf(baseDensity.density, floor), baseDensity.fontScale)
}

// 用于「关于」页只读诊断展示，例如：
// TV: "电视/大屏 · 视口 960×540dp · 密度 2.00x"
// 补偿设备: "触控设备 · 视口 1024×576dp · 密度 1.88x（系统 1.50x）"
fun formatDisplayDiagnostics(
    profile: DeviceProfile,
    baseDensity: Density,
    effectiveDensity: Density,
    windowDp: IntSize,
): String {
    val detected = when {
        profile.isTv -> "电视/大屏"
        profile.touchFirst -> "触控设备"
        else -> "指针/键鼠"
    }
    val eff = String.format(Locale.US, "%.2fx", effectiveDensity.density)
    val densityText = if (abs(effectiveDensity.density - baseDensity.density) > 0.001f) {
        val sys = String.format(Locale.US, "%.2fx", baseDensity.density)
        "密度 ${eff}（系统 ${sys}）"
    } else {
        "密度 $eff"
    }
    return "$detected · 视口 ${windowDp.width}×${windowDp.height}dp · $densityText"
}

// Root-level forward grid column formula. Callers deriving containerMaxWidth from window width
// MUST match the page body width (`rootWidth - safeHorizontalInsets - 2 * PrismPagePadding`),
// and subtract any extra horizontal padding added by a specific subpage (e.g. AccountFeedPage).
fun adaptiveSheetGridColumns(containerMaxWidth: Dp): Int =
    (((containerMaxWidth - 10.dp) / 142.dp).toInt()).coerceIn(2, 6)

// [N3] 仅非触控优先设备才主动切回 Keyboard 模式，避免纯触屏车机常驻焦点环
fun InputModeManager.requestKeyboardModeIfRemote(profile: DeviceProfile) {
    if (!profile.touchFirst) requestInputMode(InputMode.Keyboard)
}
