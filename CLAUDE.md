# CLAUDE.md — ParanoidTV

## Projekt

- **Nazwa:** ParanoidTV
- **Cel:** Lekki, prywatny klient VPN/Proxy na Android TV (docelowo Leelbox L1: Android TV 12, 4 GB RAM, Realtek RTD1325).
- **Stack:** Kotlin + Jetpack Compose for TV (`androidx.tv:tv-material`) + `libbox` (sing-box + `wireproxy-awg`) + `VpnService` + `EncryptedSharedPreferences` (Android Keystore).
- **Baza:** Odchudzony fork `VPN4TV/vpn4tv-native` (branch `paranoidtv_initial_setup`).

## Zasady nadrzędne

1. **Lekkość:** Priorytet pod Leelbox L1 (4 GB RAM, Android TV 12) — zero zbędnych usług w tle, brak Room/WorkManager/Glance/Play Core.
2. **Privacy-first:** Zero telemetrii, zero crash uploaderów, zero zdalnych API, zero logów na dysku (logi wyłącznie w buforze kołowym w RAM), `allowBackup="false"`, profile i klucze szyfrowane przez `EncryptedSharedPreferences` + Keystore.
3. **100% pilot (D-Pad):** Duże, czytelne elementy, wyraźny focus border + subtelne skalowanie, logiczna nawigacja bez ślepych zaułków.
4. **Bezpieczeństwo sieciowe:** Twardy Kill Switch, szyfrowany DNS (DoH z bootstrapem po IP, bez pętli), DNS Leak Protection (hijack port 53 → DoH), blokada IPv6 przy profilach IPv4, Split Tunneling.
5. **Małe kroki:** Aktualizować ten plik po każdym ukończonym etapie.

## Plan odchudzenia forka `VPN4TV/vpn4tv-native`

### Do USUNIĘCIA
- **Telegram i subskrypcje:** `TelegramLink`, `AddProfileScreen`, `HwidService`, `SubscriptionUpdater`, `UpdateProfileWork`, `QuickOffers`, `VpnEndedOffer`, `ConnectFeedback`, `UsageMilestones`, `androidx.work:work-runtime-ktx`.
- **Play Core i zbędne komponenty mobilne/launcherowe:** `PlayUpdateChecker`, `ReviewPrompt`, `app-update-ktx`, `review`, `VpnWidget` (`glance-appwidget`), `VpnTileService`, `QuickControls`, `QuickToggle`, `QuickConnectChannel`, `QuickConnectReceiver`, `ChannelArtProvider` (`tvprovider`), `AppShortcuts`, `Adaptive` (`material3-adaptive-*`), `ProxyService`, `RestoreAgent`, `RestoredData`, `:baselineprofile`, `third_party/libxposed-api`, `app/geo.jks`, `app/release.keystore`, `app/src/main/play/`.
- **Telemetria i logi na dysku:** `CrashUpload` (`bell.a4e.ar`), `JavaCrashReport`, `SupportReport`, `SupportNotes`, `SessionJournal`, `ExitReasons`, `NativeTombstone`, `CrashDumpFile`, `StartupWatchdog`, `NetworkReport`, `NetworkWatch`, `go_crash.log`, `cache_file` na dysku.
- **Niepotrzebne protokoły i reguły RU:** `RussiaDirect*`, `RuleSetFiles`, `assets/rule-set/*.srs`, `trusttunnel/*` + `trusttunnel-client.aar`, `olcrtc/*`, `outline/*` + `OutlineKeyCheck`, `xray/*` (VLESS+Reality i Hysteria2 działają natywnie w sing-box!), `SavedConfigUpgrade`, `ConfigUpgrade`, `CoreStorage`, `HTTPClient`, `DnsProber`, `sigsys_handler.c`/CMake (workaround Android < 12), AIDL (`IService*`), Room DB (`ProfileDatabase`, `KeyValueDatabase` → zastąpione przez `EncryptedSharedPreferences`).

