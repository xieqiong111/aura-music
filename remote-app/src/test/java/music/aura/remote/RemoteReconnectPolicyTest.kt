package music.aura.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteReconnectPolicyTest {
    @Test
    fun buildsDeduplicatedCandidatesKeepingTokenAcrossIpChanges() {
        val token = "0123456789abcdef0123456789abcdef"
        val last = RemoteUrlParser.parse("http://192.168.1.10:34567/$token")!!
        val discovered = listOf(
            DiscoveredTv("s1", "客厅电视", "192.168.1.10", 34567, false),
            DiscoveredTv("s2", "客厅电视", "192.168.1.25", 45678, false),
            DiscoveredTv("s3", "卧室电视", "10.0.0.8", 12345, false),
        )
        val candidates = RemoteReconnectPolicy.candidateUrlsFor(last, discovered)
        assertEquals(
            listOf(
                "http://192.168.1.10:34567/$token",
                "http://192.168.1.25:45678/$token",
                "http://10.0.0.8:12345/$token",
            ),
            candidates.map { it.baseUrl },
        )
    }
}
