package tv.prism.fn

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Profile storage contract so [FnMusic] can be unit-tested without AndroidKeyStore. */
internal interface FnProfileStore {
    fun <T> access(write: Boolean = false, block: (JSONObject) -> T): T
}

/** noBackupFilesDir; an interprocess lock also guards first-time Android Keystore key creation. */
internal class FnVault(context: Context) : FnProfileStore {
    private val directory = File(context.noBackupFilesDir, "aura-fn").apply { mkdirs() }
    private val rawFile = File(directory, "profiles.v1")
    private val file = AtomicFile(rawFile)
    private val lock = File(directory, "lock")
    private var cachedStamp: Pair<Long, Long>? = null
    private var cachedJson: String? = null
    private fun fileStamp(): Pair<Long, Long> =
        if (rawFile.isFile) rawFile.lastModified() to rawFile.length() else 0L to 0L
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (store.getKey("aura-fnmusic-profiles-v1", null) as? SecretKey) ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("aura-fnmusic-profiles-v1", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()); generateKey()
        }
    }
    override fun <T> access(write:Boolean, block:(JSONObject)->T):T = synchronized(this) {
        if (!write) {
            val stamp = fileStamp()
            val snapshot = cachedJson
            if (snapshot != null && cachedStamp == stamp) {
                return block(JSONObject(snapshot))
            }
        }
        RandomAccessFile(lock, "rw").use { handle -> handle.channel.lock().use {
            val state = run {
                val bytes = try { file.readFully() } catch(_:java.io.FileNotFoundException) {null}
                if(bytes==null) return@run JSONObject()
                check(bytes.size in 29..4194304) { "账号存储损坏" }
                val cipher=Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
                JSONObject(String(cipher.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8))
            }
            if (!write) {
                cachedJson = state.toString()
                cachedStamp = fileStamp()
            }
            val result=block(state)
            if(write) {
                val encoded = state.toString()
                val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,key())
                val stream=file.startWrite()
                try { stream.write(cipher.iv); stream.write(cipher.doFinal(encoded.toByteArray(Charsets.UTF_8))); file.finishWrite(stream) }
                catch(t:Throwable) { file.failWrite(stream); throw t }
                cachedJson = encoded
                cachedStamp = fileStamp()
            }
            result
        } }
    }
}
