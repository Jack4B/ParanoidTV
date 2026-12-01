package com.paranoidtv.app.vpn

import com.paranoidtv.app.privacy.MemoryLogStore
import io.nekohasekai.libbox.Libbox

/**
 * Obsługa wbudowanego mostu `wireproxy-awg` (AmneziaWG) w rdzeniu `libbox`.
 */
object WgBridge {
    @Volatile
    private var running = false

    fun isRunning(): Boolean = running

    @Synchronized
    fun start(configJson: String) {
        if (running) stop()
        Libbox.startWireproxyBridge(configJson)
        running = true
        MemoryLogStore.info("Most AmneziaWG (wireproxy-awg) uruchomiony")
    }

    @Synchronized
    fun stop() {
        if (!running) return
        runCatching { Libbox.stopWireproxyBridge() }
        running = false
        MemoryLogStore.info("Most AmneziaWG zatrzymany")
    }
}
