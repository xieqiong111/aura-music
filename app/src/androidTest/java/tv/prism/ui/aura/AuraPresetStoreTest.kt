package tv.prism.ui.aura

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import tv.prism.audio.dsp.DspPreset

/** Isolated prefs namespace; never reads or modifies the user's saved presets. */
@RunWith(AndroidJUnit4::class)
class AuraPresetStoreTest {
    private val base=InstrumentationRegistry.getInstrumentation().targetContext
    private val ns="aura.test.eq."+java.util.UUID.randomUUID().toString()
    private val ctx=object:ContextWrapper(base){
        override fun getSharedPreferences(name:String,mode:Int)=base.getSharedPreferences(ns,Context.MODE_PRIVATE)
    }
    @After fun clean(){ base.getSharedPreferences(ns,Context.MODE_PRIVATE).edit().clear().commit() }
    @Test fun nameAndPresetLifecycle(){
        val original=DspPreset.parseApo("Preamp: -3 dB\nFilter 1: ON PK Fc 1000 Hz Gain 3 dB Q 1.2")
        AuraPanelIo.put(ctx,"耳机",original)
        val saved=AuraPanelIo.load(ctx,"耳机")
        assertEquals(original.toApo(),saved.toApo())
        assertTrue(runCatching { AuraPanelIo.put(ctx,"耳机",DspPreset.flat()) }.isFailure)
        AuraPanelIo.put(ctx,"复制",saved)
        AuraPanelIo.put(ctx,"重命名",saved,old="耳机")
        assertEquals(listOf("复制","重命名"),AuraPanelIo.names(ctx))
        AuraPanelIo.remove(ctx,"复制")
        assertEquals(listOf("重命名"),AuraPanelIo.names(ctx))
        assertTrue(runCatching { AuraPanelIo.put(ctx,"\u0000",original) }.isFailure)
    }
}
