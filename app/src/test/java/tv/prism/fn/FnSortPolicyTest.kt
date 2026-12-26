package tv.prism.fn

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.prism.library.Song

class FnSortPolicyTest {
    private fun song(id: String, title: String, artist: String, duration: Int) = Song(
        pluginId = FnMusic.ID,
        data = JSONObject()
            .put("id", id)
            .put("title", title)
            .put("artist", artist)
            .put("duration", duration),
    )

    @Test
    fun sortsTracksByAllModes() {
        val a = song("1", "Charlie", "Zed", 180)
        val b = song("2", "Alpha", "Bob", 300)
        val c = song("3", "Bravo", "Alice", 240)
        val input = listOf(a, b, c)

        assertEquals(listOf("1", "2", "3"), FnSortPolicy.sortTracks(input, FnTrackSort.DEFAULT).map { it.data.getString("id") })
        assertEquals(listOf("2", "3", "1"), FnSortPolicy.sortTracks(input, FnTrackSort.TITLE).map { it.data.getString("id") })
        assertEquals(listOf("3", "2", "1"), FnSortPolicy.sortTracks(input, FnTrackSort.ARTIST).map { it.data.getString("id") })
        assertEquals(listOf("2", "3", "1"), FnSortPolicy.sortTracks(input, FnTrackSort.DURATION).map { it.data.getString("id") })
    }

    @Test
    fun sortsGroupsByNameAndCyclesEnums() {
        val groups = listOf(
            FnGroup("g1", "Zebra", FnKind.ALBUM_TRACKS),
            FnGroup("g2", "Alpha", FnKind.ALBUM_TRACKS),
            FnGroup("g3", "Middle", FnKind.ALBUM_TRACKS),
        )
        assertEquals(listOf("g1", "g2", "g3"), FnSortPolicy.sortGroups(groups, FnGroupSort.DEFAULT).map { it.id })
        assertEquals(listOf("g2", "g3", "g1"), FnSortPolicy.sortGroups(groups, FnGroupSort.TITLE).map { it.id })

        assertEquals(FnTrackSort.TITLE, FnSortPolicy.nextTrackSort(FnTrackSort.DEFAULT))
        assertEquals(FnTrackSort.DEFAULT, FnSortPolicy.nextTrackSort(FnTrackSort.DURATION))
        assertEquals(FnGroupSort.TITLE, FnSortPolicy.nextGroupSort(FnGroupSort.DEFAULT))
        assertEquals(FnGroupSort.DEFAULT, FnSortPolicy.nextGroupSort(FnGroupSort.TITLE))
    }
}
