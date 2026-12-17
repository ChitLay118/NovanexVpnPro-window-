package viewmodel

import core.*
import data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.swing.Swing
import java.io.File
import java.net.URI

/**
 * Pure Kotlin Desktop state holder managing profiles, subscriptions, pings,
 * Windows sing-box lifecycle, and UI notifications.
 */
class DesktopViewModel {

    companion object {
        const val APP_VERSION_NAME = "2.0.0"
        const val APP_VERSION_CODE = 2
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)

    private val profileRepo = DesktopProfileRepository()
    private val settingsRepo = DesktopSettingsRepository()

    private val _profiles = MutableStateFlow<List<Profile>>(emptyList())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val themeFlow: Flow<String> = settingsRepo.themeFlow

    private val _selectedConfigDomain = MutableStateFlow("all")
    val selectedConfigDomain: StateFlow<String> = _selectedConfigDomain.asStateFlow()

    private val _selectedProfileId = MutableStateFlow("")
    val selectedProfileId: StateFlow<String> = _selectedProfileId.asStateFlow()

    private val _selectedProxyMode = MutableStateFlow("manual")
    val selectedProxyMode: StateFlow<String> = _selectedProxyMode.asStateFlow()

    private val _profilePings = MutableStateFlow<Map<String, Long?>>(emptyMap())
    val profilePings: StateFlow<Map<String, Long?>> = _profilePings.asStateFlow()

    private val _ipInfo = MutableStateFlow<IpInfo?>(null)
    val ipInfo: StateFlow<IpInfo?> = _ipInfo.asStateFlow()

    private val _isCheckingIp = MutableStateFlow(false)
    val isCheckingIp: StateFlow<Boolean> = _isCheckingIp.asStateFlow()

    val logs: StateFlow<List<String>> = SingBoxManager.logs

    private val _logLimit = MutableStateFlow(500)
    val logLimit: StateFlow<Int> = _logLimit.asStateFlow()

    val vpnState: StateFlow<VpnState> = SingBoxManager.vpnState
    val vpnErrorMessage: StateFlow<String?> = SingBoxManager.errorMessage
    val trafficStats: StateFlow<TrafficStats> = SingBoxManager.trafficStats

    private val _connectionDuration = MutableStateFlow(0L)
    val connectionDuration: StateFlow<Long> = _connectionDuration.asStateFlow()

    private val _showOnboarding = MutableStateFlow(false)
    val showOnboarding: StateFlow<Boolean> = _showOnboarding.asStateFlow()

    private val _showAddDialog = MutableStateFlow(false)
    val showAddDialog: StateFlow<Boolean> = _showAddDialog.asStateFlow()

    private val _onlineServerGroups = MutableStateFlow<List<CountryServerGroup>>(emptyList())
    val onlineServerGroups: StateFlow<List<CountryServerGroup>> = _onlineServerGroups.asStateFlow()

    private val _isLoadingOnlineServers = MutableStateFlow(false)
    val isLoadingOnlineServers: StateFlow<Boolean> = _isLoadingOnlineServers.asStateFlow()

    private val _onlineServersError = MutableStateFlow<String?>(null)
    val onlineServersError: StateFlow<String?> = _onlineServersError.asStateFlow()

    private val _showOnlineServersDialog = MutableStateFlow(false)
    val showOnlineServersDialog: StateFlow<Boolean> = _showOnlineServersDialog.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _isSyncingFreeServers = MutableStateFlow(false)
    val isSyncingFreeServers: StateFlow<Boolean> = _isSyncingFreeServers.asStateFlow()

    private val _activeTab = MutableStateFlow("connection")
    val activeTab: StateFlow<String> = _activeTab.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _appControlConfig = MutableStateFlow<AppControlConfig?>(null)
    val appControlConfig: StateFlow<AppControlConfig?> = _appControlConfig.asStateFlow()

    private val _updateDialogDismissed = MutableStateFlow(false)
    val updateDialogDismissed: StateFlow<Boolean> = _updateDialogDismissed.asStateFlow()

