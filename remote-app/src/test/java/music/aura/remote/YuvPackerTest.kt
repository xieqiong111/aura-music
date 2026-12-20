package music.aura.remote

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class YuvPackerTest {
    @Test
    fun copiesTightPlaneDirectlyWhenStrideMatchesWidth() {
        val src = byteArrayOf(1, 2, 3, 4, 5, 6)
        assertArrayEquals(src, packYPlane(src, width = 3, height = 2, rowStride = 3))
    }

    @Test
    fun stripsRowPaddingWhenStrideExceedsWidth() {
        // 3x2 image with rowStride=5 (2 padding bytes per row)
        val src = byteArrayOf(
            1, 2, 3, 99, 99,
            4, 5, 6, 88, 88,
        )
        assertArrayEquals(
            byteArrayOf(1, 2, 3, 4, 5, 6),
            packYPlane(src, width = 3, height = 2, rowStride = 5),
        )
    }

    @Test
    fun handlesTruncatedLastRowPaddingWithoutCrashing() {
        // Android Camera2 frequently omits trailing stride bytes on the final row
        val src = byteArrayOf(
            10, 20, 30, 0, 0,
            40, 50, 60,
        )
        assertArrayEquals(
            byteArrayOf(10, 20, 30, 40, 50, 60),
            packYPlane(src, width = 3, height = 2, rowStride = 5),
        )
    }
}
