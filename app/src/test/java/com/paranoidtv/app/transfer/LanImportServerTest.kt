package com.paranoidtv.app.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL

class LanImportServerTest {

    private fun awaitPort(server: LanImportServer): Int {
        val deadline = System.currentTimeMillis() + 3_000L
        while (server.port == 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        assertTrue("Serwer LAN nie zbindował portu", server.port > 0)
        return server.port
    }

    @Test
    fun tokenHasAtLeastEightCharacters() {
        val server = LanImportServer(onPayloadReceived = { _, _ -> Result.success("OK") })
        assertTrue(server.currentToken.length >= 8)
        assertTrue(LanImportServer.randomToken().length >= 8)
    }

    @Test
    fun closesServerAfterTenFailedAuthAttempts() {
        val server = LanImportServer(onPayloadReceived = { _, _ -> Result.success("OK") })
        server.start()
        try {
            val port = awaitPort(server)
            repeat(10) { i ->
                val conn = (URL("http://127.0.0.1:$port/wrongtoken$i").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2_000
                    readTimeout = 2_000
                }
                assertEquals(404, conn.responseCode)
                conn.disconnect()
            }

            // Po 10 błędnych próbach serwer zamyka się automatycznie
            val deadline = System.currentTimeMillis() + 2_000L
            while (server.isRunning && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertFalse("Serwer powinien zamknąć się po 10 błędnych próbach", server.isRunning)
            assertTrue(server.expired.value)
        } finally {
            server.stop()
        }
    }

    @Test
    fun enforcesConcurrentConnectionLimit() {
        val server = LanImportServer(
            onPayloadReceived = { _, _ -> Result.success("OK") },
            maxConcurrentConnections = 2,
        )
        server.start()
        val heldSockets = mutableListOf<Socket>()
        try {
            val port = awaitPort(server)
            // Zajmij oba dozwolone sloty połączeń bez wysyłania końca nagłówków
            repeat(2) {
                val s = Socket("127.0.0.1", port)
                s.getOutputStream().write("GET /".toByteArray())
                s.getOutputStream().flush()
                heldSockets.add(s)
            }
            Thread.sleep(150)

            // 3. równoczesne połączenie musi zostać natychmiast odrzucone z HTTP 503
            Socket("127.0.0.1", port).use { excess ->
                excess.soTimeout = 2_000
                val statusLine = BufferedReader(InputStreamReader(excess.getInputStream())).readLine()
                assertTrue("Oczekiwano HTTP 503, otrzymano: $statusLine", statusLine?.contains("503") == true)
            }
        } finally {
            heldSockets.forEach { runCatching { it.close() } }
            server.stop()
        }
    }
}
