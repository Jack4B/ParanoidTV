package com.paranoidtv.app

import com.paranoidtv.app.config.ParanoidConfigBuilder
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.model.WireGuardProfile
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.transfer.AutoConfigBundle
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerChainingTest {

    private val plUri =
        "vless://11111111-1111-4111-8111-111111111111@203.0.113.10:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.youtube.com&fp=chrome&pbk=TESTKEY123&sid=abcd1234&type=tcp#Polska"
    private val beUri =
        "vless://22222222-2222-4222-8222-222222222222@203.0.113.10:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.youtube.com&fp=chrome&pbk=TESTKEY123&sid=abcd1234&type=tcp#Belgia"
    private val adUri =
        "vless://33333333-3333-4333-8333-333333333333@203.0.113.10:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.youtube.com&fp=chrome&pbk=TESTKEY123&sid=abcd1234&type=tcp#Andora"

    @Test
    fun encryptedServerChainingBundleDecodesVpsNodesWithoutWgKeys() {
        val plain = """
            {
              "paranoid_bundle": 1,
              "name": "Pakiet TEST",
              "default_mode": "chaining",
              "default_doh": "cloudflare",
              "default_mtu": 1280,
              "vps_uri": "$plUri",
              "profiles": [],
              "vps_nodes": [
                {"name": "Polska", "country_code": "PL", "provider": "Proton VPN", "uri": "$plUri"},
                {"name": "Belgia", "country_code": "BE", "provider": "Proton VPN", "uri": "$beUri"},
                {"name": "Andora", "country_code": "AD", "provider": "Proton VPN", "uri": "$adUri"}
              ]
            }
        """.trimIndent()

        val encrypted = AutoConfigBundle.encryptEnvelope(plain, "TESTCODE")
        val decoded = AutoConfigBundle.decodeBundle(encrypted, "testcode").getOrThrow()

        assertEquals(0, decoded.profiles.size)
        assertEquals(3, decoded.vpsNodes.size)
        assertEquals("PL", decoded.vpsNodes[0].countryCode)
        assertEquals("AD", decoded.vpsNodes[2].countryCode)
        assertEquals(MaskingMode.CHAINING, decoded.defaultMode)
    }

    @Test
    fun configBuilderEmitsSingleVlessOutboundForServerChainedCountry() {
        val profile = WireGuardProfile(
            id = "p-be",
            name = "Belgia",
            provider = "Proton VPN",
            country = "Belgia",
            privateKey = "",
            addresses = listOf("172.19.0.1/30"),
            publicKey = "",
            endpointHost = "203.0.113.10",
            endpointPort = 443,
            vpsExitUri = beUri,
        )

        val generated = ParanoidConfigBuilder.build(
            profile = profile,
            options = ParanoidConfigBuilder.Options(maskingMode = MaskingMode.CHAINING),
        ).getOrThrow()

        val root = JSONObject(generated.singboxJson)
        assertFalse("Server-chained mode must not emit local WireGuard endpoints", root.has("endpoints"))
        assertEquals("vps-chain-exit", generated.activeOutboundTag)

        val outbounds = root.getJSONArray("outbounds")
        var foundUuid = ""
        for (i in 0 until outbounds.length()) {
            val o = outbounds.getJSONObject(i)
            if (o.optString("tag") == "vps-chain-exit") {
                foundUuid = o.optString("uuid")
            }
        }
        assertEquals("22222222-2222-4222-8222-222222222222", foundUuid)

        // Switching to OFF (raw WireGuard) on a server-chained profile fails safely instead of crashing
        val rawWgAttempt = ParanoidConfigBuilder.build(
            profile = profile,
            options = ParanoidConfigBuilder.Options(maskingMode = MaskingMode.OFF),
        )
        assertTrue(rawWgAttempt.isFailure)
    }

    @Test
    fun deduplicateKeepsMultipleServerChainedCountriesSharingSameVpsEndpoint() {
        val pl = WireGuardProfile("1", "Polska", "Proton VPN", "Polska", "", listOf("172.19.0.1/30"), emptyList(), null, "", null, "203.0.113.10", 443, vpsExitUri = plUri)
        val be = WireGuardProfile("2", "Belgia", "Proton VPN", "Belgia", "", listOf("172.19.0.1/30"), emptyList(), null, "", null, "203.0.113.10", 443, vpsExitUri = beUri)
        val ad = WireGuardProfile("3", "Andora", "Proton VPN", "Andora", "", listOf("172.19.0.1/30"), emptyList(), null, "", null, "203.0.113.10", 443, vpsExitUri = adUri)
        val plDup = pl.copy(id = "4")

        val deduped = SecureStorage.deduplicateProfiles(listOf(pl, be, ad, plDup))
        assertEquals(3, deduped.size)
        assertEquals(listOf("Polska", "Belgia", "Andora"), deduped.map { it.name })
    }
}