    val sources: StateFlow<List<ConfigSource>> = _profiles.map { profiles ->
        val list = mutableListOf<ConfigSource>()
        val grouped = profiles.groupBy { it.sourceDomain }
        grouped.forEach { (domain, domainProfiles) ->
            if (domain == "local") {
                domainProfiles.forEach { profile ->
                    list.add(
                        ConfigSource.SingleProfile(
                            key = profile.id,
                            label = profile.name,
                            detail = "${profile.protocol} • ${profile.server}",
                            profileId = profile.id
                        )
                    )
                }
            } else {
                list.add(
                    ConfigSource.Subscription(
                        key = domain,
                        domain = domain,
                        label = domain,
                        detail = "${domainProfiles.size} proxies",
                        count = domainProfiles.size
                    )
                )
            }
        }
        list
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        scope.launch { checkAppConfig() }
        scope.launch {
            loadProfiles()
            loadSettings()
            checkAllServersInBackground()
            autoRefreshSubscriptionsIfDue()
        }

        // Connection duration ticker
        scope.launch {
            while (isActive) {
                delay(1000)
                if (vpnState.value == VpnState.CONNECTED) {
                    _connectionDuration.value = SingBoxManager.connectionDurationMs
                } else {
                    _connectionDuration.value = 0L
                }
            }
        }

        // Refresh ping & surface core errors
        scope.launch {
            vpnState.collect { state ->
                if (state == VpnState.CONNECTED) {
                    refreshActiveProfilePing()
                } else if (state == VpnState.ERROR) {
                    vpnErrorMessage.value?.let { msg ->
                        _toastMessage.tryEmit(msg)
                    }
                }
            }
        }
    }

    private suspend fun loadProfiles() {
        _profiles.value = profileRepo.loadProfiles()
        if (_selectedProfileId.value.isEmpty() && _profiles.value.isNotEmpty()) {
            _selectedProfileId.value = _profiles.value.first().id
        }
    }

    private suspend fun loadSettings() {
        _settings.value = settingsRepo.loadSettings()
        if (!_settings.value.skipAuth && _settings.value.authToken == null) {
            _showOnboarding.value = true
        }
    }

    fun setActiveTab(tab: String) {
        _activeTab.value = tab
    }

    fun setShowAddDialog(show: Boolean) {
        _showAddDialog.value = show
    }

    fun setShowOnlineServersDialog(show: Boolean) {
        _showOnlineServersDialog.value = show
        if (show && _onlineServerGroups.value.isEmpty() && !_isLoadingOnlineServers.value) {
            fetchOnlineServers(silent = false)
        }
    }

    fun showToast(message: String) {
        _toastMessage.tryEmit(message)
    }

    fun fetchOnlineServers(silent: Boolean = false) {
        scope.launch {
            _isLoadingOnlineServers.value = true
            _onlineServersError.value = null
            if (!silent) SingBoxManager.appendLog("Fetching online free servers...")

            NetworkClient.fetchFreeServers(NetworkClient.ALL_SERVERS_URL)
                .onSuccess { rawContent ->
                    val groups = OnlineServerParser.parse(rawContent)
                    _onlineServerGroups.value = groups
                    _isLoadingOnlineServers.value = false
                    val total = groups.sumOf { it.servers.size }
                    SingBoxManager.appendLog("Loaded $total free servers across ${groups.size} countries.")
                    if (!silent) _toastMessage.tryEmit("Loaded $total free servers")
                }
                .onFailure { err ->
                    _isLoadingOnlineServers.value = false
                    val msg = err.message ?: "Failed to fetch online servers"
                    _onlineServersError.value = msg
                    SingBoxManager.appendLog("Failed to fetch free servers: $msg")
                    if (!silent) _toastMessage.tryEmit("Failed to load online servers: $msg")
                }
        }
    }

    fun connectWithOnlineServer(server: OnlineServer) {
        scope.launch {
            try {
                val existing = _profiles.value.find { it.configLink.trim() == server.key.trim() }
                val profile = existing ?: run {
                    val parsed = ProxyParser.parseProfileFromLink(
                        link = server.key.trim(),
                        name = server.name,
                        sourceDomain = "Online Servers"
                    ) ?: throw IllegalArgumentException("Failed to parse server key")
                    profileRepo.addProfile(parsed)
                    loadProfiles()
                    parsed
                }
                startConnectionWithProfile(profile)
            } catch (e: Exception) {
                val msg = e.message ?: "Connection failed"
                _error.value = msg
                _toastMessage.tryEmit("Connection error: $msg")
                SingBoxManager.appendLog("Failed to connect online server: $msg")
            }
        }
    }

    fun connectWithProfile(profile: Profile) {
        scope.launch {
            try {
                startConnectionWithProfile(profile)
            } catch (e: Exception) {
                val msg = e.message ?: "Connection failed"
                _error.value = msg
                _toastMessage.tryEmit("Connection error: $msg")
                SingBoxManager.appendLog("Failed to connect profile: $msg")
            }
        }
    }

