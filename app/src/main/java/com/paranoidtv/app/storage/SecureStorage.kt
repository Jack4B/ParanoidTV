package com.paranoidtv.app.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.paranoidtv.app.config.ParanoidConfigBuilder
import com.paranoidtv.app.config.VpsUriParser
import com.paranoidtv.app.model.DohProvider
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.model.VpsConfig
import com.paranoidtv.app.model.WireGuardProfile
import com.paranoidtv.app.privacy.MemoryLogStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random

data class ParanoidSettingsState(
    val profiles: List<WireGuardProfile> = emptyList(),
    val selectedProfileId: String? = null,
    val maskingMode: MaskingMode = MaskingMode.OFF,
    val dohProvider: DohProvider = DohProvider.CLOUDFLARE,
    val killSwitchEnabled: Boolean = true,
    val blockIpv6: Boolean = true,
    val mtu: Int = ParanoidConfigBuilder.DEFAULT_MTU,
    val manualMtu: Int? = null,
    val bundleDefaultMtu: Int? = null,
    val bypassLan: Boolean = true,
    val autoConnectOnBoot: Boolean = false,
    val splitTunnelingEnabled: Boolean = false,
    val excludedPackages: Set<String> = emptySet(),
    val vpsConfig: VpsConfig? = null,
    val wgBridgePort: Int = 32000,
    val accessStatusUrl: String? = null,
) {
    val activeProfile: WireGuardProfile?
        get() = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull()

    fun effectiveMtuFor(profile: WireGuardProfile? = activeProfile): Int =
        ParanoidConfigBuilder.resolveEffectiveMtu(
            userMtu = manualMtu,
            profileMtu = profile?.mtu,
            bundleDefaultMtu = bundleDefaultMtu,
        )
}

/**
 * Zaszyfrowany magazyn profili WireGuard, konfiguracji VPS i ustawień ParanoidTV
 * oparty o `EncryptedSharedPreferences` + Android Keystore (AES-256-GCM / AES-256-SIV).
 * Zero kluczy zapisanych otwartym tekstem na dysku.
 */
object SecureStorage {

    private const val PREFS_NAME = "paranoidtv_secure_vault"
    private const val FLAGS_PREFS_NAME = "paranoidtv_protection_flags"

    private const val KEY_PROFILES = "profiles_json"
    private const val KEY_SELECTED_PROFILE = "selected_profile_id"
    private const val KEY_MASKING_MODE = "masking_mode"
    private const val KEY_DOH_PROVIDER = "doh_provider"
    private const val KEY_KILL_SWITCH = "kill_switch_enabled"
    private const val KEY_BLOCK_IPV6 = "block_ipv6"
    private const val KEY_MTU = "mtu"
    private const val KEY_MTU_MANUAL = "mtu_manual"
    private const val KEY_BUNDLE_DEFAULT_MTU = "bundle_default_mtu"
    private const val KEY_BYPASS_LAN = "bypass_lan"
    private const val KEY_AUTO_CONNECT = "auto_connect_on_boot"
    private const val KEY_STARTED_BY_USER = "started_by_user"
    private const val KEY_SPLIT_TUNNEL_ENABLED = "split_tunnel_enabled"
    private const val KEY_EXCLUDED_PACKAGES = "excluded_packages"
    private const val KEY_VPS_CONFIG = "vps_config_json"
    private const val KEY_WG_BRIDGE_PORT = "wg_bridge_port"
    private const val KEY_ACCESS_STATUS_URL = "access_status_url"

    private const val VAULT_OPEN_MAX_ATTEMPTS = 3
    private const val VAULT_RETRY_BACKOFF_MS = 150L

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var flagsPrefs: SharedPreferences? = null

    @Volatile
    private var usingFallbackPrefs: Boolean = false

    val isVaultInFallbackMode: Boolean get() = usingFallbackPrefs

    private val stateLock = Any()
    private val fallbackDirtyFlags = mutableSetOf<String>()

    private val _state = MutableStateFlow(ParanoidSettingsState())
    val state: StateFlow<ParanoidSettingsState> = _state.asStateFlow()

    private val _vaultError = MutableStateFlow<String?>(null)
    val vaultError: StateFlow<String?> = _vaultError.asStateFlow()

    val current: ParanoidSettingsState get() = _state.value

