package com.paranoidtv.app.transfer

import com.paranoidtv.app.model.DohProvider
import com.paranoidtv.app.model.MaskingMode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoConfigBundleTest {

    private val validPrivateKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    private val validPublicKey = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="

    @Test
    fun encryptsAndDecryptsBundleWithAccessCode() {
        val sampleConf1 = """
            [Interface]
            PrivateKey = $validPrivateKey
            Address = 10.2.0.2/32
            [Peer]
            PublicKey = $validPublicKey
            Endpoint = 185.159.157.10:51820
        """.trimIndent()
        val sampleConf2 = """
            [Interface]
            PrivateKey = $validPrivateKey
            Address = 10.2.0.2/32
            [Peer]
            PublicKey = $validPublicKey
            Endpoint = 149.88.24.180:51820
        """.trimIndent()

        val plain = JSONObject().apply {
            put("paranoid_bundle", 1)
            put("name", "Pakiet Testowy")
            put("default_mode", "chaining")
            put("default_doh", "cloudflare")
            put("default_mtu", 1280)
            put(
                "vps_uri",
                "vless://11111111-2222-3333-4444-555555555555@203.0.113.10:443?security=reality&sni=www.youtube.com&pbk=TestPubKey&sid=ab12cd34&fp=chrome&flow=xtls-rprx-vision#Oracle-Reality",
            )
            put(
                "profiles",
                JSONArray()
                    .put(JSONObject().put("name", "Proton PL Test").put("conf", sampleConf1))
                    .put(JSONObject().put("name", "Proton DE Test").put("conf", sampleConf2)),
            )
        }.toString()

        val encrypted = AutoConfigBundle.encryptEnvelope(plain, "TESTCODE")
        assertTrue(AutoConfigBundle.looksLikeBundleJson(encrypted))

        val decoded = AutoConfigBundle.decodeBundle(encrypted, passphrase = "TESTCODE").getOrThrow()
        assertEquals("Pakiet Testowy", decoded.name)
        assertEquals(MaskingMode.CHAINING, decoded.defaultMode)
        assertEquals(DohProvider.CLOUDFLARE, decoded.defaultDoh)
        assertEquals(1280, decoded.defaultMtu)
        assertEquals(2, decoded.profiles.size)
        assertEquals("Proton PL Test", decoded.profiles[0].first)
        assertTrue(decoded.vpsUri!!.startsWith("vless://"))

        // Wrong password must fail cleanly
        val bad = AutoConfigBundle.decodeBundle(encrypted, passphrase = "WRONG")
        assertTrue(bad.isFailure)
    }

    @Test
    fun slotFileNameIsDeterministicAndCaseInsensitive() {
        val a = AutoConfigBundle.slotFileName("testcode")
        val b = AutoConfigBundle.slotFileName("  TESTCODE ")
        assertEquals(a, b)
        assertTrue(a.endsWith(".pconf"))
        assertEquals(22, a.length) // 16 hex + ".pconf"
    }

    @Test
    fun parsesParanoidDeepLinkWithFragmentPassphrase() {
        val target = AutoConfigBundle.parseTarget("paranoid://203.0.113.10:8443/abc.pconf#TESTCODE").getOrThrow()
        assertEquals("http://203.0.113.10:8443/abc.pconf", target.httpUrl)
        assertEquals("TESTCODE", target.passphrase)
    }

    @Test
    fun sharedV2VectorMatchesPythonGeneratorExactly() {
        val code = "9H4K7M2P8Q5R"
        val expectedSlot = "e923dba6548665e5.pconf"
        assertEquals(expectedSlot, AutoConfigBundle.slotFileName(code))
        assertEquals(expectedSlot, AutoConfigBundle.slotFileName("  ${code.lowercase()} "))

        // Koperta wygenerowana przez Pythona (scripts/test_autoconfig_bundle.py) z 600 000 iteracjami PBKDF2
        val pythonEnvelope = JSONObject().apply {
            put("v", 2)
            put("alg", "aes-256-gcm")
            put("salt", "AAECAwQFBgcICQoLDA0ODw==")
            put("iv", "EBESExQVFhcYGRob")
            put(
                "ct",
                "GL5n35covuj8rClmvR9M49WH/msU0Y+zEhYDl2U5XAXGAiO+abDQTUBZUxteDCmZp2L0iHyacJHm4HCL" +
                    "iAaIK5vYT3qIX1futEZnk9M+FQOupLpL/qTmcZ6yaF9cmsQ3DWQEEmIoxb2n8PQLqjSc8t0o54hRWZVe" +
                    "7Pc3NzbtzgSDbaXZv5lmedD6VVT+fqcSXSU9/Clf0xAXllfpNBy/1aFaWL9jlJFi40VF/LSchcCUk79E" +
                    "Gcr20CNrxzGWtu1i1f2fAdkaieCUWG+4D8pZECMBO5+pbpXZA27/ENf5xBaZOd2mhTs7dRtByFgiGOJx" +
                    "m/2KjgF8dpy0Ui7r53SM9RFqzMMdgPtWccYWNPOdJlD6Ql19ha7gyhL6u0Sk92W3CBBJSVGpKqMX4zPY" +
                    "Uq03YA==",
            )
            // Nawet złośliwe pole iterations=1 w pliku musi zostać całkowicie zignorowane
            put("iterations", 1)
        }.toString()

        val decoded = AutoConfigBundle.decodeBundle(pythonEnvelope, passphrase = code).getOrThrow()
        assertEquals("VectorTest", decoded.name)
        assertEquals(MaskingMode.VLESS_REALITY, decoded.defaultMode)
        assertEquals(DohProvider.CLOUDFLARE, decoded.defaultDoh)
        assertEquals(1280, decoded.defaultMtu)
    }

    @Test
    fun rejectsLegacyV1EnvelopesWithClearMessage() {
        val v1Envelope = JSONObject().apply {
            put("v", 1)
            put("alg", "aes-256-gcm")
            put("salt", "AAECAwQFBgcICQoLDA0ODw==")
            put("iv", "EBESExQVFhcYGRob")
            put("ct", "AAAA")
        }.toString()

        val res = AutoConfigBundle.decodeBundle(v1Envelope, passphrase = "9H4K7M2P8Q5R")
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("v1", ignoreCase = true) == true)
    }

    @Test
    fun configImporterRecognizesAndImportsParanoidsHttpsLinksEndToEnd() {
        val code = "9H4K7M2P8Q5R"
        val link = "paranoids://vpn.example.com:8443/e923dba6548665e5.pconf#$code"
        assertTrue(AutoConfigBundle.looksLikeAutoConfigLink(link))

        val plain = JSONObject().apply {
            put("paranoid_bundle", 1)
            put("bundle_id", "https-test-bundle-1")
            put("name", "HttpsBundle")
            put("default_mode", "vless_reality")
            put("default_doh", "cloudflare")
            put(
                "vps_uri",
                "vless://11111111-2222-3333-4444-555555555555@203.0.113.10:443?security=reality&sni=www.youtube.com&pbk=TestPubKey&type=tcp#HttpsVps",
            )
        }.toString()
        val envelope = AutoConfigBundle.encryptEnvelope(plain, code)

        com.paranoidtv.app.storage.SecureStorage.initForTest(
            com.paranoidtv.app.storage.InMemorySharedPreferences(),
        )
        var capturedUrl: String? = null
        AutoConfigBundle.payloadDownloaderForTest = { url ->
            capturedUrl = url
            Result.success(envelope)
        }
        try {
            val result = ConfigImporter.importRaw(link)
            assertTrue("Expected ConfigImporter.importRaw(paranoids://...) to succeed: $result", result.isSuccess)
            assertEquals("https://vpn.example.com:8443/e923dba6548665e5.pconf", capturedUrl)
            assertEquals("203.0.113.10", com.paranoidtv.app.storage.SecureStorage.current.vpsConfig?.host)
            assertEquals(
                "https://vpn.example.com:8443/status/e923dba6548665e5.json",
                com.paranoidtv.app.storage.SecureStorage.current.accessStatusUrl,
            )
        } finally {
            AutoConfigBundle.payloadDownloaderForTest = null
        }
    }
}
