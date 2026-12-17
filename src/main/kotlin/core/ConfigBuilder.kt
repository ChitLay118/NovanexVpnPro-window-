package core

import data.AppSettings
import data.Profile
import kotlinx.serialization.json.*

/**
 * Generates valid `sing-box` JSON configurations for Windows Desktop.
 *
 * Uses a local `mixed` inbound (`127.0.0.1:20808` by default) so Windows browsers
 * and applications route through sing-box via Windows System Proxy without requiring
 * Administrator elevation.
 */
object ConfigBuilder {

    private val prettyJson = Json { prettyPrint = true }

    data class DesktopProxyEndpoint(val host: String, val port: Int)

    fun buildConfig(
        profile: Profile,
        settings: AppSettings,
        allProfiles: List<Profile> = emptyList()
    ): String {
        if (ProxyParser.isFullSingboxConfig(profile.configLink)) {
            return patchConfigForDesktop(profile.configLink.trim(), settings)
        }

        val outbounds = mutableListOf<JsonObject>()
        val routeRules = mutableListOf<JsonObject>()

        // Build main proxy outbound or proxy chain
        if (settings.proxyChainEnabled && settings.proxyChain.isNotEmpty()) {
            buildProxyChain(settings, allProfiles, outbounds)
        }
        if (outbounds.none { it["tag"]?.jsonPrimitive?.contentOrNull == "proxy" }) {
            val mainOutbound = ProxyParser.parseOutbound(profile, settings, "proxy")
                ?: throw IllegalArgumentException("Unsupported or invalid profile configuration: ${profile.protocol}")
            outbounds.add(mainOutbound)
        }

        // Standard direct / block / dns outbounds
        outbounds.add(buildJsonObject {
            put("type", "direct")
            put("tag", "direct")
        })
        outbounds.add(buildJsonObject {
            put("type", "block")
            put("tag", "block")
        })
        outbounds.add(buildJsonObject {
            put("type", "dns")
            put("tag", "dns-out")
        })

        // Sniff & DNS route rules
        routeRules.add(buildJsonObject {
            put("action", "sniff")
        })
        routeRules.add(buildJsonObject {
            put("protocol", "dns")
            put("action", "hijack-dns")
        })

        // Block Ads & Malware rule
        if (settings.blockAds) {
            routeRules.add(buildJsonObject {
                putJsonArray("rule_set") { add("geosite-category-ads-all") }
                put("action", "reject")
            })
        }

        // Bypass LAN (Private IPs direct)
        if (settings.bypassLan) {
            routeRules.add(buildJsonObject {
                put("ip_is_private", true)
                put("outbound", "direct")
            })
        }

        // Split tunneling rules
        buildSplitTunnelingRules(settings, routeRules)

        val remoteDnsAddress = normalizeDnsAddress(settings.dns)

        val config = buildJsonObject {
            putJsonObject("log") {
                put("level", "info")
                put("timestamp", true)
            }

            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(buildJsonObject {
                        put("tag", "dns-remote")
                        put("address", remoteDnsAddress)
                        put("detour", "proxy")
                    })
                    add(buildJsonObject {
                        put("tag", "dns-local")
                        put("address", "local")
                    })
                }
                putJsonArray("rules") {
                    add(buildJsonObject {
                        putJsonArray("outbound") { add("any") }
                        put("server", "dns-local")
                    })
                }
                put("final", "dns-remote")
                put("independent_cache", true)
            }

            putJsonArray("inbounds") {
                // Primary local mixed (HTTP + SOCKS5) inbound for Windows System Proxy
                add(buildJsonObject {
                    put("type", "mixed")
                    put("tag", "mixed-in")
                    put("listen", "127.0.0.1")
                    put("listen_port", settings.mixedPort)
                    put("set_system_proxy", false) // Managed explicitly by WindowsProxyController
                })

                // Optional LAN sharing mixed inbound
                if (settings.enableLanSharing) {
                    add(buildJsonObject {
                        put("type", "mixed")
                        put("tag", "lan-mixed-in")
                        put("listen", "0.0.0.0")
                        put("listen_port", settings.lanSharingPort)
                    })
                }
            }

            putJsonArray("outbounds") {
                outbounds.forEach { add(it) }
            }

            putJsonObject("route") {
                put("auto_detect_interface", true)
                putJsonArray("rules") {
                    routeRules.forEach { add(it) }
                }
                if (settings.blockAds) {
                    putJsonArray("rule_set") {
                        add(buildJsonObject {
                            put("tag", "geosite-category-ads-all")
                            put("type", "remote")
                            put("format", "binary")
                            put(
                                "url",
                                "https://raw.githubusercontent.com/SagerNet/sing-geosite/rule-set/geosite-category-ads-all.srs"
                            )
                            put("download_detour", "proxy")
                        })
                    }
                }
                put("final", "proxy")
            }

