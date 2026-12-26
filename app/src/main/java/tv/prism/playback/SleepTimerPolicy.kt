package tv.prism.playback

enum class SleepTimerPreset(
    val id: String,
    val label: String,
    val durationMs: Long,
) {
    OFF("off", "关闭", 0L),
    MIN_15("15m", "15 分钟", 15 * 60_000L),
    MIN_30("30m", "30 分钟", 30 * 60_000L),
    MIN_45("45m", "45 分钟", 45 * 60_000L),
    MIN_60("60m", "60 分钟", 60 * 60_000L),
    END_OF_TRACK("track", "播完本首", -1L),
}

data class SleepTimerState(
    val mode: String = SleepTimerPreset.OFF.id,
    val endsAtElapsedMs: Long = 0L,
) {
    val active: Boolean get() = mode != SleepTimerPreset.OFF.id
    val endOfTrack: Boolean get() = mode == SleepTimerPreset.END_OF_TRACK.id

    fun remainingMs(nowElapsedMs: Long): Long =
        if (!active || endOfTrack) 0L
        else (endsAtElapsedMs - nowElapsedMs).coerceAtLeast(0L)

    fun displayLabel(nowElapsedMs: Long): String = when {
        !active -> "关闭"
        endOfTrack -> "播完本首"
        else -> {
            val remaining = remainingMs(nowElapsedMs)
            when {
                remaining <= 0L -> "即将暂停"
                remaining < 60_000L -> {
                    val secs = ((remaining + 999L) / 1000L).coerceAtLeast(1L)
                    "剩 $secs 秒"
                }
                else -> {
                    val mins = (remaining + 59_999L) / 60_000L
                    "剩 $mins 分"
                }
            }
        }
    }
}

object SleepTimerPolicy {
    val presets: List<SleepTimerPreset> = SleepTimerPreset.entries

    fun fromId(id: String): SleepTimerPreset? =
        presets.firstOrNull { it.id == id }

    fun nextPreset(currentMode: String, dir: Int): SleepTimerPreset {
        val currentIdx = presets.indexOfFirst { it.id == currentMode }.coerceAtLeast(0)
        val step = if (dir >= 0) 1 else -1
        return presets[(currentIdx + step + presets.size) % presets.size]
    }
}
