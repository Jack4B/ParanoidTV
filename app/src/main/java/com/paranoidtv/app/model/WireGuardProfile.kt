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
) {
    val endpointDisplay: String get() = "$endpointHost:$endpointPort"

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
