package music.aura.remote

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class RemoteControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val type = when (intent.action) {
            ACTION_PREV -> "prev"
            ACTION_PLAY_PAUSE -> "playPause"
            ACTION_NEXT -> "next"
            else -> return
        }
        val baseUrl = RemoteNotificationHelper.activeBaseUrl(context) ?: return
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(3, TimeUnit.SECONDS)
                    .readTimeout(3, TimeUnit.SECONDS)
                    .build()
                val payload = JSONObject().put("type", type).put("value", "").toString()
                val postReq = Request.Builder()
                    .url("$baseUrl/action")
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(postReq).execute().close()

                val stateReq = Request.Builder().url("$baseUrl/state").get().build()
                val stateBody = client.newCall(stateReq).execute().use { res ->
                    if (res.isSuccessful) res.body?.string().orEmpty() else ""
                }
                if (stateBody.isNotBlank()) {
                    val json = JSONObject(stateBody)
                    val title = json.optString("title").ifBlank { "极光音乐" }
                    val artist = json.optString("artist")
                    val playing = json.optBoolean("playing", false)
                    RemoteNotificationHelper.showConnectedNotification(
                        appContext,
                        title,
                        artist.ifBlank { if (playing) "正在播放" else "已暂停" },
                        playing,
                    )
                }
            } catch (_: Exception) {
                // Keep quiet on background broadcast failure.
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_PREV = "music.aura.remote.ACTION_PREV"
        const val ACTION_PLAY_PAUSE = "music.aura.remote.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "music.aura.remote.ACTION_NEXT"
    }
}
