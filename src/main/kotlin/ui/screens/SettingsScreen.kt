package ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import data.AppSettings
import data.Profile
import ui.util.DesktopUtils
import viewmodel.DesktopViewModel

private enum class SettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector
) {
    General("General", "Appearance, server sync & auto-update", Icons.Default.Tune),
    Connection("Connection", "System proxy, port, DNS, LAN share & chain", Icons.Default.SettingsEthernet),
    Tls("TLS", "Fragmentation, mixed SNI case, padding & spoof", Icons.Default.Security),
    SplitTunneling("Split Tunneling", "Windows process & domain routing rules", Icons.Default.AltRoute)
}

@Composable
fun SettingsScreen(
    theme: String,
    onThemeChange: (String) -> Unit,
    settings: AppSettings,
    profiles: List<Profile>,
    onSettingsChange: (AppSettings) -> Unit,
    isSynced: Boolean,
    onConnectSync: () -> Unit,
    onDisconnectSync: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf<SettingsCategory?>(null) }

    AnimatedContent(
        targetState = selectedCategory,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 4 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith
                    (slideOutHorizontally { it / 4 } + fadeOut())
            }
        },
        modifier = modifier.fillMaxSize(),
        label = "settings_navigation"
    ) { category ->
        if (category == null) {
            SettingsMenuScreen(
                theme = theme,
                settings = settings,
                onSelectCategory = { selectedCategory = it }
            )
        } else {
            SettingsCategoryDetailScreen(
                category = category,
                theme = theme,
                onThemeChange = onThemeChange,
                settings = settings,
                profiles = profiles,
                onSettingsChange = onSettingsChange,
                isSynced = isSynced,
                onConnectSync = onConnectSync,
                onDisconnectSync = onDisconnectSync,
                onBack = { selectedCategory = null }
            )
        }
    }
}

