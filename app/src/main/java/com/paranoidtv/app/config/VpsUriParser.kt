package com.paranoidtv.app.config

import com.paranoidtv.app.model.VpsConfig
import com.paranoidtv.app.model.VpsProtocol
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

/**
 * Parser linków własnego VPS (Faza 2 / Faza 3 Chaining):
 * - `vless://uuid@host:port?security=reality&sni=...&pbk=...&sid=...&fp=chrome#Label`
 * - `hy2://password@host:port?sni=...&obfs=salamander&obfs-password=...#Label`
 * - `hysteria2://...`
 * - `ss://base64(method:password)@host:port#Label`
 */
object VpsUriParser {

    fun looksLikeVpsUri(text: String): Boolean {
        val t = text.trim().lowercase()
        return t.startsWith("vless://") ||
            t.startsWith("hy2://") ||
            t.startsWith("hysteria2://") ||
            t.startsWith("ss://")
    }

    fun parse(raw: String): Result<VpsConfig> {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("vless://", ignoreCase = true) -> parseVless(trimmed)
            trimmed.startsWith("hy2://", ignoreCase = true) ||
                trimmed.startsWith("hysteria2://", ignoreCase = true) -> parseHysteria2(trimmed)
            trimmed.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(trimmed)
            else -> Result.failure(
                IllegalArgumentException("Obsługiwane formaty VPS: vless://, hy2://, hysteria2://, ss://"),
            )
        }
    }

    private fun parseVless(raw: String): Result<VpsConfig> {
        val rawWithoutFragment = raw.substringBefore('#')
        val rawFragment = if (raw.contains('#')) raw.substringAfter('#') else ""
        val uri = runCatching { URI(rawWithoutFragment) }.getOrElse {
            return Result.failure(IllegalArgumentException("Nieprawidłowy URI VLESS: ${it.message}"))
        }
        val uuid = uri.userInfo?.trim().orEmpty()
        val host = uri.host?.trim()?.removeSurrounding("[", "]").orEmpty()
        val port = uri.port.takeIf { it in 1..65535 } ?: 443
        if (uuid.isEmpty() || host.isEmpty()) {
            return Result.failure(IllegalArgumentException("Brak UUID lub adresu hosta w URI VLESS."))
        }
        val params = parseQuery(uri.rawQuery)
        val security = params["security"].orEmpty().trim().lowercase()
        if (security == "none") {
            return Result.failure(IllegalArgumentException("Nieszyfrowany VLESS (security=none) jest odrzucany."))
        }
        val transportType = params["type"].orEmpty().trim().lowercase()
        if (transportType.isNotEmpty() && transportType !in setOf("tcp", "raw")) {
            return Result.failure(
                IllegalArgumentException("Nieobsługiwany transport VLESS (type=$transportType) — dozwolone: tcp, raw."),
            )
        }
        val sni = params["sni"].orEmpty().ifBlank { host }
        val pbk = params["pbk"].orEmpty().trim()
        if (security == "reality" && pbk.isEmpty()) {
            return Result.failure(IllegalArgumentException("Tryb VLESS Reality wymaga parametru pbk (klucz publiczny)."))
        }
        val sid = params["sid"].orEmpty()
        val fp = params["fp"].orEmpty().ifBlank { "chrome" }
        val flow = params["flow"].orEmpty().let {
            if (it == "xtls-rprx-vision-udp443") "xtls-rprx-vision" else it
        }
        val label = decodeFragment(rawFragment).ifBlank { "VPS Reality ($host)" }

        return Result.success(
            VpsConfig(
                protocol = VpsProtocol.VLESS_REALITY,
                label = label,
                host = host,
                port = port,
                credential = uuid,
                sni = sni,
                publicKey = pbk,
                shortId = sid,
                fingerprint = fp,
                flow = flow,
                rawUri = raw,
            ),
        )
    }

    private fun parseHysteria2(raw: String): Result<VpsConfig> {
        val normalized = if (raw.startsWith("hy2://", ignoreCase = true)) {
            "hysteria2://" + raw.substring(6)
        } else {
            raw
        }
        val normalizedWithoutFragment = normalized.substringBefore('#')
        val rawFragment = if (normalized.contains('#')) normalized.substringAfter('#') else ""
        val uri = runCatching { URI(normalizedWithoutFragment) }.getOrElse {
            return Result.failure(IllegalArgumentException("Nieprawidłowy URI Hysteria2: ${it.message}"))
        }
        val password = decodeComponent(uri.rawUserInfo.orEmpty())
        val host = uri.host?.trim()?.removeSurrounding("[", "]").orEmpty()
        val port = uri.port.takeIf { it in 1..65535 } ?: 443
        if (password.isEmpty() || host.isEmpty()) {
            return Result.failure(IllegalArgumentException("Brak hasła lub adresu hosta w URI Hysteria2."))
        }
        val params = parseQuery(uri.rawQuery)
        val sni = params["sni"].orEmpty().ifBlank { host }
        val obfs = params["obfs"].orEmpty()
        val obfsPassword = params["obfs-password"].orEmpty()
        val insecure = params["insecure"] == "1" || params["insecure"].equals("true", ignoreCase = true)
        val label = decodeFragment(rawFragment).ifBlank { "VPS Hysteria2 ($host)" }

        return Result.success(
            VpsConfig(
                protocol = VpsProtocol.HYSTERIA2,
                label = label,
                host = host,
                port = port,
                credential = password,
                sni = sni,
                obfsType = obfs,
                obfsPassword = obfsPassword,
                insecure = insecure,
                rawUri = raw,
            ),
        )
    }

    private fun parseShadowsocks(raw: String): Result<VpsConfig> {
        val withoutScheme = raw.substring(5)
        val fragment = withoutScheme.substringAfter('#', "")
        val body = withoutScheme.substringBefore('#').substringBefore('?')
        val at = body.lastIndexOf('@')
        if (at <= 0 || at == body.lastIndex) {
            return Result.failure(IllegalArgumentException("Nieprawidłowy format URI Shadowsocks (oczekiwano ss://userinfo@host:port)."))
        }
        val userPart = body.substring(0, at)
        val hostPort = body.substring(at + 1)
        val (host, port) = WireGuardParser.parseEndpoint(hostPort)
            ?: return Result.failure(IllegalArgumentException("Nieprawidłowy adres host:port w URI Shadowsocks."))

        val unescapedUser = decodeComponent(userPart)
        val decodedUser = if (unescapedUser.contains(':')) {
            unescapedUser
        } else {
            runCatching {
                val padded = unescapedUser.replace('-', '+').replace('_', '/').let { s ->
                    val rem = s.length % 4
                    if (rem == 0) s else s + "=".repeat(4 - rem)
                }
                String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
            }.getOrElse { unescapedUser }
        }

        val colon = decodedUser.indexOf(':')
        if (colon <= 0 || colon == decodedUser.lastIndex) {
            return Result.failure(IllegalArgumentException("Nieprawidłowa para metoda:hasło w URI Shadowsocks."))
        }
        val method = decodedUser.substring(0, colon)
        val password = decodedUser.substring(colon + 1)
        val label = decodeFragment(fragment).ifBlank { "VPS Shadowsocks ($host)" }

        return Result.success(
            VpsConfig(
                protocol = VpsProtocol.SHADOWSOCKS,
                label = label,
                host = host,
                port = port,
                credential = password,
                ssMethod = method,
                rawUri = raw,
            ),
        )
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val key = decodeComponent(pair.substring(0, eq))
            val value = decodeComponent(pair.substring(eq + 1))
            result[key] = value
        }
        return result
    }

    private fun decodeFragment(raw: String?): String =
        if (raw.isNullOrBlank()) "" else decodeComponent(raw).trim()

    private fun decodeComponent(value: String): String =
        runCatching { URLDecoder.decode(value.replace("+", "%2B"), "UTF-8") }.getOrDefault(value)
}
