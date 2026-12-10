package core

import data.Profile
import data.ProfilePing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * Pure Kotlin JVM latency tester supporting concurrent TCP handshake pings
 * and URL/HTTP latency checks through the local sing-box proxy.
 */
object PingManager {

    private const val TIMEOUT_MS = 2000
    private const val MAX_CONCURRENT = 12

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun pingProfiles(profiles: List<Profile>): List<ProfilePing> = withContext(Dispatchers.IO) {
        val semaphore = Semaphore(MAX_CONCURRENT)
        profiles.map { profile ->
            async {
                semaphore.withPermit {
                    ProfilePing(id = profile.id, pingMs = pingProfile(profile))
                }
            }
        }.awaitAll()
    }

    /**
     * Measures direct TCP handshake latency (in milliseconds) to the profile's server & port.
     */
    fun pingProfile(profile: Profile): Long? {
        return try {
            val server = profile.server.trim()
            val port = extractPort(profile.configLink)
            if (server.isEmpty() || server.equals("Auto", ignoreCase = true) || port !in 1..65535) {
                return null
            }
            val startTime = System.currentTimeMillis()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(server, port), TIMEOUT_MS)
            }
            System.currentTimeMillis() - startTime
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Measures end-to-end HTTP URL latency through the active local sing-box mixed proxy.
     */
    suspend fun measureProxyUrlLatency(
        proxyHost: String = "127.0.0.1",
        proxyPort: Int = 20808,
        testUrl: String = "https://www.gstatic.com/generate_204",
        timeoutMs: Long = 5000L
    ): Long? = withContext(Dispatchers.IO) {
        runCatching {
            val client = OkHttpClient.Builder()
                .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(proxyHost, proxyPort)))
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build()

            val request = Request.Builder()
                .url(testUrl)
                .head()
                .build()

            val startTime = System.currentTimeMillis()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 204) {
                    return@runCatching null
                }
                System.currentTimeMillis() - startTime
            }
        }.getOrNull()
    }

    private fun extractPort(link: String): Int {
        return try {
            val trimmed = link.trim()
            when {
                trimmed.startsWith("vmess://", ignoreCase = true) -> {
                    val encoded = trimmed.substringAfter("://").substringBefore("#")
                    val decoded = String(ProxyParser.decodeBase64Flexible(encoded), StandardCharsets.UTF_8)
                    val obj = json.parseToJsonElement(decoded).jsonObject
                    val portElem = obj["port"]?.jsonPrimitive
                    portElem?.intOrNull ?: portElem?.content?.toIntOrNull() ?: 443
                }
                trimmed.startsWith("{") -> {
                    val obj = json.parseToJsonElement(trimmed).jsonObject
                    val portElem = obj["server_port"]?.jsonPrimitive
                    portElem?.intOrNull ?: portElem?.content?.toIntOrNull() ?: 443
                }
                else -> {
                    val withoutScheme = trimmed.substringAfter("://")
                    val hostPart = withoutScheme.substringBefore("#").substringBefore("?")
                    val afterAt = if (hostPart.contains("@")) hostPart.substringAfter("@") else hostPart
                    if (afterAt.startsWith("[")) {
                        afterAt.substringAfter("]:", "").substringBefore("/").toIntOrNull() ?: 443
                    } else {
                        afterAt.substringAfter(":", "").substringBefore("/").toIntOrNull() ?: 443
                    }
                }
            }
        } catch (_: Exception) {
            443
        }
    }
}
