import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import core.SingBoxManager
import data.AppControlConfig
import data.VpnState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.runBlocking
import ui.components.AddProfileDialog
import ui.components.OnlineServersDialog
import ui.components.TopBar
import ui.navigation.Screen
import ui.screens.ConfigurationScreen
import ui.screens.ConnectionScreen
import ui.screens.LogsScreen
import ui.screens.OnboardingScreen
import ui.screens.ProxiesScreen
import ui.screens.SettingsScreen
import ui.theme.NovanexVpnProTheme
import ui.util.DesktopUtils
import viewmodel.DesktopViewModel
import java.awt.Color as AwtColor
import java.awt.Dimension
import java.awt.RenderingHints
import java.awt.image.BufferedImage

fun main() = application {
    val vm = remember { DesktopViewModel() }

    val vpnState by vm.vpnState.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val selectedProfileId by vm.selectedProfileId.collectAsState()
    val theme by vm.themeFlow.collectAsState(initial = "dark")

    val darkTheme = when (theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }

    var isWindowVisible by remember { mutableStateOf(true) }
    val windowState = rememberWindowState(
        size = DpSize(420.dp, 760.dp),
        position = WindowPosition(Alignment.Center)
    )
    val trayState = rememberTrayState()

    val appIconPainter = remember {
        val bitmap = DesktopUtils.loadResourceImageBitmap("images/ic_launcher_art.png")
            ?: createFallbackIconBitmap()
        BitmapPainter(bitmap)
    }

    val activeProfile = profiles.find { it.id == selectedProfileId }
    val isVpnActive = vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING
    val trayTooltip = when (vpnState) {
        VpnState.CONNECTED -> "NOVANEX VPN Pro — Connected (${activeProfile?.name ?: "Active"})"
        VpnState.CONNECTING -> "NOVANEX VPN Pro — Connecting..."
        VpnState.ERROR -> "NOVANEX VPN Pro — Connection Error"
        VpnState.DISCONNECTED -> "NOVANEX VPN Pro — Disconnected"
    }

    val shutdownAndExit: () -> Unit = {
        runBlocking {
            SingBoxManager.stop()
        }
        exitApplication()
    }

    Tray(
        icon = appIconPainter,
        state = trayState,
        tooltip = trayTooltip,
        onAction = {
            isWindowVisible = true
            windowState.isMinimized = false
        },
        menu = {
            val statusLabel = when (vpnState) {
                VpnState.CONNECTED -> "Connected • ${activeProfile?.name ?: "Active"}"
                VpnState.CONNECTING -> "Connecting..."
                VpnState.ERROR -> "Error • Click to Retry"
                VpnState.DISCONNECTED -> "Disconnected"
            }
            Item(text = statusLabel, enabled = false, onClick = {})
            Separator()
            Item(
                text = if (isVpnActive) "Disconnect VPN" else "Connect VPN",
                onClick = { vm.toggleVpn() }
            )
            Item(
                text = if (isWindowVisible && !windowState.isMinimized) "Hide Window" else "Show Window",
                onClick = {
                    if (isWindowVisible && !windowState.isMinimized) {
                        isWindowVisible = false
                    } else {
                        isWindowVisible = true
                        windowState.isMinimized = false
                    }
                }
            )
            Separator()
            Item(
                text = "Exit NOVANEX VPN Pro",
                onClick = shutdownAndExit
            )
        }
    )

    Window(
        onCloseRequest = { isWindowVisible = false },
        visible = isWindowVisible,
        title = "NOVANEX VPN Pro",
        state = windowState,
        resizable = true,
        icon = appIconPainter
    ) {
        LaunchedEffect(Unit) {
            window.minimumSize = Dimension(380, 620)
        }

        NovanexVpnProTheme(darkTheme = darkTheme) {
            NovanexDesktopRoot(
                vm = vm,
                isDarkTheme = darkTheme,
                onExitApp = shutdownAndExit
            )
        }
    }
}

@Composable
private fun NovanexDesktopRoot(
    vm: DesktopViewModel,
    isDarkTheme: Boolean,
    onExitApp: () -> Unit
) {
    val showOnboarding by vm.showOnboarding.collectAsState()
    val settings by vm.settings.collectAsState()
    val error by vm.error.collectAsState()
    val appControlConfig by vm.appControlConfig.collectAsState()
    val updateDialogDismissed by vm.updateDialogDismissed.collectAsState()

    val control = appControlConfig
    if (control != null && !control.appEnabled) {
        MaintenanceLockScreen(
            control = control,
            onExitApp = onExitApp
        )
        return
    }

    if (showOnboarding) {
        OnboardingScreen(
            settings = settings,
            onLogin = { server, user, pass -> vm.login(server, user, pass) },
            onRegister = { server, user, pass -> vm.register(server, user, pass) },
            onSkip = { vm.skipOnboarding() },
            error = error
        )
    } else {
        MainDesktopContent(
            vm = vm,
            isDarkTheme = isDarkTheme
        )
    }

    if (control != null &&
        control.latestVersionCode > DesktopViewModel.APP_VERSION_CODE &&
        (control.forceUpdate || !updateDialogDismissed)
    ) {
        UpdateRequiredDialog(
            control = control,
            onUpdateClick = { DesktopUtils.openUrlInBrowser(control.telegramUrl) },
            onDismiss = {
                if (!control.forceUpdate) {
                    vm.dismissUpdateDialog()
                }
            }
        )
    }
}