### Do ZACHOWANIA i ROZBUDOWY
- **Silnik VPN:** `VpnService` + `PlatformInterfaceWrapper` + `DefaultNetworkMonitor` + `DefaultNetworkListener` + `LocalResolver` + `OutsideVpnGuard` + `BridgeAuth` + `BridgeDns` + `WgBridge` (`wireproxy-awg` w `libbox.aar`) + `CommandClient` + `ReloadGate`.
- **Konfiguracja i maskowanie (Anti-DPI):**
  - `Off` (czysty WireGuard — natywny outbound sing-box, MTU 1280) — MVP
  - `AmneziaWG` (junk packets + `WgBridge`) — MVP
  - `Hysteria2` (natywny sing-box QUIC/HTTP3 na własnym VPS) — Faza 2
  - `VLESS + Reality` (natywny sing-box HTTPS/uTLS na własnym VPS) — Faza 2
  - `Shadowsocks` (natywny sing-box) — Opcjonalne
  - `Chaining` (własny VPS Reality/Hysteria2 → Proton WireGuard przez `detour`) — Faza 3
- **Import profili:** Parser `.conf` WireGuard (Proton / AmneziaWG) + lokalny serwer HTTP z kodem QR (60 s auto-stop, z uploadem pliku i wklejeniem `.conf`) + import z pliku/USB (SAF + `ACTION_VIEW`).
- **UI Compose for TV:** 4 ekrany zgodne z makietami (`Dashboard`, `Profile`, `Ustawienia`, `Logi` + pod-ekrany `Import QR` i `Split Tunneling`).

## Status etapów

