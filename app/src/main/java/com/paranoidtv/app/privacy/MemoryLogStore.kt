package com.paranoidtv.app.privacy

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel(val label: String, val priority: Int) {
    ALL("Wszystkie", 0),
    INFO("Info", 1),
    WARN("Ostrzeżenia", 2),
    ERROR("Błędy", 3),
}

data class LogLine(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val message: String,
)

/**
 * Bufor kołowy logów przechowywany WYŁĄCZNIE W PAMIĘCI RAM.
 * Zero zapisów na dysk, zero wysyłki sieciowej, automatyczne czyszczenie przy zakończeniu procesu.
 */
object MemoryLogStore {
    const val MAX_LINES = 300

    private val lock = Any()
    private val buffer = ArrayDeque<LogLine>(MAX_LINES)
    private var nextId = 1L

    private val _lines = MutableStateFlow<List<LogLine>>(emptyList())
    val lines: StateFlow<List<LogLine>> = _lines.asStateFlow()

    fun info(message: String) = append(LogLevel.INFO, message)
    fun warn(message: String) = append(LogLevel.WARN, message)
    fun error(message: String) = append(LogLevel.ERROR, message)

    fun append(level: LogLevel, rawMessage: String) {
        val safeMessage = LogPrivacy.redact(rawMessage).trim()
        if (safeMessage.isEmpty()) return
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        synchronized(lock) {
            if (buffer.size >= MAX_LINES) buffer.removeFirst()
            buffer.addLast(LogLine(nextId++, ts, level, safeMessage))
            _lines.value = buffer.toList()
        }
    }

    fun appendCoreLines(rawLines: List<String>) {
        if (rawLines.isEmpty()) return
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        synchronized(lock) {
            for (raw in rawLines) {
                val cleaned = LogPrivacy.redact(raw)
                    .replace(Regex("\u001B\\[[0-9;]*m"), "")
                    .trim()
                if (cleaned.isEmpty()) continue
                val level = when {
                    cleaned.contains("ERROR", ignoreCase = true) ||
                        cleaned.contains("FATAL", ignoreCase = true) -> LogLevel.ERROR
                    cleaned.contains("WARN", ignoreCase = true) -> LogLevel.WARN
                    else -> LogLevel.INFO
                }
                if (buffer.size >= MAX_LINES) buffer.removeFirst()
                buffer.addLast(LogLine(nextId++, ts, level, cleaned))
            }
            _lines.value = buffer.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _lines.value = emptyList()
        }
    }
}
