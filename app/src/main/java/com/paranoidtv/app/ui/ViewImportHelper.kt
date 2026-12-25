package com.paranoidtv.app.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI
import java.security.MessageDigest

/**
 * Czyste helpery (testowalne na JVM) do bezpiecznej obsługi intencji `ACTION_VIEW`
 * przed jakimkolwiek pobraniem sieciowym lub zapisem konfiguracji.
 */
object ViewImportHelper {

    enum class SourceKind { DEEP_LINK, FILE_URI }

    data class PendingSummary(
        val kind: SourceKind,
        val displayTarget: String,
    )

    /**
     * Wyciąga bezpieczny opis źródła z URI (wyłącznie host[:port] dla linków paranoid(s):// —
     * NIGDY nie ujawnia hasła z fragmentu `#...`; nazwa pliku dla file:// i content://).
     */
    fun describeUri(rawUri: String?, displayName: String? = null): PendingSummary? {
        val trimmed = rawUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val scheme = trimmed.substringBefore(":", "").lowercase()
        return when (scheme) {
            "paranoid", "paranoids" -> {
                val withoutFragment = trimmed.substringBefore('#')
                val parsed = runCatching { URI(withoutFragment) }.getOrNull()
                val host = parsed?.host?.takeIf { it.isNotBlank() }
                    ?: withoutFragment.substringAfter("://", "").substringBefore('/').substringBefore('?').ifBlank { "nieznany serwer" }
                val port = parsed?.port?.takeIf { it > 0 }
                val target = if (port != null) "$host:$port" else host
                PendingSummary(SourceKind.DEEP_LINK, target)
            }

            "file", "content" -> {
                val cleanName = displayName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: trimmed.substringBefore('?').substringBefore('#').substringAfterLast('/').takeIf { it.isNotBlank() }
                    ?: "plik konfiguracji"
                PendingSummary(SourceKind.FILE_URI, cleanName)
            }

            else -> null
        }
    }

    /**
     * Decyduje, czy intent `ACTION_VIEW` powinien zostać obsłużony (zapobiega ponownemu
     * uruchomieniu importu po odtworzeniu Activity / obrocie ekranu lub z historii ostatnich aplikacji).
     */
    fun shouldHandleViewIntent(
        action: String?,
        dataString: String?,
        launchedFromHistory: Boolean,
        alreadyMarkedHandled: Boolean,
        lastHandledSignature: String?,
    ): Boolean {
        if (action != "android.intent.action.VIEW") return false
        if (launchedFromHistory || alreadyMarkedHandled) return false
        val sig = intentSignature(action, dataString) ?: return false
        return sig != lastHandledSignature
    }

    /**
     * Zwraca skrót SHA-256 intencji zamiast surowego URI, dzięki czemu `savedInstanceState`
     * ani logi nigdy nie przechowują jawnego kodu dostępu z fragmentu `#...`.
     */
    fun intentSignature(action: String?, dataString: String?): String? {
        val data = dataString?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val act = action?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$act|$data".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Trzymany wyłącznie w pamięci RAM (w `ViewModel`) stan oczekującego potwierdzenia importu.
     * Przetrwa obrót ekranu bez ponownego importu i bez zapisywania kodu dostępu w `Bundle`/logach.
     */
    class PendingImportStore<T> {
        private val lock = Any()
        private val _pending = MutableStateFlow<T?>(null)
        val pending: StateFlow<T?> = _pending.asStateFlow()

        fun setPending(item: T) {
            synchronized(lock) {
                _pending.value = item
            }
        }

        fun consumeOnce(): T? = synchronized(lock) {
            val current = _pending.value ?: return@synchronized null
            _pending.value = null
            current
        }

        fun clear() {
            synchronized(lock) {
                _pending.value = null
            }
        }
    }
}
