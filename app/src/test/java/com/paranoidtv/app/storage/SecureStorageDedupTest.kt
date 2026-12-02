package com.paranoidtv.app.storage

import com.paranoidtv.app.config.WireGuardParser
import org.junit.Assert.assertEquals
import org.junit.Test

class SecureStorageDedupTest {

    private val privKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    private val pubKeyPl = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="
    private val pubKeyDe = "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC="

    private fun makeConf(pub: String, endpoint: String): String = """
        [Interface]
        PrivateKey = $privKey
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
}
