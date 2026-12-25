package com.paranoidtv.app.config

import com.paranoidtv.app.model.AmneziaParams
import com.paranoidtv.app.model.DohProvider
import com.paranoidtv.app.model.MaskingMode
import com.paranoidtv.app.model.VpsConfig
import com.paranoidtv.app.model.VpsProtocol
import com.paranoidtv.app.model.WireGuardProfile
import org.json.JSONArray
import org.json.JSONObject

/**
 * Generator konfiguracji sing-box JSON (oraz opcjonalnego sidecara `wireproxy-awg`
 * dla trybu AmneziaWG) dla aplikacji ParanoidTV.
 *
 * Gwarancje prywatności:
 * - Zero zapisu cache DNS / fakeip na dysk (brak `experimental.cache_file`)
 * - DNS Leak Protection: wszystkie zapytania DNS (port 53) przejmowane przez `hijack-dns` → DoH w tunelu
 * - Bootstrap DNS po surowym IP (IP-SAN DoH) — brak pętli DNS i brak otwartego UDP 53
 * - Opcjonalna blokada IPv6 (`ip_version: 6 → reject`) dla profili IPv4
 */
object ParanoidConfigBuilder {

    const val BRIDGE_HOST = "127.0.0.127"
    const val TUN_IPV4 = "172.19.0.1/30"
    const val TUN_IPV6 = "fdfe:dcba:9876::1/126"
    const val DEFAULT_MTU = 1280

    data class Options(
        val maskingMode: MaskingMode = MaskingMode.OFF,
        val dohProvider: DohProvider = DohProvider.QUAD9,
        /** Ręczne nadpisanie MTU przez użytkownika; `null` używa kolejno: MTU profilu `.conf`, `bundleDefaultMtu`, 1280. */
        val mtu: Int? = null,
        val blockIpv6: Boolean = true,
        val bypassLan: Boolean = true,
        val vpsConfig: VpsConfig? = null,
        val wgBridgePort: Int = 32000,
        val debugLogging: Boolean = false,
        val bundleDefaultMtu: Int? = null,
    )

    internal fun resolveEffectiveMtu(
        userMtu: Int?,
        profileMtu: Int?,
        bundleDefaultMtu: Int? = null,
    ): Int = (userMtu ?: profileMtu ?: bundleDefaultMtu ?: DEFAULT_MTU).coerceIn(1200, 1500)

    data class GeneratedConfig(
        val singboxJson: String,
        val wgBridgeJson: String?,
        val activeMode: MaskingMode,
        val activeOutboundTag: String,
    )

