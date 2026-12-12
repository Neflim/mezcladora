package io.github.neflim.mezcladora.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Los mismos colores que Cuentas Claras.
val Fondo = Color(0xFF000000)
val Panel = Color(0xFF111111)
val Borde = Color(0xFF262626)
val Texto = Color(0xFFEDEDED)
val Gris = Color(0xFF8A8A8A)
val Ambar = Color(0xFFF5B942)
val Rojo = Color(0xFFFF8C97)
val Verde = Color(0xFF6EE7A8)
val Blanco = Color(0xFFF2F2F2)
val Negro = Color(0xFF0A0A0A)
val Apagado = Color(0xFF2E2E2E)

@Composable
fun Tema(contenido: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blanco,
            onPrimary = Negro,
            primaryContainer = Apagado,
            onPrimaryContainer = Texto,
            secondaryContainer = Apagado,
            onSecondaryContainer = Texto,
            background = Fondo,
            onBackground = Texto,
            surface = Panel,
            onSurface = Texto,
            onSurfaceVariant = Gris,
            surfaceContainerHigh = Color(0xFF161616),
            surfaceContainerHighest = Color(0xFF222222),
            outline = Color(0xFF3A3A3A),
            error = Rojo,
        ),
        content = contenido,
    )
}
