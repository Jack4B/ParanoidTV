# ParanoidTV

Lekki, prywatny klient VPN / Proxy zaprojektowany w 100% pod pilota (D-Pad) dla **Android TV** (urządzenie docelowe: **Leelbox L1**, Android TV 12, 4 GB RAM).

Zbudowany jako radykalnie odchudzony fork `VPN4TV/vpn4tv-native` z naciskiem na **privacy-first**:
- **Zero telemetrii**, zero crash uploaderów, zero Google Play Core, zero integracji z Telegramem i subskrypcjami.
- **Zero logów na dysku** — logi sesji działają wyłącznie w kołowym buforze RAM (max 300 linii) z automatyczną redakcją kluczy.
- **Szyfrowany magazyn** — profile WireGuard i ustawienia są szyfrowane przez `EncryptedSharedPreferences` + Android Keystore (`allowBackup="false"`).
- **Twardy Kill Switch** — blokujący interfejs TUN bez `allowBypass()` przy zerwaniu/błędzie tunelu + skrót do systemowego Always-on VPN.
- **Szyfrowany DNS (DoH) + DNS Leak Protection** — przechwytywanie zapytań DNS (port 53 → DoH w tunelu) oraz bootstrap po surowym IP (Quad9 `9.9.9.9`, Mullvad `194.242.2.2`, Cloudflare `1.1.1.1`).
- **Blokada IPv6** — zapobiega wyciekom IPv6 dla profili IPv4.
- **Tryby maskowania (Anti-DPI):**
  - **Off** (czysty, natywny WireGuard, MTU 1280) — MVP
  - **AmneziaWG** (losowe pakiety junk przez `wireproxy-awg`) — MVP
  - **Hysteria2** (QUIC/HTTP3 na własnym VPS) — Faza 2
  - **VLESS + Reality** (HTTPS/uTLS na własnym VPS) — Faza 2
  - **Shadowsocks** (własny VPS) — Opcja
  - **Chaining** (własny VPS → Proton WireGuard przez `detour`) — Faza 3
- **Import profili `.conf`:** lokalny serwer HTTP z kodem QR (auto-wyłączenie po 60 s) lub wybór pliku z pamięci / USB.
- **Split Tunneling:** wykluczanie wybranych aplikacji (np. Netflix, YouTube).

## Budowanie APK

### 1. Szybki build deweloperski / testowy (UI + testy jednostkowe)

```bash
./gradlew testDebugUnitTest assembleDebug
```

Jeśli w katalogu `app/libs/` nie ma jeszcze pliku `libbox.aar`, Gradle automatycznie kompiluje projekt z bezpiecznym modułem `:libbox-stub` (można uruchomić i przetestować cały UI na Android TV / emulatorze oraz wszystkie testy jednostkowe).

### 2. Pełny build produkcyjny z natywnym rdzeniem `libbox.aar`

Do realnego zestawiania tunelu VPN (sing-box + AmneziaWG `wireproxy-awg`) zbuduj `libbox.aar` z forka `VPN4TV/sing-box-xhttp` (gałąź `bridge-udp`), używając skryptu `scripts/build_libbox.sh`:

```bash
bash scripts/build_libbox.sh
# Skopiuj wynikowy libbox.aar do app/libs/libbox.aar, a następnie:
./gradlew assembleRelease
```

Po wykryciu `app/libs/libbox.aar` Gradle automatycznie przełącza flagę `BuildConfig.HAS_LIBBOX_NATIVE = true` i dołącza natywne biblioteki `arm64-v8a` oraz `armeabi-v7a`.

## Licencja

GPLv3 — zobacz [LICENSE](LICENSE).
