package com.paranoidtv.app.config

import com.paranoidtv.app.model.AmneziaParams
import com.paranoidtv.app.model.WireGuardProfile
import java.util.Base64
import java.util.UUID

/**
 * Czysty parser plików konfiguracyjnych WireGuard / Proton VPN / AmneziaWG (`.conf`).
 * Bez zależności od Android framework — w pełni testowalny jednostkowo na JVM.
 */
object WireGuardParser {

    private val COUNTRY_NAMES = mapOf(
        "PL" to "Polska",
        "CH" to "Szwajcaria",
        "DE" to "Niemcy",
        "NL" to "Holandia",
        "SE" to "Szwecja",
        "IS" to "Islandia",
        "NO" to "Norwegia",
        "DK" to "Dania",
        "FI" to "Finlandia",
        "AT" to "Austria",
        "CZ" to "Czechy",
        "FR" to "Francja",
        "UK" to "Wielka Brytania",
        "GB" to "Wielka Brytania",
        "ES" to "Hiszpania",
        "IT" to "Włochy",
        "US" to "USA",
        "CA" to "Kanada",
        "JP" to "Japonia",
        "SG" to "Singapur",
        "RO" to "Rumunia",
        "LU" to "Luksemburg",
        "BE" to "Belgia",
        "IE" to "Irlandia",
    )

    fun looksLikeWireGuardConf(text: String): Boolean {
        return text.contains("[Interface]", ignoreCase = true) &&
            text.contains("PrivateKey", ignoreCase = true) &&
            text.contains("[Peer]", ignoreCase = true)
    }

    fun parse(rawConf: String, suggestedName: String? = null): Result<WireGuardProfile> {
        val cleaned = rawConf.trim().removePrefix("\uFEFF")
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Plik konfiguracji jest pusty."))
        }

        var currentSection = ""
        val interfaceFields = linkedMapOf<String, String>()
        val peerFields = linkedMapOf<String, String>()
        val comments = mutableListOf<String>()

        for (rawLine in cleaned.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#") || line.startsWith(";")) {
                comments.add(line.trimStart('#', ';').trim())
                continue
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                currentSection = line.substring(1, line.length - 1).trim().lowercase()
                continue
            }
            val eqIndex = line.indexOf('=')
            if (eqIndex <= 0) continue

            val key = line.substring(0, eqIndex).trim().lowercase()
            // Preserve '=' in Base64 keys; strip only trailing whitespace + inline '#' comments after space.
            val rawValue = line.substring(eqIndex + 1).trim()
            val value = rawValue.substringBefore(" #").substringBefore("\t#").trim()