    internal data class VaultOpenOutcome(
        val prefs: SharedPreferences,
        val error: String?,
        val attempts: Int,
        val usingFallback: Boolean,
    )

    internal fun openPrefsWithRetries(
        maxAttempts: Int = VAULT_OPEN_MAX_ATTEMPTS,
        backoffMs: Long = VAULT_RETRY_BACKOFF_MS,
        openAttempt: () -> SharedPreferences,
        sleep: (Long) -> Unit = { ms -> if (ms > 0L) Thread.sleep(ms) },
        fallbackFactory: () -> SharedPreferences = { InMemorySharedPreferences() },
    ): VaultOpenOutcome {
        val totalAttempts = maxAttempts.coerceAtLeast(1)
        var lastError: Throwable? = null
        for (attempt in 1..totalAttempts) {
            try {
                val opened = openAttempt()
                return VaultOpenOutcome(
                    prefs = opened,
                    error = null,
                    attempts = attempt,
                    usingFallback = false,
                )
            } catch (t: Throwable) {
                lastError = t
                if (attempt < totalAttempts) {
                    runCatching { sleep(backoffMs * attempt) }
                }
            }
        }
        val errClass = lastError?.javaClass?.simpleName ?: "Exception"
        val errDetail = lastError?.message?.take(120)?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
        return VaultOpenOutcome(
            prefs = fallbackFactory(),
            error = "Nie udało się otworzyć zaszyfrowanego magazynu Android Keystore po $totalAttempts próbach: $errClass$errDetail. Zapisane profile nie zostały usunięte.",
            attempts = totalAttempts,
            usingFallback = true,
        )
    }

    /**
     * Synchronizuje niepoufne flagi ochrony (`startedByUser`, `killSwitchEnabled`, `autoConnectOnBoot`)
     * pomiędzy zaszyfrowanym magazynem a zwykłym [SharedPreferences]:
     * - Gdy magazyn jest w trybie awaryjnym RAM (`usingFallback == true`), odtwarza flagi ze zwykłych preferencji.
     * - Gdy Keystore działa (`usingFallback == false`):
     *   - dla flag zmienionych przez użytkownika w trybie awaryjnym (`dirtyFallbackFlags`) wygrywają zwykłe flagi
     *     i trafiają do zaszyfrowanego magazynu;
     *   - dla pozostałych flag źródłem prawdy jest zaszyfrowany magazyn, a zwykłe flagi są z nim zawsze synchronizowane.
     */
    internal fun syncProtectionFlags(
        vaultPrefs: SharedPreferences,
        plainFlags: SharedPreferences,
        usingFallback: Boolean,
        dirtyFallbackFlags: MutableSet<String> = fallbackDirtyFlags,
    ) {
        val flagSpecs = listOf(
            KEY_STARTED_BY_USER to false,
            KEY_KILL_SWITCH to true,
            KEY_AUTO_CONNECT to false,
        )
        if (usingFallback) {
            val edit = vaultPrefs.edit()
            var changed = false
            for ((key, def) in flagSpecs) {
                if (plainFlags.contains(key)) {
                    edit.putBoolean(key, plainFlags.getBoolean(key, def))
                    changed = true
                }
            }
            if (changed) edit.commit()
        } else {
            val vaultEdit = vaultPrefs.edit()
            val plainEdit = plainFlags.edit()
            var vaultChanged = false
            var plainChanged = false
            for ((key, def) in flagSpecs) {
                if (key in dirtyFallbackFlags && plainFlags.contains(key)) {
                    val userValue = plainFlags.getBoolean(key, def)
                    vaultEdit.putBoolean(key, userValue)
                    vaultChanged = true
                } else {
                    val vaultValue = vaultPrefs.getBoolean(key, def)
                    if (!plainFlags.contains(key) || plainFlags.getBoolean(key, def) != vaultValue) {
                        plainEdit.putBoolean(key, vaultValue)
                        plainChanged = true
                    }
                }
            }
            if (vaultChanged) vaultEdit.commit()
            if (plainChanged) plainEdit.commit()
            dirtyFallbackFlags.clear()
        }
    }

