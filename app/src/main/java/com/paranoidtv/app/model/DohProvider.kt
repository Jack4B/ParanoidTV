package com.paranoidtv.app.model

import kotlinx.serialization.Serializable

/**
 * Szyfrowane serwery DoH z bezpośrednim bootstrapem po IP (certyfikaty z IP SAN),
 * eliminujące wycieki zapytań DNS (UDP 53) oraz pętle rozwiązywania nazw.
 */
@Serializable
enum class DohProvider(
    val id: String,
    val displayName: String,
    val host: String,
    val path: String,
    val bootstrapIp: String,
    val tlsServerName: String,
    val description: String,
) {
    CLOUDFLARE(
        id = "cloudflare",
        displayName = "Cloudflare",
        host = "1.1.1.1",
        path = "/dns-query",
        bootstrapIp = "1.1.1.1",
        tlsServerName = "cloudflare-dns.com",
        description = "Bez filtrowania domen (zalecany pod M3U/IPTV) • najniższy ping",
    ),
    MULLVAD(
        id = "mullvad",
        displayName = "Mullvad",
        host = "194.242.2.2",
        path = "/dns-query",
        bootstrapIp = "194.242.2.2",
        tlsServerName = "dns.mullvad.net",
        description = "Szwecja • zero logów • bez filtrowania M3U/IPTV",
    ),
    QUAD9(
        id = "quad9",
        displayName = "Quad9",
        host = "9.9.9.9",
        path = "/dns-query",
        bootstrapIp = "9.9.9.9",
        tlsServerName = "dns.quad9.net",
        description = "Szwajcaria • filtruje malware (może blokować część list M3U)",
    );

    val dohUrl: String get() = "https://$host$path"

    companion object {
        fun fromId(id: String?): DohProvider =
            entries.firstOrNull { it.id == id } ?: CLOUDFLARE
    }
}
