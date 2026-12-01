package com.paranoidtv.app.vpn

import com.paranoidtv.app.privacy.MemoryLogStore
import io.nekohasekai.libbox.Libbox

/**
 * Obsługa wbudowanego mostu `wireproxy-awg` (AmneziaWG) w rdzeniu `libbox`.
 * Logi mostu przekierowane są wyłącznie do kołowego bufora w pamięci RAM (`MemoryLogStore`).
 */
object WgBridge {
    @Volatile
    private var running = false

    @Volatile
    private var logThread: Thread? = null

    fun isRunning(): Boolean = running

    @Synchronized
    fun start(configJson: String) {
        if (running) stop()
        Libbox.startWireproxyBridge(configJson)
        running = true
        MemoryLogStore.info("Most AmneziaWG (wireproxy-awg) uruchomiony")
        startRamLogCollector()
    }

    @Synchronized
    fun stop() {
        if (!running) return
        running = false
        logThread?.interrupt()
        logThread = null
        runCatching { Libbox.stopWireproxyBridge() }
        MemoryLogStore.info("Most AmneziaWG zatrzymany")
    }

    private fun startRamLogCollector() {
        logThread?.interrupt()
        logThread = Thread {
            var seenLines = 0
            while (running) {
                try {
                    val raw = runCatching { Libbox.wireproxyLog()?.value.orEmpty() }.getOrDefault("")
                    val lines = if (raw.isEmpty()) emptyList() else raw.lines().filter { it.isNotBlank() }
                    if (lines.size > seenLines) {
                        MemoryLogStore.appendCoreLines(lines.subList(seenLines, lines.size).map { "[awg] $it" })
                        seenLines = lines.size
                    }
                    Thread.sleep(1500)
                } catch (_: InterruptedException) {
                    return@Thread
                } catch (_: Throwable) {
                    // Ignore transient bridge log reads
                }
            }
        }.apply {
            isDaemon = true
            name = "paranoid-awg-ram-log"
            start()
        }
    }
}