    fun build(profile: WireGuardProfile?, options: Options): Result<GeneratedConfig> {
        val mode = options.maskingMode
        val effectiveMtu = resolveEffectiveMtu(
            userMtu = options.mtu,
            profileMtu = profile?.mtu,
            bundleDefaultMtu = options.bundleDefaultMtu,
        )

        // Validate inputs required by the chosen masking mode
        if (mode in setOf(MaskingMode.OFF, MaskingMode.AMNEZIA_WG, MaskingMode.CHAINING) && profile == null) {
            return Result.failure(IllegalArgumentException("Zaimportuj profil WireGuard (.conf), aby użyć trybu ${mode.shortLabel}."))
        }
        if (mode in setOf(MaskingMode.OFF, MaskingMode.AMNEZIA_WG) && profile?.isServerChained == true) {
            return Result.failure(
                IllegalArgumentException(
                    "Profil ${profile.displayName} korzysta z szyfrowanego tunelu po stronie VPS — przełącz tryb na Chaining lub VLESS + Reality.",
                ),
            )
        }
        if (mode.requiresVps && options.vpsConfig == null && profile?.isServerChained != true) {
            return Result.failure(IllegalArgumentException("Tryb ${mode.title} wymaga konfiguracji własnego VPS w Ustawieniach."))
        }
        if (mode == MaskingMode.HYSTERIA2 && options.vpsConfig?.protocol != VpsProtocol.HYSTERIA2) {
            return Result.failure(IllegalArgumentException("Tryb Hysteria2 wymaga adresu hy2:// lub hysteria2:// w sekcji Własny VPS."))
        }
        if (mode == MaskingMode.VLESS_REALITY && options.vpsConfig?.protocol != VpsProtocol.VLESS_REALITY && profile?.isServerChained != true) {
            return Result.failure(IllegalArgumentException("Tryb VLESS + Reality wymaga adresu vless:// w sekcji Własny VPS."))
        }
        if (mode == MaskingMode.SHADOWSOCKS && options.vpsConfig?.protocol != VpsProtocol.SHADOWSOCKS) {
            return Result.failure(IllegalArgumentException("Tryb Shadowsocks wymaga adresu ss:// w sekcji Własny VPS."))
        }

        val proxyOutbounds = mutableListOf<JSONObject>()
        val wireguardEndpoints = mutableListOf<JSONObject>()
        var wgBridgeJson: String? = null
        val activeTag: String

        when (mode) {
            MaskingMode.OFF -> {
                val p = profile!!
                activeTag = "wg-direct"
                wireguardEndpoints.add(
                    buildNativeWireGuardEndpoint(
                        profile = p,
                        tag = activeTag,
                        mtu = effectiveMtu,
                        detour = null,
                        blockIpv6 = options.blockIpv6,
                    ),
                )
            }

            MaskingMode.AMNEZIA_WG -> {
                val p = profile!!
                activeTag = "awg-bridge"
                val ini = buildAmneziaIni(p, effectiveMtu, options.dohProvider)
                wgBridgeJson = JSONObject().put(
                    "endpoints",
                    JSONArray().put(
                        JSONObject()
                            .put("ini", ini)
                            .put("port", options.wgBridgePort),
                    ),
                ).toString()
                proxyOutbounds.add(
                    JSONObject().apply {
                        put("type", "socks")
                        put("tag", activeTag)
                        put("server", BRIDGE_HOST)
                        put("server_port", options.wgBridgePort)
                        put("version", "5")
                        put("udp_over_tcp", JSONObject().put("enabled", true).put("version", 2))
                        put("bind_interface", "lo")
                        put("domain_strategy", "ipv4_only")
                    },
                )
            }

            MaskingMode.HYSTERIA2 -> {
                activeTag = "vps-hy2"
                proxyOutbounds.add(buildVpsOutbound(options.vpsConfig!!, activeTag))
            }

            MaskingMode.VLESS_REALITY -> {
                activeTag = "vps-reality"
                val effectiveVps = if (profile?.isServerChained == true) {
                    VpsUriParser.parse(profile.vpsExitUri!!).getOrElse { err ->
                        return Result.failure(IllegalArgumentException("Nieprawidłowy URI wyjścia kraju: ${err.message}"))
                    }
                } else {
                    options.vpsConfig!!
                }
                proxyOutbounds.add(buildVpsOutbound(effectiveVps, activeTag))
            }

            MaskingMode.SHADOWSOCKS -> {
                activeTag = "vps-ss"
                proxyOutbounds.add(buildVpsOutbound(options.vpsConfig!!, activeTag))
            }

            MaskingMode.CHAINING -> {
                val p = profile!!
                if (p.isServerChained) {
                    // Server-Side Multi-Country Chaining: pojedynczy szybki tunel VLESS+Reality
                    // z indywidualnym UUID kraju — tunel WireGuard do wyjścia działa po stronie VPS.
                    val exitVps = VpsUriParser.parse(p.vpsExitUri!!).getOrElse { err ->
                        return Result.failure(IllegalArgumentException("Nieprawidłowy URI wyjścia kraju: ${err.message}"))
                    }
                    activeTag = "vps-chain-exit"
                    proxyOutbounds.add(buildVpsOutbound(exitVps, activeTag))
                } else {
                    val vps = options.vpsConfig!!
                    val vpsTag = "vps-hop"
                    activeTag = "proton-exit"
                    proxyOutbounds.add(buildVpsOutbound(vps, vpsTag))
                    wireguardEndpoints.add(
                        buildNativeWireGuardEndpoint(
                            profile = p,
                            tag = activeTag,
                            mtu = effectiveMtu,
                            detour = vpsTag,
                            blockIpv6 = options.blockIpv6,
                        ),
                    )
                }
            }
        }

        // Always enforce IPv6 drop when user enabled Blokada IPv6, and always in AmneziaWG mode
        // (wireproxy-awg netstack uses IPv4-only interface address; sending IPv6 causes immediate EOF).
        val dropIpv6 = options.blockIpv6 || mode == MaskingMode.AMNEZIA_WG
        val config = JSONObject().apply {
            // RAM-only logging: never writes log files to disk.
            put(
                "log",
                JSONObject().apply {
                    put("level", if (options.debugLogging) "info" else "warn")
                    put("timestamp", false)
                },
            )
            put("dns", buildDns(options.dohProvider, dropIpv6))
            if (wireguardEndpoints.isNotEmpty()) {
                put("endpoints", JSONArray().apply { wireguardEndpoints.forEach { put(it) } })
            }
            put("inbounds", buildInbounds(effectiveMtu, dropIpv6))
            put("outbounds", buildOutbounds(proxyOutbounds, activeTag))
            put("route", buildRoute(options.bypassLan, dropIpv6))
        }

        return Result.success(
            GeneratedConfig(
                singboxJson = config.toString(2),
                wgBridgeJson = wgBridgeJson,
                activeMode = mode,
                activeOutboundTag = activeTag,
            ),
        )
    }

