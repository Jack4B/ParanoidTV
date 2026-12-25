package com.paranoidtv.app.vpn

import android.content.Context
import com.paranoidtv.app.model.CountryCatalog
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.storage.ParanoidSettingsState
import com.paranoidtv.app.transfer.AccessStatusChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.paranoidtv.app.privacy.HttpPrivacy
import java.net.InetAddress

/**
 * Wbudowany test poprawności działania VPN / Chaining / Maskowania / IPv6 / DNS / Push.
 * Działa wyłącznie na żądanie użytkownika — zero telemetrii i zero zapisów na dysk.
 */
object TunnelDiagnostics {

    enum class CheckStatus { PASS, WARN, FAIL }

    data class CheckItem(
        val title: String,
        val detail: String,
        val status: CheckStatus,
    )

    data class Report(
        val items: List<CheckItem>,
        val exitIp: String?,
        val exitCountryCode: String?,
        val pingMs: Int?,
    ) {
        val allPassed: Boolean get() = items.all { it.status == CheckStatus.PASS }
        val hasFailures: Boolean get() = items.any { it.status == CheckStatus.FAIL }
    }

    internal fun formatChainingAntiDpiDetail(settings: ParanoidSettingsState): String {
        val active = settings.activeProfile
        val isSrvChain = active?.isServerChained == true
        val providerName = active?.displayProvider ?: "VPN"
        val label = if (isSrvChain) {
            "Server Chaining (VPS → $providerName)"
        } else {
            "Chaining (VPS → $providerName)"
        }
        val sni = settings.vpsConfig?.sni?.takeIf { it.isNotBlank() }
        return "$label${sni?.let { " • SNI: $it" } ?: ""}"
    }

