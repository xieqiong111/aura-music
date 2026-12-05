package tv.prism.audio.signal

import android.os.Bundle
import androidx.media3.session.SessionCommand

/** Private app-to-service protocol; callers must match the APK's UID. */
internal object AuraCommands {
    val snapshot = SessionCommand("tv.prism.aura.SIGNAL", Bundle.EMPTY)
    val configure = SessionCommand("tv.prism.aura.CONFIGURE", Bundle.EMPTY)
}
