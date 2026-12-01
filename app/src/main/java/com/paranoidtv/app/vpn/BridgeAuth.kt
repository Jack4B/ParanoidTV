package com.paranoidtv.app.vpn

import com.paranoidtv.app.config.ParanoidConfigBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Losowe poświadczenia sesyjne (wyłącznie w RAM) dla lokalnego mostu AmneziaWG
 * na 127.0.0.127, aby żadna inna aplikacja na TV nie mogła podpiąć się pod lokalny port SOCKS5.
 */
object BridgeAuth {
    private val random = SecureRandom()

    val username: String by lazy { randomHex(8) }
    val password: String by lazy { randomHex(24) }

    private fun randomHex(bytes: Int): String =
        ByteArray(bytes).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    fun applyToSingbox(jsonText: String): String {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return jsonText
        val outbounds = root.optJSONArray("outbounds") ?: return jsonText
        var changed = false
        for (i in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(i) ?: continue
            if (outbound.optString("server") != ParanoidConfigBuilder.BRIDGE_HOST) continue
            if (outbound.optString("type") == "socks" && outbound.optString("username").isEmpty()) {
                outbound.put("username", username)
                outbound.put("password", password)
                changed = true
            }
        }
        return if (changed) root.toString() else jsonText
    }

    fun applyToWgSidecar(jsonText: String, bootstrapDnsIps: List<String>): String {
        val root = JSONObject(jsonText)
        val endpoints = root.optJSONArray("endpoints") ?: return jsonText
        for (i in 0 until endpoints.length()) {
            val endpoint = endpoints.optJSONObject(i) ?: continue
            if (endpoint.optString("username").isEmpty()) {
                endpoint.put("username", username)
                endpoint.put("password", password)
            }
        }
        if (!root.has("dns") && bootstrapDnsIps.isNotEmpty()) {
            root.put("dns", JSONArray(bootstrapDnsIps))
        }
        return root.toString()
    }
}
