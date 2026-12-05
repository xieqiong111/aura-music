package tv.prism.audio.signal

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Opt-in device test: real Media3 extractor -> system codec -> AudioTrack. No network/account/files needed.
 * Recognition tests only the test signal and runtime; it never certifies hardware resolution or HDMI output. */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class NativeSignalDeviceTest {
    @Test fun pcmStereo() = play("stereo16.wav",48_000,2)
    @Test fun losslessHiRes() = play("hires24.flac",192_000,2)
    @Test fun losslessMultichannel() = play("surround.flac",48_000,6)
    private fun play(name:String, rate:Int, channels:Int) {
        val ins=InstrumentationRegistry.getInstrumentation(); val app=ins.targetContext
        val f=File.createTempFile("signal-",name.substringAfterLast('.').let { ".$it" },app.cacheDir)
        val ended=CountDownLatch(1); val error=AtomicReference<String?>(null)
        val matched=java.util.concurrent.atomic.AtomicBoolean(false); val target=AtomicReference<ExoPlayer?>()
        try {
            ins.context.assets.open("aura/$name").use { src-> f.outputStream().use { dest-> src.copyTo(dest) } }
            ins.runOnMainSync {
                val engine=AuraSignalEngine(app,AuraSettings(),null)
                val ex=ExoPlayer.Builder(app,engine.rendererFactory()).build()
                target.set(ex); engine.attach(ex)
                ex.addListener(object:Player.Listener {
                    override fun onTracksChanged(t:Tracks) {
                        for(g in t.groups) if(g.type==C.TRACK_TYPE_AUDIO) for(i in 0 until g.length) {
                            val fmt=g.getTrackFormat(i)
                            if(g.isTrackSelected(i) && fmt.sampleRate==rate && fmt.channelCount==channels) matched.set(true)
                        }
                    }
                    override fun onPlayerError(e:PlaybackException){error.set(e.errorCodeName);ended.countDown()}
                    override fun onPlaybackStateChanged(s:Int){if(s==Player.STATE_ENDED)ended.countDown()}
                })
                ex.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)));ex.prepare();ex.play()
            }
            assertTrue("playback timeout",ended.await(25,TimeUnit.SECONDS))
            assertNull("platform playback error",error.get())
            assertTrue("selected extractor track did not report expected $rate Hz/$channels ch",matched.get())
        } finally { ins.runOnMainSync {target.getAndSet(null)?.release()}; f.delete() }
    }
}
