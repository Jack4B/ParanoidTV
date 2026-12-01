package com.paranoidtv.app.transfer

import com.paranoidtv.app.config.VpsUriParser
import com.paranoidtv.app.config.WireGuardParser
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.model.VpsProtocol
import com.paranoidtv.app.privacy.MemoryLogStore
import com.paranoidtv.app.storage.SecureStorage

/**
 * Wspólny punkt importu konfiguracji (z serwera QR LAN, z pliku/USB przez SAF lub z intencji VIEW).
 * Obsługuje pliki `.conf` (Proton VPN / WireGuard / AmneziaWG) oraz linki VPS (`vless://`, `hy2://`, `ss://`).
 */
object ConfigImporter {
    fun importRaw(rawText: String, suggestedFilename: String? = null): Result<String> {
        val text = rawText.trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("Pusta zawartość konfiguracji."))
        }

        if (WireGuardParser.looksLikeWireGuardConf(text)) {
            return WireGuardParser.parse(text, suggestedName = suggestedFilename).map { parsed ->
                val saved = SecureStorage.addProfile(parsed, select = true)
                MemoryLogStore.info("Zaimportowano profil WireGuard: ${saved.name} (${saved.country})")
                "Dodano profil: ${saved.name}"
            }
        }

        if (VpsUriParser.looksLikeVpsUri(text)) {
            return VpsUriParser.parse(text).map { vps ->
                SecureStorage.setVpsConfig(vps)
                // If user has no WireGuard profile yet, switch mode to match the imported VPS protocol
                if (SecureStorage.current.activeProfile == null) {
                    val autoMode = when (vps.protocol) {
                        VpsProtocol.VLESS_REALITY -> MaskingMode.VLESS_REALITY
                        VpsProtocol.HYSTERIA2 -> MaskingMode.HYSTERIA2
                        VpsProtocol.SHADOWSOCKS -> MaskingMode.SHADOWSOCKS
                    }
                    SecureStorage.setMaskingMode(autoMode)
                }
                MemoryLogStore.info("Zapisano konfigurację własnego VPS: ${vps.protocol.label} (${vps.host})")
                "Zapisano VPS: ${vps.label}"
            }
        }

        return Result.failure(
            IllegalArgumentException(
                "Nierozpoznany format. Wyślij plik WireGuard (.conf) lub link VPS (vless://, hy2://, ss://).",
            ),
        )
    }
}
