package com.paranoidtv.app.config

import com.paranoidtv.app.model.DohProvider
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.model.VpsConfig
import com.paranoidtv.app.model.VpsProtocol
import com.paranoidtv.app.model.WireGuardProfile
import com.paranoidtv.app.vpn.BridgeAuth
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParanoidConfigBuilderTest {

    private val sampleProfile = WireGuardProfile(
        id = "p1",
        name = "Proton PL #1",
        provider = "Proton VPN",
        country = "Polska",
        privateKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        addresses = listOf("10.2.0.2/32"),
        publicKey = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=",
        endpointHost = "185.159.157.10",
        endpointPort = 51820,
    )

    private val sampleRealityVps = VpsConfig(
        protocol = VpsProtocol.VLESS_REALITY,
        label = "VPS DE",
        host = "203.0.113.10",
        port = 443,
        credential = "11111111-2222-3333-4444-555555555555",
        sni = "www.microsoft.com",
        publicKey = "RealityPubKey",
        shortId = "ab12",
    )

    private val sampleHy2Vps = VpsConfig(
        protocol = VpsProtocol.HYSTERIA2,
        label = "VPS Hy2",
        host = "203.0.113.20",
        port = 8443,
        credential = "pass123",
        sni = "cdn.example.com",
        obfsType = "salamander",
        obfsPassword = "obfsp",
    )

    @Test
    fun buildsPureWireGuardWithDohAndIpv6BlockAndNoDiskCache() {
        val gen = ParanoidConfigBuilder.build(
            profile = sampleProfile,
            options = ParanoidConfigBuilder.Options(
                maskingMode = MaskingMode.OFF,
                dohProvider = DohProvider.QUAD9,
                mtu = 1280,
                blockIpv6 = true,
            ),
        ).getOrThrow()

        assertNull(gen.wgBridgeJson)
        val root = JSONObject(gen.singboxJson)

        // Zero disk cache_file
        assertFalse(root.has("experimental"))

        // DNS: Quad9 DoH through tunnel + IP bootstrap direct with TLS SNI
        val dns = root.getJSONObject("dns")
        assertEquals("ipv4_only", dns.getString("strategy"))
        val servers = dns.getJSONArray("servers")
        assertEquals("https", servers.getJSONObject(0).getString("type"))
        assertEquals("9.9.9.9", servers.getJSONObject(0).getString("server"))
        assertEquals("dns.quad9.net", servers.getJSONObject(0).getJSONObject("tls").getString("server_name"))
        assertEquals("select", servers.getJSONObject(0).getString("detour"))
        assertEquals("9.9.9.9", servers.getJSONObject(1).getString("server"))
        assertEquals("dns.quad9.net", servers.getJSONObject(1).getJSONObject("tls").getString("server_name"))

        // Route: hijack-dns + IPv6 reject
        val rules = root.getJSONObject("route").getJSONArray("rules")
        val ruleStrings = (0 until rules.length()).map { rules.getJSONObject(it).toString() }
        assertTrue(ruleStrings.any { it.contains("\"hijack-dns\"") })
        assertTrue(ruleStrings.any { it.contains("\"ip_version\":6") && it.contains("\"reject\"") })

        // Endpoint: native sing-box 1.11+ wireguard endpoint with MTU 1280
        val endpoints = root.getJSONArray("endpoints")
        val wg = (0 until endpoints.length())
            .map { endpoints.getJSONObject(it) }
            .first { it.getString("type") == "wireguard" }
        assertEquals("wg-direct", wg.getString("tag"))
        assertEquals(1280, wg.getInt("mtu"))
        val peer = wg.getJSONArray("peers").getJSONObject(0)
        assertEquals("185.159.157.10", peer.getString("address"))
        assertEquals(51820, peer.getInt("port"))
    }

    @Test
    fun buildsAmneziaWgModeWithSidecarAndBridgeAuth() {
        val gen = ParanoidConfigBuilder.build(
            profile = sampleProfile,
            options = ParanoidConfigBuilder.Options(
                maskingMode = MaskingMode.AMNEZIA_WG,
                dohProvider = DohProvider.MULLVAD,
                mtu = 1280,
                wgBridgePort = 34567,
            ),
        ).getOrThrow()

        assertNotNull(gen.wgBridgeJson)
        val securedSidecar = BridgeAuth.applyToWgSidecar(gen.wgBridgeJson!!, listOf("194.242.2.2"))
        val sidecarJson = JSONObject(securedSidecar)
        val endpoint = sidecarJson.getJSONArray("endpoints").getJSONObject(0)
        assertEquals(34567, endpoint.getInt("port"))
        assertTrue(endpoint.getString("ini").contains("Jc = 4"))
        assertTrue(endpoint.getString("ini").contains("Jmin = 40"))
        assertTrue(endpoint.getString("ini").contains("Jmax = 70"))
        assertTrue(endpoint.getString("username").isNotEmpty())
        assertTrue(endpoint.getString("password").isNotEmpty())
        assertEquals("194.242.2.2", sidecarJson.getJSONArray("dns").getString(0))

        val securedSingbox = BridgeAuth.applyToSingbox(gen.singboxJson)
        val outbounds = JSONObject(securedSingbox).getJSONArray("outbounds")
        val socks = (0 until outbounds.length())
            .map { outbounds.getJSONObject(it) }
            .first { it.getString("type") == "socks" }
        assertEquals("127.0.0.127", socks.getString("server"))
        assertEquals(34567, socks.getInt("server_port"))
        assertEquals("lo", socks.getString("bind_interface"))
        assertEquals(BridgeAuth.username, socks.getString("username"))
        assertEquals(BridgeAuth.password, socks.getString("password"))
    }

    @Test
    fun amneziaWgForcesIpv4OnlyEvenWhenProfileContainsIpv6Address() {
        val dualStackProton = sampleProfile.copy(
            addresses = listOf("10.2.0.2/32", "2a07:b944::2:2/128"),
        )
        val gen = ParanoidConfigBuilder.build(
            profile = dualStackProton,
            options = ParanoidConfigBuilder.Options(
                maskingMode = MaskingMode.AMNEZIA_WG,
                blockIpv6 = false,
            ),
        ).getOrThrow()

        val root = JSONObject(gen.singboxJson)
        assertEquals("ipv4_only", root.getJSONObject("dns").getString("strategy"))
        assertTrue(root.getJSONObject("dns").getBoolean("optimistic"))
        val tunAddrs = root.getJSONArray("inbounds").getJSONObject(0).getJSONArray("address")
        assertEquals(2, tunAddrs.length())
        assertEquals(ParanoidConfigBuilder.TUN_IPV4, tunAddrs.getString(0))
        val rules = root.getJSONObject("route").getJSONArray("rules")
        val ruleStrings = (0 until rules.length()).map { rules.getJSONObject(it).toString() }
        assertTrue(ruleStrings.any { it.contains("\"ip_version\":6") && it.contains("\"reject\"") })
    }

    @Test
    fun buildsVlessRealityAndHysteria2Modes() {
        val reality = ParanoidConfigBuilder.build(
            profile = null,
            options = ParanoidConfigBuilder.Options(
                maskingMode = MaskingMode.VLESS_REALITY,
                vpsConfig = sampleRealityVps,
            ),
        ).getOrThrow()
        val vlessOut = JSONObject(reality.singboxJson).getJSONArray("outbounds").let { arr ->
            (0 until arr.length()).map { arr.getJSONObject(it) }.first { it.getString("type") == "vless" }
        }
        assertEquals("www.microsoft.com", vlessOut.getJSONObject("tls").getString("server_name"))
        assertEquals("RealityPubKey", vlessOut.getJSONObject("tls").getJSONObject("reality").getString("public_key"))

        val hy2 = ParanoidConfigBuilder.build(
            profile = null,
            options = ParanoidConfigBuilder.Options(
                maskingMode = MaskingMode.HYSTERIA2,
                vpsConfig = sampleHy2Vps,
            ),
        ).getOrThrow()
        val hy2Out = JSONObject(hy2.singboxJson).getJSONArray("outbounds").let { arr ->
            (0 until arr.length()).map { arr.getJSONObject(it) }.first { it.getString("type") == "hysteria2" }
        }
        assertEquals("salamander", hy2Out.getJSONObject("obfs").getString("type"))
    }

    @Test
    fun buildsChainingVpsToProtonWireGuardWithDetour() {
        val chained = ParanoidConfigBuilder.build(
            profile = sampleProfile,
            options = ParanoidConfigBuilder.Options(
                maskingMode = MaskingMode.CHAINING,
                vpsConfig = sampleRealityVps,
            ),
        ).getOrThrow()

        val root = JSONObject(chained.singboxJson)
        val outbounds = root.getJSONArray("outbounds")
        val vpsHop = (0 until outbounds.length())
            .map { outbounds.getJSONObject(it) }
            .first { it.getString("tag") == "vps-hop" }
        val endpoints = root.getJSONArray("endpoints")
        val protonExit = (0 until endpoints.length())
            .map { endpoints.getJSONObject(it) }
            .first { it.getString("tag") == "proton-exit" }

        assertEquals("vless", vpsHop.getString("type"))
        assertEquals("wireguard", protonExit.getString("type"))
        assertEquals("vps-hop", protonExit.getString("detour"))
    }

    @Test
    fun failsCleanlyWhenRequiredVpsIsMissing() {
        val result = ParanoidConfigBuilder.build(
            profile = sampleProfile,
            options = ParanoidConfigBuilder.Options(
                maskingMode = MaskingMode.CHAINING,
                vpsConfig = null,
            ),
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun mtuPrecedenceUsesUserOverrideThenProfileMtuThenDefault1280() {
        val profileWith1420 = sampleProfile.copy(mtu = 1420)

        // 1. Profil z MTU 1420 i domyślne Options() -> endpoint WireGuard i TUN z mtu 1420
        val fromProfile = ParanoidConfigBuilder.build(
            profile = profileWith1420,
            options = ParanoidConfigBuilder.Options(),
        ).getOrThrow()
        val rootFromProfile = JSONObject(fromProfile.singboxJson)
        val wgFromProfile = rootFromProfile.getJSONArray("endpoints").getJSONObject(0)
        assertEquals(1420, wgFromProfile.getInt("mtu"))
        assertEquals(1420, rootFromProfile.getJSONArray("inbounds").getJSONObject(0).getInt("mtu"))

        // 2. Ręczne ustawienie użytkownika ma pierwszeństwo przed MTU z profilu
        val fromUser = ParanoidConfigBuilder.build(
            profile = profileWith1420,
            options = ParanoidConfigBuilder.Options(mtu = 1320),
        ).getOrThrow()
        val wgFromUser = JSONObject(fromUser.singboxJson).getJSONArray("endpoints").getJSONObject(0)
        assertEquals(1320, wgFromUser.getInt("mtu"))

        // 3. Brak ręcznego MTU i brak MTU w profilu -> domyślne MTU pakietu
        val fromBundle = ParanoidConfigBuilder.build(
            profile = sampleProfile.copy(mtu = null),
            options = ParanoidConfigBuilder.Options(bundleDefaultMtu = 1360),
        ).getOrThrow()
        val wgFromBundle = JSONObject(fromBundle.singboxJson).getJSONArray("endpoints").getJSONObject(0)
        assertEquals(1360, wgFromBundle.getInt("mtu"))

        // 4. Profil .conf z MTU 1420 ma pierwszeństwo przed default_mtu z pakietu (1360)
        val profileOverBundle = ParanoidConfigBuilder.build(
            profile = profileWith1420,
            options = ParanoidConfigBuilder.Options(bundleDefaultMtu = 1360),
        ).getOrThrow()
        val wgProfileOverBundle = JSONObject(profileOverBundle.singboxJson).getJSONArray("endpoints").getJSONObject(0)
        assertEquals(1420, wgProfileOverBundle.getInt("mtu"))

        // 5. Brak ręcznego MTU, brak MTU w profilu i brak default_mtu pakietu -> domyślne 1280
        val fromDefault = ParanoidConfigBuilder.build(
            profile = sampleProfile.copy(mtu = null),
            options = ParanoidConfigBuilder.Options(),
        ).getOrThrow()
        val wgFromDefault = JSONObject(fromDefault.singboxJson).getJSONArray("endpoints").getJSONObject(0)
        assertEquals(1280, wgFromDefault.getInt("mtu"))
    }

    @Test
    fun bundleDefaultMtuDoesNotOverwriteManualMtuInStorage() {
        val initialAuto = com.paranoidtv.app.storage.ParanoidSettingsState(manualMtu = null)
        val afterBundle = com.paranoidtv.app.storage.SecureStorage.mergeBundleIntoState(
            currentState = initialAuto,
            bundleSource = "bundle-1",
            newProfiles = listOf(sampleProfile.copy(mtu = null)),
            vpsConfig = null,
            dohProvider = null,
            mtu = 1360,
            maskingMode = MaskingMode.OFF,
            accessStatusUrl = null,
            updateAccessStatusUrl = false,
        )
        assertNull(afterBundle.manualMtu)
        assertEquals(1360, afterBundle.bundleDefaultMtu)
        assertEquals(1360, afterBundle.effectiveMtuFor(sampleProfile.copy(mtu = null)))
        assertEquals(1420, afterBundle.effectiveMtuFor(sampleProfile.copy(mtu = 1420)))

        // Ręczne MTU użytkownika (1300) musi pozostać nienaruszone po imporcie pakietu z default_mtu=1360
        val initialManual = com.paranoidtv.app.storage.ParanoidSettingsState(manualMtu = 1300, mtu = 1300)
        val afterBundleManual = com.paranoidtv.app.storage.SecureStorage.mergeBundleIntoState(
            currentState = initialManual,
            bundleSource = "bundle-1",
            newProfiles = listOf(sampleProfile.copy(mtu = 1420)),
            vpsConfig = null,
            dohProvider = null,
            mtu = 1360,
            maskingMode = MaskingMode.OFF,
            accessStatusUrl = null,
            updateAccessStatusUrl = false,
        )
        assertEquals(1300, afterBundleManual.manualMtu)
        assertEquals(1360, afterBundleManual.bundleDefaultMtu)
        assertEquals(1300, afterBundleManual.effectiveMtuFor(sampleProfile.copy(mtu = 1420)))
    }

    @Test
    fun formatsIpv6EndpointWithBracketsInAmneziaIniAndDisplay() {
        val ipv6Profile = sampleProfile.copy(
            endpointHost = "2001:db8::1",
            endpointPort = 51820,
        )
        assertEquals("[2001:db8::1]:51820", ipv6Profile.endpointDisplay)
        val ini = ParanoidConfigBuilder.buildAmneziaIni(ipv6Profile, 1280, DohProvider.QUAD9)
        assertTrue(ini.contains("Endpoint = [2001:db8::1]:51820"))
    }
}
