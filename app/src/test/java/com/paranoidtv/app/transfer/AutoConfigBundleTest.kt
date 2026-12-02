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
}