    /**
     * Natywny endpoint WireGuard zgodny ze schematem sing-box 1.11+ (`endpoints[]`,
     * `option.WireGuardEndpointOptions`). Obsługuje również `detour` (tryb Chaining).
     */
    private fun buildNativeWireGuardEndpoint(
        profile: WireGuardProfile,
        tag: String,
        mtu: Int,
        detour: String?,
        blockIpv6: Boolean,
    ): JSONObject = JSONObject().apply {
        put("type", "wireguard")
        put("tag", tag)
        put("mtu", mtu)
        put("address", JSONArray().apply {
            put(profile.ipv4Cidr())
            if (!blockIpv6) {
                profile.ipv6Cidr()?.let { put(it) }
            }
        })
        put("private_key", profile.privateKey)
        put(
            "peers",
            JSONArray().put(
                JSONObject().apply {
                    put("address", profile.endpointHost)
                    put("port", profile.endpointPort)
                    put("public_key", profile.publicKey)
                    profile.presharedKey?.let { put("pre_shared_key", it) }
                    put(
                        "allowed_ips",
                        JSONArray().apply {
                            val filtered = if (blockIpv6) {
                                profile.allowedIps.filterNot { it.contains(":") }
                            } else {
                                profile.allowedIps
                            }
                            (filtered.ifEmpty { listOf("0.0.0.0/0") }).forEach { put(it) }
                        },
                    )
                    put("persistent_keepalive_interval", profile.persistentKeepalive ?: 25)
                },
            ),
        )
        if (detour != null) {
            put("detour", detour)
        }
    }

