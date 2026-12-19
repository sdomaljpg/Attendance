package com.wb.attendance.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SaffronCanvas = Color(0xFFFFF7ED)        // Soft light saffron background
val SaffronSurface = Color(0xFFFFFCF7)       // Warm ivory card surface
val SaffronContainer = Color(0xFFFFEDD5)     // Light saffron container / top bar
val SaffronBorder = Color(0xFFFDBA74)        // Subtle saffron outline
val SaffronPrimary = Color(0xFFC2410C)       // Deep saffron for high-contrast buttons/text
val SaffronAccent = Color(0xFFEA580C)        // Bright saffron accent
val SaffronDeepText = Color(0xFF7C2D12)      // Rich saffron-brown heading text

private val LightSaffronColors = lightColorScheme(
    primary = SaffronPrimary,
    onPrimary = Color.White,
    primaryContainer = SaffronContainer,
    onPrimaryContainer = SaffronDeepText,
    secondary = SaffronAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFF1E0),
    onSecondaryContainer = SaffronDeepText,
    background = SaffronCanvas,
    onBackground = Color(0xFF292524),
    surface = SaffronSurface,
    onSurface = Color(0xFF292524),
    surfaceVariant = SaffronContainer,
    onSurfaceVariant = Color(0xFF57534E),
    outline = SaffronBorder,
    outlineVariant = Color(0xFFFED7AA),
    error = Color(0xFFDC2626),
    onError = Color.White
)

@Composable
fun WBAttendanceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightSaffronColors,
        content = content
    )
}