    suspend fun run(
        context: Context,
        settings: ParanoidSettingsState,
        tunnel: TunnelState,
    ): Report = withContext(Dispatchers.IO) {
        val items = mutableListOf<CheckItem>()
        val isRunning = tunnel.status == TunnelStatus.STARTED

        // 1. Stan tunelu i publiczne IP wyjściowe (Cloudflare trace HTTPS — brak cookies/reklam)
        val trace = fetchCloudflareTrace()
        val exitIp = trace?.get("ip")
        val exitLoc = trace?.get("loc")
        val traceTls = trace?.get("tls")
        val vpsHost = settings.vpsConfig?.host?.trim()

        if (!isRunning) {
            items += CheckItem(
                title = "Tunel VPN",
                detail = "Rozłączony — uruchom tunel, aby sprawdzić IP wyjściowe i maskowanie.",
                status = CheckStatus.FAIL,
            )
        } else if (exitIp != null) {
            val maskedIp = maskIpForPrivacy(exitIp)
            val isChaining = settings.maskingMode == MaskingMode.CHAINING
            val escapedVps = !vpsHost.isNullOrBlank() && exitIp != vpsHost
            val flag = exitLoc?.takeIf { it.length == 2 }?.let { CountryCatalog.isoToFlagEmoji(it) } ?: ""
            val detail = buildString {
                append("IP: $maskedIp")
                if (!exitLoc.isNullOrBlank()) append(" $flag $exitLoc")
                if (isChaining && escapedVps) append(" • inne niż VPS ✓")
                if (!traceTls.isNullOrBlank()) append(" • $traceTls")
            }
            val status = if (isChaining && !vpsHost.isNullOrBlank() && exitIp == vpsHost) {
                CheckStatus.WARN
            } else {
                CheckStatus.PASS
            }
            items += CheckItem("Wyjście VPN / IP", detail, status)
        } else {
            val access = AccessStatusChecker.checkBlocking(settings.accessStatusUrl, timeoutMs = 2_000)
            val detail = if (access != null && access.isBlockedOrExpired) {
                access.displayReason
            } else {
                "Brak odpowiedzi HTTPS przez tunel — sprawdź profil lub serwer VPS."
            }
            items += CheckItem(
                title = "Wyjście VPN / IP",
                detail = detail,
                status = CheckStatus.FAIL,
            )
        }

        // 2. Prawdziwe opóźnienie 1× RTT przez cały tunel (HTTP/1.1 keep-alive — bez narzutu TLS)
        val pingMs = if (isRunning) measureEndToEndTlsRttMs() else null
        if (pingMs != null && isRunning) {
            TunnelStateHolder.update { it.copy(pingMs = pingMs) }
        }
        items += when {
            !isRunning -> CheckItem("Opóźnienie (Ping)", "Wymaga aktywnego tunelu", CheckStatus.WARN)
            pingMs == null -> CheckItem("Opóźnienie (Ping)", "Przekroczono limit czasu (brak przejścia przez tunel)", CheckStatus.FAIL)
            pingMs < 65 -> CheckItem("Opóźnienie (Ping)", "$pingMs ms — bardzo dobre (1× RTT)", CheckStatus.PASS)
            pingMs < 130 -> CheckItem("Opóźnienie (Ping)", "$pingMs ms — dobre (1× RTT)", CheckStatus.PASS)
            else -> CheckItem("Opóźnienie (Ping)", "$pingMs ms — podwyższone (zmień kraj serwera)", CheckStatus.WARN)
        }

        // 3. Maskowanie Anti-DPI / SNI
        val mode = settings.maskingMode
        val sni = settings.vpsConfig?.sni?.takeIf { it.isNotBlank() }
        items += when (mode) {
            MaskingMode.CHAINING -> {
                val isSrvChain = settings.activeProfile?.isServerChained == true
                val ok = if (isSrvChain) {
                    settings.activeProfile != null
                } else {
                    settings.vpsConfig != null && settings.activeProfile != null
                }
                CheckItem(
                    title = "Maskowanie Anti-DPI",
                    detail = formatChainingAntiDpiDetail(settings),
                    status = if (ok) CheckStatus.PASS else CheckStatus.FAIL,
                )
            }

            MaskingMode.VLESS_REALITY -> CheckItem(
                title = "Maskowanie Anti-DPI",
                detail = "VLESS + Reality${sni?.let { " • SNI: $it" } ?: ""}",
                status = if (settings.vpsConfig != null) CheckStatus.PASS else CheckStatus.FAIL,
            )

            MaskingMode.AMNEZIA_WG -> CheckItem(
                title = "Maskowanie Anti-DPI",
                detail = "AmneziaWG (pakiety junk UDP)",
                status = CheckStatus.PASS,
            )

            MaskingMode.HYSTERIA2, MaskingMode.SHADOWSOCKS -> CheckItem(
                title = "Maskowanie Anti-DPI",
                detail = mode.title,
                status = if (settings.vpsConfig != null) CheckStatus.PASS else CheckStatus.FAIL,
            )

            MaskingMode.OFF -> CheckItem(
                title = "Maskowanie Anti-DPI",
                detail = "Wyłączone (czysty WireGuard — widoczny port UDP dla ISP)",
                status = CheckStatus.WARN,
            )
        }

        // 4. Prawdziwy test wycieku IPv6 (pełne zapytanie HTTPS IPv6 — nie samo Socket.connect() do lokalnego TUN!)
        val ipv6Leaking = probeRealIpv6HttpLeak()
        items += when {
            settings.blockIpv6 && !ipv6Leaking -> CheckItem(
                title = "Ochrona przed wyciekiem IPv6",
                detail = "Ruch IPv6 odrzucony (zero wycieku poza tunel)",
                status = CheckStatus.PASS,
            )

            settings.blockIpv6 && ipv6Leaking -> CheckItem(
                title = "Ochrona przed wyciekiem IPv6",
                detail = "Wykryto realną odpowiedź HTTPS po IPv6 mimo blokady!",
                status = CheckStatus.FAIL,
            )

            else -> CheckItem(
                title = "Ochrona przed wyciekiem IPv6",
                detail = "Blokada IPv6 wyłączona w ustawieniach",
                status = CheckStatus.WARN,
            )
        }

        // 5. DNS DoH + Kill Switch (z realnym testem rezolucji DNS przez tunel)
        val dnsOk = !isRunning || probeDnsResolution()
        items += CheckItem(
            title = "DNS DoH + Kill Switch",
            detail = "${settings.dohProvider.displayName} (${settings.dohProvider.host})${if (isRunning && dnsOk) " ✓" else ""} • Kill Switch: ${if (settings.killSwitchEnabled) "Wł." else "Wył."}",
            status = when {
                isRunning && !dnsOk -> CheckStatus.FAIL
                settings.killSwitchEnabled -> CheckStatus.PASS
                else -> CheckStatus.WARN
            },
        )

        // 6. Praca w tle i powiadomienia Push (Xiaomi / Android Doze)
        val batteryOk = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
        val isXiaomi = BatteryOptimizationHelper.isXiaomiOrHyperOs()
        items += if (batteryOk) {
            CheckItem(
                title = "Powiadomienia Push / Tło",
                detail = "Bateria bez ograniczeń • TCP Keep-Alive 30s aktywne",
                status = CheckStatus.PASS,
            )
        } else {
            CheckItem(
                title = "Powiadomienia Push / Tło",
                detail = if (isXiaomi) {
                    "Xiaomi HyperOS ogranicza aplikację w tle — kliknij Napraw w Opcjach!"
                } else {
                    "Optymalizacja baterii włączona — może opóźniać wiadomości przy wygaszonym ekranie."
                },
                status = CheckStatus.WARN,
            )
        }

        Report(
            items = items,
            exitIp = exitIp,
            exitCountryCode = exitLoc,
            pingMs = pingMs,
        )
    }

