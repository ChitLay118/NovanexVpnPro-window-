package ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = NovanexVpnProPrimaryLight,
    onPrimary = NovanexVpnProOnPrimaryLight,
    primaryContainer = NovanexVpnProSurfaceLight,
    onPrimaryContainer = NovanexVpnProPrimaryLight,
    secondary = NovanexVpnProSurfaceLight,
    onSecondary = NovanexVpnProOnSurfaceLight,
    secondaryContainer = NovanexVpnProSurfaceLight,
    onSecondaryContainer = NovanexVpnProOnSurfaceLight,
    background = NovanexVpnProBackgroundLight,
    onBackground = NovanexVpnProOnBackgroundLight,
    surface = NovanexVpnProSurfaceLight,
    onSurface = NovanexVpnProOnSurfaceLight,
    surfaceVariant = NovanexVpnProSurfaceVariantLight,
    onSurfaceVariant = NovanexVpnProMutedLight,
    outline = NovanexVpnProOutlineLight,
    outlineVariant = NovanexVpnProOutlineLight,
    error = NovanexVpnProDestructive,
    onError = Color.White,
    errorContainer = NovanexVpnProDestructiveLight,
    onErrorContainer = NovanexVpnProDestructive,
)

private val DarkColorScheme = darkColorScheme(
    primary = NovanexVpnProPrimaryDark,
    onPrimary = NovanexVpnProOnPrimaryDark,
    primaryContainer = NovanexVpnProSurfaceDark,
    onPrimaryContainer = NovanexVpnProPrimaryDark,
    secondary = NovanexVpnProSurfaceVariantDark,
    onSecondary = NovanexVpnProOnSurfaceDark,
    secondaryContainer = NovanexVpnProSurfaceVariantDark,
    onSecondaryContainer = NovanexVpnProOnSurfaceDark,
    background = NovanexVpnProBackgroundDark,
    onBackground = NovanexVpnProOnBackgroundDark,
    surface = NovanexVpnProSurfaceDark,
    onSurface = NovanexVpnProOnSurfaceDark,
    surfaceVariant = NovanexVpnProSurfaceVariantDark,
    onSurfaceVariant = NovanexVpnProMutedDark,
    outline = NovanexVpnProOutlineDark,
    outlineVariant = NovanexVpnProOutlineDark,
    error = NovanexVpnProDestructive,
    onError = Color.White,
    errorContainer = Color(0xFF3D1212),
    onErrorContainer = NovanexVpnProDestructive,
)

@Composable
fun NovanexVpnProTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NovanexVpnProTypography,
        content = content
    )
}
