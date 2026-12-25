package com.paranoidtv.app.transfer

import com.paranoidtv.app.BuildConfig
import com.paranoidtv.app.config.VpsUriParser
import com.paranoidtv.app.config.WireGuardParser
import com.paranoidtv.app.model.CountryCatalog
import com.paranoidtv.app.model.DohProvider
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.model.WireGuardProfile
import com.paranoidtv.app.privacy.MemoryLogStore
import com.paranoidtv.app.storage.SecureStorage
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Obsługa jedno-klikowej Auto-Konfiguracji (Paranoid Auto-Config Bundle v2):
 * - Pobiera pakiet z własnego VPS (np. `paranoid://IP:8443/<slot>.pconf#KOD`
 *   lub `KOD@IP:8443`).
 * - Format v2:
 *   - Nazwa slotu: pierwsze 16 znaków hex z PBKDF2-HMAC-SHA256(KOD, sól "paranoid-slot-v2", 600 000 iteracji) + ".pconf"
 *   - Klucz AES-256-GCM: osobne PBKDF2-HMAC-SHA256(KOD, losowa sól 16 B z koperty, 600 000 iteracji), `"v": 2`
 *   - Liczba iteracji wynika wyłącznie ze stałej wersji w kodzie (nigdy nie jest odczytywana z JSON).
 *   - Pakiety v1 oraz nieszyfrowane są odrzucane z czytelnym komunikatem.
 */
object AutoConfigBundle {

    internal const val ENVELOPE_VERSION_V2 = 2
    internal const val PBKDF2_ITERATIONS_V2 = 600_000
    private val SLOT_SALT_V2 = "paranoid-slot-v2".toByteArray(Charsets.UTF_8)
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val MAX_BUNDLE_BYTES = 512 * 1024

    /**
     * Deterministyczna, odporna na zgadywanie offline nazwa pliku slotu v2:
     * pierwsze 16 znaków hex z PBKDF2-HMAC-SHA256(CODE.trim().uppercase(), "paranoid-slot-v2", 600 000) + ".pconf".
     * Musi być wywoływana poza wątkiem UI.
     */
    fun slotFileName(accessCode: String): String {
        assertNotOnMainThread()
        val normalized = accessCode.trim().uppercase()
        val derived = derivePbkdf2Bytes(normalized, SLOT_SALT_V2, PBKDF2_ITERATIONS_V2)
        val hex16 = derived.take(8).joinToString("") { "%02x".format(it) }
        return "$hex16.pconf"
    }