- [x] **Etap 0:** Analiza konspektu, makiet i forka `vpn4tv-native`; utworzenie planu odchudzenia.
- [x] **Etap 1:** Odchudzenie forka, konfiguracja Gradle (`com.paranoidtv.app`, `:libbox-stub` fallback, `security-crypto`, `allowBackup="false"`, nowe zasoby Android TV).
- [x] **Etap 2:** Parser `.conf` WireGuard, parser URI VPS, szyfrowany magazyn profili/ustawień (`EncryptedSharedPreferences` + Keystore), generator JSON sing-box z trybami Anti-DPI (Off / AmneziaWG / Hysteria2 / VLESS+Reality / Shadowsocks / Chaining), DoH z bootstrapem po IP, blokada IPv6 oraz bufor logów wyłącznie w RAM.
- [x] **Etap 3:** `ParanoidVpnService` (twardy Kill Switch z blokującym TUN, Split Tunneling, `BridgeAuth`, `WgBridge`, `DefaultNetworkMonitor`, `LocalResolver`, `LibboxCommandClient`, `BootReceiver`) oraz lokalny serwer importu QR LAN (60 s).
- [x] **Etap 4:** Nowy UI Jetpack Compose for TV zgodny z makietami (Dashboard z przyciskiem POŁĄCZ/ROZŁĄCZ i 4 kafelkami metryk, Profile z listą i importem QR/plik, Ustawienia z lewym sidebar i wyborem trybu maskowania Anti-DPI, Split Tunneling, Import QR 60 s, Logi RAM).
- [x] **Etap 5:** Testy jednostkowe (14/14 zaliczonych: `WireGuardParserTest`, `VpsUriParserTest`, `ParanoidConfigBuilderTest`, `MemoryLogStoreAndPrivacyTest`) + weryfikacja kompilacji lokalnej (`assembleDebug`) oraz pełnego CI na GitHub Actions (`Jack4B/ParanoidTV`, run `#46707899353` — 100% zielony!).
- [x] **Etap 6:** Repozytorium GitHub `https://github.com/Jack4B/ParanoidTV` + automatyczny pipeline `.github/workflows/ci.yml` budujący natywny `libbox.aar` (`arm64-v8a` + `armeabi-v7a`, z `with_wireguard` i `wireproxy-awg`), pełny natywny `debug` APK (67,93 MB) i `release` APK (46,39 MB) oraz cache'ujący `libbox.aar`.
- [x] **Etap 7:** Wektorowe makiety UI `1280×720` (`docs/mockups/{dashboard,profiles,settings,qr-import}.svg`) osadzone w rozbudowanym `README.md` (z odznakami CI, galerią 4 ekranów, tabelą trybów Anti-DPI, diagramem architektury Mermaid oraz instrukcją pobrania APK / instalacji na Leelbox L1).
- [x] **Etap 8:** Audyt kodu przed testami na Android TV i wydanie **`v0.1.0`** na GitHub Releases — migracja natywnego WireGuard na schemat `endpoints[]` (`sing-box` 1.13/1.14), jawny TLS SNI dla DoH (Quad9/Mullvad/Cloudflare), kolejność startu `CommandServer` przed `WgBridge`, naprawa wyścigu w `DefaultNetworkMonitor`, przekierowanie logów `wireproxy-awg` do RAM (`MemoryLogStore`), odporne odtwarzanie `AndroidKeyStore`, jawne reguły R8 dla modeli oraz automatyczny release pipeline dla tagów `v*`.
- [x] **Etap 9:** Drugi wariant aplikacji na telefon (**`mobile` / ParanoidVPN**, docelowo **Realme GT 7T** — Android 15 AMOLED) oparty o Product Flavors (`tv` + `mobile`) na wspólnym rdzeniu VPN: rozbudowane live statsy (`uplinkSpeedBps`, `downlinkSpeedBps`, wykres sparkline, stoper sesji, `measurePing`), nowoczesny techniczny UI AMOLED z Hero Connection Reactor, 2×2 Hero Stats, Quick Settings Tile (`ParanoidTileService`), 1-tap importem ze schowka i wyszukiwarką Split Tunneling, plus 4 wektorowe makiety mobilne (`docs/mockups/mobile-*.svg`) w `README.md` i wydanie **`v0.2.0`** (oba natywne APK: TV + Mobile).
- [x] **Etap 10 (`v0.2.1` — poprawki po pierwszych testach na TV):** naprawa błędów `EOF` w trybie **AmneziaWG** (wymuszenie `ipv4_only` + brak IPv6 na TUN w `AmneziaWG` i przy `Blokada IPv6`), niezawodny pomiar **PING** (cykliczny + na kliknięcie kafelka na TV i telefonie z bezpośrednią sondą TCP RTT przez tunel), naprawa uciętej karty „Importuj z pliku” na `ProfilesScreen` (kompaktowy baner w top-barze + scroll), naprawa zawijania przycisków `Wstrzymaj`/`Wyczyść` na `LogsScreen` oraz detekcji kraju `wg-DE-539` → `Niemcy`.
- [x] **Etap 11 (`v0.2.2` — stabilność M3U/IPTV i 100% eliminacja błędów IPv6):** usunięcie zbędnej warstwy `urltest` z gorącej ścieżki strumieniowania M3U, szybki `sniff` (`300ms`), cache DNS wyłącznie w RAM (`optimistic: true`, `cache_capacity: 2048`) + odrzucanie `HTTPS`/`SVCB`, `TUN_IPV6` + natychmiastowy `reject` dla IPv6 (zero `missing IPv6 local address` i zero przestojów Happy Eyeballs) oraz domyślny DoH **Cloudflare (`1.1.1.1`)** bez filtrowania domen list M3U/IPTV.
- [x] **Etap 12 (VPS Oracle Cloud — VLESS + Reality):** dodano automatyczny skrypt wdrożeniowy `scripts/oracle_vless_reality_setup.sh` (Ubuntu 24.04 ARM64/AMD64, BBR, czyszczenie `REJECT` w iptables OCI, UFW, `sing-box` + `CAP_NET_BIND_SERVICE`, generowanie kluczy x25519 Reality i gotowego URI `vless://` + QR w terminalu w 100% zgodnego z `VpsUriParser` i trybami `VLESS + Reality` / `Chaining`).
- [x] **Etap 13 (`v0.3.0` — naprawa zawieszania UI mobilnego + Auto-Konfiguracja po kodzie dostępu):**
  - Wyeliminowano zamrażanie aplikacji na Androidzie 15: przeniesiono `ConnectivityManager.NetworkCallback` w `DefaultNetworkListener` na dedykowany `HandlerThread` z nieblokującym `trySend` na `Dispatchers.IO`, przeniesiono zapis `EncryptedSharedPreferences` w `SecureStorage` na wątek w tle oraz usunięto zbyt restrykcyjną blokadę `Lifecycle.State.RESUMED` i długi 700 ms crossfade w `MobileNavigation`.
  - Dodano jedno-klikową **Auto-Konfigurację** (`AutoConfigBundle`) po samym kodzie dostępu lub linku `paranoid://`: pobieranie zaszyfrowanego **AES-256-GCM** pakietu `.pconf` (wiele profili Proton WireGuard + `vless://` + domyślny tryb `Chaining`), zero logów po stronie serwera (`scripts/oracle_autoconfig_setup.sh`) i generator pakietów (`scripts/build_autoconfig_bundle.py`). *Uwaga bezpieczeństwa (zaktualizowana w Etapie 20): `AUTOCONFIG_BASE_URL` jest wbudowywany w `BuildConfig` publicznego pliku APK, więc **nie jest tajny** — poufność pakietu zapewnia szyfrowanie v2 (PBKDF2 600 000 iteracji + AES-256-GCM) i losowy kod Crockford Base32.*
