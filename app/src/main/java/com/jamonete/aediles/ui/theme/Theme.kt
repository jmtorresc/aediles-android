package com.jamonete.aediles.ui.theme

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/*
 * Material 3 (docs/diseno.md#android--material-3): color dinámico del sistema en Android 12+
 * y, antes, un esquema de reserva generado a partir de la terracota del logotipo (#BB553A),
 * con el azul de la pared como secundario. Contraste AA en claro y oscuro.
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF9A4129),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBD1),
    onPrimaryContainer = Color(0xFF3B0900),
    secondary = Color(0xFF2F628C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFE5FF),
    onSecondaryContainer = Color(0xFF001D33),
    tertiary = Color(0xFF6D5E0F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF8E287),
    onTertiaryContainer = Color(0xFF221B00),
    background = Color(0xFFFFF8F6),
    onBackground = Color(0xFF231917),
    surface = Color(0xFFFFF8F6),
    onSurface = Color(0xFF231917),
    surfaceVariant = Color(0xFFF5DED8),
    onSurfaceVariant = Color(0xFF53433F),
    outline = Color(0xFF85736E),
    outlineVariant = Color(0xFFD8C2BC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF1ED),
    surfaceContainer = Color(0xFFFCEAE5),
    surfaceContainerHigh = Color(0xFFF7E4DF),
    surfaceContainerHighest = Color(0xFFF1DFDA),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB5A0),
    onPrimary = Color(0xFF5E1702),
    primaryContainer = Color(0xFF7B2C14),
    onPrimaryContainer = Color(0xFFFFDBD1),
    secondary = Color(0xFF9ACBFA),
    onSecondary = Color(0xFF003354),
    secondaryContainer = Color(0xFF0F4A73),
    onSecondaryContainer = Color(0xFFCFE5FF),
    tertiary = Color(0xFFDBC66E),
    onTertiary = Color(0xFF3A3000),
    tertiaryContainer = Color(0xFF534600),
    onTertiaryContainer = Color(0xFFF8E287),
    background = Color(0xFF1A110F),
    onBackground = Color(0xFFF1DFDA),
    surface = Color(0xFF1A110F),
    onSurface = Color(0xFFF1DFDA),
    surfaceVariant = Color(0xFF53433F),
    onSurfaceVariant = Color(0xFFD8C2BC),
    outline = Color(0xFFA08C87),
    outlineVariant = Color(0xFF53433F),
    surfaceContainerLowest = Color(0xFF140C0A),
    surfaceContainerLow = Color(0xFF231917),
    surfaceContainer = Color(0xFF271D1B),
    surfaceContainerHigh = Color(0xFF322825),
    surfaceContainerHighest = Color(0xFF3D3230),
)

/** `system`, `light` o `dark` (preferencia de la cuenta). */
@Composable
fun AedilesTheme(theme: String = "system", content: @Composable () -> Unit) {
    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colors: ColorScheme = if (Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) DarkColors else LightColors
    // Los iconos de las barras del sistema siguen al tema de la app, que puede no ser el del sistema
    val activity = LocalActivity.current
    val view = LocalView.current
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** Si el esquema es oscuro (el tema elegido en la app, no necesariamente el del sistema). */
val ColorScheme.isDark: Boolean get() = surface.luminance() < 0.5f

/**
 * Verde de «completada» para iconos y texto sobre la superficie: el oscuro no llega al contraste
 * 3:1 sobre el fondo del tema oscuro, así que ahí se usa uno más claro.
 */
val ColorScheme.success: Color get() = if (isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
