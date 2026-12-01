package com.paranoidtv.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class MaskingMode(
    val id: String,
    val title: String,
    val shortLabel: String,
    val description: String,
    val phaseBadge: String,
    val requiresVps: Boolean,
) {
    OFF(
        id = "off",
        title = "Off (czysty WireGuard)",
        shortLabel = "WireGuard",
        description = "Czysty, natywny WireGuard (MTU 1280–1380). Najlżejszy dla Leelbox L1.",
        phaseBadge = "MVP",
        requiresVps = false,
    ),
    AMNEZIA_WG(
        id = "amnezia_wg",
        title = "AmneziaWG",
        shortLabel = "AmneziaWG",
        description = "Losowe pakiety junk przed sesją WireGuard — skuteczne maskowanie Anti-DPI.",
        phaseBadge = "MVP",
        requiresVps = false,
    ),
    HYSTERIA2(
        id = "hysteria2",
        title = "Hysteria2",
        shortLabel = "Hysteria2",
        description = "Udaje ruch QUIC / HTTP3 przez własny VPS. Niski ping do streamingu.",
        phaseBadge = "Faza 2",
        requiresVps = true,
    ),
    VLESS_REALITY(
        id = "vless_reality",
        title = "VLESS + Reality",
        shortLabel = "VLESS Reality",
        description = "Udaje standardowy ruch HTTPS (np. microsoft.com) z uTLS. Najtrudniejszy do wykrycia.",
        phaseBadge = "Faza 2",
        requiresVps = true,
    ),
    SHADOWSOCKS(
        id = "shadowsocks",
        title = "Shadowsocks",
        shortLabel = "Shadowsocks",
        description = "Lekkie szyfrowane proxy AEAD przez własny serwer VPS.",
        phaseBadge = "Opcja",
        requiresVps = true,
    ),
    CHAINING(
        id = "chaining",
        title = "Chaining (VPS → Proton)",
        shortLabel = "Chaining",
        description = "Własny VPS (Reality lub Hysteria2) jako pierwszy skok → wyjście przez WireGuard Proton.",
        phaseBadge = "Faza 3",
        requiresVps = true,
    );

    companion object {
        fun fromId(id: String?): MaskingMode =
            entries.firstOrNull { it.id == id } ?: OFF
    }
}