    private fun buildVpsOutbound(vps: VpsConfig, tag: String): JSONObject = when (vps.protocol) {
        VpsProtocol.VLESS_REALITY -> JSONObject().apply {
            put("type", "vless")
            put("tag", tag)
            put("server", vps.host)
            put("server_port", vps.port)
            put("uuid", vps.credential)
            if (vps.flow.isNotBlank()) put("flow", vps.flow)
            put("packet_encoding", "xudp")
            // OS-level TCP Keep-Alive: prevents mobile carrier NAT & Xiaomi HyperOS Doze from silently
            // dropping idle TCP 443 Reality tunnels (keeps FCM push notifications alive with screen off).
            put("tcp_keep_alive", "30s")
            put("tcp_keep_alive_interval", "15s")
            put(
                "tls",
                JSONObject().apply {
                    put("enabled", true)
                    put("server_name", vps.sni.ifBlank { "www.microsoft.com" })
                    put(
                        "utls",
                        JSONObject().apply {
                            put("enabled", true)
                            put("fingerprint", vps.fingerprint.ifBlank { "chrome" })
                        },
                    )
                    if (vps.publicKey.isNotBlank()) {
                        put(
                            "reality",
                            JSONObject().apply {
                                put("enabled", true)
                                put("public_key", vps.publicKey)
                                put("short_id", vps.shortId)
                            },
                        )
                    }
                },
            )
        }

        VpsProtocol.HYSTERIA2 -> JSONObject().apply {
            put("type", "hysteria2")
            put("tag", tag)
            put("server", vps.host)
            put("server_port", vps.port)
            put("password", vps.credential)
            if (vps.obfsType.isNotBlank() && vps.obfsPassword.isNotBlank()) {
                put(
                    "obfs",
                    JSONObject().apply {
                        put("type", vps.obfsType)
                        put("password", vps.obfsPassword)
                    },
                )
            }
            put(
                "tls",
                JSONObject().apply {
                    put("enabled", true)
                    put("server_name", vps.sni.ifBlank { vps.host })
                    if (vps.insecure) put("insecure", true)
                },
            )
        }

        VpsProtocol.SHADOWSOCKS -> JSONObject().apply {
            put("type", "shadowsocks")
            put("tag", tag)
            put("server", vps.host)
            put("server_port", vps.port)
            put("method", vps.ssMethod.ifBlank { "2022-blake3-aes-128-gcm" })
            put("password", vps.credential)
            put("tcp_keep_alive", "30s")
            put("tcp_keep_alive_interval", "15s")
        }
    }

    /**
     * Buduje konfigurację wg-quick INI z parametrami maskowania AmneziaWG (Jc/Jmin/Jmax
     * oraz opcjonalnymi S1..S4, H1..H4 z profilu) dla wbudowanego mostu `wireproxy-awg`.
     */
    internal fun buildAmneziaIni(
        profile: WireGuardProfile,
        mtu: Int,
        dohProvider: DohProvider,
    ): String {
        val awg = profile.amneziaParams ?: AmneziaParams.DEFAULT
        return buildString {
            appendLine("# ${profile.name}")
            appendLine("[Interface]")
            appendLine("PrivateKey = ${profile.privateKey}")
            appendLine("Address = ${profile.ipv4Cidr()}")
            appendLine("DNS = ${dohProvider.bootstrapIp}")
            appendLine("MTU = $mtu")
            appendLine("Jc = ${awg.jc}")
            appendLine("Jmin = ${awg.jmin}")
            appendLine("Jmax = ${awg.jmax}")
            awg.s1?.let { appendLine("S1 = $it") }
            awg.s2?.let { appendLine("S2 = $it") }
            awg.s3?.let { appendLine("S3 = $it") }
            awg.s4?.let { appendLine("S4 = $it") }
            awg.h1?.let { appendLine("H1 = $it") }
            awg.h2?.let { appendLine("H2 = $it") }
            awg.h3?.let { appendLine("H3 = $it") }
            awg.h4?.let { appendLine("H4 = $it") }
            appendLine()
            appendLine("[Peer]")
            appendLine("PublicKey = ${profile.publicKey}")
            profile.presharedKey?.let { appendLine("PresharedKey = $it") }
            appendLine("AllowedIPs = 0.0.0.0/0")
            appendLine("Endpoint = ${profile.endpointDisplay}")
            appendLine("PersistentKeepalive = ${profile.persistentKeepalive ?: 25}")
        }
    }

