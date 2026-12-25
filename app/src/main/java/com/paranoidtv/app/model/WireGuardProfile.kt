package com.paranoidtv.app.model

import kotlinx.serialization.Serializable

@Serializable
data class AmneziaParams(
    val jc: Int = DEFAULT_JC,
    val jmin: Int = DEFAULT_JMIN,
    val jmax: Int = DEFAULT_JMAX,
    val s1: Int? = null,
    val s2: Int? = null,
    val s3: Int? = null,
    val s4: Int? = null,
    val h1: Long? = null,
    val h2: Long? = null,
    val h3: Long? = null,
    val h4: Long? = null,
) {
    companion object {
        /**
         * Bezpieczne domyślne pakiety junk (Jc/Jmin/Jmax) wysyłane przed handshake'iem
         * WireGuard bez zmiany formatu nagłówków (S/H), dzięki czemu działają zarówno
         * ze standardowymi serwerami Proton WireGuard, jak i serwerami AmneziaWG.
         */
        const val DEFAULT_JC = 4
        const val DEFAULT_JMIN = 40
        const val DEFAULT_JMAX = 70

        val DEFAULT = AmneziaParams()
    }
}

@Serializable
data class WireGuardProfile(
    val id: String,
    val name: String,
    val provider: String = "WireGuard",
    val country: String = "Własny serwer",
    val privateKey: String,
    val addresses: List<String>,
    val dns: List<String> = emptyList(),
    val mtu: Int? = null,
    val publicKey: String,
    val presharedKey: String? = null,
    val endpointHost: String,
    val endpointPort: Int,
    val allowedIps: List<String> = listOf("0.0.0.0/0", "::/0"),
    val persistentKeepalive: Int? = 25,
    val amneziaParams: AmneziaParams? = null,
    val rawConf: String = "",
    /**
     * Opcjonalny URI wyjścia VPS (np. `vless://<COUNTRY_UUID>@...`) dla trybu
     * Server-Side Chaining (wyjście Proton/WG realizowane po stronie VPS — zero kluczy WG na urządzeniu).
     */
    val vpsExitUri: String? = null,
    /**
     * Opcjonalny identyfikator źródła pakietu Auto-Config — umożliwia atomową podmianę
     * profili przy odświeżaniu tego samego pakietu bez naruszania profili z innych źródeł.
     */
    val bundleSource: String? = null,
) {
    val isServerChained: Boolean get() = !vpsExitUri.isNullOrBlank()
    val endpointDisplay: String
        get() {
            val bare = endpointHost.trim().removeSurrounding("[", "]")
            return if (bare.contains(':')) "[$bare]:$endpointPort" else "$bare:$endpointPort"
        }

    /** Rozpoznany kraj (działa również wstecznie dla wcześniej zapisanych profili). */
    val resolvedCountry: String
        get() = if (country.isNotBlank() && country != CountryCatalog.UNKNOWN_COUNTRY) {
            country
        } else {
            CountryCatalog.inferCountry(name)
        }

    /** Czysta nazwa wyświetlana w UI — sam kraj (np. "Polska", "Niemcy"), fallback na nazwę pliku. */
    val displayName: String
        get() = resolvedCountry.takeIf { it != CountryCatalog.UNKNOWN_COUNTRY } ?: name

    /** Flaga emoji odpowiadająca krajowi profilu (np. 🇵🇱, 🇩🇪, 🇨🇭). */
    val flagEmoji: String
        get() = CountryCatalog.flagForCountry(resolvedCountry, fallbackHint = name)

    /** Nazwa profilu z flagą, np. "🇵🇱 Polska". */
    val displayNameWithFlag: String
        get() = "$flagEmoji $displayName"

    /** Znormalizowana nazwa dostawcy wyświetlana w UI i diagnostyce (np. "Proton VPN", "Mysterium"). */
    val displayProvider: String
        get() = provider.trim().ifEmpty { "WireGuard" }

    /**
     * Nazwa wyświetlana profilu w kontekście całej listy:
     * - 1 profil w kraju -> samo "Polska"
     * - wiele profili w tym samym kraju od różnych dostawców -> "Polska • Proton VPN", "Polska • Mysterium"
     *   (numery #1, #2 dopisywane tylko przy zgodnym kraju i dostawcy, np. "Polska • Proton VPN #1")
     * - wiele profili w tym samym kraju od tego samego dostawcy -> "Polska #1", "Polska #2"
     */
    fun displayLabelIn(allProfiles: List<WireGuardProfile>): String {
        val sameCountry = allProfiles.filter { it.displayName == displayName }
        if (sameCountry.size <= 1) return displayName

        val distinctProviders = sameCountry.map { it.displayProvider.lowercase() }.distinct()
        if (distinctProviders.size > 1) {
            val sameCountryAndProvider = sameCountry.filter {
                it.displayProvider.equals(displayProvider, ignoreCase = true)
            }
            val base = "$displayName • $displayProvider"
            if (sameCountryAndProvider.size <= 1) return base
            val idx = sameCountryAndProvider.indexOfFirst { it.id == id }
            return if (idx >= 0) "$base #${idx + 1}" else base
        }

        val idx = sameCountry.indexOfFirst { it.id == id }
        return if (idx >= 0) "$displayName #${idx + 1}" else displayName
    }

    /** Nazwa profilu z flagą i ewentualnym dostawcą/numerem w kontekście całej listy. */
    fun displayLabelWithFlagIn(allProfiles: List<WireGuardProfile>): String =
        "$flagEmoji ${displayLabelIn(allProfiles)}"

    fun ipv4Address(): String =
        addresses.firstOrNull { !it.contains(':') }?.substringBefore('/') ?: "10.2.0.2"

    fun ipv4Cidr(): String =
        addresses.firstOrNull { !it.contains(':') }?.let { addr ->
            if (addr.contains('/')) addr else "$addr/32"
        } ?: "10.2.0.2/32"

    fun ipv6Cidr(): String? =
        addresses.firstOrNull { it.contains(':') }?.let { addr ->
            if (addr.contains('/')) addr else "$addr/128"
        }

    fun supportsIpv6(): Boolean = ipv6Cidr() != null

    val hasNativeAmneziaParams: Boolean get() = amneziaParams != null
}
