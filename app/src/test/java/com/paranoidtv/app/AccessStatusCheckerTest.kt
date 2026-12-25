package com.paranoidtv.app

import com.paranoidtv.app.model.VpsConfig
import com.paranoidtv.app.model.VpsProtocol
import com.paranoidtv.app.storage.ParanoidSettingsState
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.transfer.AccessStatusChecker
import com.paranoidtv.app.vpn.TunnelStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class AccessStatusCheckerTest {

    @Test
    fun derivesStatusUrlFromBundleSlotUrl() {
        assertEquals(
            "http://203.0.113.10:8443/status/5c6102bdf386477a.json",
            AccessStatusChecker.statusUrlFromBundleUrl("http://203.0.113.10:8443/5c6102bdf386477a.pconf"),
        )
        assertNull(AccessStatusChecker.statusUrlFromBundleUrl("http://203.0.113.10:8443/invalid.txt"))
    }

    @Test
    fun parsesActiveExpiredQuotaAndBlockedStatuses() {
        val active = AccessStatusChecker.parseJson(
            """{"status":"active","expires_at":"2027-01-02T08:20:49Z","traffic_used_gb":12.4,"traffic_limit_gb":500.0,"reason":null}""",
        )!!
        assertFalse(active.isBlockedOrExpired)
        assertEquals("Ważny do 02.01.2027 • 12.4 / 500 GB", active.activeSummaryOrNull())

        val expired = AccessStatusChecker.parseJson(
            """{"status":"expired","expires_at":"2026-01-01T00:00:00Z","traffic_used_gb":1.0,"traffic_limit_gb":0,"reason":"Okres testowy wygasł."}""",
        )!!
        assertTrue(expired.isBlockedOrExpired)
        assertEquals(AccessStatusChecker.State.EXPIRED, expired.state)
        assertEquals("Okres testowy wygasł.", expired.displayReason)

        val quota = AccessStatusChecker.parseJson(
            """{"status":"quota","expires_at":null,"traffic_used_gb":500.2,"traffic_limit_gb":500.0,"reason":null}""",
        )!!
        assertTrue(quota.isBlockedOrExpired)
        assertEquals(AccessStatusChecker.State.QUOTA, quota.state)
    }

    @Test
    fun autoCheckIsOnlyAllowedWhileTunnelIsStarted() {
        assertTrue(AccessStatusChecker.shouldAutoCheck(TunnelStatus.STARTED))
        assertFalse(AccessStatusChecker.shouldAutoCheck(TunnelStatus.STOPPED))
        assertFalse(AccessStatusChecker.shouldAutoCheck(TunnelStatus.STARTING))
        assertFalse(AccessStatusChecker.shouldAutoCheck(TunnelStatus.STOPPING))
        assertFalse(AccessStatusChecker.shouldAutoCheck(TunnelStatus.KILL_SWITCH_BLOCKED))
    }

    @Test
    fun statusRequestDoesNotSendFingerprintingParanoidUserAgent() {
        val receivedUa = AtomicReference<String>("")
        val serverSocket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true) {
            runCatching {
                serverSocket.accept().use { client ->
                    client.soTimeout = 2_000
                    val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("User-Agent:", ignoreCase = true)) {
                            receivedUa.set(line.substringAfter(':').trim())
                        }
                    }
                    val body = """{"status":"active","expires_at":null,"traffic_used_gb":0,"traffic_limit_gb":0,"reason":null}"""
                    val response = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: application/json\r\n" +
                        "Content-Length: ${body.toByteArray().size}\r\n" +
                        "Connection: close\r\n\r\n" +
                        body
                    client.getOutputStream().write(response.toByteArray())
                    client.getOutputStream().flush()
                }
            }
        }
        try {
            val url = "http://127.0.0.1:${serverSocket.localPort}/status/0123456789abcdef.json"
            val status = AccessStatusChecker.checkBlocking(url, timeoutMs = 2_000)
            worker.join(2_000)
            assertEquals(AccessStatusChecker.State.ACTIVE, status?.state)
            assertFalse(
                "User-Agent must not contain ParanoidVPN fingerprint, was: ${receivedUa.get()}",
                receivedUa.get().contains("ParanoidVPN", ignoreCase = true),
            )
        } finally {
            runCatching { serverSocket.close() }
        }
    }

    @Test
    fun updatingOrClearingVpsConfigClearsAccessStatusUrl() {
        val initial = ParanoidSettingsState(
            accessStatusUrl = "http://203.0.113.10:8443/status/0123456789abcdef.json",
        )
        val customVps = VpsConfig(
            protocol = VpsProtocol.VLESS_REALITY,
            label = "Custom",
            host = "198.51.100.1",
            port = 443,
            credential = "11111111-1111-1111-1111-111111111111",
        )
        assertNull(SecureStorage.withUpdatedVpsConfig(initial, customVps).accessStatusUrl)
        assertNull(SecureStorage.withUpdatedVpsConfig(initial, null).accessStatusUrl)
    }

    @Test
    fun bundleWithoutStatusUrlThatChangesVpsClearsOldAccessStatusUrl() {
        val oldVps = VpsConfig(
            protocol = VpsProtocol.VLESS_REALITY,
            label = "Old VPS",
            host = "203.0.113.10",
            port = 443,
            credential = "11111111-1111-1111-1111-111111111111",
        )
        val newVps = VpsConfig(
            protocol = VpsProtocol.VLESS_REALITY,
            label = "New VPS",
            host = "198.51.100.20",
            port = 443,
            credential = "22222222-2222-2222-2222-222222222222",
        )
        val initial = ParanoidSettingsState(
            vpsConfig = oldVps,
            accessStatusUrl = "http://203.0.113.10:8443/status/0123456789abcdef.json",
        )

        // Import pakietu bez statusUrl, który zmienia VPS -> musi wyczyścić accessStatusUrl
        val merged = SecureStorage.mergeBundleIntoState(
            currentState = initial,
            bundleSource = "id:new-bundle",
            newProfiles = emptyList(),
            vpsConfig = newVps,
            dohProvider = null,
            mtu = null,
            maskingMode = com.paranoidtv.app.model.MaskingMode.VLESS_REALITY,
            accessStatusUrl = null,
            updateAccessStatusUrl = false,
        )
        assertNull(merged.accessStatusUrl)

        // Import pakietu bez statusUrl, który NIE zmienia VPS (np. same profile WG) -> zachowuje accessStatusUrl
        val unchangedVps = SecureStorage.mergeBundleIntoState(
            currentState = initial,
            bundleSource = "id:wg-only",
            newProfiles = emptyList(),
            vpsConfig = null,
            dohProvider = null,
            mtu = null,
            maskingMode = com.paranoidtv.app.model.MaskingMode.AMNEZIA_WG,
            accessStatusUrl = null,
            updateAccessStatusUrl = false,
        )
        assertEquals(initial.accessStatusUrl, unchangedVps.accessStatusUrl)
    }
}
