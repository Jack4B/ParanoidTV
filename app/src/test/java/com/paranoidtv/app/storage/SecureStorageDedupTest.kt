package com.paranoidtv.app.storage

import com.paranoidtv.app.config.WireGuardParser
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.model.WireGuardProfile
import com.paranoidtv.app.transfer.AutoConfigBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureStorageDedupTest {

    private val privKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    private val privKey2 = "DDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDD="
    private val pubKeyPl = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="
    private val pubKeyDe = "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC="

    private val vpsPlUri =
        "vless://11111111-1111-4111-8111-111111111111@203.0.113.10:443?encryption=none&security=reality&sni=www.youtube.com&pbk=KEY1&type=tcp#Polska"
    private val vpsPlUriAltQuery =
        "vless://11111111-1111-4111-8111-111111111111@203.0.113.10:443?encryption=none&security=reality&sni=www.cloudflare.com&pbk=KEY2&type=tcp#Polska2"
    private val vpsPlUriDifferentUuid =
        "vless://99999999-9999-4999-8999-999999999999@203.0.113.10:443?encryption=none&security=reality&sni=www.youtube.com&pbk=KEY1&type=tcp#Polska"

    private fun makeConf(pub: String, endpoint: String, priv: String = privKey): String = """
        [Interface]
        PrivateKey = $priv
        Address = 10.2.0.2/32
        [Peer]
        PublicKey = $pub
        Endpoint = $endpoint
    """.trimIndent()

    @Test
    fun removesDuplicatesByEndpointPublicKeyOrSuffixedName() {
        val pl1 = WireGuardParser.parse(makeConf(pubKeyPl, "185.159.157.10:51820"), "polska-PL-267.conf").getOrThrow()
        val de1 = WireGuardParser.parse(makeConf(pubKeyDe, "193.148.18.20:51820"), "wg-DE-539.conf").getOrThrow()
        val plDup = WireGuardParser.parse(makeConf(pubKeyPl, "185.159.157.10:51820"), "polska-PL-267 #2.conf").getOrThrow()
        val deDup = WireGuardParser.parse(makeConf(pubKeyDe, "193.148.18.20:51820"), "wg-DE-539 #2.conf").getOrThrow()

        val cleaned = SecureStorage.deduplicateProfiles(listOf(pl1, de1, plDup, deDup))
        assertEquals(2, cleaned.size)
        assertEquals(pl1.id, cleaned[0].id)
        assertEquals("Polska", cleaned[0].displayName)
        assertEquals(de1.id, cleaned[1].id)
        assertEquals("Niemcy", cleaned[1].displayName)
    }

    @Test
    fun wireGuardDoesNotMergeByNameCountryOrEndpointAlone() {
        // Ta sama nazwa, ten sam kraj i ten sam endpoint, ale różne klucze — muszą pozostać dwa profile!
        val wgA = WireGuardParser.parse(makeConf(pubKeyPl, "185.159.157.10:51820", priv = privKey), "Polska.conf").getOrThrow()
        val wgB = WireGuardParser.parse(makeConf(pubKeyPl, "185.159.157.10:51820", priv = privKey2), "Polska.conf").getOrThrow()
        val wgC = WireGuardParser.parse(makeConf(pubKeyDe, "185.159.157.10:51820", priv = privKey), "Polska.conf").getOrThrow()

        assertFalse(SecureStorage.isSameServerProfile(wgA, wgB))
        assertFalse(SecureStorage.isSameServerProfile(wgA, wgC))
        assertEquals(3, SecureStorage.deduplicateProfiles(listOf(wgA, wgB, wgC)).size)
    }

    @Test
    fun vpsNodeIdentityUsesCredentialHostPortAndNeverMergesWithWireGuard() {
        val vps1 = WireGuardProfile(
            id = "v1",
            name = "Polska",
            country = "Polska",
            privateKey = "",
            addresses = listOf("172.19.0.1/30"),
            publicKey = "",
            endpointHost = "203.0.113.10",
            endpointPort = 443,
            vpsExitUri = vpsPlUri,
        )
        val vps1SameTriple = vps1.copy(id = "v2", name = "InnaNazwa", vpsExitUri = vpsPlUriAltQuery)
        val vpsDifferentUuid = vps1.copy(id = "v3", vpsExitUri = vpsPlUriDifferentUuid)
        val wgSameName = WireGuardParser.parse(makeConf(pubKeyPl, "203.0.113.10:443"), "Polska.conf").getOrThrow()

        assertTrue(SecureStorage.isSameServerProfile(vps1, vps1SameTriple))
        assertFalse(SecureStorage.isSameServerProfile(vps1, vpsDifferentUuid))
        assertFalse(SecureStorage.isSameServerProfile(vps1, wgSameName))
        assertFalse(SecureStorage.isSameServerProfile(wgSameName, vps1))

        val deduped = SecureStorage.deduplicateProfiles(listOf(vps1, vps1SameTriple, vpsDifferentUuid, wgSameName))
        assertEquals(3, deduped.size)
    }

    @Test
    fun bundleRefreshReplacesOnlySameSourceAndKeepsManualProfiles() {
        val manual = WireGuardParser.parse(makeConf(pubKeyPl, "185.159.157.10:51820", priv = privKey), "Ręczny.conf").getOrThrow()
        val oldFromBundle = WireGuardProfile(
            id = "old-1",
            name = "Polska",
            country = "Polska",
            privateKey = "",
            addresses = listOf("172.19.0.1/30"),
            publicKey = "",
            endpointHost = "203.0.113.10",
            endpointPort = 443,
            vpsExitUri = vpsPlUri,
            bundleSource = "url:http://example.invalid/slot.pconf",
        )
        val initial = ParanoidSettingsState(profiles = listOf(manual, oldFromBundle), selectedProfileId = manual.id)

        // Odświeżenie tego samego pakietu z nowym UUID (rotacja kluczy)
        val rotatedNode = oldFromBundle.copy(id = "new-1", vpsExitUri = vpsPlUriDifferentUuid)
        val refreshed = SecureStorage.mergeBundleIntoState(
            currentState = initial,
            bundleSource = "url:http://example.invalid/slot.pconf",
            newProfiles = listOf(rotatedNode),
            vpsConfig = null,
            dohProvider = null,
            mtu = null,
            maskingMode = MaskingMode.CHAINING,
            accessStatusUrl = null,
            updateAccessStatusUrl = false,
        )

        assertEquals(2, refreshed.profiles.size)
        assertTrue(refreshed.profiles.any { it.id == manual.id })
        assertTrue(refreshed.profiles.any { it.vpsExitUri == vpsPlUriDifferentUuid })
        assertFalse(refreshed.profiles.any { it.vpsExitUri == vpsPlUri })
    }

    @Test
    fun invalidBundleFailsValidationCompletelyBeforeTouchingStorage() {
        val brokenBundle = AutoConfigBundle.DecodedBundle(
            name = "Uszkodzony",
            defaultMode = MaskingMode.CHAINING,
            defaultDoh = null,
            defaultMtu = null,
            vpsUri = null,
            profiles = listOf(
                "OK" to makeConf(pubKeyPl, "185.159.157.10:51820"),
                "BAD" to "[Interface]\nAddress = 10.0.0.1/32\n",
            ),
            vpsNodes = listOf(
                AutoConfigBundle.DecodedVpsNode("Polska", "PL", "Proton VPN", vpsPlUri),
            ),
        )

        val validated = AutoConfigBundle.validateBundle(brokenBundle, bundleSource = "url:http://example.invalid/x.pconf")
        assertTrue(validated.isFailure)
    }

    @Test
    fun fileOrClipboardBundleUsesBundleIdAndNeverDeletesOthersWhenBundleIdMissing() {
        val existingNodeA = WireGuardProfile(
            id = "a1",
            name = "Polska",
            country = "Polska",
            privateKey = "",
            addresses = listOf("172.19.0.1/30"),
            publicKey = "",
            endpointHost = "203.0.113.10",
            endpointPort = 443,
            vpsExitUri = vpsPlUri,
            bundleSource = "id:fixed-bundle-1",
        )
        val initial = ParanoidSettingsState(profiles = listOf(existingNodeA), selectedProfileId = existingNodeA.id)

        // 1. Pakiet z pliku/schowka BEZ bundle_id (mimo tej samej nazwy!) -> bundleSource == null, nie usuwa existingNodeA!
        val unnamedSourceBundle = AutoConfigBundle.DecodedBundle(
            name = "Pakiet Domowy",
            defaultMode = MaskingMode.CHAINING,
            defaultDoh = null,
            defaultMtu = null,
            vpsUri = null,
            profiles = emptyList(),
            vpsNodes = listOf(AutoConfigBundle.DecodedVpsNode("Polska", "PL", "Proton VPN", vpsPlUriDifferentUuid)),
            bundleId = null,
        )
        val validatedNoId = AutoConfigBundle.validateBundle(unnamedSourceBundle, bundleSource = null).getOrThrow()
        assertEquals(null, validatedNoId.bundleSource)
        val mergedNoId = SecureStorage.mergeBundleIntoState(
            currentState = initial,
            bundleSource = validatedNoId.bundleSource,
            newProfiles = validatedNoId.profiles,
            vpsConfig = validatedNoId.vpsConfig,
            dohProvider = null,
            mtu = null,
            maskingMode = validatedNoId.maskingMode,
            accessStatusUrl = null,
            updateAccessStatusUrl = false,
        )
        assertEquals(2, mergedNoId.profiles.size)
        assertTrue(mergedNoId.profiles.any { it.vpsExitUri == vpsPlUri })
        assertTrue(mergedNoId.profiles.any { it.vpsExitUri == vpsPlUriDifferentUuid })

        // 2. Pakiet z pliku/schowka ZE stałym bundle_id="fixed-bundle-1" -> podmienia tylko profile z tego bundle_id!
        val withIdBundle = unnamedSourceBundle.copy(bundleId = "fixed-bundle-1")
        val validatedWithId = AutoConfigBundle.validateBundle(withIdBundle, bundleSource = null).getOrThrow()
        assertEquals("id:fixed-bundle-1", validatedWithId.bundleSource)
        val mergedWithId = SecureStorage.mergeBundleIntoState(
            currentState = initial,
            bundleSource = validatedWithId.bundleSource,
            newProfiles = validatedWithId.profiles,
            vpsConfig = validatedWithId.vpsConfig,
            dohProvider = null,
            mtu = null,
            maskingMode = validatedWithId.maskingMode,
            accessStatusUrl = null,
            updateAccessStatusUrl = false,
        )
        assertEquals(1, mergedWithId.profiles.size)
        assertEquals(vpsPlUriDifferentUuid, mergedWithId.profiles[0].vpsExitUri)
        assertEquals("id:fixed-bundle-1", mergedWithId.profiles[0].bundleSource)
    }
}