    private fun attachRecoveredVaultLocked(reopenedVault: SharedPreferences, plainFlags: SharedPreferences) {
        prefs = reopenedVault
        usingFallbackPrefs = false
        _vaultError.value = null
        syncProtectionFlags(reopenedVault, plainFlags, usingFallback = false)
        if (!reopenedVault.contains(KEY_WG_BRIDGE_PORT)) {
            runCatching { reopenedVault.edit().putInt(KEY_WG_BRIDGE_PORT, Random.nextInt(24000, 56000)).apply() }
        }
        _state.value = readState(reopenedVault)
    }

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(stateLock) {
            if (prefs != null) return
            val appCtx = context.applicationContext
            val plainFlags = appCtx.getSharedPreferences(FLAGS_PREFS_NAME, Context.MODE_PRIVATE)
            flagsPrefs = plainFlags
            val outcome = openPrefsWithRetries(openAttempt = { createEncryptedPrefs(appCtx) })
            prefs = outcome.prefs
            usingFallbackPrefs = outcome.usingFallback
            _vaultError.value = outcome.error
            syncProtectionFlags(outcome.prefs, plainFlags, outcome.usingFallback)
            if (outcome.usingFallback) {
                MemoryLogStore.error("Błąd Keystore — uruchomiono tryb awaryjny w pamięci (dane na dysku zachowane).")
            }
            val p = outcome.prefs
            if (!p.contains(KEY_WG_BRIDGE_PORT)) {
                runCatching { p.edit().putInt(KEY_WG_BRIDGE_PORT, Random.nextInt(24000, 56000)).apply() }
            }
            _state.value = readState(p)
        }
    }

    internal fun initForTest(
        testPrefs: SharedPreferences,
        testFlagsPrefs: SharedPreferences? = null,
        usingFallback: Boolean = false,
        clearDirtyFlags: Boolean = true,
    ) {
        synchronized(stateLock) {
            if (clearDirtyFlags) fallbackDirtyFlags.clear()
            prefs = testPrefs
            flagsPrefs = testFlagsPrefs
            usingFallbackPrefs = usingFallback
            _vaultError.value = if (usingFallback) "Test Keystore fallback" else null
            if (testFlagsPrefs != null) {
                syncProtectionFlags(testPrefs, testFlagsPrefs, usingFallback)
            }
            _state.value = readState(testPrefs)
        }
    }

    internal fun recoverVaultForTest(reopenedVault: SharedPreferences) {
        synchronized(stateLock) {
            val plain = flagsPrefs ?: error("flagsPrefs not initialized")
            attachRecoveredVaultLocked(reopenedVault, plain)
        }
    }

    internal fun flushDiskWritesForTest() {
        ioExecutor.submit {}.get()
    }

    /**
     * Ponawia próbę otwarcia zaszyfrowanego magazynu bez kasowania danych.
     * Zwraca `true`, jeśli magazyn Keystore został poprawnie otwarty.
     */
    fun retryOpenVault(context: Context): Boolean = synchronized(stateLock) {
        val appCtx = context.applicationContext
        val plainFlags = flagsPrefs ?: appCtx.getSharedPreferences(FLAGS_PREFS_NAME, Context.MODE_PRIVATE).also {
            flagsPrefs = it
        }
        val outcome = openPrefsWithRetries(openAttempt = { createEncryptedPrefs(appCtx) })
        if (!outcome.usingFallback) {
            attachRecoveredVaultLocked(outcome.prefs, plainFlags)
            MemoryLogStore.info("Odzyskano dostęp do zaszyfrowanego magazynu Android Keystore.")
            true
        } else {
            usingFallbackPrefs = true
            _vaultError.value = outcome.error
            false
        }
    }

    /**
     * Kasuje uszkodzony magazyn i klucz MasterKey WYŁĄCZNIE po świadomej zgodzie użytkownika w UI.
     */
    fun resetVaultWithUserConsent(context: Context): Result<Unit> = synchronized(stateLock) {
        val appCtx = context.applicationContext
        val plainFlags = flagsPrefs ?: appCtx.getSharedPreferences(FLAGS_PREFS_NAME, Context.MODE_PRIVATE).also {
            flagsPrefs = it
        }
        MemoryLogStore.warn("Użytkownik potwierdził reset zaszyfrowanego magazynu Keystore.")
        runCatching { appCtx.deleteSharedPreferences(PREFS_NAME) }
        runCatching {
            val ks = java.security.KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            if (ks.containsAlias(MasterKey.DEFAULT_MASTER_KEY_ALIAS)) {
                ks.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            }
        }
        val outcome = openPrefsWithRetries(openAttempt = { createEncryptedPrefs(appCtx) })
        prefs = outcome.prefs
        usingFallbackPrefs = outcome.usingFallback
        _vaultError.value = outcome.error
        syncProtectionFlags(outcome.prefs, plainFlags, outcome.usingFallback)
        if (!outcome.prefs.contains(KEY_WG_BRIDGE_PORT)) {
            runCatching { outcome.prefs.edit().putInt(KEY_WG_BRIDGE_PORT, Random.nextInt(24000, 56000)).apply() }
        }
        _state.value = readState(outcome.prefs)
        if (outcome.usingFallback) {
            Result.failure(IllegalStateException(outcome.error ?: "Keystore nadal niedostępny po resecie."))
        } else {
            Result.success(Unit)
        }
    }

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private fun requirePrefs(): SharedPreferences {
        prefs?.let { return it }
        synchronized(stateLock) {
            prefs?.let { return it }
            val fallback = InMemorySharedPreferences()
            prefs = fallback
            return fallback
        }
    }

    private fun readState(p: SharedPreferences): ParanoidSettingsState {
        val rawProfiles = p.getString(KEY_PROFILES, null)?.let { raw ->
            runCatching { json.decodeFromString<List<WireGuardProfile>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()

        // Automatyczne czyszczenie historycznych duplikatów (np. po wielokrotnym pobraniu pakietu Auto-Config)
        val profiles = deduplicateProfiles(rawProfiles)
        if (profiles.size != rawProfiles.size) {
            ioExecutor.execute {
                runCatching { p.edit().putString(KEY_PROFILES, json.encodeToString(profiles)).apply() }
            }
        }

        val vpsConfig = p.getString(KEY_VPS_CONFIG, null)?.let { raw ->
            runCatching { json.decodeFromString<VpsConfig>(raw) }.getOrNull()
        }

        val selectedId = p.getString(KEY_SELECTED_PROFILE, null)
            ?.takeIf { id -> profiles.any { it.id == id } }
            ?: profiles.firstOrNull()?.id

        val savedManualMtu = when {
            p.contains(KEY_MTU_MANUAL) -> p.getInt(KEY_MTU_MANUAL, 0).takeIf { it in 1200..1500 }
            p.contains(KEY_MTU) -> p.getInt(KEY_MTU, ParanoidConfigBuilder.DEFAULT_MTU)
                .coerceIn(1200, 1500)
                .takeIf { it != ParanoidConfigBuilder.DEFAULT_MTU }
            else -> null
        }

        val savedBundleDefaultMtu = p.getInt(KEY_BUNDLE_DEFAULT_MTU, 0).takeIf { it in 1200..1500 }

        return ParanoidSettingsState(
            profiles = profiles,
            selectedProfileId = selectedId,
            maskingMode = MaskingMode.fromId(p.getString(KEY_MASKING_MODE, MaskingMode.OFF.id)),
            dohProvider = DohProvider.fromId(p.getString(KEY_DOH_PROVIDER, DohProvider.CLOUDFLARE.id)),
            killSwitchEnabled = p.getBoolean(KEY_KILL_SWITCH, true),
            blockIpv6 = p.getBoolean(KEY_BLOCK_IPV6, true),
            mtu = savedManualMtu ?: savedBundleDefaultMtu ?: ParanoidConfigBuilder.DEFAULT_MTU,
            manualMtu = savedManualMtu,
            bundleDefaultMtu = savedBundleDefaultMtu,
            bypassLan = p.getBoolean(KEY_BYPASS_LAN, true),
            autoConnectOnBoot = p.getBoolean(KEY_AUTO_CONNECT, false),
            splitTunnelingEnabled = p.getBoolean(KEY_SPLIT_TUNNEL_ENABLED, false),
            excludedPackages = p.getStringSet(KEY_EXCLUDED_PACKAGES, emptySet())?.toSet() ?: emptySet(),
            vpsConfig = vpsConfig,
            wgBridgePort = p.getInt(KEY_WG_BRIDGE_PORT, 32000),
            accessStatusUrl = p.getString(KEY_ACCESS_STATUS_URL, null),
        )
    }

    private val ioExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "paranoid-vault-io").apply { isDaemon = true }
    }

    /**
     * Atomowo wylicza kolejny stan i w tej samej sekcji krytycznej kolejkuje zapis do
     * jednowątkowego [ioExecutor], dzięki czemu kolejność zapisów na dysk ściśle odpowiada
     * kolejności stanów w [state].
     */
    private fun commit(
        updateState: (ParanoidSettingsState) -> ParanoidSettingsState,
        edit: SharedPreferences.Editor.(prev: ParanoidSettingsState, next: ParanoidSettingsState) -> Unit,
    ): ParanoidSettingsState = synchronized(stateLock) {
        val p = requirePrefs()
        val prev = _state.value
        val next = updateState(prev)
        _state.value = next
        ioExecutor.execute {
            runCatching {
                p.edit().apply { edit(prev, next) }.apply()
            }
        }
        next
    }

    internal fun isSameServerProfile(a: WireGuardProfile, b: WireGuardProfile): Boolean {
        // Węzła VPS (Server-Side Chaining) nigdy nie łączymy z profilem WireGuard.
        if (a.isServerChained != b.isServerChained) return false
        if (a.isServerChained) {
            val uriA = a.vpsExitUri?.trim().orEmpty()
            val uriB = b.vpsExitUri?.trim().orEmpty()
            if (uriA.isEmpty() || uriB.isEmpty()) return false
            val parsedA = VpsUriParser.parse(uriA).getOrNull() ?: return false
            val parsedB = VpsUriParser.parse(uriB).getOrNull() ?: return false
            val hostA = parsedA.host.trim().removeSurrounding("[", "]")
            val hostB = parsedB.host.trim().removeSurrounding("[", "]")
            return parsedA.credential.trim() == parsedB.credential.trim() &&
                hostA.equals(hostB, ignoreCase = true) &&
                parsedA.port == parsedB.port
        }
        // WireGuard: ten sam profil wyłącznie przy zgodnym privateKey i publicKey.
        val privA = a.privateKey.trim()
        val privB = b.privateKey.trim()
        val pubA = a.publicKey.trim()
        val pubB = b.publicKey.trim()
        return privA.isNotEmpty() && pubA.isNotEmpty() && privA == privB && pubA == pubB
    }

    internal fun deduplicateProfiles(profiles: List<WireGuardProfile>): List<WireGuardProfile> {
        val result = mutableListOf<WireGuardProfile>()
        for (candidate in profiles) {
            val clean = candidate.copy(
                name = candidate.name.trim().replace(Regex("""\s+#\d+$"""), "").trim().ifEmpty { candidate.name },
            )
            val existingIdx = result.indexOfFirst { isSameServerProfile(it, clean) }
            if (existingIdx >= 0) {
                // Aktualizuj istniejący wpis najnowszą konfiguracją, zachowując jego ID i pozycję
                result[existingIdx] = clean.copy(id = result[existingIdx].id)
            } else {
                result.add(clean)
            }
        }
        return result
    }

    internal fun mergeBundleIntoState(
        currentState: ParanoidSettingsState,
        bundleSource: String?,
        newProfiles: List<WireGuardProfile>,
        vpsConfig: VpsConfig?,
        dohProvider: DohProvider?,
        mtu: Int?,
        maskingMode: MaskingMode,
        accessStatusUrl: String?,
        updateAccessStatusUrl: Boolean,
    ): ParanoidSettingsState {
        val normalizedSource = bundleSource?.trim()?.takeIf { it.isNotEmpty() }
        val taggedIncoming = deduplicateProfiles(
            newProfiles.map { it.copy(bundleSource = normalizedSource) },
        )

        val mergedProfiles: List<WireGuardProfile>
        val resolvedIncoming: List<WireGuardProfile>
        if (normalizedSource != null) {
            // Zachowaj profile z innych źródeł (ręczne i inne pakiety);
            // profile z tego samego bundleSource podmieniamy w całości.
            val keptExternal = currentState.profiles.filter { existing ->
                existing.bundleSource != normalizedSource &&
                    taggedIncoming.none { incoming -> isSameServerProfile(existing, incoming) }
            }
            resolvedIncoming = taggedIncoming.map { incoming ->
                val match = currentState.profiles.firstOrNull { isSameServerProfile(it, incoming) }
                if (match != null) incoming.copy(id = match.id) else incoming
            }
            mergedProfiles = keptExternal + resolvedIncoming
        } else {
            // Brak bundle_id i źródła URL: NIE usuwamy żadnych istniejących profili,
            // aktualizujemy wyłącznie profile identyczne w miejscu i dopisujemy nowe.
            val mutable = currentState.profiles.toMutableList()
            val addedOrUpdated = mutableListOf<WireGuardProfile>()
            for (incoming in taggedIncoming) {
                val idx = mutable.indexOfFirst { isSameServerProfile(it, incoming) }
                if (idx >= 0) {
                    val existing = mutable[idx]
                    val updated = incoming.copy(id = existing.id, bundleSource = existing.bundleSource)
                    mutable[idx] = updated
                    addedOrUpdated.add(updated)
                } else {
                    mutable.add(incoming)
                    addedOrUpdated.add(incoming)
                }
            }
            resolvedIncoming = addedOrUpdated
            mergedProfiles = mutable
        }
        val nextSelected = currentState.selectedProfileId?.takeIf { id -> resolvedIncoming.any { it.id == id } }
            ?: resolvedIncoming.firstOrNull()?.id
            ?: currentState.selectedProfileId?.takeIf { id -> mergedProfiles.any { it.id == id } }
            ?: mergedProfiles.firstOrNull()?.id

        val nextVps = vpsConfig ?: currentState.vpsConfig
        val vpsChanged = vpsConfig != null && vpsConfig != currentState.vpsConfig
        val nextDoh = dohProvider ?: currentState.dohProvider
        // default_mtu z pakietu NIE może nadpisywać ręcznego manualMtu użytkownika.
        val nextBundleDefaultMtu = mtu?.coerceIn(1200, 1500)
        val nextManualMtu = currentState.manualMtu
        val nextMtu = nextManualMtu ?: nextBundleDefaultMtu ?: ParanoidConfigBuilder.DEFAULT_MTU
        val nextStatusUrl = when {
            updateAccessStatusUrl -> accessStatusUrl?.trim()?.takeIf { it.isNotEmpty() }
            vpsChanged -> null
            else -> currentState.accessStatusUrl
        }

        return currentState.copy(
            profiles = mergedProfiles,
            selectedProfileId = nextSelected,
            vpsConfig = nextVps,
            dohProvider = nextDoh,
            mtu = nextMtu,
            manualMtu = nextManualMtu,
            bundleDefaultMtu = nextBundleDefaultMtu,
            maskingMode = maskingMode,
            accessStatusUrl = nextStatusUrl,
        )
    }

    /**
     * Atomowo zapisuje cały zwalidowany pakiet Auto-Config w jednej operacji stanu i zapisu,
     * podmieniając wyłącznie profile pochodzące z tego samego [bundleSource].
     */
    fun applyAutoConfigBundle(
        bundleSource: String?,
        newProfiles: List<WireGuardProfile>,
        vpsConfig: VpsConfig?,
        dohProvider: DohProvider?,
        mtu: Int?,
        maskingMode: MaskingMode,
        accessStatusUrl: String? = null,
        updateAccessStatusUrl: Boolean = false,
    ) {
        commit(
            updateState = { prev ->
                mergeBundleIntoState(
                    currentState = prev,
                    bundleSource = bundleSource,
                    newProfiles = newProfiles,
                    vpsConfig = vpsConfig,
                    dohProvider = dohProvider,
                    mtu = mtu,
                    maskingMode = maskingMode,
                    accessStatusUrl = accessStatusUrl,
                    updateAccessStatusUrl = updateAccessStatusUrl,
                )
            },
        ) { prev, snap ->
            putString(KEY_PROFILES, json.encodeToString(snap.profiles))
            if (snap.selectedProfileId != null) putString(KEY_SELECTED_PROFILE, snap.selectedProfileId)
            else remove(KEY_SELECTED_PROFILE)
            if (snap.vpsConfig != null) putString(KEY_VPS_CONFIG, json.encodeToString(snap.vpsConfig))
            putString(KEY_DOH_PROVIDER, snap.dohProvider.id)
            if (snap.bundleDefaultMtu != null) {
                putInt(KEY_BUNDLE_DEFAULT_MTU, snap.bundleDefaultMtu)
            } else {
                remove(KEY_BUNDLE_DEFAULT_MTU)
            }
            putString(KEY_MASKING_MODE, snap.maskingMode.id)
            if (updateAccessStatusUrl || snap.accessStatusUrl != prev.accessStatusUrl) {
                if (snap.accessStatusUrl != null) putString(KEY_ACCESS_STATUS_URL, snap.accessStatusUrl)
                else remove(KEY_ACCESS_STATUS_URL)
            }
        }
    }

    /**
     * Atomowo dodaje profil lub aktualizuje istniejący w miejscu (zero utraconych zapisów przy
     * współbieżnych wywołaniach i gwarancja zgodnej kolejności stanów na dysku).
     */
    fun addProfile(profile: WireGuardProfile, select: Boolean = true): WireGuardProfile {
        val cleanName = profile.name.trim().replace(Regex("""\s+#\d+$"""), "").trim().ifEmpty { profile.name }
        var storedRef: WireGuardProfile = profile.copy(name = cleanName)

        commit(
            updateState = { prev ->
                val existingIdx = prev.profiles.indexOfFirst { isSameServerProfile(it, profile) }
                val stored: WireGuardProfile
                val updated: List<WireGuardProfile>
                if (existingIdx >= 0) {
                    val existing = prev.profiles[existingIdx]
                    stored = profile.copy(id = existing.id, name = cleanName)
                    updated = prev.profiles.toMutableList().apply { set(existingIdx, stored) }
                } else {
                    stored = profile.copy(name = cleanName)
                    updated = prev.profiles + stored
                }
                storedRef = stored

                val nextSelected = if (select || prev.selectedProfileId == null) stored.id else prev.selectedProfileId
                val nextMode = if (stored.hasNativeAmneziaParams && prev.maskingMode == MaskingMode.OFF) {
                    MaskingMode.AMNEZIA_WG
                } else {
                    prev.maskingMode
                }
                prev.copy(
                    profiles = updated,
                    selectedProfileId = nextSelected,
                    maskingMode = nextMode,
                )
            },
        ) { prev, next ->
            putString(KEY_PROFILES, json.encodeToString(next.profiles))
            if (next.selectedProfileId != null) putString(KEY_SELECTED_PROFILE, next.selectedProfileId)
            if (next.maskingMode != prev.maskingMode) putString(KEY_MASKING_MODE, next.maskingMode.id)
        }
        return storedRef
    }

    fun selectProfile(profileId: String) {
        commit(
            updateState = { prev ->
                if (prev.profiles.none { it.id == profileId }) prev
                else prev.copy(selectedProfileId = profileId)
            },
        ) { prev, next ->
            if (next.selectedProfileId != prev.selectedProfileId && next.selectedProfileId != null) {
                putString(KEY_SELECTED_PROFILE, next.selectedProfileId)
            }
        }
    }

    fun deleteProfile(profileId: String) {
        commit(
            updateState = { prev ->
                val remaining = prev.profiles.filterNot { it.id == profileId }
                val nextSelected = if (prev.selectedProfileId == profileId) {
                    remaining.firstOrNull()?.id
                } else {
                    prev.selectedProfileId
                }
                prev.copy(profiles = remaining, selectedProfileId = nextSelected)
            },
        ) { _, next ->
            putString(KEY_PROFILES, json.encodeToString(next.profiles))
            if (next.selectedProfileId != null) putString(KEY_SELECTED_PROFILE, next.selectedProfileId)
            else remove(KEY_SELECTED_PROFILE)
        }
    }

    fun setMaskingMode(mode: MaskingMode) {
        commit(updateState = { it.copy(maskingMode = mode) }) { _, next ->
            putString(KEY_MASKING_MODE, next.maskingMode.id)
        }
    }

    fun setDohProvider(provider: DohProvider) {
        commit(updateState = { it.copy(dohProvider = provider) }) { _, next ->
            putString(KEY_DOH_PROVIDER, next.dohProvider.id)
        }
    }

    fun setKillSwitch(enabled: Boolean) {
        commit(updateState = { prev ->
            if (usingFallbackPrefs) fallbackDirtyFlags.add(KEY_KILL_SWITCH)
            flagsPrefs?.edit()?.putBoolean(KEY_KILL_SWITCH, enabled)?.apply()
            prev.copy(killSwitchEnabled = enabled)
        }) { _, next ->
            putBoolean(KEY_KILL_SWITCH, next.killSwitchEnabled)
        }
    }

    fun setBlockIpv6(enabled: Boolean) {
        commit(updateState = { it.copy(blockIpv6 = enabled) }) { _, next ->
            putBoolean(KEY_BLOCK_IPV6, next.blockIpv6)
        }
    }

    fun setMtu(mtu: Int) {
        val clamped = mtu.coerceIn(1200, 1500)
        commit(updateState = { it.copy(mtu = clamped, manualMtu = clamped) }) { _, next ->
            putInt(KEY_MTU, next.mtu)
            putInt(KEY_MTU_MANUAL, next.mtu)
        }
    }

    fun setManualMtu(mtu: Int?) {
        if (mtu != null) {
            setMtu(mtu)
            return
        }
        commit(updateState = { it.copy(mtu = ParanoidConfigBuilder.DEFAULT_MTU, manualMtu = null) }) { _, _ ->
            remove(KEY_MTU)
            putInt(KEY_MTU_MANUAL, 0)
        }
    }

    fun setBypassLan(enabled: Boolean) {
        commit(updateState = { it.copy(bypassLan = enabled) }) { _, next ->
            putBoolean(KEY_BYPASS_LAN, next.bypassLan)
        }
    }

    fun setAutoConnectOnBoot(enabled: Boolean) {
        commit(updateState = { prev ->
            if (usingFallbackPrefs) fallbackDirtyFlags.add(KEY_AUTO_CONNECT)
            flagsPrefs?.edit()?.putBoolean(KEY_AUTO_CONNECT, enabled)?.apply()
            prev.copy(autoConnectOnBoot = enabled)
        }) { _, next ->
            putBoolean(KEY_AUTO_CONNECT, next.autoConnectOnBoot)
        }
    }

    fun setSplitTunneling(enabled: Boolean, excludedPackages: Set<String>) {
        val frozen = excludedPackages.toSet()
        commit(
            updateState = { it.copy(splitTunnelingEnabled = enabled, excludedPackages = frozen) },
        ) { _, next ->
            putBoolean(KEY_SPLIT_TUNNEL_ENABLED, next.splitTunnelingEnabled)
            putStringSet(KEY_EXCLUDED_PACKAGES, next.excludedPackages)
        }
    }

    internal fun withUpdatedVpsConfig(state: ParanoidSettingsState, config: VpsConfig?): ParanoidSettingsState =
        state.copy(vpsConfig = config, accessStatusUrl = null)

    fun setVpsConfig(config: VpsConfig?) {
        commit(updateState = { withUpdatedVpsConfig(it, config) }) { _, next ->
            if (next.vpsConfig == null) remove(KEY_VPS_CONFIG)
            else putString(KEY_VPS_CONFIG, json.encodeToString(next.vpsConfig))
            // Ustawienie własnego VPS lub usunięcie VPS zawsze czyści stary URL statusu z poprzedniego pakietu
            remove(KEY_ACCESS_STATUS_URL)
        }
    }

    fun setAccessStatusUrl(url: String?) {
        val clean = url?.trim()?.takeIf { it.isNotEmpty() }
        commit(updateState = { it.copy(accessStatusUrl = clean) }) { _, next ->
            if (next.accessStatusUrl == null) remove(KEY_ACCESS_STATUS_URL)
            else putString(KEY_ACCESS_STATUS_URL, next.accessStatusUrl)
        }
    }

    var startedByUser: Boolean
        get() = if (usingFallbackPrefs) {
            flagsPrefs?.getBoolean(KEY_STARTED_BY_USER, false)
                ?: requirePrefs().getBoolean(KEY_STARTED_BY_USER, false)
        } else {
            requirePrefs().getBoolean(KEY_STARTED_BY_USER, false)
        }
        set(value) {
            synchronized(stateLock) {
                if (usingFallbackPrefs) fallbackDirtyFlags.add(KEY_STARTED_BY_USER)
                requirePrefs().edit().putBoolean(KEY_STARTED_BY_USER, value).apply()
                flagsPrefs?.edit()?.putBoolean(KEY_STARTED_BY_USER, value)?.apply()
            }
        }
}