    private suspend fun startConnectionWithProfile(profile: Profile) {
        _selectedProfileId.value = profile.id
        _selectedProxyMode.value = "manual"
        _selectedConfigDomain.value = "all"
        SingBoxManager.appendLog("Selected server: ${profile.name}")
        _toastMessage.tryEmit("Connecting to ${profile.name}...")

        val currentSettings = _settings.value
        val configJson = ConfigBuilder.buildConfig(
            profile = profile,
            settings = currentSettings,
            allProfiles = _profiles.value
        )
        val proxyEndpoint = ConfigBuilder.desktopProxyEndpoint(
            configJson = configJson,
            fallbackPort = currentSettings.mixedPort
        )

        val result = SingBoxManager.start(
            configJson = configJson,
            enableSystemProxy = currentSettings.enableSystemProxy,
            proxyHost = proxyEndpoint.host,
            proxyPort = proxyEndpoint.port,
            clashApiPort = currentSettings.clashApiPort
        )
        result.onFailure { err ->
            _toastMessage.tryEmit("VPN start failed: ${err.message}")
        }
    }

    fun toggleVpn() {
        scope.launch {
            val state = vpnState.value
            if (state == VpnState.CONNECTED || state == VpnState.CONNECTING) {
                SingBoxManager.stop()
                _toastMessage.tryEmit("VPN disconnected")
            } else {
                val profileId = _selectedProfileId.value
                val profile = _profiles.value.find { it.id == profileId }
                    ?: _profiles.value.firstOrNull()
                if (profile == null) {
                    _toastMessage.tryEmit("No profile selected. Add or sync a server first.")
                    _showAddDialog.value = true
                    return@launch
                }
                _selectedProfileId.value = profile.id
                try {
                    startConnectionWithProfile(profile)
                } catch (e: Exception) {
                    _toastMessage.tryEmit("Connection error: ${e.message}")
                }
            }
        }
    }

    fun syncFreeMultiProtocolServers(silent: Boolean = false) {
        scope.launch {
            _isSyncingFreeServers.value = true
            try {
                if (!silent) SingBoxManager.appendLog("Syncing free servers from all_servers.txt...")
                val content = NetworkClient.importSubscription(NetworkClient.ALL_SERVERS_URL).getOrThrow()
                val domain = "Free Servers"

                val newProfiles = ProxyParser.parseSubscription(content, domain)
                if (newProfiles.isEmpty()) {
                    _isSyncingFreeServers.value = false
                    if (!silent) _toastMessage.tryEmit("No valid profiles found in free server list")
                    return@launch
                }

                val current = profileRepo.loadProfiles()
                    .filterNot { it.sourceDomain == domain }
                    .toMutableList()
                current.addAll(newProfiles)
                profileRepo.saveProfiles(current)
                loadProfiles()

                if (_selectedProfileId.value.isEmpty() && newProfiles.isNotEmpty()) {
                    _selectedProfileId.value = newProfiles.first().id
                }

                val updatedTimestamps = _settings.value.subscriptionLastUpdated.toMutableMap()
                updatedTimestamps[domain] = System.currentTimeMillis()
                updateSettings(_settings.value.copy(subscriptionLastUpdated = updatedTimestamps))

                _isSyncingFreeServers.value = false
                SingBoxManager.appendLog("Synced ${newProfiles.size} free multi-protocol servers.")
                if (!silent) _toastMessage.tryEmit("Synced ${newProfiles.size} free servers!")
            } catch (e: Exception) {
                _isSyncingFreeServers.value = false
                val msg = e.message ?: "Failed to sync free servers"
                SingBoxManager.appendLog("Sync failed: $msg")
                if (!silent) _toastMessage.tryEmit("Sync failed: $msg")
            }
        }
    }

