package tv.prism.fn

import tv.prism.library.Song
import java.text.Collator
import java.util.Locale

enum class FnTrackSort(val id: String, val label: String) {
    DEFAULT("default", "默认"),
    TITLE("title", "歌名"),
    ARTIST("artist", "歌手"),
    DURATION("duration", "时长"),
}

enum class FnGroupSort(val id: String, val label: String) {
    DEFAULT("default", "默认"),
    TITLE("title", "名称"),
}

object FnSortPolicy {
    private val collator: Collator = Collator.getInstance(Locale.SIMPLIFIED_CHINESE).apply {
        strength = Collator.SECONDARY
    }

    fun nextTrackSort(current: FnTrackSort): FnTrackSort {
        val entries = FnTrackSort.entries
        return entries[(entries.indexOf(current) + 1) % entries.size]
    }

    fun nextGroupSort(current: FnGroupSort): FnGroupSort {
        val entries = FnGroupSort.entries
        return entries[(entries.indexOf(current) + 1) % entries.size]
    }

    fun sortTracks(tracks: List<Song>, sort: FnTrackSort): List<Song> {
        if (tracks.size <= 1 || sort == FnTrackSort.DEFAULT) return tracks
        return when (sort) {
            FnTrackSort.DEFAULT -> tracks
            FnTrackSort.TITLE -> tracks.sortedWith(Comparator { a, b ->
                val cmp = collator.compare(a.title, b.title)
                if (cmp != 0) cmp else collator.compare(a.artist, b.artist)
            })
            FnTrackSort.ARTIST -> tracks.sortedWith(Comparator { a, b ->
                val cmp = collator.compare(a.artist, b.artist)
                if (cmp != 0) cmp else collator.compare(a.title, b.title)
            })
            FnTrackSort.DURATION -> tracks.sortedWith(
                compareByDescending<Song> { it.durationSeconds }
                    .thenComparator { a, b -> collator.compare(a.title, b.title) },
            )
        }
    }

    fun sortGroups(groups: List<FnGroup>, sort: FnGroupSort): List<FnGroup> {
        if (groups.size <= 1 || sort == FnGroupSort.DEFAULT) return groups
        return groups.sortedWith(Comparator { a, b -> collator.compare(a.name, b.name) })
    }
}