- [x] **Etap 14 (`v0.3.1`–`v0.3.2` — nazwy profili jako kraje + flagi dla 55+ państw + czyste pola kodu dostępu):** dodano wspólny katalog `CountryCatalog` (55+ państw: ISO-2 + polskie/angielskie nazwy + flagi emoji), wyczyszczono nazwy profili w całym UI TV i Mobile do samej nazwy państwa + flagi (np. `🇵🇱 Polska`, `🇩🇪 Niemcy`, z automatycznym numerowaniem `#1/#2` tylko przy wielu serwerach z tego samego kraju) oraz usunięto przykładową podpowiedź kodu dostępu z UI.
- [x] **Etap 15 (`v0.3.3` — stały certyfikat podpisywania Release APK w GitHub Actions):** wygenerowano stały klucz RSA-4096 PKCS12 (`paranoid-release.keystore`, ważny 10 000 dni) zapisany w sekretach GitHub (`KEYSTORE_BASE64`, `KEYSTORE_PASS`, `ALIAS_NAME`, `ALIAS_PASS`) i podpięto automatyczne podpisywanie wydań w `.github/workflows/ci.yml` — od `v0.3.3` aktualizacje APK instalują się bezpośrednio bez odinstalowywania i utraty profili.
- [x] **Etap 16 (`v0.4.0` — poprawki Push/wiadomości na Xiaomi HyperOS + stonowany redesign techniczny Mobile UI):**
  - **Xiaomi 14T / HyperOS & Push (FCM):** dynamiczne wiązanie fizycznej sieci (`setUnderlyingNetworks`) przy starcie i przełączaniu Wi-Fi/5G, wykluczenie własnego pakietu z TUN (`addDisallowedApplication(packageName)`), `tcp_keep_alive: "30s"` + `tcp_keep_alive_interval: "15s"` na outboundzie VLESS/SS (zapobiega cichemu rozłączaniu TCP 443 przez NAT operatora przy wygaszonym ekranie), `START_STICKY` z auto-wznawianiem, `FOREGROUND_SERVICE_IMMEDIATE` oraz nowy `BatteryOptimizationHelper` z 1-klikową konfiguracją `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` i skrótem do Autostartu Xiaomi HyperOS.
- [x] **Etap 17 (`v0.5.0` — Precision Obsidian UI/UX 1:1 wg makiet + naprawa regresji streamingu `v0.4.0` + deduplikacja profili + wbudowany Test poprawności działania):**
  - Naprawiono regresję streamingu z `v0.4.0`: zastąpiono ręczne `setUnderlyingNetworks(arrayOf(net))` bezpiecznym `setUnderlyingNetworks(null)` (wyeliminowano wiązanie przestarzałego lub VPN-owego `tun0`), usunięto `addDisallowedApplication(packageName)` (przywrócono realny pomiar ping/diagnostyki przez tunel) oraz odfiltrowano `TRANSPORT_VPN` w `DefaultNetworkMonitor`.
  - Wdrożono 1:1 zaakceptowane makiety **Precision Obsidian** (`MobileComponents`, `MobileDashboardScreen`, `MobileProfilesScreen`, `MobileSettingsScreen`): żywa 3-węzłowa ścieżka Chaining (`Telefon → Oracle VPS → Kraj`), pełnoszerokościowy przycisk zasilania, 4-kolumnowa matryca diod LED, pływający dolny dock oraz subtelna górna aura statusu.
  - Dodano automatyczną **deduplikację profili** w `SecureStorage` (aktualizacja w miejscu po `publicKey` / `endpoint` / nazwie bazowej + automatyczne czyszczenie historycznych duplikatów `2× Polska` przy starcie).
