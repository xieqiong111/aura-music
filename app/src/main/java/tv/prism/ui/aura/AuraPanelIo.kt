package tv.prism.ui.aura

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import tv.prism.audio.dsp.DspPreset
import tv.prism.audio.dsp.DspJson
import tv.prism.audio.dsp.WavImpulse
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Call on the MediaController application looper, never blocking for Binder or file I/O. */
internal suspend fun MediaController.audioCommand(command: SessionCommand, args: Bundle = Bundle.EMPTY): Bundle =
    withTimeoutOrNull(4000L) {
        val future = sendCustomCommand(command, args)
        val reply = suspendCancellableCoroutine<SessionResult> { k ->
            future.addListener({
                if (k.isActive) try { k.resume(future.get()) }
                catch (e: Exception) { k.resumeWithException(e) }
            }, { it.run() })
            k.invokeOnCancellation { future.cancel(false) }
        }
        require(reply.resultCode == SessionResult.RESULT_SUCCESS) {
            reply.extras.getString("error")?.take(160) ?: "播放服务未接受设置（${reply.resultCode}）"
        }
        reply.extras
    } ?: throw IllegalStateException("播放服务响应超时；请核对链路页后重试")

internal object AuraPanelIo {
    private const val PRESETS = "aura.user.eq.v1"
    fun names(ctx:Context):List<String> = ctx.getSharedPreferences(PRESETS,0).all.keys.sorted()
    fun load(ctx:Context, name:String):DspPreset =
        DspPreset.parseApo(requireNotNull(ctx.getSharedPreferences(PRESETS,0).getString(name,null)))
    fun put(ctx:Context, name:String, preset:DspPreset, old:String? = null) {
        val p = ctx.getSharedPreferences(PRESETS,0)
        require(name.isNotBlank() && name.length <= 48) { "名称限 1–48 字" }
        require(name.none { it.isISOControl() }) { "名称不能包含控制字符" }
        require(name == old || !p.contains(name)) { "已有同名预设，请换一个名字" }
        require(old != null || p.all.size < 64) { "最多保留 64 个预设" }
        p.edit().apply { if (old != null && name != old) remove(old); putString(name,preset.toApo()) }.apply()
    }
    fun remove(ctx:Context, name:String) = ctx.getSharedPreferences(PRESETS,0).edit().remove(name).apply()

    private suspend fun read(ctx:Context, uri:Uri, limit:Int): ByteArray = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "只接受系统文件选择器提供的文档" }
        requireNotNull(ctx.contentResolver.openInputStream(uri)).use { input ->
            val out=ByteArrayOutputStream(); val buf=ByteArray(8192)
            while(true) { val n=input.read(buf); if(n<0) break
                require(n > 0 && out.size() + n <= limit) { "文件为空、异常或超过大小限制" }
                out.write(buf,0,n)
            }
            require(out.size()>0) { "文档为空" }; out.toByteArray()
        }
    }
    suspend fun importEq(ctx:Context, uri:Uri):DspPreset = withContext(Dispatchers.Default) {
        val bytes=read(ctx,uri,65_536)
        val t = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF").trim()
        if(t.startsWith("{")) DspJson.parse(t) else DspPreset.parseApo(t)
    }
    suspend fun importIr(ctx:Context, uri:Uri):String = withContext(Dispatchers.IO) {
        val bytes=read(ctx,uri,524_288)
        WavImpulse.read(bytes) // validate before creating a stored copy
        val sha=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val dir=File(ctx.filesDir,"aura-ir"); check(dir.isDirectory || dir.mkdirs()) { "无法打开脉冲响应目录" }
        val target=File(dir,"$sha.wav")
        if(!target.isFile) {
            require((dir.listFiles()?.count { it.extension=="wav" }?:0)<32) { "最多保留 32 个不同脉冲响应" }
            val tmp=File.createTempFile("import-", ".tmp", dir)
            try {
                tmp.outputStream().use { it.write(bytes); it.fd.sync() }
                check(tmp.renameTo(target) || target.isFile) { "无法保存脉冲响应" }
            } finally { tmp.delete() }
        }
        sha
    }
}
