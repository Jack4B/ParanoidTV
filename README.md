# ParanoidTV & ParanoidVPN (Mobile)

[![Android CI](https://github.com/Jack4B/ParanoidTV/actions/workflows/ci.yml/badge.svg)](https://github.com/Jack4B/ParanoidTV/actions/workflows/ci.yml)
![Android TV](https://img.shields.io/badge/Android%20TV-12%2B%20(D--Pad)-4CC6D8?style=flat)
![Android Mobile](https://img.shields.io/badge/Android%20Mobile-15%20AMOLED%20(Realme%20GT%207T)-34D399?style=flat)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat)
![Privacy](https://img.shields.io/badge/Privacy-Zero%20Telemetry%20%7C%20RAM%20Logs-4ADE80?style=flat)
![License](https://img.shields.io/badge/License-GPLv3-blue?style=flat)

Lekki, prywatny klient VPN / Proxy w dwóch dedykowanych wariantach na wspólnym rdzeniu `libbox` (`sing-box` + `wireproxy-awg`):
- **ParanoidTV (`tv`)** — zaprojektowany w 100% pod pilota (D-Pad) dla **Android TV** (docelowo **Leelbox L1**, Android TV 12, 4 GB RAM).
- **ParanoidVPN (`mobile`)** — nowoczesny, techniczny interfejs OLED dla smartfonów **Android 15** (docelowo **Realme GT 7T**, edge-to-edge AMOLED 120Hz, Hero Connection Reactor, wykres przepustowości na żywo, Quick Settings Tile, import ze schowka / `.conf` / QR LAN).

Zbudowany jako radykalnie odchudzony fork `VPN4TV/vpn4tv-native` (usunięto Telegram, subskrypcje, Play Core, crash uploadery, Room, CMake i telemetrię) z naciskiem na **privacy-first** oraz zaawansowane maskowanie ruchu **Anti-DPI**.

---

## Wersja mobilna — ParanoidVPN (Realme GT 7T / Android 15 AMOLED)

> Kliknij dowolną makietę, aby otworzyć pełny widok wektorowy `420×900`.

| Dashboard (Hero & Telemetria) | Profile & Szybki Import | Ustawienia & Anti-DPI | Konsola RAM |
| :---: | :---: | :---: | :---: |
| [![Mobile Dashboard — Hero Orb, Sparkline i Hero Stats](docs/mockups/mobile-dashboard.svg)](docs/mockups/mobile-dashboard.svg) | [![Mobile Profile — Plik, Schowek, Wklej, QR LAN](docs/mockups/mobile-profiles.svg)](docs/mockups/mobile-profiles.svg) | [![Mobile Ustawienia — Anti-DPI 2x3, DoH SNI, MTU](docs/mockups/mobile-settings.svg)](docs/mockups/mobile-settings.svg) | [![Mobile Konsola RAM — zero zapisu na dysk](docs/mockups/mobile-logs.svg)](docs/mockups/mobile-logs.svg) |
| **Hero Connection Reactor**, stoper sesji, dwukanałowy wykres prędkości na żywo i kafelki `PING / ANTI-DPI / DOH / IP`. | **1-tap import ze schowka**, wybór pliku `.conf`, ręczne wklejenie URI VPS i **QR LAN (60 s)**. | **Siatka 2×3 trybów Anti-DPI**, twardy **Kill Switch**, **Blokada IPv6**, **DoH + TLS SNI**, **MTU** i **Split Tunneling** z wyszukiwarką. | **Tylko RAM (300 linii)**, filtry poziomów, kopiowanie redagowanych logów i zero plików na dysku. |

Dodatkowo w wersji mobilnej:
- **Quick Settings Tile** — kafel w górnej belce szybkich ustawień Androida 15 / Realme UI 6 do włączania/wyłączania VPN jednym tapnięciem.
- **Wyszukiwarka Split Tunneling** — szybkie wykluczanie aplikacji bankowych, mObywatel lub streamingowych.

---

## Wersja Android TV — ParanoidTV (Leelbox L1 — 100% D-Pad)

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
| **Off** | Natywny endpoint WireGuard (`sing-box`, priorytet MTU: ręczne → `.conf` → `1280`) | Profil `.conf` (np. Proton VPN) | Maksymalna szybkość w sieciach bez DPI |
| **AmneziaWG** | `wireproxy-awg` (losowe pakiety junk + parametry `Jc/Jmin/Jmax/S1/S2/H1-H4`) | Profil `.conf` (Proton / AmneziaWG) | Skuteczne maskowanie nagłówków WireGuard przed DPI |
| **Hysteria2** | Natywny `sing-box` (QUIC / HTTP3) | URI `hy2://` własnego VPS | Wysoka przepustowość przy silnym dławieniu UDP |
| **VLESS + Reality** | Natywny `sing-box` (TLS 1.3 + uTLS) | URI `vless://` własnego VPS | Ruch nieodróżnialny od zwykłego HTTPS |
| **Shadowsocks** | Natywny `sing-box` (`ss://`) | URI `ss://` własnego VPS | Lekkie proxy awaryjne |
| **Chaining** | Własny VPS (Reality / Hysteria2) → Proton WireGuard (klient `detour` lub Server-Side `vps_nodes`) | Profil `.conf` + VPS lub pakiet `vps_nodes` | Podwójna izolacja: maskowanie na VPS + wyjście przez Proton |

---

## Prywatność i bezpieczeństwo sieciowe

- **Zero telemetrii** — brak crash uploaderów, brak Google Play Core, brak zdalnych API i subskrypcji.
- **Zero logów na dysku** — logi sesji działają wyłącznie w kołowym buforze w pamięci RAM (maks. 300 linii) z automatyczną redakcją kluczy prywatnych, UUID, linków VPS oraz pełnych linków `paranoid://` / `paranoids://` (wraz z kodem po `#`).
- **Szyfrowany magazyn** — profile WireGuard, konfiguracje VPS i ustawienia są szyfrowane przez `EncryptedSharedPreferences` + **Android Keystore** (`android:allowBackup="false"`). Przy błędzie Keystore aplikacja ponawia próbę i **nigdy nie kasuje automatycznie danych ani klucza** — ewentualny reset wymaga świadomego potwierdzenia użytkownika.
- **Kill Switch** — utrzymuje blokujący interfejs TUN bez `allowBypass()` przy błędzie tunelu lub starcie bez sieci. **Ważne:** pełną ochronę w przypadku ubicia procesu aplikacji przez system daje wyłącznie włączenie systemowego **Always-on VPN z blokadą połączeń bez VPN** w ustawieniach Androida (skrót w Ustawieniach aplikacji).
- **Bezpieczny import (QR LAN i Auto-Config v2):**
  - Import z linków `paranoid://` / `paranoids://` oraz plików `ACTION_VIEW` wymaga potwierdzenia z podglądem hosta/nazwy pliku (domyślny fokus na **Anuluj**) i odrzuca pakiety nieszyfrowane oraz przestarzałe v1.
  - Pakiety Auto-Config **v2** (`scripts/build_autoconfig_bundle.py`) używają losowych kodów Crockford Base32 (min. 12 znaków z `secrets`), osobnego wyprowadzenia nazwy slotu i klucza AES-256-GCM przez PBKDF2-HMAC-SHA256 (**600 000 iteracji** przypisanych na stałe do wersji `v=2`).
  - **Uwaga o `AUTOCONFIG_BASE_URL`:** wartość opcjonalnej zmiennej budowania `AUTOCONFIG_BASE_URL` jest kompilowana do `BuildConfig` publicznego pliku APK, więc **nie jest tajna** (nie traktuj jej jako sekretu — bezpieczeństwo pakietów zapewnia szyfrowanie v2 i losowy kod dostępu).
  - Status dostępu (`/status/<16 hex>.json`) jest wyłącznie informacyjny (niepodpisany, nigdy nie blokuje połączenia) i automatycznie odpytywany tylko przy aktywnym tunelu (`STARTED`).
  - Lokalny serwer importu **QR LAN (60 s)** używa losowego tokena URL (10 znaków), limitu równoczesnych połączeń i zamyka się automatycznie po 10 błędnych próbach.
- **Szyfrowany DNS (DoH + TLS SNI) + DNS Leak Protection** — przechwytywanie zapytań DNS (port `53` → DoH w tunelu) po surowym IP z jawnym SNI (zero pętli DNS i zero UDP 53):
  - **Cloudflare** (`1.1.1.1` / `cloudflare-dns.com`)
  - **Quad9** (`9.9.9.9` / `dns.quad9.net`)
  - **Mullvad** (`194.242.2.2` / `dns.mullvad.net`)
- **Blokada IPv6** — zapobiega wyciekom IPv6 przy profilach IPv4.
- **Split Tunneling** — wykluczanie wybranych aplikacji z tunelu VPN.

---

## Architektura

```mermaid
flowchart LR
    TV["Android TV (D-Pad)\nflavor: tv"] --> CORE_UI["Wspólna warstwa\nSecureStorage + ConfigImporter"]
    PHONE["Smartfon Android 15\nflavor: mobile + QS Tile"] --> CORE_UI
    CORE_UI --> BUILDER["ParanoidConfigBuilder\nsing-box JSON + Anti-DPI + DoH SNI"]
    BUILDER --> VPN["ParanoidVpnService\nKill Switch TUN + Split Tunneling + Live Stats"]
    VPN --> CORE["libbox.aar (arm64-v8a / armeabi-v7a)\nsing-box + wireproxy-awg"]
    CORE --> NET["Zaszyfrowany tunel VPN\nWireGuard / AmneziaWG / Reality / Hysteria2"]
```

---

## Pobieranie gotowych APK (GitHub Releases)

Gotowe, podpisane, produkcyjne (release) pliki APK są publikowane w [GitHub Releases](https://github.com/Jack4B/ParanoidTV/releases) (warianty `debug` nie są publikowane w wydaniach):
- **`ParanoidVPN-vX.Y.Z-mobile.apk`** — wersja na telefon (**Android Mobile**, `com.paranoidtv.mobile`).
- **`ParanoidTV-vX.Y.Z-tv.apk`** — wersja na **Android TV** (**Leelbox L1**, `com.paranoidtv.app`).

```bash
# Instalacja przez ADB na telefonie lub TV
adb install -r ParanoidVPN-vX.Y.Z-mobile.apk
adb install -r ParanoidTV-vX.Y.Z-tv.apk
```

---

## Budowanie ze źródeł

### 1. Szybki build deweloperski / testowy (UI + testy jednostkowe dla obu flavorów)

```bash
./gradlew testTvDebugUnitTest testMobileDebugUnitTest assembleTvDebug assembleMobileDebug
```

Jeśli w katalogu `app/libs/` nie ma jeszcze pliku `libbox.aar`, Gradle automatycznie kompiluje projekt z lekkim modułem `:libbox-stub` (`BuildConfig.HAS_LIBBOX_NATIVE = false`).

### 2. Pełny build produkcyjny z natywnym rdzeniem `libbox.aar`

Źródłowy commit `sing-box-xhttp` jest przypięty na stałe w pliku [`scripts/sing-box-xhttp.sha`](scripts/sing-box-xhttp.sha) (weryfikowanym zarówno przez `scripts/build_libbox.sh`, jak i CI).

```bash
bash scripts/build_libbox.sh
./gradlew assembleTvRelease assembleMobileRelease
```

---

## Licencja

GPLv3 — zobacz [LICENSE](LICENSE).
