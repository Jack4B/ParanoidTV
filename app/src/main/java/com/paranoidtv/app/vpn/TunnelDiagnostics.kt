package com.paranoidtv.app.vpn

import android.content.Context
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.storage.ParanoidSettingsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.Inet6Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/**
 * Wbudowany test poprawności działania VPN / Chaining / Maskowania / IPv6 / Push.
 * Działa lokalnie na żądanie użytkownika — zero telemetrii i zero zapisów na dysk.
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
            val detail = buildString {
                append("IP wyjściowe: $maskedIp")
                if (!exitLoc.isNullOrBlank()) append(" ($exitLoc)")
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
            items += CheckItem(
                title = "Wyjście VPN / IP",
                detail = "Brak odpowiedzi HTTPS przez tunel — sprawdź profil lub serwer VPS.",
                status = CheckStatus.FAIL,
            )
        }

        // 2. Opóźnienie TCP RTT przez aktywny tunel
        val pingMs = if (isRunning) measureTcpPingMs() else null
        items += when {
            !isRunning -> CheckItem("Opóźnienie (Ping)", "Wymaga aktywnego tunelu", CheckStatus.WARN)
            pingMs == null -> CheckItem("Opóźnienie (Ping)", "Przekroczono limit czasu (brak przejścia TCP)", CheckStatus.FAIL)
            pingMs < 80 -> CheckItem("Opóźnienie (Ping)", "$pingMs ms — bardzo dobre", CheckStatus.PASS)
            pingMs < 160 -> CheckItem("Opóźnienie (Ping)", "$pingMs ms — dobre", CheckStatus.PASS)
            else -> CheckItem("Opóźnienie (Ping)", "$pingMs ms — podwyższone", CheckStatus.WARN)
        }

        // 3. Maskowanie Anti-DPI / SNI
        val mode = settings.maskingMode
        val sni = settings.vpsConfig?.sni?.takeIf { it.isNotBlank() }
        items += when (mode) {
            MaskingMode.CHAINING -> CheckItem(
                title = "Maskowanie Anti-DPI",
                detail = "Chaining (VPS → Proton)${sni?.let { " • SNI: $it" } ?: ""}",
                status = if (settings.vpsConfig != null && settings.activeProfile != null) CheckStatus.PASS else CheckStatus.FAIL,
            )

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

        // 4. Test wycieku IPv6
        val ipv6Reachable = probeIpv6Reachable()
        items += when {
            settings.blockIpv6 && !ipv6Reachable -> CheckItem(
                title = "Ochrona przed wyciekiem IPv6",
                detail = "Ruch IPv6 zablokowany (zero wycieku)",
                status = CheckStatus.PASS,
            )

            settings.blockIpv6 && ipv6Reachable -> CheckItem(
                title = "Ochrona przed wyciekiem IPv6",
                detail = "Wykryto przejście IPv6 mimo włączonej blokady!",
                status = CheckStatus.FAIL,
            )

            else -> CheckItem(
                title = "Ochrona przed wyciekiem IPv6",
                detail = "Blokada IPv6 wyłączona w ustawieniach",
                status = CheckStatus.WARN,
            )
        }

        // 5. DNS DoH + Kill Switch
        items += CheckItem(
            title = "DNS DoH + Kill Switch",
            detail = "${settings.dohProvider.displayName} (${settings.dohProvider.host}) • Kill Switch: ${if (settings.killSwitchEnabled) "Wł." else "Wył."}",
            status = if (settings.killSwitchEnabled) CheckStatus.PASS else CheckStatus.WARN,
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

    private fun fetchCloudflareTrace(): Map<String, String>? = runCatching {
        val conn = (URL("https://1.1.1.1/cdn-cgi/trace").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4_500
            readTimeout = 4_500
            setRequestProperty("User-Agent", "ParanoidVPN-Diag/1")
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

    private fun measureTcpPingMs(): Int? {
        val targets = listOf("1.1.1.1" to 443, "9.9.9.9" to 443)
        for ((host, port) in targets) {
            val ms = runCatching {
                val start = System.nanoTime()
                Socket().use { it.connect(InetSocketAddress(host, port), 3_000) }
                ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
            }.getOrNull()
            if (ms != null) return ms
        }
        return null
    }

    private fun probeIpv6Reachable(): Boolean = runCatching {
        val addr = Inet6Address.getByName("2606:4700:4700::1111")
        Socket().use { it.connect(InetSocketAddress(addr, 443), 1_200) }
        true
    }.getOrDefault(false)

    private fun maskIpForPrivacy(ip: String): String {
        val parts = ip.split('.')
        return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}.*" else ip.take(18)
    }
}
