package tv.prism

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Bundle
import android.util.AtomicFile
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import tv.prism.updates.AppUpdates
import tv.prism.remote.CrashReportServer
import tv.prism.remote.qrCodeBitmap
import tv.prism.ui.isConstrainedRamDevice

/** Records uncaught Java exceptions in each process; Android still handles the fatal crash. */
class PrismApplication : Application(), ImageLoaderFactory {
    internal val appUpdates by lazy { AppUpdates(this) }

    override fun newImageLoader(): ImageLoader {
        val constrained = isConstrainedRamDevice(this)
        return ImageLoader.Builder(this)
            .okHttpClient {
                OkHttpClient.Builder()
                    .addInterceptor(tv.prism.fn.FnCoverInterceptor(this@PrismApplication))
                    .dispatcher(Dispatcher().apply {
                        maxRequests = if (constrained) 12 else 24
                        maxRequestsPerHost = if (constrained) 4 else 8
                    })
                    .build()
            }
            // RGB_565 halves decoded RAM for opaque album covers with zero visible quality loss on TV.
            .allowRgb565(true)
            // Music CDNs frequently send short/no-cache headers on immutable artwork URLs.
            .respectCacheHeaders(false)
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(if (constrained) 0.08 else 0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(if (constrained) 32L * 1024 * 1024 else 64L * 1024 * 1024)
                    .build()
            }
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            runCatching { Coil.imageLoader(this).memoryCache?.clear() }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching { Coil.imageLoader(this).memoryCache?.clear() }
    }

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val header = buildString {
                    appendLine("PrismAura TV v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (Android ${android.os.Build.VERSION.RELEASE}, API ${android.os.Build.VERSION.SDK_INT})")
                    appendLine("Thread: ${thread.name}")
                    appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())}")
                    appendLine()
                }
                val file = AtomicFile(File(filesDir, "crash-${android.os.Process.myPid()}.txt"))
                val output = file.startWrite()
                try { output.write((header + trace).toByteArray(Charsets.UTF_8)); file.finishWrite(output) }
                catch (e: Exception) { file.failWrite(output) }
            } catch (_: Exception) { }
            previous?.uncaughtException(thread, error)
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var showing = false
            override fun onActivityResumed(activity: Activity) {
                if (showing || activity !is MainActivity) return
                val file = filesDir.listFiles()?.filter { it.name.startsWith("crash-") && it.name.endsWith(".txt") }?.minByOrNull { it.lastModified() } ?: return
                val trace = runCatching { file.readText().take(50_000) }.getOrNull() ?: return
                showing = true
                val reportServer = runCatching { CrashReportServer(trace) }.getOrNull()
                val qrPayload = reportServer?.url ?: ("PrismAura v${BuildConfig.VERSION_NAME} 崩溃日志\n" +
                    "支持邮箱: tv-music-support@240524.xyz\n\n" + trace.take(650))
                val content = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(30, 16, 30, 8)
                    addView(TextView(activity).apply {
                        text = if (reportServer != null) {
                            "上次发生异常（v${BuildConfig.VERSION_NAME} / ${BuildConfig.VERSION_CODE}）。同一 Wi-Fi 下用微信或手机相机扫码，即可在手机查看并一键复制完整堆栈日志；可发送至 tv-music-support@240524.xyz 或提交 GitHub Issue。"
                        } else {
                            "上次发生异常（v${BuildConfig.VERSION_NAME} / ${BuildConfig.VERSION_CODE}）。当前未连接局域网，二维码包含异常摘要；支持邮箱：tv-music-support@240524.xyz。"
                        }
                    })
                    val qr = runCatching { qrCodeBitmap(qrPayload) }.getOrNull()
                    if (qr != null) {
                        addView(ImageView(activity).apply {
                            setImageBitmap(qr)
                            contentDescription = "崩溃日志扫码页面二维码"
                        }, LinearLayout.LayoutParams(300, 300))
                    }
                    addView(TextView(activity).apply { text = trace })
                }
                /* Selectable text and the scroll view are focusable on TV, and a D-pad that
                   lands in them never reaches the dialog buttons. The trace stays readable;
                   only the buttons take focus. */
                val body = ScrollView(activity).apply {
                    isFocusable = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    addView(content)
                }
                val dialog = AlertDialog.Builder(activity).setTitle("崩溃诊断")
                    .setView(body)
                    .setPositiveButton("关闭并清除") { _, _ -> file.delete() }
                    .setNegativeButton("稍后处理") { _, _ -> }
                    .setOnDismissListener {
                        runCatching { reportServer?.close() }
                        showing = false
                    }
                    .create()
                /* The platform dialog leaves focus on the window, so the remote has nothing
                   to select until one button claims it. */
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.requestFocus()
                }
                dialog.show()
            }
            override fun onActivityCreated(activity: Activity, state: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
