package com.paranoidtv.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class VpsProtocol(val label: String) {
    VLESS_REALITY("VLESS + Reality"),
    HYSTERIA2("Hysteria2"),
    SHADOWSOCKS("Shadowsocks"),
}

@Serializable
data class VpsConfig(
    val protocol: VpsProtocol,
    val label: String = "Własny VPS",
    val host: String,
    val port: Int = 443,
    val credential: String,
    val sni: String = "www.microsoft.com",
    val publicKey: String = "",
    val shortId: String = "",
    val fingerprint: String = "chrome",
    val flow: String = "xtls-rprx-vision",
    val obfsType: String = "",
    val obfsPassword: String = "",
    val ssMethod: String = "2022-blake3-aes-128-gcm",
    val insecure: Boolean = false,
    val rawUri: String = "",
) {
    val endpointDisplay: String
        get() {
            val bare = host.trim().removeSurrounding("[", "]")
            return if (bare.contains(':')) "[$bare]:$port" else "$bare:$port"
        }
}
