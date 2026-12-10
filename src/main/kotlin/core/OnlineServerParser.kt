package core

import data.CountryServerGroup
import data.OnlineServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Pure Kotlin JVM parser for grouped community/free server lists (`all_servers.txt`).
 */
object OnlineServerParser {

    private val protocolHeaderRegex = Regex("""^#\s*#{3,}\s*(.+)$""")
    private val countryHeaderRegex = Regex("""^#\s*={2,}\s*(.+)$""")

    private val json = Json { ignoreUnknownKeys = true }

    private val supportedSchemes = listOf(
        "vless://",
        "ss://",
        "vmess://",
        "trojan://",
        "hysteria2://",
        "hy2://",
        "hysteria://",
        "tuic://"
    )

    fun parse(content: String): List<CountryServerGroup> {
        val groupedByCountry = linkedMapOf<String, MutableList<OnlineServer>>()
        val counters = mutableMapOf<Pair<String, String>, Int>()

        var currentProtocolCategory = "Other"
        var currentCountry = "Unknown"

        content.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            if (line.startsWith("#")) {
                val protoMatch = protocolHeaderRegex.find(line)
                if (protoMatch != null) {
                    val rawProto = protoMatch.groupValues[1]
                        .replace(Regex("""#+"""), "")
                        .replace(Regex("""\([^)]*\)"""), "")
                        .trim()
                    if (rawProto.isNotEmpty()) {
                        currentProtocolCategory = normalizeProtocolCategory(rawProto)
                        currentCountry = "Unknown"
                    }
                    return@forEach
                }

                val countryMatch = countryHeaderRegex.find(line)
                if (countryMatch != null) {
                    val cleaned = countryMatch.groupValues[1]
                        .replace(Regex("""=+"""), "")
                        .replace(Regex("""\([^)]*\)"""), "")
                        .trim()
                    if (cleaned.isNotEmpty()) {
                        val parsedCountry = if (cleaned.contains("-")) {
                            val parts = cleaned.split("-", limit = 2)
                            val left = parts[0].trim().uppercase()
                            val right = parts[1].trim()
                            if (right.isNotEmpty() && isKnownProtocolToken(left)) {
                                right
                            } else {
                                cleaned
                            }
                        } else {
                            cleaned
                        }
                        currentCountry = normalizeCountryCode(parsedCountry)
                    }
                }
            } else {
                val lower = line.lowercase()
                val matchedScheme = supportedSchemes.firstOrNull { lower.startsWith(it) } ?: return@forEach

                val (category, label) = resolveProtocolFromScheme(matchedScheme, currentProtocolCategory)
                val country = currentCountry.ifBlank { "Unknown" }

                val counterKey = category to country
                val nextIndex = (counters[counterKey] ?: 0) + 1
                counters[counterKey] = nextIndex

                val serverName = "$country Server $nextIndex"
                val host = extractHost(line, matchedScheme)

                val server = OnlineServer(
                    id = UUID.randomUUID().toString(),
                    country = country,
                    name = serverName,
                    key = line,
                    protocol = category,
                    protocolLabel = label,
                    host = host
                )
                groupedByCountry.getOrPut(country) { mutableListOf() }.add(server)
            }
        }

        return groupedByCountry.entries
            .sortedWith(
                compareBy<Map.Entry<String, MutableList<OnlineServer>>> {
                    it.key.equals("Unknown", ignoreCase = true) || it.key.equals("General", ignoreCase = true)
                }.thenBy { it.key.uppercase() }
            )
            .map { (country, servers) ->
                CountryServerGroup(country = country, servers = servers.toList())
            }
    }

    private fun isKnownProtocolToken(token: String): Boolean {
        return token.contains("VLESS") ||
            token.contains("SHADOWSOCKS") ||
            token == "SS" ||
            token.contains("VMESS") ||
            token.contains("TROJAN") ||
            token.contains("HYSTERIA") ||
            token.contains("TUIC") ||
            token.contains("OTHER")
    }

    private fun normalizeProtocolCategory(raw: String): String {
        val upper = raw.uppercase()
        return when {
            upper.contains("SHADOWSOCKS") || upper == "SS" -> "Shadowsocks"
            upper.contains("VLESS") -> "VLESS"
            upper.contains("VMESS") -> "VMess"
            upper.contains("TROJAN") -> "Trojan"
            else -> "Other"
        }
    }

    private fun resolveProtocolFromScheme(scheme: String, fallbackCategory: String): Pair<String, String> {
        return when (scheme) {
            "ss://" -> "Shadowsocks" to "SHADOWSOCKS"
            "vless://" -> "VLESS" to "VLESS"
            "vmess://" -> "VMess" to "VMESS"
            "trojan://" -> "Trojan" to "TROJAN"
            "hysteria2://", "hy2://" -> "Other" to "HYSTERIA2"
            "hysteria://" -> "Other" to "HYSTERIA"
            "tuic://" -> "Other" to "TUIC"
            else -> fallbackCategory to fallbackCategory.uppercase()
        }
    }

    private fun normalizeCountryCode(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "Unknown"
        return if (trimmed.length <= 3 && trimmed.all { it.isLetter() }) {
            trimmed.uppercase()
        } else {
            trimmed
        }
    }

    private fun extractHost(link: String, scheme: String): String {
        return try {
            if (scheme == "vmess://") {
                val encoded = link.substring(scheme.length).substringBefore("#").trim()
                val decoded = String(ProxyParser.decodeBase64Flexible(encoded), StandardCharsets.UTF_8)
                json.parseToJsonElement(decoded).jsonObject["add"]?.jsonPrimitive?.content ?: ""
            } else {
                val withoutScheme = link.substring(scheme.length)
                val hostPart = withoutScheme.substringBefore("#").substringBefore("?")
                val atPart = if (hostPart.contains("@")) hostPart.substringAfter("@") else hostPart
                if (atPart.startsWith("[")) {
                    atPart.substringAfter("[").substringBefore("]")
                } else {
                    atPart.substringBefore(":").substringBefore("/")
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun getCountryFlag(countryCode: String): String {
        val clean = countryCode.trim().uppercase()
        if (clean.length == 2 && clean.all { it in 'A'..'Z' }) {
            val first = Character.codePointAt(clean, 0) - 0x41 + 0x1F1E6
            val second = Character.codePointAt(clean, 1) - 0x41 + 0x1F1E6
            return String(Character.toChars(first)) + String(Character.toChars(second))
        }
        return "🌐"
    }
}
