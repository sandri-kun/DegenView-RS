package org.degen.view.ui.theme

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
    primary = Neutral80,
    secondary = NeutralGrey80,
    tertiary = NeutralWarm80,
    background = Color(0xFF0F0F0F),
    surface = Color(0xFF141414),
    surfaceVariant = Color(0xFF1B1B1B),
    onBackground = Color(0xFFF2F2F2),
    onSurface = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFFB8B8B8),
    outline = Color(0xFF303030)
)

private val LightColorScheme = lightColorScheme(
    primary = Neutral40,
    secondary = NeutralGrey40,
    tertiary = NeutralWarm40,
    background = Color(0xFFF5F5F5),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFECECEC),
    onBackground = Color(0xFF151515),
    onSurface = Color(0xFF151515),
    onSurfaceVariant = Color(0xFF5A5A5A),
    outline = Color(0xFFD0D0D0)
)

@Composable
fun DegenViewTheme(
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
