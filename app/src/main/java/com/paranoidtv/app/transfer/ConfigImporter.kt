package com.paranoidtv.app.transfer

import com.paranoidtv.app.config.VpsUriParser
import com.paranoidtv.app.config.WireGuardParser
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.model.VpsProtocol
import com.paranoidtv.app.privacy.MemoryLogStore
import com.paranoidtv.app.storage.SecureStorage

/**
 * Wspólny punkt importu konfiguracji (z serwera QR LAN, z pliku/USB przez SAF, ze schowka lub z intencji VIEW).
 * Obsługuje:
 * - Linki Auto-Konfiguracji (`paranoid://IP:8443/start.pconf#KOD` lub `http://.../start.pconf#KOD`),
 * - Gotowe pakiety JSON Auto-Config (szyfrowane lub jawne),
 * - Pliki `.conf` (Proton VPN / WireGuard / AmneziaWG),
 * - Linki VPS (`vless://`, `hy2://`, `ss://`).
 */
object ConfigImporter {
    fun importRaw(
        rawText: String,
        suggestedFilename: String? = null,
        passphrase: String? = null,
    ): Result<String> {
        val text = rawText.trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("Pusta zawartość konfiguracji."))
        }

        if (AutoConfigBundle.looksLikeAutoConfigLink(text)) {
            return AutoConfigBundle.fetchAndImport(text, passphrase = passphrase)
        }

        if (AutoConfigBundle.looksLikeBundleJson(text)) {
            return AutoConfigBundle.importBundlePayload(text, passphrase = passphrase)
        }

        if (WireGuardParser.looksLikeWireGuardConf(text)) {
            return WireGuardParser.parse(text, suggestedName = suggestedFilename).map { parsed ->
                val saved = SecureStorage.addProfile(parsed, select = true)
                MemoryLogStore.info("Zaimportowano profil WireGuard: ${saved.displayNameWithFlag} (${saved.name})")
                "Dodano profil: ${saved.displayNameWithFlag}"
            }
        }

        if (VpsUriParser.looksLikeVpsUri(text)) {
            return VpsUriParser.parse(text).map { vps ->
                SecureStorage.setVpsConfig(vps)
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
                "Nierozpoznany format. Wklej link paranoid://..., plik WireGuard (.conf) lub link VPS (vless://, hy2://, ss://).",
            ),
        )
    }
}