- [x] **Etap 18 (`v0.5.1`–`v0.5.3` — realne sondy 1× RTT i IPv6 + katalog 75+ państw + utwardzony monitor sieci):**
  - Naprawiono fałszywy alarm testu IPv6 (pełne zapytanie HTTPS IPv6 zamiast gołego `Socket.connect()`) oraz zastąpiono pomiar ping `2× RTT + TLS` dokładnym pojedynczym pomiarem **1× RTT** na już otwartym połączeniu HTTP keep-alive przez pełny tunel (`1.1.1.1:80`).
  - Rozszerzono `CountryCatalog` o 22 kolejne państwa Proton VPN (m.in. `AD` → `🇦🇩 Andora`, `LI`, `MC`, `SM`, `TH`, `VN` — łącznie 75+ państw) oraz dopracowano etykiety `YouTube` / `TLS1.3` w ścieżce Chaining.
  - Dodano płynną animację impulsu światła przesuwającego się wzdłuż aktywnej 3-węzłowej ścieżki Chaining w `MobileRouteTraceBar` oraz ręczny, 1-klikowy przycisk **Sprawdź aktualizacje** w `Opcjach` (zero telemetrii).
  - Utwardzono `DefaultNetworkMonitor` i `ParanoidVpnService` (`v0.5.3`): odfiltrowywanie wyłącznie potwierdzonego `TRANSPORT_VPN` (bez gubienia przejściowych callbacków Wi-Fi/5G przy `null` capabilities), usunięcie zbędnego `setUnderlyingNetworks(null)`, precyzyjne progi `1× RTT` w teście działania oraz wspólny, ręczny **in-app APK updater** (`AppUpdater` + `FileProvider`) działający w 100% z pilota na Android TV (`-tv.apk`) i na telefonie (`-mobile.apk`).
- [x] **Etap 19 (`v0.6.0`–`v0.6.1` — Server-Side Multi-Country Chaining `vps_nodes[]` + komunikaty wygaśnięcia/limitu dostępu):**
  - Dodano obsługę węzłów krajowych `vps_nodes[]` w `AutoConfigBundle`, `WireGuardProfile.vpsExitUri`, `ParanoidConfigBuilder`, `SecureStorage` (deduplikacja wielu krajów dzielących ten sam VPS host:port) oraz `TunnelDiagnostics` — użytkownik przełącza kraje 1 kliknięciem w znanym UI, bez przechowywania prywatnych kluczy WireGuard na urządzeniu i bez narzutu podwójnego szyfrowania na telefonie/TV (pełna zgodność wsteczna z klasycznym `.conf`).
  - Dodano anonimowy `AccessStatusChecker` (`v0.6.1`) odpytujący `/status/<slot>.json` własnego serwera konfiguracji (zero telemetrii, fail-open): informuje użytkownika wprost na ekranie głównym (Mobile + TV) oraz w teście działania o dacie ważności, limicie lub wygaśnięciu pakietu.
