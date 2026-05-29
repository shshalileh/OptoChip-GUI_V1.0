package com.shahriar.st25dv_nfc.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = Primary80,
    onPrimary = Primary10,
    primaryContainer = Primary30,
    onPrimaryContainer = Primary90,
    secondary = Slate80,
    tertiary = Green80,
    tertiaryContainer = Amber80,
    background = Slate10,
    onBackground = Color(0xFFE5E7EB),
    surface = Color(0xFF17212B),
    onSurface = Color(0xFFE5E7EB),
    surfaceContainerLowest = Color(0xFF0B1117),
    surfaceContainerLow = Color(0xFF1B2733),
    surfaceContainer = Color(0xFF223040),
    surfaceContainerHigh = Color(0xFF2B3A49),
    surfaceContainerHighest = Color(0xFF334455),
    outlineVariant = Color(0xFF405466)
)

private val LightColorScheme = lightColorScheme(
    primary = Primary40,
    onPrimary = Color.White,
    primaryContainer = Primary90,
    onPrimaryContainer = Primary10,
    secondary = Slate40,
    tertiary = Green40,
    tertiaryContainer = Color(0xFFFFEBC7),
    background = ConsoleBackground,
    onBackground = Slate10,
    surface = ConsoleSurface,
    onSurface = Slate10,
    surfaceContainerLowest = ConsoleBackground,
    surfaceContainerLow = Color(0xFFF8FBFD),
    surfaceContainer = Color(0xFFF2F7FA),
    surfaceContainerHigh = ConsoleSurfaceSoft,
    surfaceContainerHighest = Color(0xFFE4EEF3),
    outlineVariant = Color(0xFFCFE0E8)
)

@Composable
fun ST25DV_NFC_AndroidTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