    private suspend fun checkAllServersInBackground() {
        NetworkClient.fetchFreeServers(NetworkClient.ALL_SERVERS_URL).onSuccess { rawContent ->
            val groups = OnlineServerParser.parse(rawContent)
            _onlineServerGroups.value = groups
            _onlineServersError.value = null

            val domain = "Free Servers"
            val newProfiles = ProxyParser.parseSubscription(rawContent, domain)
            if (newProfiles.isNotEmpty()) {
                val allExisting = profileRepo.loadProfiles()
                val existingKeys = allExisting.filter { it.sourceDomain == domain }.map { it.configLink.trim() }
                val newKeys = newProfiles.map { it.configLink.trim() }

                if (existingKeys != newKeys) {
                    val prevSelectedKey = allExisting.find { it.id == _selectedProfileId.value }?.configLink?.trim()
                    val updatedList = allExisting.filter { it.sourceDomain != domain }.toMutableList()
                    updatedList.addAll(newProfiles)
                    profileRepo.saveProfiles(updatedList)
                    loadProfiles()

                    if (prevSelectedKey != null) {
                        newProfiles.find { it.configLink.trim() == prevSelectedKey }?.let {
                            _selectedProfileId.value = it.id
                        }
                    } else if (_selectedProfileId.value.isEmpty()) {
                        _selectedProfileId.value = newProfiles.first().id
                    }
                }

                val updatedTimestamps = _settings.value.subscriptionLastUpdated.toMutableMap()
                updatedTimestamps[domain] = System.currentTimeMillis()
                updateSettings(_settings.value.copy(subscriptionLastUpdated = updatedTimestamps))
            }
        }
    }

    private suspend fun checkAppConfig() {
        NetworkClient.fetchAppConfig().onSuccess { config ->
            _appControlConfig.value = config
        }
    }

    fun dismissUpdateDialog() {
        _updateDialogDismissed.value = true
    }

    private fun autoRefreshSubscriptionsIfDue() {
        val currentSettings = _settings.value
        val intervalHours = currentSettings.autoUpdateIntervalHours
        if (intervalHours <= 0) return

        val intervalMs = intervalHours * 3600_000L
        val now = System.currentTimeMillis()

        val hasFreeServers = _profiles.value.any { it.sourceDomain == "Free Servers" }
        val lastFreeSync = currentSettings.subscriptionLastUpdated["Free Servers"] ?: 0L
        if (hasFreeServers && now - lastFreeSync >= intervalMs) {
            syncFreeMultiProtocolServers(silent = true)
        }

        currentSettings.subscriptionUrls.forEach { (domain, url) ->
            val lastUpdated = currentSettings.subscriptionLastUpdated[domain] ?: 0L
            if (now - lastUpdated >= intervalMs) {
                importSubscription(url, silent = true)
            }
        }
    }

    fun setLogLimit(limit: Int) {
        _logLimit.value = limit
    }

    fun clearLogs() {
        SingBoxManager.clearLogs()
        _toastMessage.tryEmit("Logs cleared")
    }

    fun clearError() {
        _error.value = null
    }

    fun selectSource(source: ConfigSource) {
        _selectedConfigDomain.value = source.domain
        if (source is ConfigSource.SingleProfile) {
            _selectedProfileId.value = source.profileId
        }
    }

    fun selectProxy(id: String) {
        _selectedProfileId.value = id
        _selectedProxyMode.value = "manual"
    }

    fun selectAutoProxy() {
        _selectedProxyMode.value = "auto"
        val pings = _profilePings.value
        val best = _profiles.value
            .filter { pings[it.id] != null }
            .minByOrNull { pings[it.id]!! }
        if (best != null) {
            _selectedProfileId.value = best.id
            _toastMessage.tryEmit("Auto-selected ${best.name} (${pings[best.id]}ms)")
        } else {
            refreshPings()
        }
    }

    fun addProfile(name: String, link: String) {
        scope.launch {
            try {
                val profile = ProxyParser.parseProfileFromLink(link, name.ifEmpty { null })
                    ?: throw IllegalArgumentException("Failed to parse profile link")
                profileRepo.addProfile(profile)
                loadProfiles()
                _selectedProfileId.value = profile.id
                SingBoxManager.appendLog("Profile '${profile.name}' added successfully.")
                _toastMessage.tryEmit("Added profile: ${profile.name}")
            } catch (e: Exception) {
                _error.value = e.message
                _toastMessage.tryEmit("Invalid config: ${e.message}")
            }
        }
    }

