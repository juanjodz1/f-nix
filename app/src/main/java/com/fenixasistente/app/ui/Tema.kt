package com.fenixasistente.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Colores oscuros con acento cian (heredados del panel del asistente del PC).
private val Claro = lightColorScheme(
    primary = Color(0xFF0E7C86), onPrimary = Color(0xFFEEF2F6),
    background = Color(0xFFEEF2F6), onBackground = Color(0xFF0F1B2D),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF0F1B2D),
    surfaceVariant = Color(0xFFD9E8EC), onSurfaceVariant = Color(0xFF5B6B80),
)
private val Oscuro = darkColorScheme(
    primary = Color(0xFF5CC8D0), onPrimary = Color(0xFF0F1620),
    background = Color(0xFF0F1620), onBackground = Color(0xFFE6EDF5),
    surface = Color(0xFF182231), onSurface = Color(0xFFE6EDF5),
    surfaceVariant = Color(0xFF1F3A42), onSurfaceVariant = Color(0xFF8FA0B5),
)

@Composable
fun TemaFenix(contenido: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Oscuro else Claro, content = contenido)
}