@Composable
private fun SettingsMenuScreen(
    theme: String,
    settings: AppSettings,
    onSelectCategory: (SettingsCategory) -> Unit
) {
    val listState = rememberLazyListState()
    val logoBitmap = remember { DesktopUtils.loadResourceImageBitmap("images/ic_launcher_art.png") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(top = 18.dp, bottom = 4.dp)
        )
        Text(
            text = "Select a category to configure preferences",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    SettingsCategoryCard(
                        category = SettingsCategory.General,
                        badgeText = theme.replaceFirstChar { it.uppercase() },
                        onClick = { onSelectCategory(SettingsCategory.General) },
                        modifier = Modifier.testTag("settings_cat_general")
                    )
                }
                item {
                    SettingsCategoryCard(
                        category = SettingsCategory.Connection,
                        badgeText = "Port ${settings.mixedPort} • ${settings.dns}",
                        onClick = { onSelectCategory(SettingsCategory.Connection) },
                        modifier = Modifier.testTag("settings_cat_connection")
                    )
                }
                item {
                    SettingsCategoryCard(
                        category = SettingsCategory.Tls,
                        badgeText = if (settings.tlsFragment || settings.sniSpoofEnabled || settings.tlsPadding) "Active" else "Default",
                        onClick = { onSelectCategory(SettingsCategory.Tls) },
                        modifier = Modifier.testTag("settings_cat_tls")
                    )
                }
                item {
                    val routingSummary = when (settings.routingMode) {
                        "apps" -> "Selected Apps (${settings.routingApps.size})"
                        "domains" -> "Selected Domains (${settings.routingDomains.size})"
                        "apps_domains" -> "Apps & Domains"
                        else -> "All Traffic"
                    }
                    SettingsCategoryCard(
                        category = SettingsCategory.SplitTunneling,
                        badgeText = routingSummary,
                        onClick = { onSelectCategory(SettingsCategory.SplitTunneling) },
                        modifier = Modifier.testTag("settings_cat_split_tunneling")
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionLabel("ABOUT & UPDATES")
                }
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ),
                        onClick = { DesktopUtils.openUrlInBrowser("https://t.me/novanexvpnapp") },
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .testTag("settings_about_updates_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF229ED9)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Send,
                                        contentDescription = "Telegram",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text(
                                        text = "About & Check for Updates",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Text(
                                        text = "Telegram Channel (@novanexvpnapp)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.OpenInNew,
                                contentDescription = "Open Telegram",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(
                                modifier = Modifier.size(56.dp),
                                shape = RoundedCornerShape(16.dp),
                                tonalElevation = 2.dp
                            ) {
                                if (logoBitmap != null) {
                                    Image(
                                        bitmap = logoBitmap,
                                        contentDescription = "NOVANEX VPN Pro Icon",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Shield,
                                            contentDescription = "NOVANEX VPN Pro",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "NOVANEX VPN Pro Desktop",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Powered By NOVANEX • sing-box Core",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = "Version ${DesktopViewModel.APP_VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(listState),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun SettingsCategoryCard(
    category: SettingsCategory,
    badgeText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 76.dp)
            .pointerHoverIcon(PointerIcon.Hand),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    modifier = Modifier.size(46.dp),
                    shape = RoundedCornerShape(13.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = category.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = category.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = category.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open ${category.title}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsCategoryDetailScreen(
    category: SettingsCategory,
    theme: String,
    onThemeChange: (String) -> Unit,
    settings: AppSettings,
    profiles: List<Profile>,
    onSettingsChange: (AppSettings) -> Unit,
    isSynced: Boolean,
    onConnectSync: () -> Unit,
    onDisconnectSync: () -> Unit,
    onBack: () -> Unit
) {
    val detailListState = rememberLazyListState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(44.dp)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .testTag("settings_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to Settings"
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = category.title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = category.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = detailListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                when (category) {
                    SettingsCategory.General -> {
                        item { SectionLabel("APPEARANCE") }
                        item {
                            SettingsCard {
                                ThemeSelector(theme = theme, onThemeChange = onThemeChange)
                            }
                        }
                        item { SectionLabel("SYNCHRONIZATION") }
                        item {
                            SettingsCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Server Sync", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = if (isSynced) "Connected to ${settings.authServer}" else "Not connected",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isSynced) {
                                        OutlinedButton(
                                            onClick = onDisconnectSync,
                                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                                        ) {
                                            Text("Disconnect")
                                        }
                                    } else {
                                        Button(
                                            onClick = onConnectSync,
                                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                                        ) {
                                            Text("Connect")
                                        }
                                    }
                                }
                            }
                        }
                        item { SectionLabel("SUBSCRIPTION AUTO-UPDATE") }
                        item {
                            SettingsCard {
                                Column {
                                    Text(
                                        text = "Auto-Update Interval",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = if (settings.autoUpdateIntervalHours == 0)
                                            "Automatic background refresh disabled"
                                        else
                                            "Refresh subscriptions every ${settings.autoUpdateIntervalHours} hours",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(
                                            0 to "Off",
                                            6 to "6h",
                                            12 to "12h",
                                            24 to "24h"
                                        ).forEach { (hours, label) ->
                                            FilterChip(
                                                selected = settings.autoUpdateIntervalHours == hours,
                                                onClick = {
                                                    onSettingsChange(settings.copy(autoUpdateIntervalHours = hours))
                                                },
                                                label = { Text(label) },
                                                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsCategory.Connection -> {
                        item { SectionLabel("WINDOWS PROXY") }
                        item {
                            SettingsCard {
                                SettingsSwitch(
                                    label = "Auto-configure Windows System Proxy",
                                    checked = settings.enableSystemProxy,
                                    onCheckedChange = {
                                        onSettingsChange(settings.copy(enableSystemProxy = it))
                                    }
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                SettingsTextField(
                                    label = "Local Mixed Proxy Port (Default: 20808)",
                                    value = settings.mixedPort.toString(),
                                    onValueChange = { input ->
                                        input.toIntOrNull()?.let { port ->
                                            if (port in 1..65535) {
                                                onSettingsChange(settings.copy(mixedPort = port))
                                            }
                                        }
                                    },
                                    keyboardType = KeyboardType.Number
                                )
                            }
                        }
                        item { SectionLabel("NETWORK & DNS") }
                        item {
                            SettingsCard {
                                SettingsTextField(
                                    label = "DNS Server",
                                    value = settings.dns,
                                    onValueChange = { onSettingsChange(settings.copy(dns = it)) }
                                )
                            }
                        }
                        item { SectionLabel("ROUTING & PROTECTION") }
                        item {
                            SettingsCard {
                                SettingsSwitch(
                                    label = "Bypass LAN (Direct Local IP)",
                                    checked = settings.bypassLan,
                                    onCheckedChange = {
                                        onSettingsChange(settings.copy(bypassLan = it))
                                    }
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                SettingsSwitch(
                                    label = "Block Ads & Malware",
                                    checked = settings.blockAds,
                                    onCheckedChange = {
                                        onSettingsChange(settings.copy(blockAds = it))
                                    }
                                )
                            }
                        }
                        item { SectionLabel("LAN PROXY SHARING") }
                        item {
                            SettingsCard {
                                SettingsSwitch(
                                    label = "LAN Proxy Sharing (SOCKS5/HTTP)",
                                    checked = settings.enableLanSharing,
                                    onCheckedChange = {
                                        onSettingsChange(settings.copy(enableLanSharing = it))
                                    }
                                )
                                if (settings.enableLanSharing) {
                                    val localIps = remember { DesktopUtils.getLocalLanIpAddresses() }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    SettingsTextField(
                                        label = "Proxy Sharing Port (Default: 12338)",
                                        value = settings.lanSharingPort.toString(),
                                        onValueChange = { input ->
                                            input.toIntOrNull()?.let { port ->
                                                if (port in 1..65535) {
                                                    onSettingsChange(settings.copy(lanSharingPort = port))
                                                }
                                            }
                                        },
                                        keyboardType = KeyboardType.Number
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.WifiTethering,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = "SOCKS5 / HTTP Proxy Endpoint",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                localIps.forEach { ip ->
                                                    Text(
                                                        text = "$ip:${settings.lanSharingPort}",
                                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item { SectionLabel("PROXY CHAIN") }
                        item {
                            SettingsCard {
                                SettingsSwitch(
                                    label = "Enable Proxy Chain",
                                    checked = settings.proxyChainEnabled,
                                    onCheckedChange = {
                                        onSettingsChange(settings.copy(proxyChainEnabled = it))
                                    }
                                )

                                if (settings.proxyChainEnabled) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    settings.proxyChain.forEachIndexed { index, profileId ->
                                        val profile = profiles.find { it.id == profileId }
                                        if (profile != null) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${index + 1}.",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    modifier = Modifier.width(24.dp)
                                                )
                                                Text(
                                                    text = profile.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (index > 0) {
                                                    IconButton(
                                                        onClick = {
                                                            val chain = settings.proxyChain.toMutableList()
                                                            chain[index] = chain[index - 1].also { chain[index - 1] = chain[index] }
                                                            onSettingsChange(settings.copy(proxyChain = chain))
                                                        },
                                                        modifier = Modifier.size(36.dp)
                                                    ) {
                                                        Icon(Icons.Default.KeyboardArrowUp, "Move up", modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                                if (index < settings.proxyChain.lastIndex) {
                                                    IconButton(
                                                        onClick = {
                                                            val chain = settings.proxyChain.toMutableList()
                                                            chain[index] = chain[index + 1].also { chain[index + 1] = chain[index] }
                                                            onSettingsChange(settings.copy(proxyChain = chain))
                                                        },
                                                        modifier = Modifier.size(36.dp)
                                                    ) {
                                                        Icon(Icons.Default.KeyboardArrowDown, "Move down", modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                                IconButton(
                                                    onClick = {
                                                        val chain = settings.proxyChain.toMutableList()
                                                        chain.removeAt(index)
                                                        onSettingsChange(settings.copy(proxyChain = chain))
                                                    },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(Icons.Default.Close, "Remove", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }

                                    var chainExpanded by remember { mutableStateOf(false) }
                                    Box {
                                        OutlinedButton(
                                            onClick = { chainExpanded = true },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .pointerHoverIcon(PointerIcon.Hand)
                                        ) {
                                            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Add to chain")
                                        }
                                        DropdownMenu(expanded = chainExpanded, onDismissRequest = { chainExpanded = false }) {
                                            profiles.filter { it.id !in settings.proxyChain }.forEach { profile ->
                                                DropdownMenuItem(
                                                    text = { Text(profile.name) },
                                                    onClick = {
                                                        val chain = settings.proxyChain + profile.id
                                                        onSettingsChange(settings.copy(proxyChain = chain))
                                                        chainExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsCategory.Tls -> {
                        item { SectionLabel("TLS FRAGMENTATION") }
                        item {
                            SettingsCard {
                                SettingsSwitch(
                                    label = "TLS Fragmentation",
                                    checked = settings.tlsFragment,
                                    onCheckedChange = { onSettingsChange(settings.copy(tlsFragment = it)) }
                                )
                                if (settings.tlsFragment) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    SettingsTextField(
                                        label = "Fragment Size (e.g., 10-30)",
                                        value = settings.tlsFragmentSize,
                                        onValueChange = { onSettingsChange(settings.copy(tlsFragmentSize = it)) }
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    SettingsTextField(
                                        label = "Fragment Sleep (e.g., 2-8)",
                                        value = settings.tlsFragmentSleep,
                                        onValueChange = { onSettingsChange(settings.copy(tlsFragmentSleep = it)) }
                                    )
                                }
                            }
                        }
                        item { SectionLabel("SNI SETTINGS") }
                        item {
                            SettingsCard {
                                SettingsSwitch(
                                    label = "TLS Mixed SNI Case",
                                    checked = settings.tlsMixedSniCase,
                                    onCheckedChange = { onSettingsChange(settings.copy(tlsMixedSniCase = it)) }
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                SettingsSwitch(
                                    label = "TLS Padding",
                                    checked = settings.tlsPadding,
                                    onCheckedChange = { onSettingsChange(settings.copy(tlsPadding = it)) }
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                SettingsSwitch(
                                    label = "SNI Spoof",
                                    checked = settings.sniSpoofEnabled,
                                    onCheckedChange = { onSettingsChange(settings.copy(sniSpoofEnabled = it)) }
                                )
                                if (settings.sniSpoofEnabled) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    SettingsTextField(
                                        label = "Custom SNI Domain",
                                        value = settings.sniSpoofValue,
                                        onValueChange = { onSettingsChange(settings.copy(sniSpoofValue = it)) }
                                    )
                                }
                            }
                        }
                    }

                    SettingsCategory.SplitTunneling -> {
                        item { SectionLabel("ROUTING MODE") }
                        item {
                            SettingsCard {
                                val modes = listOf(
                                    "all" to "All Traffic",
                                    "apps" to "Selected Processes",
                                    "domains" to "Selected Domains",
                                    "apps_domains" to "Processes & Domains"
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    modes.forEach { (mode, label) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .pointerHoverIcon(PointerIcon.Hand)
                                                .clickable { onSettingsChange(settings.copy(routingMode = mode)) }
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = settings.routingMode == mode,
                                                onClick = { onSettingsChange(settings.copy(routingMode = mode)) }
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(label, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }

                        if (settings.routingMode in listOf("apps", "apps_domains")) {
                            item { SectionLabel("PROCESSES") }
                            item {
                                SettingsCard {
                                    settings.routingApps.forEach { app ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = app,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = {
                                                    onSettingsChange(settings.copy(routingApps = settings.routingApps - app))
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(Icons.Default.Close, "Remove", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                    var newApp by remember { mutableStateOf("") }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(
                                            value = newApp,
                                            onValueChange = { newApp = it },
                                            label = { Text("Process name (e.g., chrome.exe)") },
                                            modifier = Modifier.weight(1f),
                                            singleLine = true,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        IconButton(
                                            onClick = {
                                                if (newApp.isNotBlank()) {
                                                    onSettingsChange(settings.copy(routingApps = settings.routingApps + newApp.trim()))
                                                    newApp = ""
                                                }
                                            },
                                            modifier = Modifier
                                                .size(44.dp)
                                                .pointerHoverIcon(PointerIcon.Hand)
                                        ) {
                                            Icon(Icons.Default.Add, "Add")
                                        }
                                    }
                                }
                            }
                        }

                        if (settings.routingMode in listOf("domains", "apps_domains")) {
                            item { SectionLabel("DOMAINS") }
                            item {
                                SettingsCard {
                                    settings.routingDomains.forEach { domain ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = domain,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = {
                                                    onSettingsChange(settings.copy(routingDomains = settings.routingDomains - domain))
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(Icons.Default.Close, "Remove", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                    var newDomain by remember { mutableStateOf("") }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(
                                            value = newDomain,
                                            onValueChange = { newDomain = it },
                                            label = { Text("Domain suffix") },
                                            modifier = Modifier.weight(1f),
                                            singleLine = true,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        IconButton(
                                            onClick = {
                                                if (newDomain.isNotBlank()) {
                                                    onSettingsChange(settings.copy(routingDomains = settings.routingDomains + newDomain.trim()))
                                                    newDomain = ""
                                                }
                                            },
                                            modifier = Modifier
                                                .size(44.dp)
                                                .pointerHoverIcon(PointerIcon.Hand)
                                        ) {
                                            Icon(Icons.Default.Add, "Add")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(detailListState),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun SettingsSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
        )
    }
}

@Composable
private fun SettingsTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType)
    )
}

@Composable
private fun ThemeSelector(
    theme: String,
    onThemeChange: (String) -> Unit
) {
    Column {
        Text("Theme", style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple("light", "Light", Icons.Default.LightMode),
                Triple("dark", "Dark", Icons.Default.DarkMode),
                Triple("system", "System", Icons.Default.SettingsBrightness)
            ).forEach { (value, label, icon) ->
                FilterChip(
                    selected = theme == value,
                    onClick = { onThemeChange(value) },
                    label = { Text(label) },
                    leadingIcon = { Icon(icon, null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                )
            }
        }
    }
}
