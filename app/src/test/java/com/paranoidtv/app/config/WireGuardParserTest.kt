package com.paranoidtv.app.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WireGuardParserTest {

    // Valid 32-byte Base64 test keys (dummy values)
    private val validPrivateKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    private val validPublicKey = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="
    private val validPsk = "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC="

    @Test
    fun parsesProtonVpnConfCorrectly() {
        val protonConf = """
            [Interface]
            # Key for AndroidTV
            # Bouncing = 0
            # NetShield = 1
            PrivateKey = $validPrivateKey
            Address = 10.2.0.2/32
            DNS = 10.2.0.1

            [Peer]
            # PL-FREE#1
            PublicKey = $validPublicKey
            PresharedKey = $validPsk
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = 185.159.157.10:51820
            PersistentKeepalive = 25
        """.trimIndent()

        val result = WireGuardParser.parse(protonConf, suggestedName = "proton-PL-01.conf")
        assertTrue(result.isSuccess)
        val profile = result.getOrThrow()

        assertEquals("proton-PL-01", profile.name)
        assertEquals("Proton VPN", profile.provider)
        assertEquals("Polska", profile.country)
        assertEquals("10.2.0.2", profile.ipv4Address())
        assertEquals("10.2.0.2/32", profile.ipv4Cidr())
        assertEquals("185.159.157.10", profile.endpointHost)
        assertEquals(51820, profile.endpointPort)
        assertEquals(validPsk, profile.presharedKey)
        assertNull(profile.amneziaParams)
    }

    @Test
    fun parsesAmneziaWgConfWithObfuscationParams() {
        val awgConf = """
            # CH-Zurich-AWG
            [Interface]
            PrivateKey = $validPrivateKey
            Address = 10.8.1.2/32
            MTU = 1280
            Jc = 5
            Jmin = 50
            Jmax = 120
            S1 = 30
            S2 = 40
            H1 = 1001
            H2 = 1002
            H3 = 1003
            H4 = 1004

            [Peer]
            PublicKey = $validPublicKey
            Endpoint = [2001:db8::10]:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()

        val profile = WireGuardParser.parse(awgConf).getOrThrow()
        assertEquals("CH-Zurich-AWG", profile.name)
        assertEquals("AmneziaWG", profile.provider)
        assertEquals("Szwajcaria", profile.country)
        assertEquals("2001:db8::10", profile.endpointHost)
        assertEquals(51820, profile.endpointPort)
        assertEquals(1280, profile.mtu)
        val awg = profile.amneziaParams
        assertNotNull(awg)
        assertEquals(5, awg!!.jc)
        assertEquals(50, awg.jmin)
        assertEquals(120, awg.jmax)
        assertEquals(30, awg.s1)
        assertEquals(40, awg.s2)
        assertEquals(1001L, awg.h1)
        assertEquals(1004L, awg.h4)
    }

    @Test
    fun rejectsMalformedKeysOrMissingEndpoint() {
        val badKey = """
            [Interface]
            PrivateKey = not-a-valid-key
            Address = 10.2.0.2/32
            [Peer]
            PublicKey = $validPublicKey
            Endpoint = 1.2.3.4:51820
        """.trimIndent()
        assertTrue(WireGuardParser.parse(badKey).isFailure)

        val noEndpoint = """
            [Interface]
            PrivateKey = $validPrivateKey
            Address = 10.2.0.2/32
            [Peer]
            PublicKey = $validPublicKey
        """.trimIndent()
        assertTrue(WireGuardParser.parse(noEndpoint).isFailure)
    }

    @Test
    fun infersCountryAfterWgPrefix() {
        assertEquals("Niemcy", WireGuardParser.inferCountry("wg-DE-539", emptyList()))
        assertEquals("Polska", WireGuardParser.inferCountry("polska-PL-267", emptyList()))
        assertEquals("Szwajcaria", WireGuardParser.inferCountry("wg-CH-04", emptyList()))
        assertEquals("Holandia", WireGuardParser.inferCountry("netherlands-amsterdam-02", emptyList()))
        assertEquals("Wielka Brytania", WireGuardParser.inferCountry("uk-london-14", emptyList()))
        assertEquals("Japonia", WireGuardParser.inferCountry("tokyo-JP-01", emptyList()))
        assertEquals("Andora", WireGuardParser.inferCountry("wg-AD-32", emptyList()))
    }

    @Test
    fun resolvesFlagsAndCountryOnlyDisplayNames() {
        val plConf = """
            [Interface]
            PrivateKey = $validPrivateKey
            Address = 10.2.0.2/32
            [Peer]
            PublicKey = $validPublicKey
            Endpoint = 185.159.157.10:51820
        """.trimIndent()
        val pl1 = WireGuardParser.parse(plConf, suggestedName = "polska-PL-267.conf").getOrThrow()
        val de1 = WireGuardParser.parse(plConf, suggestedName = "wg-DE-539.conf").getOrThrow()
        val pl2 = WireGuardParser.parse(plConf, suggestedName = "wg-PL-999.conf").getOrThrow()

        assertEquals("Polska", pl1.displayName)
        assertEquals("🇵🇱", pl1.flagEmoji)
        assertEquals("🇵🇱 Polska", pl1.displayNameWithFlag)
        assertEquals("Niemcy", de1.displayName)
        assertEquals("🇩🇪", de1.flagEmoji)
        assertEquals("Polska", pl1.displayLabelIn(listOf(pl1, de1)))
        assertEquals("Polska #1", pl1.displayLabelIn(listOf(pl1, de1, pl2)))
        assertEquals("Polska #2", pl2.displayLabelIn(listOf(pl1, de1, pl2)))
    }

    @Test
    fun accumulatesRepeatedAddressDnsAndAllowedIpsLines() {
        val multiLineConf = """
            [Interface]
            PrivateKey = $validPrivateKey
            Address = 10.66.7.8/32
            Address = fd00::8/128
            DNS = 1.1.1.1
            DNS = 9.9.9.9, 2606:4700:4700::1111

            [Peer]
            PublicKey = $validPublicKey
            Endpoint = 185.159.157.10:51820
            AllowedIPs = 0.0.0.0/0
            AllowedIPs = ::/0
        """.trimIndent()

        val profile = WireGuardParser.parse(multiLineConf, suggestedName = "multi.conf").getOrThrow()
        assertEquals(listOf("10.66.7.8/32", "fd00::8/128"), profile.addresses)
        assertEquals("10.66.7.8/32", profile.ipv4Cidr())
        assertEquals("fd00::8/128", profile.ipv6Cidr())
        assertEquals(listOf("1.1.1.1", "9.9.9.9", "2606:4700:4700::1111"), profile.dns)
        assertEquals(listOf("0.0.0.0/0", "::/0"), profile.allowedIps)
    }
}