@Composable
private fun MainDesktopContent(
    vm: DesktopViewModel,
    isDarkTheme: Boolean
) {
    val activeTab by vm.activeTab.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val sources by vm.sources.collectAsState()
    val settings by vm.settings.collectAsState()
    val selectedDomain by vm.selectedConfigDomain.collectAsState()
    val selectedProxyMode by vm.selectedProxyMode.collectAsState()
    val selectedProfileId by vm.selectedProfileId.collectAsState()
    val profilePings by vm.profilePings.collectAsState()
    val vpnState by vm.vpnState.collectAsState()
    val duration by vm.connectionDuration.collectAsState()
    val trafficStats by vm.trafficStats.collectAsState()
    val ipInfo by vm.ipInfo.collectAsState()
    val isCheckingIp by vm.isCheckingIp.collectAsState()
    val logs by vm.logs.collectAsState()
    val logLimit by vm.logLimit.collectAsState()
    val theme by vm.themeFlow.collectAsState(initial = "dark")
    val showAddDialog by vm.showAddDialog.collectAsState()
    val showOnlineServersDialog by vm.showOnlineServersDialog.collectAsState()
    val onlineServerGroups by vm.onlineServerGroups.collectAsState()
    val isLoadingOnlineServers by vm.isLoadingOnlineServers.collectAsState()
    val onlineServersError by vm.onlineServersError.collectAsState()
    val isSyncingFreeServers by vm.isSyncingFreeServers.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val rootFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        rootFocusRequester.requestFocus()
    }

    LaunchedEffect(Unit) {
        vm.toastMessage.collectLatest { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Short
            )
        }
    }

    val isConnected = vpnState == VpnState.CONNECTED
    val selectedScreen = Screen.entries.find { it.route == activeTab } ?: Screen.Connection
    val isConnectionScreen = selectedScreen == Screen.Connection

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(rootFocusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    event.key == Key.V &&
                    (event.isCtrlPressed || event.isMetaPressed)
                ) {
                    val clipText = DesktopUtils.readFromClipboard()
                    if (!clipText.isNullOrBlank()) {
                        vm.importFromClipboardText(clipText)
                    } else {
                        vm.showToast("Clipboard is empty")
                    }
                    true
                } else {
                    false
                }
            }
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                if (!isConnectionScreen) {
                    TopBar(
                        sources = sources,
                        selectedDomain = selectedDomain,
                        isConnected = isConnected,
                        onSourceSelect = { vm.selectSource(it) },
                        onAddClick = { vm.setShowAddDialog(true) },
                        onOnlineServersClick = { vm.setShowOnlineServersDialog(true) }
                    )
                }
            },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    tonalElevation = 0.dp
                ) {
                    Screen.entries.forEach { screen ->
                        val selected = selectedScreen == screen
                        NavigationBarItem(
                            selected = selected,
                            onClick = { vm.setActiveTab(screen.route) },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                            icon = {
                                Icon(
                                    imageVector = if (selected) screen.selectedIcon else screen.unselectedIcon,
                                    contentDescription = screen.title
                                )
                            },
                            label = {
                                Text(
                                    text = screen.title,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .let {
                        if (isConnectionScreen) it else it.padding(innerPadding)
                    }
            ) {
                AnimatedContent(
                    targetState = selectedScreen,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(150))
                    },
                    label = "tab_transition"
                ) { screen ->
                    when (screen) {
                        Screen.Connection -> {
                            val activeProfile = profiles.find { it.id == selectedProfileId }
                            ConnectionScreen(
                                vpnState = vpnState,
                                onToggleVpn = { vm.toggleVpn() },
                                duration = duration,
                                uploadSpeed = trafficStats.uploadSpeed,
                                downloadSpeed = trafficStats.downloadSpeed,
                                ipInfo = ipInfo,
                                isCheckingIp = isCheckingIp,
                                onCheckIp = { vm.checkIp() },
                                onOpenOnlineServers = { vm.setShowOnlineServersDialog(true) },
                                activeProfileName = activeProfile?.name,
                                activeProfileProtocol = activeProfile?.protocol,
                                activeProfilePing = activeProfile?.let { profilePings[it.id] },
                                onRefreshPing = { vm.refreshActiveProfilePing() },
                                isDarkTheme = isDarkTheme,
                                bottomInsetPadding = PaddingValues(
                                    bottom = innerPadding.calculateBottomPadding()
                                )
                            )
                        }

                        Screen.Configuration -> ConfigurationScreen(
                            sources = sources,
                            selectedDomain = selectedDomain,
                            onSelectSource = { vm.selectSource(it) },
                            onDeleteSource = { vm.deleteSource(it) },
                            onAdd = { vm.setShowAddDialog(true) }
                        )

                        Screen.Proxies -> ProxiesScreen(
                            profiles = profiles,
                            profilePings = profilePings,
                            selectedSourceDomain = selectedDomain,
                            selectedProxyMode = selectedProxyMode,
                            selectedProfileId = selectedProfileId,
                            onSelectProxy = { vm.selectProxy(it) },
                            onSelectAuto = { vm.selectAutoProxy() },
                            onRefreshPings = { vm.refreshPings() },
                            isSyncing = isSyncingFreeServers,
                            onSyncFreeList = { vm.syncFreeMultiProtocolServers(silent = false) }
                        )

                        Screen.Logs -> LogsScreen(
                            logs = logs,
                            logLimit = logLimit,
                            onLogLimitChange = { vm.setLogLimit(it) },
                            onExportLogs = { vm.exportLogs() },
                            onClearLogs = { vm.clearLogs() },
                            onNotify = { vm.showToast(it) }
                        )

                        Screen.Settings -> SettingsScreen(
                            theme = theme,
                            onThemeChange = { vm.setTheme(it) },
                            settings = settings,
                            profiles = profiles,
                            onSettingsChange = { vm.updateSettings(it) },
                            isSynced = settings.authToken != null,
                            onConnectSync = { vm.reShowOnboarding() },
                            onDisconnectSync = { vm.disconnectSync() }
                        )
                    }
                }

                if (isConnectionScreen) {
                    TopBar(
                        sources = sources,
                        selectedDomain = selectedDomain,
                        isConnected = isConnected,
                        onSourceSelect = { vm.selectSource(it) },
                        onAddClick = { vm.setShowAddDialog(true) },
                        onOnlineServersClick = { vm.setShowOnlineServersDialog(true) },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }
        }
    }

    AddProfileDialog(
        isOpen = showAddDialog,
        onDismiss = { vm.setShowAddDialog(false) },
        onAddProfile = { name, link -> vm.addProfile(name, link) },
        onImportSubscription = { url -> vm.importSubscription(url) },
        onImportFile = { file -> vm.importFromFile(file) },
        onOpenOnlineServers = { vm.setShowOnlineServersDialog(true) },
        onNotify = { vm.showToast(it) }
    )

    val activeProfile = profiles.find { it.id == selectedProfileId }
    OnlineServersDialog(
        isOpen = showOnlineServersDialog,
        onDismiss = { vm.setShowOnlineServersDialog(false) },
        serverGroups = onlineServerGroups,
        isLoading = isLoadingOnlineServers,
        errorMessage = onlineServersError,
        selectedServerKey = activeProfile?.configLink,
        isVpnConnected = isConnected,
        onRefresh = { vm.fetchOnlineServers(silent = false) },
        onSelectServer = { server -> vm.connectWithOnlineServer(server) },
        customProfiles = profiles,
        profilePings = profilePings,
        selectedProfileId = selectedProfileId,
        onSelectCustomProfile = { profile -> vm.connectWithProfile(profile) },
        onAddCustomServer = { vm.setShowAddDialog(true) },
        onNotify = { vm.showToast(it) }
    )
}

@Composable
private fun MaintenanceLockScreen(
    control: AppControlConfig,
    onExitApp: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.size(80.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Build,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = control.maintenanceTitle,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = control.maintenanceMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(28.dp))

            if (control.telegramUrl.isNotBlank()) {
                Button(
                    onClick = { DesktopUtils.openUrlInBrowser(control.telegramUrl) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Open Telegram Channel",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            OutlinedButton(
                onClick = onExitApp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Exit App")
            }
        }
    }
}

@Composable
private fun UpdateRequiredDialog(
    control: AppControlConfig,
    onUpdateClick: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {
            if (!control.forceUpdate) onDismiss()
        },
        icon = {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = control.updateTitle,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Text(
                text = control.updateMessage,
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onUpdateClick,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
            ) {
                Text("Update Now")
            }
        },
        dismissButton = if (!control.forceUpdate) {
            {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Text("Later")
                }
            }
        } else {
            null
        }
    )
}

private fun createFallbackIconBitmap(): ImageBitmap {
    val size = 64
    val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    g.color = AwtColor(0x05, 0x05, 0x05)
    g.fillRoundRect(0, 0, size, size, 16, 16)
    g.color = AwtColor(0xF5, 0x9E, 0x0B)
    g.fillOval(12, 12, 40, 40)
    g.color = AwtColor(0x05, 0x05, 0x05)
    g.fillOval(22, 22, 20, 20)
    g.dispose()
    return image.toComposeImageBitmap()
}
