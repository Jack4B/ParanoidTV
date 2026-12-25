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

    @Test
    fun storesIpv6HostWithoutBracketsAndDisplaysWithBrackets() {
        val vless = VpsUriParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@[2001:db8::1]:443?security=reality&pbk=PK1&sni=www.youtube.com#IPv6",
        ).getOrThrow()
        assertEquals("2001:db8::1", vless.host)
        assertEquals(443, vless.port)
        assertEquals("[2001:db8::1]:443", vless.endpointDisplay)

        val hy2 = VpsUriParser.parse(
            "hy2://secret@[2001:db8::2]:8443?sni=cdn.example.net#IPv6Hy2",
        ).getOrThrow()
        assertEquals("2001:db8::2", hy2.host)
        assertEquals(8443, hy2.port)
        assertEquals("[2001:db8::2]:8443", hy2.endpointDisplay)
    }

    @Test
    fun acceptsVlessWithUnencodedSpaceInFragmentAndRawTransport() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@vps.example.com:443" +
            "?security=reality&pbk=PublicKey123&sni=www.youtube.com&type=raw#Moj VPS"
        val cfg = VpsUriParser.parse(uri).getOrThrow()
        assertEquals("Moj VPS", cfg.label)
        assertEquals("vps.example.com", cfg.host)
    }

    @Test
    fun rejectsInsecureOrUnsupportedVlessOptions() {
        // security=none odrzucane
        assertTrue(
            VpsUriParser.parse(
                "vless://11111111-2222-3333-4444-555555555555@vps.example.com:443?security=none&type=tcp#NoTls",
            ).isFailure,
        )
        // type inne niż brak/tcp/raw (np. ws, grpc, xhttp) odrzucane
        assertTrue(
            VpsUriParser.parse(
                "vless://11111111-2222-3333-4444-555555555555@vps.example.com:443?security=reality&pbk=PK1&type=ws#WS",
            ).isFailure,
        )
        assertTrue(
            VpsUriParser.parse(
                "vless://11111111-2222-3333-4444-555555555555@vps.example.com:443?security=reality&pbk=PK1&type=grpc#GRPC",
            ).isFailure,
        )
        // security=reality bez pbk odrzucane
        assertTrue(
            VpsUriParser.parse(
                "vless://11111111-2222-3333-4444-555555555555@vps.example.com:443?security=reality&sni=www.youtube.com&type=tcp#NoPbk",
            ).isFailure,
        )
    }

    @Test
    fun decodesPercentEncodedPaddingInShadowsocksUserinfo() {
        val uri = "ss://YWVzLTEyOC1nY206cGFzcw%3D%3D@1.2.3.4:8388#SS"
        val cfg = VpsUriParser.parse(uri).getOrThrow()
        assertEquals(VpsProtocol.SHADOWSOCKS, cfg.protocol)
        assertEquals("aes-128-gcm", cfg.ssMethod)
        assertEquals("pass", cfg.credential)
        assertEquals("1.2.3.4", cfg.host)
        assertEquals(8388, cfg.port)
    }
}
