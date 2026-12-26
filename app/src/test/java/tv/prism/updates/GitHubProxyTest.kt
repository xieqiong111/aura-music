package tv.prism.updates

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.Proxy

class GitHubProxyTest {

    @Test
    fun parsesAndNormalizesSupportedProxyFormats() {
        assertEquals(GitHubProxyConfig.Direct, GitHubProxy.parse("   "))
        assertEquals("", GitHubProxy.normalize(""))
        assertEquals("未设置（直连 GitHub）", GitHubProxy.displaySummary(""))

        val http = GitHubProxy.parse("http://192.168.1.2:7890") as GitHubProxyConfig.NetworkProxy
        assertEquals(Proxy.Type.HTTP, http.type)
        assertEquals("192.168.1.2", http.host)
        assertEquals(7890, http.port)
        assertEquals("http://192.168.1.2:7890", http.normalized)
        assertEquals("HTTP 代理 · 192.168.1.2:7890", GitHubProxy.displaySummary(http.normalized))

        assertEquals("http://192.168.1.2:7890", GitHubProxy.normalize("192.168.1.2:7890"))
        assertEquals("http://[::1]:7890", GitHubProxy.normalize("[::1]:7890"))

        val authed = GitHubProxy.parse("http://alice:s3cr3t@192.168.1.2:7890") as GitHubProxyConfig.NetworkProxy
        assertEquals("alice", authed.username)
        assertEquals("s3cr3t", authed.password)
        val summary = GitHubProxy.displaySummary(authed.normalized)
        assertEquals("HTTP 代理 · 192.168.1.2:7890（需认证）", summary)
        assertFalse(summary.contains("alice"))
        assertFalse(summary.contains("s3cr3t"))
        assertEquals("http://192.168.1.2:7890", GitHubProxy.safeEditableValue(authed.normalized))

        val socks5 = GitHubProxy.parse("socks5://192.168.1.2:7891") as GitHubProxyConfig.NetworkProxy
        assertEquals(Proxy.Type.SOCKS, socks5.type)
        assertEquals("socks5://192.168.1.2:7891", socks5.normalized)
        assertEquals("SOCKS5 代理 · 192.168.1.2:7891", GitHubProxy.displaySummary(socks5.normalized))

        val socks = GitHubProxy.parse("socks://10.0.0.1:1080") as GitHubProxyConfig.NetworkProxy
        assertEquals(Proxy.Type.SOCKS, socks.type)
        assertEquals("socks5://10.0.0.1:1080", socks.normalized)

        val prefix = GitHubProxy.parse("https://gh-proxy.com") as GitHubProxyConfig.UrlPrefix
        assertEquals("https://gh-proxy.com/", prefix.baseUrl)
        assertEquals("加速反代 · gh-proxy.com", GitHubProxy.displaySummary(prefix.baseUrl))
        assertEquals("https://example.com/gh/", GitHubProxy.normalize("https://example.com/gh/"))
    }

    @Test
    fun rejectsInvalidProxyInputs() {
        val invalid = listOf(
            "http://example.com",
            "192.168.1.2",
            "socks5://192.168.1.2",
            "http://192.168.1.2:99999",
            "http://192.168.1.2:0",
            "ftp://192.168.1.2:2121",
            "https://user:pass@gh-proxy.com/",
            "https://gh-proxy.com/?a=1",
            "http://192.168.1.2:7890/path",
            "http://192.168.1.2:7890 bad",
        )
        for (input in invalid) {
            assertTrue("Expected failure for: $input", runCatching { GitHubProxy.parse(input) }.isFailure)
        }
    }

    @Test
    fun rewritesOnlyGitHubUrlsForPrefixProxy() {
        val prefix = GitHubProxyConfig.UrlPrefix("https://gh-proxy.com/")
        val githubUrls = listOf(
            "https://github.com/xieqiong111/aura-music/releases/latest/download/latest.json",
            "https://api.github.com/repos/xieqiong111/aura-music/releases/latest",
            "https://raw.githubusercontent.com/xieqiong111/aura-music/main/README.md",
            "https://objects.githubusercontent.com/asset/123",
        )
        for (url in githubUrls) {
            assertTrue(GitHubProxy.isGitHubUrl(url))
            assertEquals("https://gh-proxy.com/$url", GitHubProxy.rewriteUrl(url, prefix))
        }

        val otherUrls = listOf(
            "http://192.168.1.10:8080/api/music",
            "https://music.163.com/api/song",
            "https://example.com/plugin.js",
        )
        for (url in otherUrls) {
            assertFalse(GitHubProxy.isGitHubUrl(url))
            assertEquals(url, GitHubProxy.rewriteUrl(url, prefix))
        }

        val httpProxy = GitHubProxy.parse("http://192.168.1.2:7890")
        assertEquals(githubUrls.first(), GitHubProxy.rewriteUrl(githubUrls.first(), httpProxy))
    }

    @Test
    fun appliesNetworkProxyToOkHttpClientOnlyForProxyConfigs() {
        val base = OkHttpClient()
        assertSame(base, GitHubProxy.applyToClient(base, GitHubProxyConfig.Direct))
        assertSame(base, GitHubProxy.applyToClient(base, GitHubProxyConfig.UrlPrefix("https://gh-proxy.com/")))

        val httpClient = GitHubProxy.applyToClient(base, GitHubProxy.parse("http://192.168.1.2:7890"))
        assertEquals(Proxy.Type.HTTP, httpClient.proxy?.type())
        val httpAddr = httpClient.proxy?.address() as InetSocketAddress
        assertEquals("192.168.1.2", httpAddr.hostString)
        assertEquals(7890, httpAddr.port)

        val socksClient = GitHubProxy.applyToClient(base, GitHubProxy.parse("socks5://192.168.1.2:7891"))
        assertEquals(Proxy.Type.SOCKS, socksClient.proxy?.type())
        val socksAddr = socksClient.proxy?.address() as InetSocketAddress
        assertEquals("192.168.1.2", socksAddr.hostString)
        assertEquals(7891, socksAddr.port)
    }

    @Test
    fun formatsTestConnectivityMessagesWithoutLeakingSecrets() {
        assertEquals("连接成功 · 42 ms（直连）", GitHubProxy.formatTestSuccess(GitHubProxyConfig.Direct, 42L))
        assertEquals(
            "连接成功 · 0 ms（HTTP 代理）",
            GitHubProxy.formatTestSuccess(GitHubProxy.parse("http://user:pass@192.168.1.2:7890"), -5L),
        )
        assertEquals(
            "连接成功 · 120 ms（SOCKS5 代理）",
            GitHubProxy.formatTestSuccess(GitHubProxy.parse("socks5://user:pass@192.168.1.2:7891"), 120L),
        )
        assertEquals(
            "连接成功 · 88 ms（HTTPS 反代）",
            GitHubProxy.formatTestSuccess(GitHubProxy.parse("https://gh-proxy.com/"), 88L),
        )
    }

    @Test
    fun testConnectivityFailsFastOnInvalidProxy() = kotlinx.coroutines.runBlocking {
        val result = GitHubProxy.testConnectivity("http://192.168.1.2:99999")
        assertFalse(result.ok)
        assertEquals(0L, result.latencyMs)
        assertTrue(result.summary.isNotBlank())
    }
}