    internal fun fetchCloudflareTrace(traceUrl: String = "https://1.1.1.1/cdn-cgi/trace"): Map<String, String>? = runCatching {
        val conn = HttpPrivacy.openNeutralHttpConnection(traceUrl).apply {
            requestMethod = "GET"
            connectTimeout = 4_500
            readTimeout = 4_500
            useCaches = false
            setRequestProperty("Cache-Control", "no-store")
            setRequestProperty("Connection", "close")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                reader.readLines()
                    .mapNotNull { line ->
                        val idx = line.indexOf('=')
                        if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
                    }
                    .toMap()
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    /**
     * Mierzy dokładny, pojedynczy czas odpowiedzi sieciowej (1× RTT) przez cały tunel VPN
     * bez narzutu lokalnego TUN SYN-ACK (7 ms) i bez narzutu kryptografii TLS handshake (~2× RTT + CPU).
     * Otwiera lekki socket HTTP/1.1 keep-alive do `1.1.1.1:80`, wykonuje rozgrzewkę TCP (`HEAD /cdn-cgi/trace`),
     * a następnie mierzy dokładnie 1 pełny obieg pakietu `HEAD /cdn-cgi/trace` -> `HTTP/1.1` na już otwartym łączu.
     */
    fun measureEndToEndTlsRttMs(): Int? {
        val targets = listOf("1.1.1.1" to 80, "1.0.0.1" to 80)
        val reqBytes = "HEAD /cdn-cgi/trace HTTP/1.1\r\nHost: 1.1.1.1\r\nConnection: keep-alive\r\n\r\n"
            .toByteArray(Charsets.US_ASCII)

        for ((host, port) in targets) {
            val ms = runCatching {
                java.net.Socket().use { sock ->
                    sock.tcpNoDelay = true
                    sock.soTimeout = 3_500
                    sock.connect(java.net.InetSocketAddress(host, port), 3_500)
                    val out = sock.getOutputStream()
                    val inp = sock.getInputStream().bufferedReader(Charsets.US_ASCII)

                    // 1. Rozgrzewka połączenia przez pełną ścieżkę VPN (otwiera strumień aż do Cloudflare)
                    out.write(reqBytes)
                    out.flush()
                    if (!drainHttpHeaders(inp)) return@runCatching null

                    // 2. Pomiar czystego, pojedynczego 1× RTT bez narzutu TLS/TCP handshake
                    val startNs = System.nanoTime()
                    out.write(reqBytes)
                    out.flush()
                    if (!drainHttpHeaders(inp)) return@runCatching null
                    ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                }
            }.getOrNull()
            if (ms != null) return ms
        }
        return null
    }

    private fun drainHttpHeaders(reader: java.io.BufferedReader): Boolean {
        val statusLine = reader.readLine() ?: return false
        if (!statusLine.startsWith("HTTP/")) return false
        while (true) {
            val line = reader.readLine() ?: return false
            if (line.isEmpty()) return true
        }
    }

    /**
     * Zwraca true WYŁĄCZNIE wtedy, gdy serwer IPv6 realnie odpowie (HTTP 200) po pełnym TLS handshake.
     * Dzięki temu lokalny stos TUN `mixed` z regułą `ip_version: 6 -> reject` nie wywołuje fałszywych alarmów.
     */
    internal fun probeRealIpv6HttpLeak(probeUrl: String = "https://[2606:4700:4700::1111]/cdn-cgi/trace"): Boolean = runCatching {
        val conn = HttpPrivacy.openNeutralHttpConnection(probeUrl).apply {
            requestMethod = "GET"
            connectTimeout = 1_800
            readTimeout = 1_800
            useCaches = false
            setRequestProperty("Connection", "close")
        }
        try {
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(false)

    private fun probeDnsResolution(): Boolean = runCatching {
        InetAddress.getByName("one.one.one.one").hostAddress?.isNotBlank() == true
    }.getOrDefault(false)

    private fun maskIpForPrivacy(ip: String): String {
        val parts = ip.split('.')
        return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}.*" else ip.take(18)
    }
}