    /**
     * Pobiera zaszyfrowany pakiet konfiguracji po samym kodzie dostępu
     * lub pełnym linku (`paranoid://IP:8443/plik.pconf#KOD`, `KOD@IP:8443`).
     */
    fun fetchByAccessCode(
        codeOrLink: String,
        serverBaseUrlOverride: String? = null,
    ): Result<String> {
        val input = codeOrLink.trim()
        if (input.isEmpty()) {
            return Result.failure(IllegalArgumentException("Wpisz kod dostępu."))
        }

        // 1. Pełny link paranoid://... lub http(s)://...
        if (looksLikeAutoConfigLink(input)) {
            return fetchAndImport(input)
        }

        // 2. Skrót KOD@IP:PORT
        if (input.contains('@') && !input.contains(' ')) {
            val code = input.substringBefore('@').trim()
            val hostPart = input.substringAfter('@').trim().trimEnd('/')
            val base = if (hostPart.startsWith("http://") || hostPart.startsWith("https://")) hostPart else "http://$hostPart"
            val url = "$base/${slotFileName(code)}"
            return fetchAndImport(url, passphrase = code.uppercase())
        }

        // 3. Samo hasło / kod dostępu → używa domyślnego lub podanego adresu serwera
        val base = serverBaseUrlOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: BuildConfig.AUTOCONFIG_BASE_URL.trim()
        if (base.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Podaj adres serwera konfiguracji (np. IP:8443) lub wpisz KOD@IP:8443."),
            )
        }
        val normalizedBase = (if (base.startsWith("http://") || base.startsWith("https://")) base else "http://$base").trimEnd('/')
        val url = "$normalizedBase/${slotFileName(input)}"
        return fetchAndImport(url, passphrase = input.uppercase())
    }

    data class ParsedTarget(
        val httpUrl: String,
        val passphrase: String?,
    )

    data class DecodedVpsNode(
        val name: String,
        val countryCode: String?,
        val provider: String,
        val uri: String,
    )

    data class DecodedBundle(
        val name: String,
        val defaultMode: MaskingMode?,
        val defaultDoh: DohProvider?,
        val defaultMtu: Int?,
        val vpsUri: String?,
        val profiles: List<Pair<String?, String>>, // (optional name, raw .conf)
        val vpsNodes: List<DecodedVpsNode> = emptyList(),
        val bundleId: String? = null,
    )

    fun looksLikeAutoConfigLink(text: String): Boolean {
        val t = text.trim().lowercase()
        return t.startsWith("paranoid://") ||
            t.startsWith("paranoids://") ||
            ((t.startsWith("http://") || t.startsWith("https://")) &&
                (t.contains(".pconf") || t.contains(".json") || t.contains("autoconfig")))
    }

    fun looksLikeBundleJson(text: String): Boolean {
        val t = text.trim()
        if (!t.startsWith("{") || !t.endsWith("}")) return false
        return t.contains("\"paranoid_bundle\"") ||
            (t.contains("\"alg\"") && t.contains("\"aes-256-gcm\"")) ||
            (t.contains("\"profiles\"") && t.contains("\"vps_uri\""))
    }

    fun parseTarget(rawInput: String, explicitPassphrase: String? = null): Result<ParsedTarget> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Podaj adres lub link paranoid:// z serwera konfiguracji."))
        }

        val fragmentPass = trimmed.substringAfter('#', "")
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        val withoutFragment = trimmed.substringBefore('#').trim()

        val httpUrl = when {
            withoutFragment.startsWith("paranoid://", ignoreCase = true) ->
                "http://" + withoutFragment.substring("paranoid://".length)
            withoutFragment.startsWith("paranoids://", ignoreCase = true) ->
                "https://" + withoutFragment.substring("paranoids://".length)
            withoutFragment.startsWith("http://", ignoreCase = true) ||
                withoutFragment.startsWith("https://", ignoreCase = true) -> withoutFragment
            else -> "http://$withoutFragment"
        }

        val finalPass = explicitPassphrase?.trim()?.takeIf { it.isNotEmpty() } ?: fragmentPass
        return Result.success(ParsedTarget(httpUrl = httpUrl, passphrase = finalPass))
    }

    fun fetchAndImport(rawUrl: String, passphrase: String? = null): Result<String> {
        val target = parseTarget(rawUrl, passphrase).getOrElse { return Result.failure(it) }
        val statusUrl = AccessStatusChecker.statusUrlFromBundleUrl(target.httpUrl)
        val rawPayload = downloadPayload(target.httpUrl).getOrElse { err ->
            // Jeśli serwer odrzucił pobranie (np. HTTP 404 bo dostęp wygasł/zablokowany), sprawdź dokładny powód
            val st = AccessStatusChecker.checkBlocking(statusUrl, timeoutMs = 2_000)
            if (st != null && st.isBlockedOrExpired) {
                return Result.failure(IllegalArgumentException(st.displayReason))
            }
            return Result.failure(err)
        }
        val sourceId = "url:${target.httpUrl.substringBefore('#').trim()}"
        return importBundlePayload(
            rawPayload = rawPayload,
            passphrase = target.passphrase,
            bundleSource = sourceId,
            accessStatusUrl = statusUrl,
            updateAccessStatusUrl = statusUrl != null,
        )
    }

    fun importBundlePayload(
        rawPayload: String,
        passphrase: String? = null,
        bundleSource: String? = null,
        accessStatusUrl: String? = null,
        updateAccessStatusUrl: Boolean = false,
    ): Result<String> {
        val decoded = decodeBundle(rawPayload, passphrase).getOrElse { return Result.failure(it) }
        return applyBundleToStorage(
            bundle = decoded,
            bundleSource = bundleSource,
            accessStatusUrl = accessStatusUrl,
            updateAccessStatusUrl = updateAccessStatusUrl,
        )
    }

    fun decodeBundle(rawPayload: String, passphrase: String? = null): Result<DecodedBundle> {
        val root = runCatching { JSONObject(rawPayload.trim()) }.getOrElse {
            return Result.failure(IllegalArgumentException("Nieprawidłowy format pakietu auto-konfiguracji (oczekiwano JSON)."))
        }

        if (!root.optString("alg").equals("aes-256-gcm", ignoreCase = true)) {
            return Result.failure(
                IllegalArgumentException(
                    "Odrzucono nieszyfrowany pakiet auto-konfiguracji — wymagane szyfrowanie AES-256-GCM.",
                ),
            )
        }
        val version = root.optInt("v", 0)
        if (version == 1) {
            return Result.failure(
                IllegalArgumentException(
                    "Pakiet w przestarzałym formacie v1 został odrzucony — poproś administratora o nowy pakiet i kod v2.",
                ),
            )
        }
        if (version != ENVELOPE_VERSION_V2) {
            return Result.failure(
                IllegalArgumentException(
                    "Nieobsługiwana wersja pakietu auto-konfiguracji (v=$version) — wymagana wersja v$ENVELOPE_VERSION_V2.",
                ),
            )
        }
        if (passphrase.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Ten pakiet jest zaszyfrowany — podaj kod dostępu (PIN/hasło)."))
        }
        val decrypted = decryptEnvelope(root, passphrase)
            .recoverCatching { err ->
                val upper = passphrase.trim().uppercase()
                if (upper != passphrase) {
                    decryptEnvelope(root, upper).getOrThrow()
                } else {
                    throw err
                }
            }
            .getOrElse { return Result.failure(it) }
        val plainJson = runCatching { JSONObject(decrypted) }.getOrElse {
            return Result.failure(IllegalArgumentException("Błędny kod dostępu lub uszkodzony pakiet konfiguracji."))
        }

        val name = plainJson.optString("name").ifBlank { "Pakiet Auto-Config" }
        val bundleId = plainJson.optString("bundle_id").trim().takeIf { it.isNotEmpty() }
        val mode = plainJson.optString("default_mode").takeIf { it.isNotBlank() }?.let { MaskingMode.fromId(it) }
        val doh = plainJson.optString("default_doh").takeIf { it.isNotBlank() }?.let { DohProvider.fromId(it) }
        val mtu = plainJson.optInt("default_mtu", 0).takeIf { it in 1200..1500 }
        val vpsUri = plainJson.optString("vps_uri").trim().takeIf { it.isNotEmpty() }

        val profilesList = mutableListOf<Pair<String?, String>>()
        val profilesArr: JSONArray? = plainJson.optJSONArray("profiles")
        if (profilesArr != null) {
            for (i in 0 until profilesArr.length()) {
                val item = profilesArr.opt(i)
                when (item) {
                    is JSONObject -> {
                        val pName = item.optString("name").trim().takeIf { it.isNotEmpty() }
                        val conf = item.optString("conf").trim()
                        if (conf.isNotEmpty()) profilesList.add(pName to conf)
                    }

                    is String -> {
                        if (item.isNotBlank()) profilesList.add(null to item.trim())
                    }
                }
            }
        }

        val vpsNodesList = mutableListOf<DecodedVpsNode>()
        val nodesArr: JSONArray? = plainJson.optJSONArray("vps_nodes")
        if (nodesArr != null) {
            for (i in 0 until nodesArr.length()) {
                val obj = nodesArr.optJSONObject(i) ?: continue
                val nodeUri = obj.optString("uri").trim()
                if (nodeUri.isEmpty()) continue
                val nodeName = obj.optString("name").trim().ifEmpty { "Kraj #${i + 1}" }
                val cc = obj.optString("country_code").trim().takeIf { it.isNotEmpty() }
                val provider = obj.optString("provider").trim().ifEmpty { "Proton VPN" }
                vpsNodesList.add(DecodedVpsNode(name = nodeName, countryCode = cc, provider = provider, uri = nodeUri))
            }
        }

        if (vpsUri == null && profilesList.isEmpty() && vpsNodesList.isEmpty()) {
            return Result.failure(IllegalArgumentException("Pakiet auto-konfiguracji nie zawiera żadnych profili ani VPS."))
        }

        return Result.success(
            DecodedBundle(
                name = name,
                defaultMode = mode,
                defaultDoh = doh,
                defaultMtu = mtu,
                vpsUri = vpsUri,
                profiles = profilesList,
                vpsNodes = vpsNodesList,
                bundleId = bundleId,
            ),
        )
    }

    internal data class ValidatedBundle(
        val bundleSource: String?,
        val profiles: List<WireGuardProfile>,
        val vpsConfig: com.paranoidtv.app.model.VpsConfig?,
        val dohProvider: DohProvider?,
        val mtu: Int?,
        val maskingMode: MaskingMode,
        val summary: String,
    )

    /**
     * Waliduje i parsuje cały pakiet (wszystkie węzły VPS, wszystkie profile .conf oraz vps_uri)
     * przed jakąkolwiek modyfikacją [SecureStorage]. Błąd w jednym elemencie przerywa cały import.
     *
     * Źródło pakietu (`bundleSource`):
     * 1. Stałe `bundle_id` z zaszyfrowanej zawartości pakietu (`id:<bundle_id>`),
     * 2. Ewentualny jawny identyfikator źródła URL (`url:...`),
     * 3. `null`, gdy brak `bundle_id` i brak URL — nigdy nie opiera się na samej nazwie pakietu!
     */
    internal fun validateBundle(
        bundle: DecodedBundle,
        bundleSource: String? = null,
    ): Result<ValidatedBundle> {
        val resolvedSource: String? = bundle.bundleId?.trim()?.takeIf { it.isNotEmpty() }?.let { "id:$it" }
            ?: bundleSource?.trim()?.takeIf { it.isNotEmpty() }

        val parsedProfiles = mutableListOf<WireGuardProfile>()
        var defaultVpsFromNodes: com.paranoidtv.app.model.VpsConfig? = null

        // 1. Server-Side Chaining krajowe węzły VPS (zero kluczy WG na urządzeniu!)
        bundle.vpsNodes.forEachIndexed { idx, node ->
            val parsedVps = VpsUriParser.parse(node.uri).getOrElse { err ->
                return Result.failure(IllegalArgumentException("Błąd węzła kraju #${idx + 1}: ${err.message}"))
            }
            val inferredCountry = node.countryCode
                ?.let { CountryCatalog.countryNameForIso(it) }
                ?: CountryCatalog.inferCountry(node.name).takeIf { it != CountryCatalog.UNKNOWN_COUNTRY }
                ?: node.name
            parsedProfiles.add(
                WireGuardProfile(
                    id = UUID.randomUUID().toString(),
                    name = inferredCountry,
                    provider = node.provider,
                    country = inferredCountry,
                    privateKey = "",
                    addresses = listOf("172.19.0.1/30"),
                    publicKey = "",
                    endpointHost = parsedVps.host,
                    endpointPort = parsedVps.port,
                    vpsExitUri = node.uri,
                    bundleSource = resolvedSource,
                ),
            )
            if (idx == 0) {
                defaultVpsFromNodes = parsedVps
            }
        }

        // 2. Klasyczne profile WireGuard (.conf)
        bundle.profiles.forEachIndexed { idx, (suggestedName, rawConf) ->
            val parsed = WireGuardParser.parse(rawConf, suggestedName = suggestedName).getOrElse { err ->
                return Result.failure(IllegalArgumentException("Błąd profilu #${idx + 1}: ${err.message}"))
            }
            parsedProfiles.add(parsed.copy(bundleSource = resolvedSource))
        }

        val parsedVps = bundle.vpsUri?.let { uri ->
            VpsUriParser.parse(uri).getOrElse { err ->
                return Result.failure(IllegalArgumentException("Błąd URI VPS w pakiecie: ${err.message}"))
            }
        } ?: defaultVpsFromNodes

        val hasVps = parsedVps != null
        val targetMode = bundle.defaultMode ?: when {
            bundle.vpsNodes.isNotEmpty() -> MaskingMode.CHAINING
            hasVps && parsedProfiles.isNotEmpty() -> MaskingMode.CHAINING
            hasVps -> MaskingMode.VLESS_REALITY
            else -> MaskingMode.AMNEZIA_WG
        }

        val parts = mutableListOf<String>()
        if (bundle.vpsNodes.isNotEmpty()) {
            parts.add("${bundle.vpsNodes.size} krajów (Server Chaining)")
        } else {
            if (parsedProfiles.isNotEmpty()) parts.add("${parsedProfiles.size} prof.")
            if (hasVps) parts.add("VPS")
        }
        val summary = "Auto-konfiguracja (${bundle.name}): ${parts.joinToString(" + ")} • tryb ${targetMode.shortLabel}"

        return Result.success(
            ValidatedBundle(
                bundleSource = resolvedSource,
                profiles = parsedProfiles,
                vpsConfig = parsedVps,
                dohProvider = bundle.defaultDoh,
                mtu = bundle.defaultMtu,
                maskingMode = targetMode,
                summary = summary,
            ),
        )
    }

    private fun applyBundleToStorage(
        bundle: DecodedBundle,
        bundleSource: String? = null,
        accessStatusUrl: String? = null,
        updateAccessStatusUrl: Boolean = false,
    ): Result<String> {
        val validated = validateBundle(bundle, bundleSource).getOrElse { return Result.failure(it) }
        SecureStorage.applyAutoConfigBundle(
            bundleSource = validated.bundleSource,
            newProfiles = validated.profiles,
            vpsConfig = validated.vpsConfig,
            dohProvider = validated.dohProvider,
            mtu = validated.mtu,
            maskingMode = validated.maskingMode,
            accessStatusUrl = accessStatusUrl,
            updateAccessStatusUrl = updateAccessStatusUrl,
        )
        MemoryLogStore.info(validated.summary)
        return Result.success(validated.summary)
    }

    internal var payloadDownloaderForTest: ((String) -> Result<String>)? = null

    private fun downloadPayload(httpUrl: String): Result<String> {
        payloadDownloaderForTest?.let { return it(httpUrl) }
        return runCatching {
            val conn = (URL(httpUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                instanceFollowRedirects = true
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Serwer konfiguracji zwrócił błąd HTTP $code (sprawdź link i otwarty port).")
                }
                conn.inputStream.use { input ->
                    val buf = ByteArray(MAX_BUNDLE_BYTES + 1)
                    var total = 0
                    while (total < buf.size) {
                        val n = input.read(buf, total, buf.size - total)
                        if (n <= 0) break
                        total += n
                    }
                    if (total > MAX_BUNDLE_BYTES) error("Plik konfiguracji jest zbyt duży.")
                    String(buf, 0, total, Charsets.UTF_8)
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    /**
     * Szyfrowanie AES-256-GCM w formacie v2 (600 000 iteracji PBKDF2-HMAC-SHA256,
     * używane również w testach jednostkowych i zgodne ze skryptem `build_autoconfig_bundle.py`).
     */
    internal fun encryptEnvelope(
        plainJson: String,
        passphrase: String,
        saltOverride: ByteArray? = null,
        ivOverride: ByteArray? = null,
    ): String {
        assertNotOnMainThread()
        val random = SecureRandom()
        val salt = saltOverride ?: ByteArray(16).also { random.nextBytes(it) }
        val iv = ivOverride ?: ByteArray(12).also { random.nextBytes(it) }
        val key = deriveAesKey(passphrase, salt, PBKDF2_ITERATIONS_V2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        val enc = Base64.getEncoder()
        return JSONObject().apply {
            put("v", ENVELOPE_VERSION_V2)
            put("alg", "aes-256-gcm")
            put("salt", enc.encodeToString(salt))
            put("iv", enc.encodeToString(iv))
            put("ct", enc.encodeToString(ct))
        }.toString()
    }

    internal fun decryptEnvelope(envelope: JSONObject, passphrase: String): Result<String> {
        assertNotOnMainThread()
        val iterations = when (val version = envelope.optInt("v", 0)) {
            ENVELOPE_VERSION_V2 -> PBKDF2_ITERATIONS_V2
            1 -> return Result.failure(
                IllegalArgumentException(
                    "Pakiet w przestarzałym formacie v1 został odrzucony — poproś administratora o nowy pakiet i kod v2.",
                ),
            )
            else -> return Result.failure(
                IllegalArgumentException(
                    "Nieobsługiwana wersja pakietu auto-konfiguracji (v=$version).",
                ),
            )
        }
        return runCatching {
            val dec = Base64.getDecoder()
            val salt = dec.decode(envelope.getString("salt"))
            val iv = dec.decode(envelope.getString("iv"))
            val ct = dec.decode(envelope.getString("ct"))
            val key = deriveAesKey(passphrase, salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.recoverCatching {
            throw IllegalArgumentException("Nieprawidłowy kod dostępu — nie udało się odszyfrować pakietu.")
        }
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec =
        SecretKeySpec(derivePbkdf2Bytes(passphrase, salt, iterations), "AES")

    private fun derivePbkdf2Bytes(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    private fun assertNotOnMainThread() {
        val isMain = runCatching {
            val looperClass = Class.forName("android.os.Looper")
            val mainLooper = looperClass.getMethod("getMainLooper").invoke(null) ?: return@runCatching false
            val mainThread = looperClass.getMethod("getThread").invoke(mainLooper)
            mainThread === Thread.currentThread()
        }.getOrDefault(false)
        check(!isMain) { "PBKDF2 nie może być wykonywane na wątku UI." }
    }
}
