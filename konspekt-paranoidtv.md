# Konspekt Projektu: ParanoidTV

**Prywatny, lekki klient VPN / Proxy dla Android TV**  
**Docelowe urządzenie:** Leelbox L1 (Android TV 12, 4 GB RAM, Realtek RTD1325)

## 1. Cel

Lekka, maksymalnie bezpieczna aplikacja na Android TV, obsługiwana w 100% pilotem (D-Pad), która:

- Przechwytuje ruch przez `VpnService`
- Wymusza szyfrowany DNS (DoH/DoT) bez wycieków
- Importuje profile WireGuard (Proton VPN `.conf`)
- Oferuje zaawansowane maskowanie ruchu (Anti-DPI)
- Ma twardy Kill Switch
- Jest lekka i szybka na Leelbox L1

## 2. Architektura

**Baza:** odchudzony fork [VPN4TV/vpn4tv-native](https://github.com/VPN4TV/vpn4tv-native)

| Warstwa | Technologia | Uwagi |
|---------|-------------|-------|
| UI | Jetpack Compose for TV (`androidx.tv:tv-material`) | D-Pad focus, duże elementy |
| Logika | Kotlin | Czysta, modularna |
| Silnik | `libbox` (sing-box + `wireproxy-awg`) | WireGuard, DoH, routing, maskowanie |
| Przechowywanie | `EncryptedSharedPreferences` + Keystore | Profile i klucze |
| Przechwytywanie | `VpnService` | Always-on + Kill Switch |

## 3. Kluczowe funkcje

- Always-on VPN + Kill Switch (blokada ruchu poza tun0)
- Zero logów na dysku (tylko RAM)
- Blokada IPv6 (chyba że profil wspiera)
- DNS Leak Protection (wszystkie zapytania port 53 → DoH; domyślnie Quad9 lub Mullvad; bootstrap po IP)
- Parser `.conf` WireGuard → JSON sing-box
- Import przez QR (lokalny serwer HTTP na 60 s) oraz z USB / pliku
- Maskowanie Anti-DPI: `Off`, `AmneziaWG`, `Hysteria2`, `VLESS + Reality`, `Shadowsocks`, `Chaining` (własny VPS → Proton)
- Split Tunneling (domyślnie wszystko przez VPN, wykluczenie wybranych aplikacji)
