package core

import data.AppSettings
import data.Profile
import kotlinx.serialization.json.*
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID

/**
 * Pure Kotlin JVM parser for VPN proxy URIs (`vless://`, `vmess://`, `trojan://`,
 * `ss://`, `hysteria://`, `hy2://`, `hysteria2://`, `tuic://`, `wg://`, `wireguard://`,
 * `socks://`, `socks5://`), raw JSON outbounds, full sing-box JSON configs, and
 * Base64/plain-text subscription payloads.
 */
object ProxyParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun detectProtocol(link: String): String {
        val trimmed = link.trim()
        return when {
            trimmed.startsWith("vless://", ignoreCase = true) -> "vless"
            trimmed.startsWith("vmess://", ignoreCase = true) -> "vmess"
            trimmed.startsWith("trojan://", ignoreCase = true) -> "trojan"
            trimmed.startsWith("ss://", ignoreCase = true) -> "shadowsocks"
            trimmed.startsWith("hysteria://", ignoreCase = true) -> "hysteria"
            trimmed.startsWith("hy2://", ignoreCase = true) ||
                trimmed.startsWith("hysteria2://", ignoreCase = true) -> "hysteria2"
            trimmed.startsWith("tuic://", ignoreCase = true) -> "tuic"
            trimmed.startsWith("wg://", ignoreCase = true) ||
                trimmed.startsWith("wireguard://", ignoreCase = true) -> "wireguard"
            trimmed.startsWith("socks://", ignoreCase = true) ||
                trimmed.startsWith("socks5://", ignoreCase = true) -> "socks"
            trimmed.startsWith("http://", ignoreCase = true) && trimmed.indexOf("://", 7) == -1 -> "http"
            trimmed.startsWith("https://", ignoreCase = true) -> "https"
            trimmed.startsWith("ssh://", ignoreCase = true) -> "ssh"
            trimmed.startsWith("{") -> detectJsonProtocol(trimmed)
            else -> "unknown"
        }
    }

    private fun detectJsonProtocol(jsonStr: String): String {
        return try {
            val obj = json.parseToJsonElement(jsonStr).jsonObject
            if (obj.containsKey("outbounds") || obj.containsKey("inbounds")) {
                "sing-box-config"
            } else {
                obj["type"]?.jsonPrimitive?.contentOrNull ?: "unknown"
            }
        } catch (_: Exception) {
            "unknown"
        }
    }

    fun parseProfileFromLink(
        link: String,
        name: String? = null,
        sourceDomain: String = "local"
    ): Profile? {
        val trimmed = link.trim()
        val protocol = detectProtocol(trimmed)
        if (protocol == "unknown") return null

        val profileName = name?.takeIf { it.isNotBlank() } ?: extractName(trimmed, protocol)
        val server = extractServer(trimmed, protocol)

        return Profile(
            id = UUID.randomUUID().toString(),
            name = profileName,
            server = server,
            protocol = protocol,
            configLink = trimmed,
            sourceDomain = sourceDomain
        )
    }

    private fun extractName(link: String, protocol: String): String {
        return try {
            when {
                link.startsWith("{") -> {
                    val obj = json.parseToJsonElement(link).jsonObject
                    obj["tag"]?.jsonPrimitive?.contentOrNull ?: "Imported Config"
                }
                protocol == "vmess" && !link.contains("#") -> {
                    val encoded = link.substringAfter("://").substringBefore("#")
                    val decoded = String(decodeBase64Flexible(encoded), StandardCharsets.UTF_8)
                    val obj = json.parseToJsonElement(decoded).jsonObject
                    obj["ps"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "$protocol proxy"
                }
                link.contains("#") -> {
                    URLDecoder.decode(link.substringAfterLast("#"), StandardCharsets.UTF_8)
                        .ifBlank { "$protocol proxy" }
                }
                else -> "$protocol proxy"
            }
        } catch (_: Exception) {
            "$protocol proxy"
        }
    }

    private fun extractServer(link: String, protocol: String): String {
        return try {
            when {
                link.startsWith("{") -> {
                    val obj = json.parseToJsonElement(link).jsonObject
                    obj["server"]?.jsonPrimitive?.contentOrNull ?: "Auto"
                }
                protocol == "vmess" -> {
                    val encoded = link.substringAfter("://").substringBefore("#")
                    val decoded = String(decodeBase64Flexible(encoded), StandardCharsets.UTF_8)
                    val obj = json.parseToJsonElement(decoded).jsonObject
                    obj["add"]?.jsonPrimitive?.contentOrNull ?: "Auto"
                }
                else -> {
                    val withoutScheme = link.substringAfter("://")
                    val hostPart = withoutScheme.substringBefore("#").substringBefore("?")
                    val atPart = if (hostPart.contains("@")) hostPart.substringAfter("@") else hostPart
                    if (atPart.startsWith("[")) {
                        atPart.substringAfter("[").substringBefore("]")
                    } else {
                        atPart.substringBefore(":").substringBefore("/")
                    }
                }
            }
        } catch (_: Exception) {
            "Auto"
        }
    }

    fun parseOutbound(
        profile: Profile,
        settings: AppSettings? = null,
        tag: String = "proxy"
    ): JsonObject? {
        val link = profile.configLink.trim()

        return try {
            when {
                link.startsWith("{") -> parseJsonOutbound(link, tag)
                link.startsWith("vless://", ignoreCase = true) -> parseVless(link, tag, settings)
                link.startsWith("vmess://", ignoreCase = true) -> parseVmess(link, tag, settings)
                link.startsWith("trojan://", ignoreCase = true) -> parseTrojan(link, tag, settings)
                link.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(link, tag)
                link.startsWith("hysteria://", ignoreCase = true) -> parseHysteria(link, tag)
                link.startsWith("hy2://", ignoreCase = true) ||
                    link.startsWith("hysteria2://", ignoreCase = true) -> parseHysteria2(link, tag, settings)
                link.startsWith("tuic://", ignoreCase = true) -> parseTuic(link, tag)
                link.startsWith("wg://", ignoreCase = true) ||
                    link.startsWith("wireguard://", ignoreCase = true) -> parseWireguard(link, tag)
                link.startsWith("socks://", ignoreCase = true) ||
                    link.startsWith("socks5://", ignoreCase = true) -> parseSocks(link, tag)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isFullSingboxConfig(link: String): Boolean {
        return try {
            val obj = json.parseToJsonElement(link.trim()).jsonObject
            obj.containsKey("outbounds") || obj.containsKey("inbounds")
        } catch (_: Exception) {
            false
        }
    }

    fun getFullSingboxConfig(link: String): JsonObject? {
        return try {
            json.parseToJsonElement(link.trim()).jsonObject
        } catch (_: Exception) {
            null
        }
    }

    private fun parseJsonOutbound(jsonStr: String, tag: String): JsonObject {
        val obj = json.parseToJsonElement(jsonStr).jsonObject.toMutableMap()
        obj["tag"] = JsonPrimitive(tag)
        return JsonObject(obj)
    }

    private fun parseVless(link: String, tag: String, settings: AppSettings?): JsonObject {
        val cleanLink = link.substringBefore("#")
        val normalized = "https://" + cleanLink.substringAfter("://")
        val uri = URI(normalized)
        val uuid = URLDecoder.decode(
            cleanLink.substringAfter("://").substringBefore("@"),
            StandardCharsets.UTF_8
        )
        val host = uri.host ?: throw IllegalArgumentException("Missing VLESS host")
        val port = if (uri.port > 0) uri.port else 443
        val params = parseQueryParams(uri.rawQuery ?: "")

        return buildJsonObject {
            put("type", "vless")
            put("tag", tag)
            put("server", host)
            put("server_port", port)
            put("uuid", uuid)
            val flow = params["flow"].orEmpty()
            if (flow.isNotEmpty()) {
                put("flow", flow)
            }

            val security = params["security"].orEmpty().lowercase()
            if (security == "tls" || security == "reality") {
                putJsonObject("tls") {
                    put("enabled", true)
                    if (security == "reality") {
                        putJsonObject("reality") {
                            put("enabled", true)
                            put("public_key", params["pbk"].orEmpty())
                            put("short_id", params["sid"].orEmpty())
                        }
                    }
                    val sni = params["sni"].orEmpty()
                    if (sni.isNotEmpty()) {
                        put("server_name", applySniSettings(sni, settings))
                    }
                    val fp = params["fp"].orEmpty()
                    if (fp.isNotEmpty()) {
                        putJsonObject("utls") {
                            put("enabled", true)
                            put("fingerprint", fp)
                        }
                    }
                    if (params["allowinsecure"] == "1" || params["insecure"] == "1") {
                        put("insecure", true)
                    }
                    applyTlsSettings(this, settings)
                }
            }

            addTransport(this, params)
        }
    }

    private fun parseVmess(link: String, tag: String, settings: AppSettings?): JsonObject {
        val encoded = link.substringAfter("://").substringBefore("#")
        val decoded = String(decodeBase64Flexible(encoded), StandardCharsets.UTF_8)
        val vmessObj = json.parseToJsonElement(decoded).jsonObject

        val host = vmessObj["add"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val port = vmessObj["port"]?.let { elem ->
            when (elem) {
                is JsonPrimitive -> if (elem.isString) elem.content.toIntOrNull() ?: 443 else elem.intOrNull ?: 443
                else -> 443
            }
        } ?: 443

        return buildJsonObject {
            put("type", "vmess")
            put("tag", tag)
            put("server", host)
            put("server_port", port)
            put("uuid", vmessObj["id"]?.jsonPrimitive?.contentOrNull.orEmpty())
            put("security", vmessObj["scy"]?.jsonPrimitive?.contentOrNull.orEmpty().ifEmpty { "auto" })
            put("alter_id", vmessObj["aid"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0)

            val tls = vmessObj["tls"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (tls.equals("tls", ignoreCase = true)) {
                putJsonObject("tls") {
                    put("enabled", true)
                    val sni = vmessObj["sni"]?.jsonPrimitive?.contentOrNull
                        ?: vmessObj["host"]?.jsonPrimitive?.contentOrNull
                        ?: ""
                    if (sni.isNotEmpty()) {
                        put("server_name", applySniSettings(sni, settings))
                    }
                    applyTlsSettings(this, settings)
                }
            }

            val net = vmessObj["net"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
            if (net == "ws") {
                putJsonObject("transport") {
                    put("type", "ws")
                    put("path", vmessObj["path"]?.jsonPrimitive?.contentOrNull.orEmpty().ifEmpty { "/" })
                    val wsHost = vmessObj["host"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (wsHost.isNotEmpty()) {
                        putJsonObject("headers") { put("Host", wsHost) }
                    }
                }
            } else if (net == "grpc") {
                putJsonObject("transport") {
                    put("type", "grpc")
                    put("service_name", vmessObj["path"]?.jsonPrimitive?.contentOrNull.orEmpty())
                }
            }
        }
    }

    private fun parseTrojan(link: String, tag: String, settings: AppSettings?): JsonObject {
        val cleanLink = link.substringBefore("#")
        val normalized = "https://" + cleanLink.substringAfter("://")
        val uri = URI(normalized)
        val password = URLDecoder.decode(
            cleanLink.substringAfter("://").substringBefore("@"),
            StandardCharsets.UTF_8
        )
        val host = uri.host ?: throw IllegalArgumentException("Missing Trojan host")
        val port = if (uri.port > 0) uri.port else 443
        val params = parseQueryParams(uri.rawQuery ?: "")

        return buildJsonObject {
            put("type", "trojan")
            put("tag", tag)
            put("server", host)
            put("server_port", port)
            put("password", password)

            putJsonObject("tls") {
                put("enabled", true)
                val sni = params["sni"] ?: params["peer"] ?: ""
                if (sni.isNotEmpty()) put("server_name", applySniSettings(sni, settings))
                if (params["allowinsecure"] == "1" || params["insecure"] == "1") {
                    put("insecure", true)
                }
                applyTlsSettings(this, settings)
            }

            addTransport(this, params)
        }
    }

    private fun parseShadowsocks(link: String, tag: String): JsonObject {
        val withoutScheme = link.substringAfter("://")
        val mainPart = withoutScheme.substringBefore("#")

        val (method, password, host, port) = if (mainPart.contains("@")) {
            val userInfo = mainPart.substringBefore("@")
            val decoded = try {
                String(decodeBase64Flexible(userInfo), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                URLDecoder.decode(userInfo, StandardCharsets.UTF_8)
            }
            val parts = decoded.split(":", limit = 2)
            val serverPart = mainPart.substringAfter("@").substringBefore("?").substringBefore("/")
            val (serverHost, serverPort) = splitHostPort(serverPart, 443)
            listOf(parts.getOrElse(0) { "aes-256-gcm" }, parts.getOrElse(1) { "" }, serverHost, serverPort.toString())
        } else {
            val decoded = try {
                String(decodeBase64Flexible(mainPart.substringBefore("?")), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                mainPart
            }
            val parts = decoded.split("@", limit = 2)
            val methodPass = parts.getOrElse(0) { "" }.split(":", limit = 2)
            val serverPart = parts.getOrElse(1) { "" }.substringBefore("?").substringBefore("/")
            val (serverHost, serverPort) = splitHostPort(serverPart, 443)
            listOf(methodPass.getOrElse(0) { "" }, methodPass.getOrElse(1) { "" }, serverHost, serverPort.toString())
        }

        return buildJsonObject {
            put("type", "shadowsocks")
            put("tag", tag)
            put("server", host)
            put("server_port", port.toIntOrNull() ?: 443)
            put("method", method)
            put("password", password)
        }
    }

    private fun parseHysteria(link: String, tag: String): JsonObject {
        val cleanLink = link.substringBefore("#")
        val normalized = "https://" + cleanLink.substringAfter("://")
        val uri = URI(normalized)
        val host = uri.host ?: throw IllegalArgumentException("Missing Hysteria host")
        val port = if (uri.port > 0) uri.port else 443
        val params = parseQueryParams(uri.rawQuery ?: "")

        return buildJsonObject {
            put("type", "hysteria")
            put("tag", tag)
            put("server", host)
            put("server_port", port)
            put("auth_str", params["auth"].orEmpty())
            put("up_mbps", params["upmbps"]?.toIntOrNull() ?: 100)
            put("down_mbps", params["downmbps"]?.toIntOrNull() ?: 100)
            putJsonObject("tls") {
                put("enabled", true)
                val sni = params["peer"] ?: params["sni"] ?: ""
                if (sni.isNotEmpty()) put("server_name", sni)
                if (params["insecure"] == "1") put("insecure", true)
            }
        }
    }

    private fun parseHysteria2(link: String, tag: String, settings: AppSettings?): JsonObject {
        val cleanLink = link.substringBefore("#")
        val afterScheme = cleanLink.substringAfter("://")
        val normalized = "https://$afterScheme"
        val uri = URI(normalized)
        val password = if (afterScheme.contains("@")) {
            URLDecoder.decode(afterScheme.substringBefore("@"), StandardCharsets.UTF_8)
        } else {
            ""
        }
        val host = uri.host ?: throw IllegalArgumentException("Missing Hysteria2 host")
        val port = if (uri.port > 0) uri.port else 443
        val params = parseQueryParams(uri.rawQuery ?: "")

        return buildJsonObject {
            put("type", "hysteria2")
            put("tag", tag)
            put("server", host)
            put("server_port", port)
            put("password", password)

            val obfsType = params["obfs"].orEmpty()
            if (obfsType.isNotEmpty() && obfsType != "none") {
                putJsonObject("obfs") {
                    put("type", obfsType)
                    put("password", params["obfs-password"].orEmpty())
                }
            }

            putJsonObject("tls") {
                put("enabled", true)
                val sni = params["sni"].orEmpty()
                if (sni.isNotEmpty()) put("server_name", applySniSettings(sni, settings))
                if (params["insecure"] == "1") put("insecure", true)
                applyTlsSettings(this, settings)
            }
        }
    }

    private fun parseTuic(link: String, tag: String): JsonObject {
        val cleanLink = link.substringBefore("#")
        val afterScheme = cleanLink.substringAfter("://")
        val uri = URI("https://$afterScheme")
        val userInfo = afterScheme.substringBefore("@")
        val parts = userInfo.split(":", limit = 2)
        val host = uri.host ?: throw IllegalArgumentException("Missing TUIC host")
        val port = if (uri.port > 0) uri.port else 443
        val params = parseQueryParams(uri.rawQuery ?: "")

        return buildJsonObject {
            put("type", "tuic")
            put("tag", tag)
            put("server", host)
            put("server_port", port)
            put("uuid", URLDecoder.decode(parts.getOrElse(0) { "" }, StandardCharsets.UTF_8))
            put("password", URLDecoder.decode(parts.getOrElse(1) { "" }, StandardCharsets.UTF_8))
            put("congestion_control", params["congestion_control"] ?: "bbr")
            putJsonObject("tls") {
                put("enabled", true)
                val sni = params["sni"].orEmpty()
                if (sni.isNotEmpty()) put("server_name", sni)
                if (params["allow_insecure"] == "1" || params["insecure"] == "1") {
                    put("insecure", true)
                }
                putJsonArray("alpn") { add("h3") }
            }
        }
    }

    private fun parseWireguard(link: String, tag: String): JsonObject {
        val cleanLink = link.substringBefore("#")
        val afterScheme = cleanLink.substringAfter("://")
        val uri = URI("https://$afterScheme")
        val privateKey = afterScheme.substringBefore("@")
        val host = uri.host ?: throw IllegalArgumentException("Missing WireGuard host")
        val port = if (uri.port > 0) uri.port else 51820
        val params = parseQueryParams(uri.rawQuery ?: "")

        return buildJsonObject {
            put("type", "wireguard")
            put("tag", tag)
            put("server", host)
            put("server_port", port)
            put("private_key", URLDecoder.decode(privateKey, StandardCharsets.UTF_8))
            val pubKey = params["publickey"] ?: params["public_key"] ?: ""
            if (pubKey.isNotEmpty()) put("peer_public_key", pubKey)
            val address = params["address"].orEmpty()
            if (address.isNotEmpty()) {
                putJsonArray("local_address") {
                    address.split(",").forEach { add(it.trim()) }
                }
            }
            val mtu = params["mtu"]?.toIntOrNull()
            if (mtu != null) put("mtu", mtu)
        }
    }

    private fun parseSocks(link: String, tag: String): JsonObject {
        val cleanLink = link.substringBefore("#")
        val uri = URI("https://" + cleanLink.substringAfter("://"))
        val host = uri.host ?: throw IllegalArgumentException("Missing SOCKS host")
        val port = if (uri.port > 0) uri.port else 1080
        val userInfo = uri.userInfo?.split(":", limit = 2)

        return buildJsonObject {
            put("type", "socks")
            put("tag", tag)
            put("server", host)
            put("server_port", port)
            put("version", "5")
            if (userInfo != null) {
                put("username", URLDecoder.decode(userInfo[0], StandardCharsets.UTF_8))
                if (userInfo.size > 1) {
                    put("password", URLDecoder.decode(userInfo[1], StandardCharsets.UTF_8))
                }
            }
        }
    }

    private fun splitHostPort(serverPart: String, defaultPort: Int): Pair<String, Int> {
        return if (serverPart.startsWith("[")) {
            val host = serverPart.substringAfter("[").substringBefore("]")
            val port = serverPart.substringAfter("]:", "").toIntOrNull() ?: defaultPort
            host to port
        } else {
            val host = serverPart.substringBefore(":")
            val port = if (serverPart.contains(":")) {
                serverPart.substringAfter(":").toIntOrNull() ?: defaultPort
            } else {
                defaultPort
            }
            host to port
        }
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        return query.split("&").mapNotNull { entry ->
            if (entry.isBlank()) return@mapNotNull null
            val parts = entry.split("=", limit = 2)
            val key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8).lowercase()
            val value = if (parts.size > 1) URLDecoder.decode(parts[1], StandardCharsets.UTF_8) else ""
            key to value
        }.toMap()
    }

    private fun addTransport(builder: JsonObjectBuilder, params: Map<String, String>) {
        val type = params["type"]?.lowercase() ?: return
        when (type) {
            "ws" -> builder.putJsonObject("transport") {
                put("type", "ws")
                put("path", params["path"] ?: "/")
                val host = params["host"].orEmpty()
                if (host.isNotEmpty()) {
                    putJsonObject("headers") { put("Host", host) }
                }
            }
            "grpc" -> builder.putJsonObject("transport") {
                put("type", "grpc")
                put("service_name", params["servicename"] ?: params["path"] ?: "")
            }
            "httpupgrade" -> builder.putJsonObject("transport") {
                put("type", "httpupgrade")
                put("path", params["path"] ?: "/")
                val host = params["host"].orEmpty()
                if (host.isNotEmpty()) put("host", host)
            }
            "http", "h2" -> builder.putJsonObject("transport") {
                put("type", "http")
                put("path", params["path"] ?: "/")
                val host = params["host"].orEmpty()
                if (host.isNotEmpty()) {
                    putJsonArray("host") { add(host) }
                }
            }
        }
    }

    private fun applySniSettings(sni: String, settings: AppSettings?): String {
        if (settings == null) return sni
        return if (settings.sniSpoofEnabled && settings.sniSpoofValue.isNotEmpty()) {
            settings.sniSpoofValue
        } else if (settings.tlsMixedSniCase) {
            sni.mapIndexed { i, c -> if (i % 2 == 0) c.uppercaseChar() else c.lowercaseChar() }.joinToString("")
        } else {
            sni
        }
    }

    private fun applyTlsSettings(builder: JsonObjectBuilder, settings: AppSettings?) {
        if (settings == null) return
        if (settings.tlsFragment) {
            builder.putJsonObject("tls_fragment") {
                put("enabled", true)
                val sizes = settings.tlsFragmentSize.split("-")
                val sizeMin = sizes.getOrNull(0)?.trim()?.toIntOrNull() ?: 10
                val sizeMax = sizes.getOrNull(1)?.trim()?.toIntOrNull() ?: maxOf(sizeMin, 30)
                put("size_min", sizeMin)
                put("size_max", sizeMax)
                val sleeps = settings.tlsFragmentSleep.split("-")
                val sleepMin = sleeps.getOrNull(0)?.trim()?.toIntOrNull() ?: 2
                val sleepMax = sleeps.getOrNull(1)?.trim()?.toIntOrNull() ?: maxOf(sleepMin, 8)
                put("sleep_min", sleepMin)
                put("sleep_max", sleepMax)
            }
        }
        if (settings.tlsPadding) {
            builder.putJsonArray("tls_padding") {
                add(buildJsonObject {
                    put("length_min", 100)
                    put("length_max", 200)
                })
            }
        }
    }

    fun parseSubscription(content: String, sourceDomain: String): List<Profile> {
        val trimmed = content.trim()
        val decoded = if (trimmed.contains("://")) {
            trimmed
        } else {
            try {
                val dec = String(decodeBase64Flexible(trimmed), StandardCharsets.UTF_8)
                if (dec.contains("://")) dec else trimmed
            } catch (_: Exception) {
                trimmed
            }
        }

        return decoded.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .filter { !it.contains(".time:") }
            .mapNotNull { parseProfileFromLink(it, sourceDomain = sourceDomain) }
    }

    internal fun decodeBase64Flexible(raw: String): ByteArray {
        val normalized = raw
            .replace(Regex("\\s"), "")
            .replace('-', '+')
            .replace('_', '/')
        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            else -> normalized
        }
        return Base64.getDecoder().decode(padded)
    }
}
