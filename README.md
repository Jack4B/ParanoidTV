# ParanoidTV

[![Android CI](https://github.com/Jack4B/ParanoidTV/actions/workflows/ci.yml/badge.svg)](https://github.com/Jack4B/ParanoidTV/actions/workflows/ci.yml)
![Android TV](https://img.shields.io/badge/Android%20TV-12%2B%20(D--Pad)-4CC6D8?style=flat)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose%20TV-7F52FF?style=flat)
![Privacy](https://img.shields.io/badge/Privacy-Zero%20Telemetry%20%7C%20RAM%20Logs-4ADE80?style=flat)
![License](https://img.shields.io/badge/License-GPLv3-blue?style=flat)

**ParanoidTV** to lekki, prywatny klient VPN / Proxy zaprojektowany w 100% pod pilota (D-Pad) dla **Android TV** (urządzenie docelowe: **Leelbox L1**, Android TV 12, 4 GB RAM).

Zbudowany jako radykalnie odchudzony fork `VPN4TV/vpn4tv-native` (usunięto Telegram, subskrypcje, Play Core, crash uploadery, Room, CMake i telemetrię) z naciskiem na **privacy-first** oraz zaawansowane maskowanie ruchu **Anti-DPI**.

---

## Makiety ekranów (Android TV — 100% D-Pad)

> Kliknij dowolną makietę, aby otworzyć pełny widok wektorowy `1280×720`.

| Ekran główny (Dashboard) | Profile i import `.conf` |
| :---: | :---: |
| [![Dashboard — POŁĄCZ i metryki połączenia](docs/mockups/dashboard.svg)](docs/mockups/dashboard.svg) | [![Profile — wybór profili i import QR / plik](docs/mockups/profiles.svg)](docs/mockups/profiles.svg) |
| **Przycisk POŁĄCZ/ROZŁĄCZ**, 4 kafelki metryk (`ADRES IP`, `KRAJ`, `DOH`, `PING`) i dolny pasek nawigacji. | **Szyfrowana lista profili** (Android Keystore) oraz szybkie dodawanie `.conf` przez **QR (60 s)** lub **plik/USB**. |

| Ustawienia i tryby Anti-DPI | Import przez QR (lokalny serwer LAN 60 s) |
| :---: | :---: |
| [![Ustawienia — Kill Switch, Anti-DPI, DoH, Split Tunneling](docs/mockups/settings.svg)](docs/mockups/settings.svg) | [![Import przez QR — lokalny serwer HTTP w sieci Wi-Fi](docs/mockups/qr-import.svg)](docs/mockups/qr-import.svg) |
| **Kill Switch**, wybór trybu maskowania **Anti-DPI**, serwer **DoH**, **Split Tunneling** oraz **Blokada IPv6 / MTU 1280**. | **Zero chmury** — tymczasowy serwer HTTP na losowym porcie w domowym Wi-Fi wyłączany automatycznie po 60 sekundach. |

---

## Tryby maskowania (Anti-DPI)

| Tryb | Silnik / protokół | Wymagania | Zastosowanie |
| :--- | :--- | :--- | :--- |
| **Off** | Czysty WireGuard (`sing-box`, MTU `1280`) | Profil `.conf` (np. Proton VPN) | Maksymalna szybkość w sieciach bez DPI |
| **AmneziaWG** | `wireproxy-awg` (losowe pakiety junk + parametry `Jc/Jmin/Jmax/S1/S2/H1-H4`) | Profil `.conf` (Proton / AmneziaWG) | Skuteczne maskowanie nagłówków WireGuard przed DPI |
| **Hysteria2** | Natywny `sing-box` (QUIC / HTTP3) | URI `hy2://` własnego VPS | Wysoka przepustowość przy silnym dławieniu UDP |
| **VLESS + Reality** | Natywny `sing-box` (TLS 1.3 + uTLS) | URI `vless://` własnego VPS | Ruch nieodróżnialny od zwykłego HTTPS |
| **Shadowsocks** | Natywny `sing-box` (`ss://`) | URI `ss://` własnego VPS | Lekkie proxy awaryjne |
| **Chaining** | Własny VPS (Reality / Hysteria2) → Proton WireGuard (`detour`) | Profil `.conf` + URI własnego VPS | Podwójna izolacja: maskowanie na VPS + wyjście przez Proton |

---

## Prywatność i bezpieczeństwo sieciowe

- **Zero telemetrii** — brak crash uploaderów, brak Google Play Core, brak zdalnych API i subskrypcji.
- **Zero logów na dysku** — logi sesji działają wyłącznie w kołowym buforze w pamięci RAM (maks. 300 linii) z automatyczną redakcją kluczy prywatnych i tokenów.
- **Szyfrowany magazyn** — profile WireGuard, konfiguracje VPS i ustawienia są szyfrowane przez `EncryptedSharedPreferences` + **Android Keystore** (`android:allowBackup="false"`).
- **Twardy Kill Switch** — w razie błędu lub zerwania tunelu utrzymuje blokujący interfejs TUN bez `allowBypass()`, całkowicie odcinając ruch poza VPN (+ skrót do systemowego *Always-on VPN*).
- **Szyfrowany DNS (DoH) + DNS Leak Protection** — przechwytywanie zapytań DNS (port `53` → DoH w tunelu) oraz bootstrap po surowym IP bez pętli DNS:
  - **Quad9** (`9.9.9.9`)
  - **Mullvad** (`194.242.2.2`)
  - **Cloudflare** (`1.1.1.1`)
- **Blokada IPv6** — zapobiega wyciekom IPv6 przy profilach IPv4.
- **Split Tunneling** — wykluczanie wybranych aplikacji Android TV z tunelu VPN (np. lokalne aplikacje lub wybrane serwisy streamingowe).

---

## Architektura

```mermaid
flowchart LR
    REMOTE["Pilot Android TV (D-Pad)"] --> UI["Jetpack Compose for TV\nDashboard • Profile • Ustawienia • Logi RAM"]
    UI --> STORE["SecureStorage\nEncryptedSharedPreferences + Keystore"]
    UI --> IMPORT["Import .conf\nQR LAN HTTP (60 s) / Plik USB"]
    IMPORT --> STORE
    STORE --> BUILDER["ParanoidConfigBuilder\nJSON sing-box + Anti-DPI + DoH"]
    BUILDER --> VPN["ParanoidVpnService\nTwardy Kill Switch TUN + Split Tunneling"]
    VPN --> CORE["libbox.aar (arm64-v8a / armeabi-v7a)\nsing-box + wireproxy-awg"]
    CORE --> NET["Zaszyfrowany tunel VPN\nWireGuard / AmneziaWG / Reality / Hysteria2"]
```

---

## Pobieranie gotowego APK (GitHub Actions) i instalacja na Leelbox L1

Każdy push na `main` uruchamia workflow [`.github/workflows/ci.yml`](.github/workflows/ci.yml), który:
1. Uruchamia testy jednostkowe (`WireGuardParserTest`, `VpsUriParserTest`, `ParanoidConfigBuilderTest`, `MemoryLogStoreAndPrivacyTest`).
2. Buduje natywny `libbox.aar` (`arm64-v8a` + `armeabi-v7a`, z tagami `with_wireguard` i `wireproxy-awg`).
3. Publikuje gotowe artefakty APK w zakładce **Actions**:
   - `paranoidtv-native-debug-apk` — gotowy do natychmiastowej instalacji (`adb install`) pełny APK z natywnym rdzeniem VPN.
   - `paranoidtv-native-release-unsigned-apk` — zoptymalizowany przez R8 build release (do podpisania własnym kluczem).
   - `libbox-aar` — skompilowana biblioteka natywna do lokalnych buildów.

### Szybka instalacja przez ADB (Leelbox L1)

```bash
# 1. Pobierz najnowszy natywny APK z GitHub Actions
gh run download -R Jack4B/ParanoidTV -n paranoidtv-native-debug-apk

# 2. Zainstaluj na Android TV (Leelbox L1)
adb connect <IP_TWOJEGO_TV>:5555
adb install -r ParanoidTV-*-debug.apk
```

---

## Budowanie ze źródeł

### 1. Szybki build deweloperski / testowy (UI + testy jednostkowe)

```bash
./gradlew testDebugUnitTest assembleDebug
```

Jeśli w katalogu `app/libs/` nie ma jeszcze pliku `libbox.aar`, Gradle automatycznie kompiluje projekt z lekkim modułem `:libbox-stub` (`BuildConfig.HAS_LIBBOX_NATIVE = false`), co pozwala szybko testować cały UI na Android TV / emulatorze oraz wszystkie testy jednostkowe bez instalacji Go i NDK.

### 2. Pełny build produkcyjny z natywnym rdzeniem `libbox.aar`

Do realnego zestawiania tunelu VPN (sing-box + AmneziaWG `wireproxy-awg`) zbuduj `libbox.aar` z forka `VPN4TV/sing-box-xhttp` (gałąź `bridge-udp`), używając skryptu [`scripts/build_libbox.sh`](scripts/build_libbox.sh):

```bash
bash scripts/build_libbox.sh
# Skopiuj wynikowy libbox.aar do app/libs/libbox.aar, a następnie:
./gradlew assembleRelease
```

Po wykryciu `app/libs/libbox.aar` Gradle automatycznie przełącza flagę `BuildConfig.HAS_LIBBOX_NATIVE = true` i dołącza natywne biblioteki `arm64-v8a` oraz `armeabi-v7a`.

---

## Licencja

GPLv3 — zobacz [LICENSE](LICENSE).
