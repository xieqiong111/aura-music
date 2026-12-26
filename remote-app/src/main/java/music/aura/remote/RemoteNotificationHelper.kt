package music.aura.remote

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object RemoteNotificationHelper {
    const val CHANNEL_ID = "aura_remote_controls"
    const val NOTIFICATION_ID = 4101
    const val PREF_ENABLED = "notif_controls"
    const val PREF_ACTIVE_BASE_URL = "active_remote_base_url"

    fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences("remote_prefs", Context.MODE_PRIVATE).getBoolean(PREF_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences("remote_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_ENABLED, enabled).apply()
        if (!enabled) cancel(context)
    }

    fun setActiveBaseUrl(context: Context, baseUrl: String?) {
        context.getSharedPreferences("remote_prefs", Context.MODE_PRIVATE)
            .edit().putString(PREF_ACTIVE_BASE_URL, baseUrl.orEmpty()).apply()
    }

    fun activeBaseUrl(context: Context): String? =
        context.getSharedPreferences("remote_prefs", Context.MODE_PRIVATE)
            .getString(PREF_ACTIVE_BASE_URL, "")
            ?.takeIf { it.isNotBlank() }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "极光遥控快捷控制",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "在通知栏快速控制电视播放、暂停和切歌"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, RemoteControlReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun showConnectedNotification(
        context: Context,
        title: String,
        subtitle: String,
        playing: Boolean,
    ) {
        if (!isEnabled(context) || !hasNotificationPermission(context)) return
        ensureChannel(context)
        val openIntent = Intent(context, RemoteMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title.ifBlank { "已连接极光音乐" })
            .setContentText(subtitle.ifBlank { if (playing) "正在播放" else "已暂停" })
            .setContentIntent(contentPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                android.R.drawable.ic_media_previous,
                "上一首",
                actionIntent(context, RemoteControlReceiver.ACTION_PREV, 1),
            )
            .addAction(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "暂停" else "播放",
                actionIntent(context, RemoteControlReceiver.ACTION_PLAY_PAUSE, 2),
            )
            .addAction(
                android.R.drawable.ic_media_next,
                "下一首",
                actionIntent(context, RemoteControlReceiver.ACTION_NEXT, 3),
            )
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission may be revoked dynamically on Android 13+.
        }
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }
}
