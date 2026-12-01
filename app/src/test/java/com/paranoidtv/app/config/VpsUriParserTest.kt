package com.paranoidtv.app.config

import com.paranoidtv.app.model.VpsProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VpsUriParserTest {

    @Test
    fun parsesVlessRealityUri() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@vps.example.com:443" +
            "?security=reality&sni=www.microsoft.com&pbk=PublicKey123&sid=abcd&fp=chrome&flow=xtls-rprx-vision-udp443#VPS%20DE"

        val cfg = VpsUriParser.parse(uri).getOrThrow()
        assertEquals(VpsProtocol.VLESS_REALITY, cfg.protocol)
        assertEquals("vps.example.com", cfg.host)
        assertEquals(443, cfg.port)
        assertEquals("11111111-2222-3333-4444-555555555555", cfg.credential)
        assertEquals("www.microsoft.com", cfg.sni)
        assertEquals("PublicKey123", cfg.publicKey)
        assertEquals("abcd", cfg.shortId)
        assertEquals("chrome", cfg.fingerprint)
        assertEquals("xtls-rprx-vision", cfg.flow)
        assertEquals("VPS DE", cfg.label)
    }

    @Test
    fun parsesHysteria2Uri() {
        val uri = "hy2://s3cr3tPass@hy2.example.net:8443?sni=cdn.example.net&obfs=salamander&obfs-password=obfspw#Streaming%20NL"
        val cfg = VpsUriParser.parse(uri).getOrThrow()

        assertEquals(VpsProtocol.HYSTERIA2, cfg.protocol)
        assertEquals("hy2.example.net", cfg.host)
        assertEquals(8443, cfg.port)
        assertEquals("s3cr3tPass", cfg.credential)
        assertEquals("cdn.example.net", cfg.sni)
        assertEquals("salamander", cfg.obfsType)
        assertEquals("obfspw", cfg.obfsPassword)
        assertEquals("Streaming NL", cfg.label)
    }

    @Test
    fun parsesShadowsocksBase64Uri() {
        // Base64("2022-blake3-aes-128-gcm:mysecret")
        val uri = "ss://MjAyMi1ibGFrZTMtYWVzLTEyOC1nY206bXlzZWNyZXQ=@ss.example.org:9000#SS%20VPS"
        val cfg = VpsUriParser.parse(uri).getOrThrow()

        assertEquals(VpsProtocol.SHADOWSOCKS, cfg.protocol)
        assertEquals("ss.example.org", cfg.host)
        assertEquals(9000, cfg.port)
        assertEquals("2022-blake3-aes-128-gcm", cfg.ssMethod)
        assertEquals("mysecret", cfg.credential)
        assertEquals("SS VPS", cfg.label)
    }

    @Test
    fun rejectsUnknownScheme() {
        assertTrue(VpsUriParser.parse("https://example.com/sub").isFailure)
    }
}
