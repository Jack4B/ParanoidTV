package com.paranoidtv.app.model

import com.paranoidtv.app.storage.InMemorySharedPreferences
import com.paranoidtv.app.storage.ParanoidSettingsState
import com.paranoidtv.app.storage.SecureStorage
import com.paranoidtv.app.transfer.AutoConfigBundle
import com.paranoidtv.app.vpn.ParanoidVpnService
import com.paranoidtv.app.vpn.TunnelDiagnostics
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderLabelAndDiagnosticsTest {

    private fun sampleProfile(
        id: String,
        name: String,
        country: String,
        provider: String,
        vpsExitUri: String? = null,
        bundleSource: String? = null,
    ): WireGuardProfile = WireGuardProfile(
        id = id,
        name = name,
        provider = provider,
        country = country,
        privateKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        addresses = listOf("10.2.0.2/32"),
        publicKey = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=",
        endpointHost = "203.0.113.10",
        endpointPort = if (vpsExitUri != null) 443 else 51820,
        vpsExitUri = vpsExitUri,
        bundleSource = bundleSource,
    )

    @Test
    fun singleProfileInCountryShowsOnlyCountryName() {
        val pl = sampleProfile(id = "1", name = "Polska", country = "Polska", provider = "Proton VPN")
        val de = sampleProfile(id = "2", name = "Niemcy", country = "Niemcy", provider = "Mysterium")
        val all = listOf(pl, de)

        assertEquals("Polska", pl.displayLabelIn(all))
        assertEquals("🇵🇱 Polska", pl.displayLabelWithFlagIn(all))
        assertEquals("Niemcy", de.displayLabelIn(all))
        assertEquals("🇩🇪 Niemcy", de.displayLabelWithFlagIn(all))
    }

    @Test
    fun differentProvidersInSameCountryShowProviderWithoutNumbers() {
        val plProton = sampleProfile(id = "p1", name = "Polska", country = "Polska", provider = "Proton VPN")
        val plMyst = sampleProfile(id = "m1", name = "Polska", country = "Polska", provider = "Mysterium")
        val deProton = sampleProfile(id = "d1", name = "Niemcy", country = "Niemcy", provider = "Proton VPN")
        val all = listOf(plProton, plMyst, deProton)

        assertEquals("Polska • Proton VPN", plProton.displayLabelIn(all))
        assertEquals("🇵🇱 Polska • Proton VPN", plProton.displayLabelWithFlagIn(all))
        assertEquals("Polska • Mysterium", plMyst.displayLabelIn(all))
        assertEquals("🇵🇱 Polska • Mysterium", plMyst.displayLabelWithFlagIn(all))
        assertEquals("Niemcy", deProton.displayLabelIn(all))
    }

    @Test
    fun twoProfilesOfSameProviderInSameCountryAreNumberedWithoutProviderSuffix() {
        val pl1 = sampleProfile(id = "p1", name = "Polska", country = "Polska", provider = "Proton VPN")
        val pl2 = sampleProfile(id = "p2", name = "Polska", country = "Polska", provider = "Proton VPN")
        val all = listOf(pl1, pl2)

        assertEquals("Polska #1", pl1.displayLabelIn(all))
        assertEquals("Polska #2", pl2.displayLabelIn(all))
    }

    @Test
    fun mixedDuplicateProviderAndSecondProviderNumbersOnlyDuplicateProvider() {
        val plProton1 = sampleProfile(id = "p1", name = "Polska", country = "Polska", provider = "Proton VPN")
        val plProton2 = sampleProfile(id = "p2", name = "Polska", country = "Polska", provider = "Proton VPN")
        val plMyst = sampleProfile(id = "m1", name = "Polska", country = "Polska", provider = "Mysterium")
        val all = listOf(plProton1, plProton2, plMyst)

        assertEquals("Polska • Proton VPN #1", plProton1.displayLabelIn(all))
        assertEquals("Polska • Proton VPN #2", plProton2.displayLabelIn(all))
        assertEquals("Polska • Mysterium", plMyst.displayLabelIn(all))
    }

    @Test
    fun bundleRefreshPreservesBothProvidersInSameCountryAndConsistentLabels() {
        SecureStorage.initForTest(InMemorySharedPreferences())
        val code = "9H4K7M2P8Q5R"
        val protonUri = "vless://11111111-1111-1111-1111-111111111111@203.0.113.10:443?security=reality&sni=www.youtube.com&pbk=TestPubKey&type=tcp#Polska"
        val mystUri = "vless://22222222-2222-2222-2222-222222222222@203.0.113.10:443?security=reality&sni=www.youtube.com&pbk=TestPubKey&type=tcp#Polska-Mysterium"
        val deUri = "vless://33333333-3333-3333-3333-333333333333@203.0.113.10:443?security=reality&sni=www.youtube.com&pbk=TestPubKey&type=tcp#Niemcy"

        fun makeBundle(mystProvider: String): String {
            val plain = JSONObject().apply {
                put("paranoid_bundle", 1)
                put("bundle_id", "owner-bundle-stable-id")
                put("name", "Pakiet Testowy")
                put("default_mode", "chaining")
                put("default_doh", "cloudflare")
                put("vps_uri", protonUri)
                put(
                    "vps_nodes",
                    JSONArray()
                        .put(JSONObject().put("name", "Polska").put("country_code", "PL").put("provider", "Proton VPN").put("uri", protonUri))
                        .put(JSONObject().put("name", "Niemcy").put("country_code", "DE").put("provider", "Proton VPN").put("uri", deUri))
                        .put(JSONObject().put("name", "Polska").put("country_code", "PL").put("provider", mystProvider).put("uri", mystUri)),
                )
            }.toString()
            return AutoConfigBundle.encryptEnvelope(plain, code)
        }

        // 1. Pierwszy import
        assertTrue(AutoConfigBundle.importBundlePayload(makeBundle("Mysterium"), passphrase = code).isSuccess)
        val first = SecureStorage.current.profiles
        assertEquals(3, first.size)
        assertEquals(
            listOf("Polska • Proton VPN", "Niemcy", "Polska • Mysterium"),
            first.map { it.displayLabelIn(first) },
        )

        // Wybierz profil Mysterium jako aktywny i odśwież pakiet (ten sam bundle_id)
        val mystId = first.last().id
        SecureStorage.selectProfile(mystId)

        // 2. Odświeżenie tego samego pakietu (zero duplikatów, etykiety i wybór zachowane)
        assertTrue(AutoConfigBundle.importBundlePayload(makeBundle("Mysterium"), passphrase = code).isSuccess)
        val refreshed = SecureStorage.current.profiles
        assertEquals(3, refreshed.size)
        assertEquals(
            listOf("Polska • Proton VPN", "Niemcy", "Polska • Mysterium"),
            refreshed.map { it.displayLabelIn(refreshed) },
        )
        assertEquals(mystId, SecureStorage.current.selectedProfileId)
        assertEquals(
            "Połączono • Polska • Mysterium",
            ParanoidVpnService.formatConnectedNotificationText(
                "Połączono",
                SecureStorage.current.activeProfile?.displayLabelIn(refreshed),
            ),
        )
    }

    @Test
    fun tunnelDiagnosticsUsesActiveProfileProviderInsteadOfHardcodedProton() {
        val vps = VpsConfig(
            protocol = VpsProtocol.VLESS_REALITY,
            label = "Oracle",
            host = "203.0.113.10",
            port = 443,
            credential = "11111111-1111-1111-1111-111111111111",
            sni = "www.youtube.com",
        )
        val mystServerChained = sampleProfile(
            id = "m1",
            name = "Polska",
            country = "Polska",
            provider = "Mysterium",
            vpsExitUri = "vless://22222222-2222-2222-2222-222222222222@203.0.113.10:443?security=reality&pbk=Key&type=tcp#PL",
        )
        val protonServerChained = sampleProfile(
            id = "p1",
            name = "Polska",
            country = "Polska",
            provider = "Proton VPN",
            vpsExitUri = "vless://11111111-1111-1111-1111-111111111111@203.0.113.10:443?security=reality&pbk=Key&type=tcp#PL",
        )
        val wgClientChained = sampleProfile(
            id = "w1",
            name = "Polska",
            country = "Polska",
            provider = "WireGuard",
            vpsExitUri = null,
        )

        assertEquals(
            "Server Chaining (VPS → Mysterium) • SNI: www.youtube.com",
            TunnelDiagnostics.formatChainingAntiDpiDetail(
                ParanoidSettingsState(
                    profiles = listOf(mystServerChained),
                    selectedProfileId = mystServerChained.id,
                    vpsConfig = vps,
                    maskingMode = MaskingMode.CHAINING,
                ),
            ),
        )
        assertEquals(
            "Server Chaining (VPS → Proton VPN) • SNI: www.youtube.com",
            TunnelDiagnostics.formatChainingAntiDpiDetail(
                ParanoidSettingsState(
                    profiles = listOf(protonServerChained),
                    selectedProfileId = protonServerChained.id,
                    vpsConfig = vps,
                    maskingMode = MaskingMode.CHAINING,
                ),
            ),
        )
        assertEquals(
            "Chaining (VPS → WireGuard) • SNI: www.youtube.com",
            TunnelDiagnostics.formatChainingAntiDpiDetail(
                ParanoidSettingsState(
                    profiles = listOf(wgClientChained),
                    selectedProfileId = wgClientChained.id,
                    vpsConfig = vps,
                    maskingMode = MaskingMode.CHAINING,
                ),
            ),
        )
    }
}