    private fun buildDns(dohProvider: DohProvider, dropIpv6: Boolean): JSONObject = JSONObject().apply {
        val tlsObj = {
            JSONObject().apply {
                put("enabled", true)
                put("server_name", dohProvider.tlsServerName)
            }
        }
        put(
            "servers",
            JSONArray().apply {
                // Wszystkie zapytania DNS aplikacji idą szyfrowanym DoH (po IP + TLS SNI) przez tunel VPN
                put(
                    JSONObject().apply {
                        put("type", "https")
                        put("tag", "dns-remote")
                        put("server", dohProvider.host)
                        put("path", dohProvider.path)
                        put("tls", tlsObj())
                        put("detour", "select")
                    },
                )
                // Bootstrap DNS po bezpośrednim IP + TLS SNI poza tunelem — brak pętli DNS i brak UDP 53
                put(
                    JSONObject().apply {
                        put("type", "https")
                        put("tag", "dns-direct")
                        put("server", dohProvider.bootstrapIp)
                        put("path", dohProvider.path)
                        put("tls", tlsObj())
                    },
                )
            },
        )
        put(
            "rules",
            JSONArray().put(
                JSONObject().apply {
                    put("action", "reject")
                    put("query_type", JSONArray().put("HTTPS").put("SVCB"))
                },
            ),
        )
        put("final", "dns-remote")
        // In-memory DNS cache only (zero disk writes): keeps HLS/M3U segment switches instant.
        put("cache_capacity", 2048)
        put("optimistic", true)
        if (dropIpv6) {
            put("strategy", "ipv4_only")
        }
    }

    private fun buildInbounds(mtu: Int, @Suppress("UNUSED_PARAMETER") dropIpv6: Boolean): JSONArray = JSONArray().put(
        JSONObject().apply {
            put("type", "tun")
            put("tag", "tun-in")
            // Always bind TUN_IPV4 + TUN_IPV6 so Android TUN can immediately RST rejected IPv6
            // traffic cleanly (via route rule ip_version:6 -> reject) without Happy Eyeballs stalls.
            put(
                "address",
                JSONArray().apply {
                    put(TUN_IPV4)
                    put(TUN_IPV6)
                },
            )
            put("mtu", mtu)
            put("auto_route", true)
            put("strict_route", true)
            put("stack", "mixed")
        },
    )

    private fun buildOutbounds(proxyOutbounds: List<JSONObject>, activeTag: String): JSONArray = JSONArray().apply {
        // Direct selector -> activeTag (no urltest proxy layer on the hot streaming path for M3U/IPTV)
        put(
            JSONObject().apply {
                put("type", "selector")
                put("tag", "select")
                put("outbounds", JSONArray().put(activeTag))
                put("default", activeTag)
            },
        )
        proxyOutbounds.forEach { put(it) }
        put(
            JSONObject().apply {
                put("type", "direct")
                put("tag", "direct")
            },
        )
    }

    private fun buildRoute(bypassLan: Boolean, dropIpv6: Boolean): JSONObject = JSONObject().apply {
        put(
            "rules",
            JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("action", "sniff")
                        put("timeout", "300ms")
                    },
                )
                // DNS Leak Protection: przechwyć wszystkie zapytania na porcie 53 do wewnętrznego DoH
                put(
                    JSONObject().apply {
                        put("protocol", "dns")
                        put("action", "hijack-dns")
                    },
                )
                if (dropIpv6) {
                    // Natychmiast odrzuć ruch IPv6 przed outboundem (brak błędów missing IPv6 / EOF)
                    put(
                        JSONObject().apply {
                            put("ip_version", 6)
                            put("action", "reject")
                        },
                    )
                }
                if (bypassLan) {
                    put(
                        JSONObject().apply {
                            put("ip_is_private", true)
                            put("action", "route")
                            put("outbound", "direct")
                        },
                    )
                }
            },
        )
        put("auto_detect_interface", true)
        put("final", "select")
        put("default_domain_resolver", JSONObject().put("server", "dns-direct"))
    }
}
