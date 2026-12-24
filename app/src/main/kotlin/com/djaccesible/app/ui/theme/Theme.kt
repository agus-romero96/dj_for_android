package com.djaccesible.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Colores de alto contraste (AA o mejor sobre el fondo). Nunca transmitir información solo por color.
private val Dark = darkColorScheme(
    primary = Color(0xFFFFD54F),
    onPrimary = Color(0xFF000000),
    secondary = Color(0xFF80DEEA),
    onSecondary = Color(0xFF000000),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF121212),
    onSurface = Color(0xFFFFFFFF),
)

private val Light = lightColorScheme(
    primary = Color(0xFF5D4037),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF00535B),
    onSecondary = Color(0xFFFFFFFF),
)

@Composable
fun DjTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) Dark else Light, content = content)
}
