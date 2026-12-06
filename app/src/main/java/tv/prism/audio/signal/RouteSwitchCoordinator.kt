package tv.prism.audio.signal

/**
 * Coalesces rapid HDMI / eARC / CEC / Bluetooth routing bursts into a single settled callback
 * so TV standby wakes or AVR handshakes do not recreate ExoPlayer or swap DSP profiles multiple times.
 */
internal class RouteSwitchCoordinator(
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val schedule: (delayMs: Long, task: () -> Unit) -> Cancellable,
    private val onRouteSettled: (profileKey: String) -> Unit
) {
    fun interface Cancellable {
        fun cancel()
    }

    private var activeProfileKey: String? = null
    private var pendingProfileKey: String? = null
    private var pendingTask: Cancellable? = null
    private var cancelled: Boolean = false

    val settledKey: String?
        @Synchronized get() = activeProfileKey

    @Synchronized
    fun onRouteObserved(profileKey: String?) {
        if (cancelled || profileKey.isNullOrBlank()) return
        if (profileKey == pendingProfileKey && pendingTask != null) return
        pendingTask?.cancel()
        pendingTask = null
        if (profileKey == activeProfileKey) {
            pendingProfileKey = null
            return
        }
        pendingProfileKey = profileKey
        lateinit var handle: Cancellable
        handle = schedule(debounceMs) {
            commitIfCurrent(profileKey, handle)
        }
        if (!cancelled) {
            pendingTask = handle
        } else {
            handle.cancel()
        }
    }

    @Synchronized
    private fun commitIfCurrent(profileKey: String, handle: Cancellable) {
        if (cancelled || pendingTask !== handle || pendingProfileKey != profileKey) return
        pendingTask = null
        pendingProfileKey = null
        if (activeProfileKey == profileKey) return
        activeProfileKey = profileKey
        onRouteSettled(profileKey)
    }

    @Synchronized
    fun cancel() {
        cancelled = true
        pendingTask?.cancel()
        pendingTask = null
        pendingProfileKey = null
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 450L
    }
}
