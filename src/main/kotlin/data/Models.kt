package data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Profile(
    val id: String,
    val name: String,
    val server: String,
    val protocol: String,
    @SerialName("config_link") val configLink: String,
    @SerialName("source_domain") val sourceDomain: String = "local",
    @SerialName("total_up") val totalUp: Long? = null,
    @SerialName("total_down") val totalDown: Long? = null
)

@Serializable
data class AppSettings(
    @SerialName("mixed_port") val mixedPort: Int = 20808,
    @SerialName("enable_system_proxy") val enableSystemProxy: Boolean = true,
    @SerialName("clash_api_port") val clashApiPort: Int = 19090,
    val mtu: Int = 9000,
    val dns: String = "1.1.1.1",
    @SerialName("bypass_lan") val bypassLan: Boolean = true,
    @SerialName("block_ads") val blockAds: Boolean = false,
    @SerialName("tls_fragment") val tlsFragment: Boolean = false,
    @SerialName("tls_fragment_size") val tlsFragmentSize: String = "10-30",
    @SerialName("tls_fragment_sleep") val tlsFragmentSleep: String = "2-8",
    @SerialName("tls_mixed_sni_case") val tlsMixedSniCase: Boolean = false,
    @SerialName("tls_padding") val tlsPadding: Boolean = false,
    @SerialName("sni_spoof_enabled") val sniSpoofEnabled: Boolean = false,
    @SerialName("sni_spoof_value") val sniSpoofValue: String = "",
    @SerialName("enable_lan_sharing") val enableLanSharing: Boolean = false,
    @SerialName("lan_sharing_port") val lanSharingPort: Int = 12338,
    @SerialName("auto_update_interval_hours") val autoUpdateIntervalHours: Int = 6,
    @SerialName("subscription_urls") val subscriptionUrls: Map<String, String> = emptyMap(),
    @SerialName("subscription_last_updated") val subscriptionLastUpdated: Map<String, Long> = emptyMap(),
    @SerialName("auth_server") val authServer: String? = null,
    @SerialName("auth_token") val authToken: String? = null,
    @SerialName("skip_auth") val skipAuth: Boolean = true,
    @SerialName("pending_sync_upload") val pendingSyncUpload: Boolean = false,
    @SerialName("routing_mode") val routingMode: String = "all",
    @SerialName("routing_apps") val routingApps: List<String> = emptyList(),
    @SerialName("routing_domains") val routingDomains: List<String> = emptyList(),
    @SerialName("proxy_chain_enabled") val proxyChainEnabled: Boolean = false,
    @SerialName("proxy_chain") val proxyChain: List<String> = emptyList(),
    @SerialName("proxy_chain_exit") val proxyChainExit: String = ""
)

@Serializable
data class AppControlConfig(
    @SerialName("app_enabled") val appEnabled: Boolean = true,
    @SerialName("maintenance_title") val maintenanceTitle: String = "Maintenance",
    @SerialName("maintenance_message") val maintenanceMessage: String = "The service is currently under maintenance. Please try again later.",
    @SerialName("latest_version_code") val latestVersionCode: Int = 1,
    @SerialName("force_update") val forceUpdate: Boolean = false,
    @SerialName("update_title") val updateTitle: String = "Update Available",
    @SerialName("update_message") val updateMessage: String = "A new version of NOVANEX VPN Pro is available.",
    @SerialName("telegram_url") val telegramUrl: String = "https://t.me/novanexvpnapp"
)

@Serializable
data class IpInfo(
    val ip: String,
    val region: String = ""
)

@Serializable
data class ProfilePing(
    val id: String,
    @SerialName("ping_ms") val pingMs: Long?
)

sealed class ConfigSource {
    abstract val key: String
    abstract val label: String
    abstract val detail: String
    abstract val domain: String

    data class Subscription(
        override val key: String,
        override val domain: String,
        override val label: String,
        override val detail: String,
        val count: Int
    ) : ConfigSource()

    data class SingleProfile(
        override val key: String,
        override val label: String,
        override val detail: String,
        val profileId: String
    ) : ConfigSource() {
        override val domain: String = "local"
    }
}

data class TrafficStats(
    val uploadSpeed: Long = 0,
    val downloadSpeed: Long = 0,
    val totalUp: Long = 0,
    val totalDown: Long = 0
)

enum class VpnState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

@Serializable
data class OnlineServer(
    val id: String = UUID.randomUUID().toString(),
    val country: String,
    val name: String,
    val key: String,
    val protocol: String = "Shadowsocks",
    val protocolLabel: String = "SHADOWSOCKS",
    val host: String = ""
)

@Serializable
data class CountryServerGroup(
    val country: String,
    val servers: List<OnlineServer>
)
