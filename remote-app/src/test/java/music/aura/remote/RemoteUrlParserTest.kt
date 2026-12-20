package music.aura.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteUrlParserTest {
    @Test
    fun parsesValidLanRemoteUrlAndPreservesFragment() {
        val url = "http://192.168.1.25:43210/0123456789abcdef0123456789abcdef#library"
        val parsed = RemoteUrlParser.parse(url)
        assertNotNull(parsed)
        assertEquals("192.168.1.25", parsed!!.host)
        assertEquals(43210, parsed.port)
        assertEquals("http://192.168.1.25:43210/0123456789abcdef0123456789abcdef", parsed.baseUrl)
        assertEquals("http://192.168.1.25:43210/0123456789abcdef0123456789abcdef/state", parsed.stateUrl)
        assertEquals(url, parsed.fullUrl)
    }

    @Test
    fun rejectsPublicDomainsAndNonHexTokens() {
        assertNull(RemoteUrlParser.parse("https://example.com:443/0123456789abcdef0123456789abcdef"))
        assertNull(RemoteUrlParser.parse("http://192.168.1.25:43210/not-a-token"))
        assertNull(RemoteUrlParser.parse("ftp://192.168.1.25:21/0123456789abcdef0123456789abcdef"))
        assertNull(RemoteUrlParser.parse("http://192.168.1.25/0123456789abcdef0123456789abcdef"))
    }

    @Test
    fun acceptsCommonPrivateLanRanges() {
        assertNotNull(RemoteUrlParser.parse("http://10.0.0.5:8080/0123456789abcdef"))
        assertNotNull(RemoteUrlParser.parse("http://172.16.2.3:8080/0123456789abcdef"))
        assertNotNull(RemoteUrlParser.parse("http://127.0.0.1:8080/0123456789abcdef"))
    }
}
