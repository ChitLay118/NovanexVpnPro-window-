package core

import data.AppControlConfig
import data.AppSettings
import data.IpInfo
import data.Profile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@Serializable
data class AuthRequest(val username: String, val password: String)

@Serializable
data class AuthResponse(val token: String)

@Serializable
data class ProfilesPayload(val profiles: List<Profile>)

/**
 * Pure Kotlin JVM HTTP client for subscription fetching, free server lists,
 * remote app config, IP geolocation check, and profile sync APIs.
 */
object NetworkClient {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    const val FREE_SERVERS_URL =
        "https://raw.githubusercontent.com/ChitLay118/NOVANEX-VPN-SERVER/refs/heads/main/ss_only.txt"
    const val ALL_SERVERS_URL =
        "https://raw.githubusercontent.com/ChitLay118/NOVANEX-VPN-SERVER/refs/heads/main/all_servers.txt"
    const val APP_CONFIG_URL =
        "https://raw.githubusercontent.com/ChitLay118/NOVANEX-VPN-SERVER/refs/heads/main/app_config.json"

    suspend fun login(server: String, username: String, password: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = server.trim().trimEnd('/')
                val body = json.encodeToString(AuthRequest.serializer(), AuthRequest(username, password))
                    .toRequestBody(jsonMediaType)
                val request = Request.Builder()
                    .url("$baseUrl/login")
                    .post(body)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw Exception("Login failed: HTTP ${response.code}")
                    val respBody = response.body?.string() ?: throw Exception("Empty response")
                    json.decodeFromString<AuthResponse>(respBody).token
                }
            }
        }

    suspend fun register(server: String, username: String, password: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = server.trim().trimEnd('/')
                val body = json.encodeToString(AuthRequest.serializer(), AuthRequest(username, password))
                    .toRequestBody(jsonMediaType)
                val request = Request.Builder()
                    .url("$baseUrl/register")
                    .post(body)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw Exception("Registration failed: HTTP ${response.code}")
                    val respBody = response.body?.string() ?: throw Exception("Empty response")
                    json.decodeFromString<AuthResponse>(respBody).token
                }
            }
        }

    suspend fun pushProfiles(settings: AppSettings, profiles: List<Profile>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = settings.authToken ?: throw Exception("Not authenticated")
                val server = settings.authServer?.trim()?.trimEnd('/') ?: throw Exception("No server configured")
                val body = json.encodeToString(ProfilesPayload.serializer(), ProfilesPayload(profiles))
                    .toRequestBody(jsonMediaType)
                val request = Request.Builder()
                    .url("$server/profiles")
                    .header("Authorization", "Bearer $token")
                    .post(body)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw Exception("Push failed: HTTP ${response.code}")
                }
            }
        }

    suspend fun pullProfiles(settings: AppSettings): Result<List<Profile>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = settings.authToken ?: throw Exception("Not authenticated")
                val server = settings.authServer?.trim()?.trimEnd('/') ?: throw Exception("No server configured")
                val request = Request.Builder()
                    .url("$server/profiles")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw Exception("Pull failed: HTTP ${response.code}")
                    val respBody = response.body?.string() ?: throw Exception("Empty response")
                    json.decodeFromString<ProfilesPayload>(respBody).profiles
                }
            }
        }

    suspend fun fetchAppConfig(url: String = APP_CONFIG_URL): Result<AppControlConfig> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "NOVANEX-VPN-Desktop/2.0")
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw Exception("App config HTTP ${response.code}")
                    val respBody = response.body?.string() ?: throw Exception("Empty app config")
                    json.decodeFromString<AppControlConfig>(respBody)
                }
            }
        }

    suspend fun importSubscription(url: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(url.trim())
                    .header("User-Agent", "NOVANEX-VPN-Desktop/2.0")
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw Exception("Import failed: HTTP ${response.code}")
                    response.body?.string() ?: throw Exception("Empty response")
                }
            }
        }

    suspend fun fetchFreeServers(url: String = ALL_SERVERS_URL): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "NOVANEX-VPN-Desktop/2.0")
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw Exception("Server returned HTTP ${response.code}")
                    response.body?.string() ?: throw Exception("Empty response from server")
                }
            }
        }

    suspend fun checkIp(proxyPort: Int? = null): Result<IpInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val ipClient = if (proxyPort != null && proxyPort in 1..65535) {
                    client.newBuilder()
                        .proxy(
                            java.net.Proxy(
                                java.net.Proxy.Type.HTTP,
                                java.net.InetSocketAddress("127.0.0.1", proxyPort)
                            )
                        )
                        .build()
                } else {
                    client
                }
                val request = Request.Builder()
                    .url("https://ipinfo.io/json")
                    .header("User-Agent", "NOVANEX-VPN-Desktop/2.0")
                    .get()
                    .build()
                ipClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw Exception("IP check failed: HTTP ${response.code}")
                    val body = response.body?.string() ?: throw Exception("Empty response")
                    val jsonObj = json.parseToJsonElement(body).jsonObject
                    IpInfo(
                        ip = jsonObj["ip"]?.jsonPrimitive?.content ?: "Unknown",
                        region = jsonObj["region"]?.jsonPrimitive?.content ?: ""
                    )
                }
            }
        }
}
