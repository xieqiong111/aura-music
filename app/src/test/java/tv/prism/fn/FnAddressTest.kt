package tv.prism.fn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FnAddressTest {
    @Test fun idAndLinksHaveOneCanonicalAddress() {
        val id = "Music_77"
        val url = "https://fnos.net/$id/music/"
        for (raw in listOf("  $id ", "fnos.net/$id", url, "https://fnos.net/$id/")) {
            val input = FnAddress.parse(raw, true)
            assertEquals(url, input.toString())
            assertEquals(id, FnAddress.name(input))
        }
    }

    @Test fun addressesPreserveExplicitSchemesPortsAndPrefixes() {
        val cases = mapOf(
            "nas.example.org" to "https://nas.example.org/music/",
            "nas.example.org:8443/prefix/music" to "https://nas.example.org:8443/prefix/music/",
            "192.168.1.8" to "https://192.168.1.8:5667/music/",
            "https://192.168.1.8" to "https://192.168.1.8/music/",
            "fd00::5" to "https://[fd00::5]:5667/music/",
            "[fd00::5]:9443" to "https://[fd00::5]:9443/music/",
            "nas:8888" to "https://nas:8888/music/"
        )
        cases.forEach { (raw, expected) ->
            assertEquals(expected, FnAddress.base(FnAddress.parse(raw)).toString())
        }
    }

    @Test fun cleartextIsOptInAndNeverDowngradesExplicitHttps() {
        for (raw in listOf("192.168.1.8:5666", "http://192.168.1.8:5666")) {
            assertThrows(IllegalArgumentException::class.java) { FnAddress.parse(raw) }
            assertEquals("http://192.168.1.8:5666/", FnAddress.parse(raw, true).toString())
        }
        assertEquals("http://192.168.1.8:5666/", FnAddress.parse("192.168.1.8", true).toString())
        assertEquals("https://10.0.0.3:5666/", FnAddress.parse("https://10.0.0.3:5666", true).toString())
        assertEquals("https://nas.example.org/", FnAddress.parse("nas.example.org", true).toString())
    }

    @Test fun invalidAddressesAreRejectedBeforeDiscovery() {
        for (raw in listOf("", "abc", "bad id", "fnos.net/", "fnos.net/short", "fnos.net/abcdef/admin",
            "http://fnos.net/abcdef", "https://fnos.net:8888/abcdef", "http://example.org",
            "http://8.8.8.8", "https://u:p@nas.example.org", "ftp://example.org", "https:///wrong",
            "192.168.1.999", "nas.example.org:65536", "nas.example.org?a=b", "nas.example.org#test",
            "nas.example.org/p%2fabc", "https://nas.example.org/%00", "nas.example.org\\path")) {
            assertThrows(raw, IllegalArgumentException::class.java) { FnAddress.parse(raw, true) }
        }
    }

    @Test fun reuseOnlyForSameService() {
        val url = FnAddress.parse("nas.example.org/prefix")
        assertTrue(FnAddress.canReuse("https://nas.example.org/prefix/music/", url))
        assertFalse(FnAddress.canReuse("https://nas.example.org/", url))
        assertFalse(FnAddress.canReuse("https://fnos.net/otherId/music/", FnAddress.parse("myNasId")))
    }
}
