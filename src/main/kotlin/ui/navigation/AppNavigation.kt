package ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.ui.graphics.vector.ImageVector

enum class Screen(
    val route: String,
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    Connection("connection", "Connect", Icons.Filled.PowerSettingsNew, Icons.Outlined.PowerSettingsNew),
    Configuration("configuration", "Config", Icons.Filled.Storage, Icons.Outlined.Storage),
    Proxies("proxies", "Proxies", Icons.Filled.Public, Icons.Outlined.Public),
    Logs("logs", "Logs", Icons.Filled.Terminal, Icons.Outlined.Terminal),
    Settings("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}