    fun importFromClipboardText(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return

        val lower = trimmed.lowercase()
        val isSub = lower.startsWith("http://") || lower.startsWith("https://")
        if (isSub) {
            importSubscription(trimmed)
            return
        }

        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        if (lines.size > 1 && lines.any { ProxyParser.detectProtocol(it) != "unknown" }) {
            scope.launch {
                val parsed = ProxyParser.parseSubscription(trimmed, "Clipboard Import")
                if (parsed.isNotEmpty()) {
                    val current = profileRepo.loadProfiles().toMutableList()
                    current.addAll(parsed)
                    profileRepo.saveProfiles(current)
                    loadProfiles()
                    _selectedProfileId.value = parsed.first().id
                    SingBoxManager.appendLog("Imported ${parsed.size} profiles from clipboard.")
                    _toastMessage.tryEmit("Imported ${parsed.size} profiles from clipboard")
                } else {
                    _toastMessage.tryEmit("No valid proxy links found in clipboard")
                }
            }
        } else if (ProxyParser.detectProtocol(trimmed) != "unknown") {
            addProfile("", trimmed)
        } else {
            _toastMessage.tryEmit("Clipboard text is not a recognized VPN link or subscription URL")
        }
    }

    fun importFromFile(file: File) {
        scope.launch {
            try {
                val content = withContext(Dispatchers.IO) { file.readText(Charsets.UTF_8) }.trim()
                if (content.isEmpty()) {
                    _toastMessage.tryEmit("Selected file is empty")
                    return@launch
                }

                if (content.startsWith("{")) {
                    val profileName = file.nameWithoutExtension.ifBlank { "Imported JSON" }
                    val profile = ProxyParser.parseProfileFromLink(content, profileName)
                        ?: throw IllegalArgumentException("Unrecognized JSON config structure")
                    profileRepo.addProfile(profile)
                    loadProfiles()
                    _selectedProfileId.value = profile.id
                    SingBoxManager.appendLog("Imported JSON config '${profile.name}' from ${file.name}")
                    _toastMessage.tryEmit("Imported config: ${profile.name}")
                } else {
                    val sourceName = file.nameWithoutExtension.ifBlank { "File Import" }
                    val imported = ProxyParser.parseSubscription(content, sourceName)
                    if (imported.isEmpty()) {
                        throw IllegalArgumentException("No valid proxy links found in ${file.name}")
                    }
                    val current = profileRepo.loadProfiles().toMutableList()
                    current.addAll(imported)
                    profileRepo.saveProfiles(current)
                    loadProfiles()
                    _selectedProfileId.value = imported.first().id
                    SingBoxManager.appendLog("Imported ${imported.size} profiles from ${file.name}")
                    _toastMessage.tryEmit("Imported ${imported.size} profiles from ${file.name}")
                }
            } catch (e: Exception) {
                val msg = e.message ?: "Failed to import file"
                SingBoxManager.appendLog("File import failed: $msg")
                _toastMessage.tryEmit("File import failed: $msg")
            }
        }
    }

    fun importSubscription(url: String, silent: Boolean = false) {
        scope.launch {
            try {
                if (!silent) SingBoxManager.appendLog("Importing subscription from $url...")
                val content = NetworkClient.importSubscription(url).getOrThrow()
                val domain = try {
                    URI(url.trim()).host ?: url
                } catch (_: Exception) {
                    url
                }

                val parsed = ProxyParser.parseSubscription(content, domain)
                if (parsed.isEmpty()) throw IllegalArgumentException("No valid profiles found in subscription")

                val current = profileRepo.loadProfiles()
                    .filterNot { it.sourceDomain == domain }
                    .toMutableList()
                current.addAll(parsed)
                profileRepo.saveProfiles(current)
                loadProfiles()

                val updatedUrls = _settings.value.subscriptionUrls.toMutableMap()
                updatedUrls[domain] = url
                val updatedTimestamps = _settings.value.subscriptionLastUpdated.toMutableMap()
                updatedTimestamps[domain] = System.currentTimeMillis()
                updateSettings(
                    _settings.value.copy(
                        subscriptionUrls = updatedUrls,
                        subscriptionLastUpdated = updatedTimestamps
                    )
                )

                SingBoxManager.appendLog("Imported ${parsed.size} profiles from $domain")
                if (!silent) _toastMessage.tryEmit("Imported ${parsed.size} profiles from $domain")
            } catch (e: Exception) {
                if (!silent) {
                    _error.value = e.message
                    _toastMessage.tryEmit("Import failed: ${e.message}")
                }
                SingBoxManager.appendLog("Import failed: ${e.message}")
            }
        }
    }

