package com.paranoidtv.app.transfer

import com.paranoidtv.app.vpn.TunnelStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Lekki, informacyjny podgląd statusu dostępu pakietu Auto-Config (`/status/<slot>.json`).
 * Status jest niepodpisany, więc służy wyłącznie do informacji i nigdy nie blokuje połączenia VPN.
 * Automatyczne zapytania są dozwolone wyłącznie przy aktywnym tunelu (`TunnelStatus.STARTED`).
 */
object AccessStatusChecker {

    /** Automatyczne odpytywanie statusu jest dozwolone wyłącznie przez aktywny tunel VPN. */
    fun shouldAutoCheck(status: TunnelStatus): Boolean = status == TunnelStatus.STARTED

    enum class State { ACTIVE, EXPIRED, QUOTA, BLOCKED }

    data class AccessStatus(
        val state: State,
        val expiresAt: String?,
        val trafficUsedGb: Double,
        val trafficLimitGb: Double,
        val reason: String?,
    ) {
        val isBlockedOrExpired: Boolean get() = state != State.ACTIVE

        val alertTitle: String
            get() = when (state) {
                State.EXPIRED -> "Okres dostępu wygasł"
                State.QUOTA -> "Limit transferu wyczerpany"
                State.BLOCKED -> "Dostęp zablokowany"
                State.ACTIVE -> "Dostęp aktywny"
            }

        val displayReason: String
            get() = reason?.takeIf { it.isNotBlank() } ?: when (state) {
                State.EXPIRED -> "Okres testowy / dostęp wygasł. Skontaktuj się z administratorem, aby przedłużyć."
                State.QUOTA -> "Wykorzystano przyznany limit transferu. Skontaktuj się z administratorem."
                State.BLOCKED -> "Dostęp został zablokowany przez administratora."
                State.ACTIVE -> "Dostęp aktywny"
            }

        /** Kompaktowa linia informacyjna dla aktywnego konta z limitem czasu lub transferu. */
        fun activeSummaryOrNull(): String? {
            if (state != State.ACTIVE) return null
            val parts = mutableListOf<String>()
            formatShortDate(expiresAt)?.let { parts += "Ważny do $it" }
            if (trafficLimitGb > 0.0) {
                val used = String.format(Locale.US, "%.1f", trafficUsedGb)
                val lim = if (trafficLimitGb >= 10.0) trafficLimitGb.toInt().toString() else String.format(Locale.US, "%.1f", trafficLimitGb)
                parts += "$used / $lim GB"
            }
            return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
        }
    }

    private val SLOT_URL_REGEX = Regex("""^(https?://[^/]+)/([a-fA-F0-9]{16})\.pconf$""")

    fun statusUrlFromBundleUrl(bundleHttpUrl: String): String? {
        val clean = bundleHttpUrl.substringBefore('?').substringBefore('#').trim()
        val match = SLOT_URL_REGEX.matchEntire(clean) ?: return null
        val base = match.groupValues[1]
        val hex = match.groupValues[2].lowercase()
        return "$base/status/$hex.json"
    }

    suspend fun check(statusUrl: String?, timeoutMs: Int = 2_500): AccessStatus? = withContext(Dispatchers.IO) {
        checkBlocking(statusUrl, timeoutMs)
    }

    fun checkBlocking(statusUrl: String?, timeoutMs: Int = 2_500): AccessStatus? {
        val url = statusUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                setRequestProperty("Cache-Control", "no-store")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseJson(body)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    internal fun parseJson(raw: String): AccessStatus? = runCatching {
        val obj = JSONObject(raw.trim())
        val state = when (obj.optString("status").trim().lowercase()) {
            "expired" -> State.EXPIRED
            "quota" -> State.QUOTA
            "blocked" -> State.BLOCKED
            "active" -> State.ACTIVE
            else -> return@runCatching null
        }
        val expiresAt = obj.optString("expires_at").takeIf { it.isNotBlank() && it != "null" }
        val usedGb = obj.optDouble("traffic_used_gb", 0.0).takeIf { !it.isNaN() } ?: 0.0
        val limitGb = obj.optDouble("traffic_limit_gb", 0.0).takeIf { !it.isNaN() } ?: 0.0
        val reason = obj.optString("reason").takeIf { it.isNotBlank() && it != "null" }
        AccessStatus(
            state = state,
            expiresAt = expiresAt,
            trafficUsedGb = usedGb,
            trafficLimitGb = limitGb,
            reason = reason,
        )
    }.getOrNull()

    internal fun formatShortDate(isoUtc: String?): String? {
        if (isoUtc.isNullOrBlank() || isoUtc.length < 10) return null
        // "2027-01-02T08:20:49Z" -> "02.01.2027"
        val yyyy = isoUtc.substring(0, 4)
        val mm = isoUtc.substring(5, 7)
        val dd = isoUtc.substring(8, 10)
        return if (yyyy.all { it.isDigit() } && mm.all { it.isDigit() } && dd.all { it.isDigit() }) {
            "$dd.$mm.$yyyy"
        } else {
            null
        }
    }
}
