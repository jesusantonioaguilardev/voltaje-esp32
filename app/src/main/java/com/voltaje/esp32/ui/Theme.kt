package com.voltaje.esp32.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Amarillo = Color(0xFFFACC15)
val Verde = Color(0xFF22C55E)
val Rojo = Color(0xFFEF4444)

private val Oscuro = darkColorScheme(
    primary = Amarillo,
    onPrimary = Color(0xFF1C1917),
    secondary = Color(0xFF38BDF8),
    background = Color(0xFF0F172A),
    surface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFCBD5E1),
    surfaceContainer = Color(0xFF1E293B),
    error = Rojo,
)

private val Claro = lightColorScheme(
    primary = Color(0xFFB45309),
    secondary = Color(0xFF0369A1),
    error = Color(0xFFDC2626),
)

@Composable
fun VoltajeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Oscuro else Claro, content = content)
}