            when (currentSection) {
                "interface" -> interfaceFields[key] = value
                "peer" -> if (!peerFields.containsKey(key)) peerFields[key] = value
            }
        }

        val privateKey = interfaceFields["privatekey"]?.trim().orEmpty()
        if (!isValidWgKey(privateKey)) {
            return Result.failure(IllegalArgumentException("Nieprawidłowy lub brakujący klucz PrivateKey w sekcji [Interface]."))
        }

        val publicKey = peerFields["publickey"]?.trim().orEmpty()
        if (!isValidWgKey(publicKey)) {
            return Result.failure(IllegalArgumentException("Nieprawidłowy lub brakujący klucz PublicKey w sekcji [Peer]."))
        }

        val presharedKey = peerFields["presharedkey"]?.trim()?.takeIf { it.isNotEmpty() }
        if (presharedKey != null && !isValidWgKey(presharedKey)) {
            return Result.failure(IllegalArgumentException("Nieprawidłowy format PresharedKey w sekcji [Peer]."))
        }

        val addresses = interfaceFields["address"]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        if (addresses.isEmpty()) {
            return Result.failure(IllegalArgumentException("Brak pola Address w sekcji [Interface]."))
        }

        val endpointRaw = peerFields["endpoint"]?.trim().orEmpty()
        val (endpointHost, endpointPort) = parseEndpoint(endpointRaw)
            ?: return Result.failure(IllegalArgumentException("Nieprawidłowy lub brakujący Endpoint w sekcji [Peer]."))

        val dns = interfaceFields["dns"]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val mtu = interfaceFields["mtu"]?.toIntOrNull()?.coerceIn(1200, 1500)

        val allowedIps = peerFields["allowedips"]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf("0.0.0.0/0", "::/0")

        val keepalive = peerFields["persistentkeepalive"]?.toIntOrNull()?.coerceIn(5, 120)

        val amneziaParams = extractAmneziaParams(interfaceFields)

        val isProton = comments.any { it.contains("proton", ignoreCase = true) } ||
            suggestedName?.contains("proton", ignoreCase = true) == true ||
            addresses.any { it.startsWith("10.2.0.") }

        val provider = when {
            isProton -> "Proton VPN"
            amneziaParams != null -> "AmneziaWG"
            else -> "WireGuard"
        }

        val derivedName = deriveProfileName(suggestedName, comments, endpointHost, isProton)
        val country = inferCountry(derivedName, comments)

        return Result.success(
            WireGuardProfile(
                id = UUID.randomUUID().toString(),
                name = derivedName,
                provider = provider,
                country = country,
                privateKey = privateKey,
                addresses = addresses,
                dns = dns,
                mtu = mtu,
                publicKey = publicKey,
                presharedKey = presharedKey,
                endpointHost = endpointHost,
                endpointPort = endpointPort,
                allowedIps = allowedIps,
                persistentKeepalive = keepalive ?: 25,
                amneziaParams = amneziaParams,
                rawConf = cleaned,
            ),
        )
    }

    private fun extractAmneziaParams(fields: Map<String, String>): AmneziaParams? {
        val jc = fields["jc"]?.toIntOrNull()
        val jmin = fields["jmin"]?.toIntOrNull()
        val jmax = fields["jmax"]?.toIntOrNull()
        val s1 = fields["s1"]?.toIntOrNull()
        val s2 = fields["s2"]?.toIntOrNull()
        val s3 = fields["s3"]?.toIntOrNull()
        val s4 = fields["s4"]?.toIntOrNull()
        val h1 = fields["h1"]?.toLongOrNull()
        val h2 = fields["h2"]?.toLongOrNull()
        val h3 = fields["h3"]?.toLongOrNull()
        val h4 = fields["h4"]?.toLongOrNull()

        val hasAny = listOf(jc, jmin, jmax, s1, s2, s3, s4, h1, h2, h3, h4).any { it != null }
        if (!hasAny) return null

        return AmneziaParams(
            jc = jc ?: AmneziaParams.DEFAULT_JC,
            jmin = jmin ?: AmneziaParams.DEFAULT_JMIN,
            jmax = jmax ?: AmneziaParams.DEFAULT_JMAX,
            s1 = s1,
            s2 = s2,
            s3 = s3,
            s4 = s4,
            h1 = h1,
            h2 = h2,
            h3 = h3,
            h4 = h4,
        )
    }

    internal fun isValidWgKey(key: String): Boolean {
        if (key.length != 44 || !key.endsWith("=")) return false
        return try {
            Base64.getDecoder().decode(key).size == 32
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    internal fun parseEndpoint(endpoint: String): Pair<String, Int>? {
        if (endpoint.isBlank()) return null
        return if (endpoint.startsWith("[")) {
            val close = endpoint.indexOf(']')
            if (close <= 1 || close + 2 >= endpoint.length || endpoint[close + 1] != ':') return null
            val host = endpoint.substring(1, close).trim()
            val port = endpoint.substring(close + 2).trim().toIntOrNull() ?: return null
            if (host.isEmpty() || port !in 1..65535) null else host to port
        } else {
            val colon = endpoint.lastIndexOf(':')
            if (colon <= 0 || colon == endpoint.lastIndex) return null
            val host = endpoint.substring(0, colon).trim()
            val port = endpoint.substring(colon + 1).trim().toIntOrNull() ?: return null
            if (host.isEmpty() || port !in 1..65535) null else host to port
        }
    }

    private fun deriveProfileName(
        suggestedName: String?,
        comments: List<String>,
        endpointHost: String,
        isProton: Boolean,
    ): String {
        val cleanFile = suggestedName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.removeSuffix(".conf")
            ?.removeSuffix(".wg")
            ?.removeSuffix(".txt")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        if (cleanFile != null) return cleanFile.take(48)

        // Proton .conf comments often contain "# Key for ..." or server labels like "# PL-FREE#1"
        val candidateComment = comments.firstOrNull { c ->
            c.isNotBlank() &&
                !c.startsWith("Key for", ignoreCase = true) &&
                !c.startsWith("Bouncing", ignoreCase = true) &&
                !c.startsWith("NetShield", ignoreCase = true) &&
                !c.startsWith("Moderate NAT", ignoreCase = true) &&
                !c.startsWith("NAT-PMP", ignoreCase = true) &&
                !c.startsWith("VPN Accelerator", ignoreCase = true)
        }
        if (candidateComment != null) return candidateComment.take(48)

        return if (isProton) "Proton ($endpointHost)" else endpointHost
    }

    internal fun inferCountry(name: String, comments: List<String>): String {
        val haystack = (listOf(name) + comments).joinToString(" ")
        // Match ISO-2 codes like "PL-FREE#1", "wg-DE-539", "polska-PL-267", "Proton CH #1"
        val codeMatch = Regex("""(?i)(?<![A-Za-z])([A-Z]{2})(?![A-Za-z])""").findAll(haystack)
        for (m in codeMatch) {
            val code = m.groupValues[1].uppercase()
            COUNTRY_NAMES[code]?.let { return it }
        }
        // Full country name fallback
        COUNTRY_NAMES.values.distinct().forEach { polishName ->
            if (haystack.contains(polishName, ignoreCase = true)) return polishName
        }
        return "Własny serwer"
    }
}