            if (settings.clashApiPort in 1..65535) {
                putJsonObject("experimental") {
                    putJsonObject("clash_api") {
                        put("external_controller", "127.0.0.1:${settings.clashApiPort}")
                    }
                }
            }
        }

        return prettyJson.encodeToString(JsonObject.serializer(), config)
    }

    fun desktopProxyEndpoint(configJson: String, fallbackPort: Int): DesktopProxyEndpoint {
        val inbounds = Json.parseToJsonElement(configJson).jsonObject["inbounds"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            .orEmpty()
        val inbound = inbounds.firstOrNull {
            val type = it["type"]?.jsonPrimitive?.contentOrNull
            type == "mixed" || type == "http"
        }

        val configuredHost = inbound?.get("listen")?.jsonPrimitive?.contentOrNull
            ?.removePrefix("[")
            ?.removeSuffix("]")
        val host = when {
            configuredHost.isNullOrBlank() -> "127.0.0.1"
            configuredHost == "0.0.0.0" || configuredHost == "*" -> "127.0.0.1"
            configuredHost == "::" || configuredHost == "::0" -> "::1"
            else -> configuredHost
        }
        val port = inbound?.get("listen_port")?.jsonPrimitive?.intOrNull
            ?.takeIf { it in 1..65535 }
            ?: fallbackPort

        return DesktopProxyEndpoint(host, port)
    }

    /**
     * Adapts an imported full sing-box JSON config for unprivileged Windows Desktop execution:
     * - Replaces Android/privileged `tun` inbounds with a local `mixed` inbound if no `mixed`/`http` inbound exists.
     * - Ensures `route.auto_detect_interface = true` and `experimental.clash_api` is available for telemetry.
     */
    private fun patchConfigForDesktop(raw: String, settings: AppSettings): String {
        val root = Json.parseToJsonElement(raw).jsonObject.toMutableMap()

        val existingInbounds = root["inbounds"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.filter { it["type"]?.jsonPrimitive?.contentOrNull != "tun" }
            ?.toMutableList()
            ?: mutableListOf()

        val hasSystemProxyInbound = existingInbounds.any { inbound ->
            val type = inbound["type"]?.jsonPrimitive?.contentOrNull
            type == "mixed" || type == "http"
        }

        if (!hasSystemProxyInbound) {
            existingInbounds.add(0, buildJsonObject {
                put("type", "mixed")
                put("tag", "mixed-in")
                put("listen", "127.0.0.1")
                put("listen_port", settings.mixedPort)
                put("set_system_proxy", false)
            })
        }
        root["inbounds"] = JsonArray(existingInbounds)

        val routeMap = (root["route"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
        routeMap["auto_detect_interface"] = JsonPrimitive(true)
        root["route"] = JsonObject(routeMap)

        if (settings.clashApiPort in 1..65535) {
            val experimental = (root["experimental"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
            val clashApi = (experimental["clash_api"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
            clashApi["external_controller"] = JsonPrimitive("127.0.0.1:${settings.clashApiPort}")
            experimental["clash_api"] = JsonObject(clashApi)
            root["experimental"] = JsonObject(experimental)
        }

        return prettyJson.encodeToString(JsonObject.serializer(), JsonObject(root))
    }

    private fun buildProxyChain(
        settings: AppSettings,
        allProfiles: List<Profile>,
        outbounds: MutableList<JsonObject>
    ) {
        val chainIds = settings.proxyChain
        val profileMap = allProfiles.associateBy { it.id }
        var prevTag = "direct"

        chainIds.forEachIndexed { index, id ->
            val profile = profileMap[id] ?: return@forEachIndexed
            val tag = if (index == chainIds.lastIndex) "proxy" else "chain-$index"
            val outbound = ProxyParser.parseOutbound(profile, settings, tag)
            if (outbound != null) {
                val modified = outbound.toMutableMap()
                if (index > 0) modified["detour"] = JsonPrimitive(prevTag)
                outbounds.add(JsonObject(modified))
                prevTag = tag
            }
        }
    }

    private fun buildSplitTunnelingRules(settings: AppSettings, rules: MutableList<JsonObject>) {
        when (settings.routingMode) {
            "apps" -> {
                if (settings.routingApps.isNotEmpty()) {
                    rules.add(buildJsonObject {
                        putJsonArray("process_name") {
                            settings.routingApps.forEach { add(it) }
                        }
                        put("outbound", "proxy")
                    })
                }
            }
            "domains" -> {
                if (settings.routingDomains.isNotEmpty()) {
                    rules.add(buildJsonObject {
                        putJsonArray("domain_suffix") {
                            settings.routingDomains.forEach { add(it) }
                        }
                        put("outbound", "proxy")
                    })
                }
            }
            "apps_domains", "selected" -> {
                if (settings.routingApps.isNotEmpty()) {
                    rules.add(buildJsonObject {
                        putJsonArray("process_name") {
                            settings.routingApps.forEach { add(it) }
                        }
                        put("outbound", "proxy")
                    })
                }
                if (settings.routingDomains.isNotEmpty()) {
                    rules.add(buildJsonObject {
                        putJsonArray("domain_suffix") {
                            settings.routingDomains.forEach { add(it) }
                        }
                        put("outbound", "proxy")
                    })
                }
            }
        }

        if (settings.routingMode != "all") {
            rules.add(buildJsonObject {
                put("outbound", "direct")
            })
        }
    }

    private fun normalizeDnsAddress(dns: String): String {
        val trimmed = dns.trim()
        if (trimmed.isEmpty()) return "https://1.1.1.1/dns-query"
        return if (trimmed.contains("://") || trimmed == "local") {
            trimmed
        } else {
            "https://$trimmed/dns-query"
        }
    }
}
