package com.paranoidtv.app.vpn

import com.paranoidtv.app.privacy.MemoryLogStore
import io.nekohasekai.libbox.CommandClient
import io.nekohasekai.libbox.CommandClientHandler
import io.nekohasekai.libbox.CommandClientOptions
import io.nekohasekai.libbox.ConnectionEvents
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LogIterator
import io.nekohasekai.libbox.OutboundGroup
import io.nekohasekai.libbox.OutboundGroupItemIterator
import io.nekohasekai.libbox.OutboundGroupIterator
import io.nekohasekai.libbox.StatusMessage
import io.nekohasekai.libbox.StringIterator

/**
 * Klient strumienia statusu, opóźnień (ping) oraz logów RAM z rdzenia `libbox`.
 */
class LibboxCommandClient(
    private val onStatus: (uplink: Long, downlink: Long) -> Unit,
    private val onDelay: (delayMs: Int?) -> Unit,
) {
    @Volatile
    private var client: CommandClient? = null

    @Volatile
    private var logLevel = Int.MAX_VALUE

    private val handler = object : CommandClientHandler {
        override fun connected() {}
        override fun disconnected(message: String?) {}
        override fun clearLogs() {}
        override fun initializeClashMode(modeList: StringIterator?, currentMode: String?) {}
        override fun updateClashMode(newMode: String?) {}
        override fun writeConnectionEvents(events: ConnectionEvents?) {}
        override fun writeOutbounds(message: OutboundGroupItemIterator?) {}

        override fun setDefaultLogLevel(level: Int) {
            logLevel = level
        }

        override fun writeLogs(messageList: LogIterator?) {
            if (messageList == null) return
            val collected = mutableListOf<String>()
            while (messageList.hasNext()) {
                val entry = messageList.next()
                if (entry.level <= logLevel) {
                    entry.message?.let { collected.add(it) }
                }
            }
            if (collected.isNotEmpty()) {
                MemoryLogStore.appendCoreLines(collected)
            }
        }

        override fun writeStatus(message: StatusMessage?) {
            if (message != null) {
                onStatus(message.uplinkTotal, message.downlinkTotal)
            }
        }

        override fun writeGroups(message: OutboundGroupIterator?) {
            if (message == null) return
            val groups = mutableListOf<OutboundGroup>()
            while (message.hasNext()) groups.add(message.next())
            val selector = groups.firstOrNull { it.type == "selector" } ?: return
            val urltest = groups.firstOrNull { it.type == "urltest" }
            val activeTag = if (selector.selected == "auto" && urltest != null) {
                urltest.selected
            } else {
                selector.selected
            }
            var foundDelay: Int? = null
            for (group in listOfNotNull(urltest, selector)) {
                val items = group.items
                while (items.hasNext()) {
                    val item = items.next()
                    val delayMs = item.urlTestDelay.toInt()
                    if (item.tag == activeTag && delayMs > 0) {
                        foundDelay = delayMs
                        break
                    }
                }
                if (foundDelay != null) break
            }
            onDelay(foundDelay)
        }
    }

    fun connect() {
        disconnect()
        runCatching {
            val options = CommandClientOptions().apply {
                addCommand(Libbox.CommandStatus)
                addCommand(Libbox.CommandGroup)
                addCommand(Libbox.CommandLog)
                statusInterval = 1_500_000_000L // 1.5s — oszczędny dla Leelbox L1
            }
            CommandClient(handler, options).also {
                it.connect()
                client = it
            }
        }
    }

    fun disconnect() {
        runCatching { client?.disconnect() }
        client = null
    }
}