    fun deleteSource(source: ConfigSource) {
        scope.launch {
            when (source) {
                is ConfigSource.SingleProfile -> {
                    profileRepo.deleteProfile(source.profileId)
                    SingBoxManager.appendLog("Profile '${source.label}' deleted.")
                }
                is ConfigSource.Subscription -> {
                    profileRepo.deleteProfilesBySource(source.domain)
                    SingBoxManager.appendLog("Subscription '${source.domain}' deleted.")
                }
            }
            loadProfiles()
        }
    }

    fun refreshPings() {
        scope.launch {
            val currentProfiles = _profiles.value.let { list ->
                val domain = _selectedConfigDomain.value
                if (domain == "all") list else list.filter { it.sourceDomain == domain }
            }
            SingBoxManager.appendLog("Pinging ${currentProfiles.size} profiles...")
            val pings = PingManager.pingProfiles(currentProfiles)
            val pingMap = pings.associate { it.id to it.pingMs }
            _profilePings.value = _profilePings.value + pingMap
            SingBoxManager.appendLog("Ping complete.")
        }
    }

    fun refreshActiveProfilePing() {
        val profile = _profiles.value.find { it.id == _selectedProfileId.value } ?: return
        scope.launch {
            val latency = if (vpnState.value == VpnState.CONNECTED) {
                PingManager.measureProxyUrlLatency(proxyPort = _settings.value.mixedPort)
                    ?: PingManager.pingProfile(profile)
            } else {
                PingManager.pingProfile(profile)
            }
            _profilePings.value = _profilePings.value + (profile.id to latency)
        }
    }

    fun checkIp() {
        scope.launch {
            _isCheckingIp.value = true
            val proxyPort = if (vpnState.value == VpnState.CONNECTED) _settings.value.mixedPort else null
            val result = NetworkClient.checkIp(proxyPort = proxyPort)
            _ipInfo.value = result.getOrNull()
            _isCheckingIp.value = false
        }
    }

    fun updateSettings(newSettings: AppSettings) {
        scope.launch {
            _settings.value = newSettings
            settingsRepo.saveSettings(newSettings)
        }
    }

    fun setTheme(theme: String) {
        settingsRepo.setTheme(theme)
    }

    fun skipOnboarding() {
        scope.launch {
            updateSettings(_settings.value.copy(skipAuth = true))
            _showOnboarding.value = false
        }
    }

    fun reShowOnboarding() {
        _showOnboarding.value = true
    }

    fun login(server: String, username: String, password: String) {
        scope.launch {
            NetworkClient.login(server, username, password)
                .onSuccess { token ->
                    updateSettings(_settings.value.copy(authServer = server, authToken = token, skipAuth = false))
                    _showOnboarding.value = false
                    SingBoxManager.appendLog("Logged in to $server")
                }
                .onFailure { e -> _error.value = e.message }
        }
    }

    fun register(server: String, username: String, password: String) {
        scope.launch {
            NetworkClient.register(server, username, password)
                .onSuccess { token ->
                    updateSettings(_settings.value.copy(authServer = server, authToken = token, skipAuth = false))
                    _showOnboarding.value = false
                    SingBoxManager.appendLog("Registered on $server")
                }
                .onFailure { e -> _error.value = e.message }
        }
    }

    fun pushProfiles() {
        scope.launch {
            NetworkClient.pushProfiles(_settings.value, _profiles.value)
                .onSuccess {
                    SingBoxManager.appendLog("Profiles synced to server.")
                    _toastMessage.tryEmit("Profiles pushed to server")
                }
                .onFailure {
                    SingBoxManager.appendLog("Sync failed: ${it.message}")
                    _toastMessage.tryEmit("Sync failed: ${it.message}")
                }
        }
    }

    fun pullProfiles() {
        scope.launch {
            NetworkClient.pullProfiles(_settings.value)
                .onSuccess { pulled ->
                    profileRepo.saveProfiles(pulled)
                    loadProfiles()
                    SingBoxManager.appendLog("Pulled ${pulled.size} profiles from server.")
                    _toastMessage.tryEmit("Pulled ${pulled.size} profiles")
                }
                .onFailure {
                    SingBoxManager.appendLog("Pull failed: ${it.message}")
                    _toastMessage.tryEmit("Pull failed: ${it.message}")
                }
        }
    }

    fun disconnectSync() {
        scope.launch {
            updateSettings(_settings.value.copy(authServer = null, authToken = null))
            SingBoxManager.appendLog("Disconnected from sync server.")
        }
    }

    fun exportLogs(): String = logs.value.takeLast(_logLimit.value).joinToString("\n")
}
