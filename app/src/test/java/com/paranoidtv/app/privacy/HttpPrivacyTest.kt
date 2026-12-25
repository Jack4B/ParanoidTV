package com.paranoidtv.app.privacy

import com.paranoidtv.app.transfer.AccessStatusChecker
import com.paranoidtv.app.transfer.AutoConfigBundle
import com.paranoidtv.app.update.AppUpdater
import com.paranoidtv.app.vpn.TunnelDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class HttpPrivacyTest {

    private fun withSingleRequestServer(
        statusLine: String = "HTTP/1.1 200 OK",
        extraHeaders: String = "",
        body: String = "",
        block: (baseUrl: String) -> Unit,
    ): String {
        val receivedUa = AtomicReference<String>("")
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true) {
            runCatching {
                server.accept().use { client ->
                    client.soTimeout = 2_000
                    val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("User-Agent:", ignoreCase = true)) {
                            receivedUa.set(line.substringAfter(':').trim())
                        }
                    }
                    val bodyBytes = body.toByteArray(Charsets.UTF_8)
                    val response = buildString {
                        append(statusLine).append("\r\n")
                        if (extraHeaders.isNotEmpty()) append(extraHeaders)
                        append("Content-Length: ").append(bodyBytes.size).append("\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    client.getOutputStream().write(response.toByteArray(Charsets.US_ASCII))
                    if (bodyBytes.isNotEmpty()) {
                        client.getOutputStream().write(bodyBytes)
                    }
                    client.getOutputStream().flush()
                }
            }
        }
        return try {
            block("http://127.0.0.1:${server.localPort}")
            worker.join(2_000)
            receivedUa.get()
        } finally {
            runCatching { server.close() }
        }
    }

    @Test
    fun neutralUserAgentIsConstantAndFreeOfAppDeviceAndOsIdentifiers() {
        val ua = HttpPrivacy.NEUTRAL_USER_AGENT
        assertTrue(ua.isNotBlank())
        assertFalse(ua.contains("Paranoid", ignoreCase = true))
        assertFalse(ua.contains("Android", ignoreCase = true))
        assertFalse(ua.contains("Dalvik", ignoreCase = true))
        assertFalse(ua.contains("Build/", ignoreCase = true))
        assertFalse(ua.contains("Java/", ignoreCase = true))
        assertFalse(ua.contains("okhttp", ignoreCase = true))
    }

    @Test
    fun accessStatusCheckerSendsSharedNeutralUserAgent() {
        val ua = withSingleRequestServer(
            body = """{"status":"active","expires_at":null,"traffic_used_gb":0,"traffic_limit_gb":0,"reason":null}""",
        ) { base ->
            val status = AccessStatusChecker.checkBlocking("$base/status/0123456789abcdef.json", timeoutMs = 2_000)
            assertEquals(AccessStatusChecker.State.ACTIVE, status?.state)
        }
        assertEquals(HttpPrivacy.NEUTRAL_USER_AGENT, ua)
    }

    @Test
    fun autoConfigBundleDownloadSendsSharedNeutralUserAgent() {
        AutoConfigBundle.payloadDownloaderForTest = null
        val ua = withSingleRequestServer(body = """{"v":2}""") { base ->
            val payload = AutoConfigBundle.downloadPayload("$base/0123456789abcdef.pconf").getOrThrow()
            assertEquals("""{"v":2}""", payload)
        }
        assertEquals(HttpPrivacy.NEUTRAL_USER_AGENT, ua)
    }

    @Test
    fun appUpdaterApiRedirectAndDownloadAllSendSharedNeutralUserAgent() {
        val apiUa = withSingleRequestServer(
            body = """{"tag_name":"v0.7.1","html_url":"https://example.invalid/r","assets":[]}""",
        ) { base ->
            val info = AppUpdater.checkViaApi("$base/releases/latest")
            assertNotNull(info)
            assertEquals("v0.7.1", info?.tag)
        }
        assertEquals(HttpPrivacy.NEUTRAL_USER_AGENT, apiUa)

        val redirectUa = withSingleRequestServer(
            statusLine = "HTTP/1.1 302 Found",
            extraHeaders = "Location: https://github.com/Jack4B/ParanoidTV/releases/tag/v0.7.1\r\n",
        ) { base ->
            val info = AppUpdater.checkViaRedirect("$base/releases/latest")
            assertNotNull(info)
            assertEquals("v0.7.1", info?.tag)
        }
        assertEquals(HttpPrivacy.NEUTRAL_USER_AGENT, redirectUa)

        val tmpFile = File.createTempFile("paranoid-ua-test", ".apk")
        try {
            val downloadUa = withSingleRequestServer(body = "APK-BYTES") { base ->
                AppUpdater.downloadWithRedirects("$base/ParanoidTV.apk", tmpFile) {}
                assertEquals("APK-BYTES", tmpFile.readText())
            }
            assertEquals(HttpPrivacy.NEUTRAL_USER_AGENT, downloadUa)
        } finally {
            tmpFile.delete()
        }
    }

    @Test
    fun tunnelDiagnosticsTraceAndIpv6ProbeSendSharedNeutralUserAgent() {
        val traceUa = withSingleRequestServer(body = "ip=198.51.100.7\nloc=PL\ntls=TLSv1.3\n") { base ->
            val trace = TunnelDiagnostics.fetchCloudflareTrace("$base/cdn-cgi/trace")
            assertEquals("198.51.100.7", trace?.get("ip"))
            assertEquals("PL", trace?.get("loc"))
        }
        assertEquals(HttpPrivacy.NEUTRAL_USER_AGENT, traceUa)

        val ipv6Ua = withSingleRequestServer(body = "ip=2001:db8::1\n") { base ->
            assertTrue(TunnelDiagnostics.probeRealIpv6HttpLeak("$base/cdn-cgi/trace"))
        }
        assertEquals(HttpPrivacy.NEUTRAL_USER_AGENT, ipv6Ua)
    }
}