- [x] **Etap 20 (`fix/review-0.6.1` — 18-punktowe utwardzenie bezpieczeństwa, magazynu, parserów i CI po code review):**
  - **Bezpieczeństwo importu i Auto-Config v2:** ekran potwierdzenia dla `ACTION_VIEW` (`paranoid://`, `paranoids://`, pliki) z domyślnym fokusem na `Anuluj`, blokada ponownego przetwarzania intentu po odtworzeniu `Activity`, odrzucanie każdego nieszyfrowanego pakietu i globalny baner wyniku importu; nowy format **v2** (slot = pierwsze 16 znaków hex z PBKDF2-HMAC-SHA256 z solą `"paranoid-slot-v2"`, 600 000 iteracji; osobny klucz AES-256-GCM z 600 000 iteracji; stała liczba iteracji z wersji w kodzie; losowe kody min. 12 znaków Crockford Base32 z `secrets`; odrzucanie pakietów v1 bez fallbacku; wspólny wektor testowy Kotlin/Python; blokada PBKDF2 na wątku UI).
  - **Status dostępu i prywatność:** usunięto odpytywanie statusu przed połączeniem i blokowanie połączenia (status jest niepodpisany i wyłącznie informacyjny); automatyczne sprawdzanie tylko w stanie `STARTED` (przez tunel), poza tunelem wyłącznie po kliknięciu użytkownika; usunięto nagłówki `User-Agent: ParanoidVPN-*`; czyszczenie `accessStatusUrl` po zmianie/usunięciu VPS; redakcja całych linków `paranoid://` i `paranoids://` (wraz z `#kod`) w `LogPrivacy`.
  - **Kill Switch:** `failStart` nie kasuje `startedByUser`; wznowienie tunelu (lub blokującego TUN przy błędzie) po restarcie procesu (`intent == null`) i przy starcie systemu bez sieci przy włączonym Kill Switch; ostrzeżenie, prośba o zgodę i przywracanie poprzedniej ochrony na ekranach QR (TV + Mobile); uczciwa informacja w UI, że pełną ochronę przy ubiciu procesu daje wyłącznie systemowe *Always-on VPN z blokadą*.
  - **Magazyn i współbieżność:** brak automatycznego kasowania pliku/klucza Keystore przy błędzie (ponowienia + bezpieczny fallback w RAM + reset wyłącznie za świadomą zgodą użytkownika w UI obu flavorów); ścisła tożsamość profili (`privateKey+publicKey` dla WG, `credential+host+port` dla VPS, brak łączenia WG z VPS, `bundleSource` i atomowy zapis po pełnej walidacji całego pakietu); atomowy `TunnelStateHolder.update` (`MutableStateFlow.update`) oraz zsynchronizowane aktualizacje i kolejność zapisów na dysk w `SecureStorage`.
  - **Parsery i katalog krajów:** sumowanie powtórzonych linii `Address`, `DNS` i `AllowedIPs` w `WireGuardParser`; priorytet MTU (`ręczne > MTU z .conf > 1280`) + opcja `Auto` w UI; przechowywanie hosta IPv6 bez nawiasów i dodawanie nawiasów w wyświetlaniu oraz AmneziaWG INI; `VpsUriParser` przyjmuje spacje w `#nazwa`, odrzuca `security=none`, nieobsługiwany `type` i `reality` bez `pbk`, dekoduje `%3D` w `ss://`; `CountryCatalog` nie dopasowuje zwykłych słów (np. `"Serwer at home"` → `"Własny serwer"`).
  - **CI, skrypty i QR LAN:** przypięcie `sing-box-xhttp` do pełnego SHA w jednym pliku `scripts/sing-box-xhttp.sha` (używanym przez `ci.yml`, cache i `build_libbox.sh` z weryfikacją `HEAD`); przerywanie builda z tagu `v*` bez klucza podpisu; `contents: write` wyłącznie w jobie `publish-release`; usunięcie debug APK z GitHub Releases; obsługa `vps_nodes` w `scripts/build_autoconfig_bundle.py`; bezpieczna obsługa `/status/<16 hex>.json` bez możliwości wyjścia poza katalog w `scripts/oracle_autoconfig_setup.sh`; utwardzenie `LanImportServer` (token 10 znaków, auto-zamknięcie po 10 błędnych próbach, limit równoczesnych połączeń).
  - **Uwaga o `AUTOCONFIG_BASE_URL`:** wartość zmiennej `AUTOCONFIG_BASE_URL` jest kompilowana bezpośrednio do `BuildConfig` publicznego APK — **nie jest tajna** i nie może być traktowana jako sekret.

## Kolejne kroki (do zrobienia przed wydaniem na Leelbox L1)

1. Wygenerować na VPS nowe pakiety Auto-Config w formacie **v2** (losowe kody Crockford Base32 min. 12 znaków, 600 000 iteracji PBKDF2) i zaktualizować serwer skryptem `scripts/oracle_autoconfig_setup.sh`.
2. Przeprowadzić testy na fizycznych urządzeniach (**Leelbox L1** — Android TV 12 oraz telefon **Android 15**):
   - Nawigacja 100% pilotem D-Pad (w tym nowe okna potwierdzenia importu `ACTION_VIEW`, błędu Keystore i zgody przed zatrzymaniem VPN na ekranie QR)
   - Test połączenia WireGuard / AmneziaWG / Server-Side Chaining (`vps_nodes`) i MTU z pliku `.conf`
   - Test Kill Switch (przerwanie sieci, restart procesu, boot bez sieci oraz systemowe Always-on VPN z blokadą)
   - Test DNS Leak (Cloudflare / Quad9 / Mullvad DoH) i blokady IPv6
3. Sprawdzić tajne klucze podpisu w GitHub Actions przed otagowaniem kolejnego wydania `v*` (`KEYSTORE_BASE64`, `KEYSTORE_PASS`, `ALIAS_NAME`, `ALIAS_PASS`).

## Pamięć projektu

1. `CLAUDE.md` (ten plik)
2. `konspekt-paranoidtv.md`
3. `AGENTS.md`

---
*Ostatnia aktualizacja: grudzień 2026 (Etapy 0–20 ukończone — 18-punktowe utwardzenie po code review na gałęzi `fix/review-0.6.1`)*
