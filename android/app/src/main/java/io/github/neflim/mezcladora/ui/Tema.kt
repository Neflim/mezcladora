package io.github.neflim.mezcladora.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class Paleta(
    val fondo: Color,
    val panel: Color,
    val borde: Color,
    val bordeSuave: Color,
    val texto: Color,
    val gris: Color,
    val iconoNeutro: Color,
    val iconoApagado: Color,
    val acento: Color,
    val sobreAcento: Color,
    val apagado: Color,
    val barraFondo: Color,
    val botonFondo: Color,
    val campoFondo: Color,
    val ambar: Color,
    val rojo: Color,
    val rojoFondo: Color,
    val verde: Color,
)

private val PaletaOscura = Paleta(
    fondo = Color(0xFF000000),
    panel = Color(0xFF111111),
    borde = Color(0xFF222222),
    bordeSuave = Color(0xFF2C2C2C),
    texto = Color(0xFFEDEDED),
    gris = Color(0xFF8A8A8A),
    iconoNeutro = Color(0xFF9A9A9A),
    iconoApagado = Color(0xFF5A5A5A),
    acento = Color(0xFFF2F2F2),
    sobreAcento = Color(0xFF0A0A0A),
    apagado = Color(0xFF2E2E2E),
    barraFondo = Color(0xFF1C1C1C),
    botonFondo = Color(0xFF191919),
    campoFondo = Color(0xFF090909),
    ambar = Color(0xFFF5B942),
    rojo = Color(0xFFFF8C97),
    rojoFondo = Color(0xFF2B1417),
    verde = Color(0xFF6EE7A8),
)

private val PaletaClara = Paleta(
    fondo = Color(0xFFF4F5F7),
    panel = Color(0xFFFFFFFF),
    borde = Color(0xFFE2E4E9),
    bordeSuave = Color(0xFFD5D8E0),
    texto = Color(0xFF121316),
    gris = Color(0xFF5F6572),
    iconoNeutro = Color(0xFF525866),
    iconoApagado = Color(0xFFA0A6B4),
    acento = Color(0xFF14161A),
    sobreAcento = Color(0xFFFFFFFF),
    apagado = Color(0xFFE9ECF1),
    barraFondo = Color(0xFFE6E9EF),
    botonFondo = Color(0xFFF0F2F6),
    campoFondo = Color(0xFFF8F9FB),
    ambar = Color(0xFFC87D0A),
    rojo = Color(0xFFD12F43),
    rojoFondo = Color(0xFFFDECEF),
    verde = Color(0xFF128C54),
)

private val LocalPaleta = staticCompositionLocalOf { PaletaOscura }

val Fondo: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.fondo
val Panel: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.panel
val Borde: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.borde
val BordeSuave: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.bordeSuave
val Texto: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.texto
val Gris: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.gris
val IconoNeutro: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.iconoNeutro
val IconoApagado: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.iconoApagado
val Blanco: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.acento
val Negro: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.sobreAcento
val Apagado: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.apagado
val BarraFondo: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.barraFondo
val BotonFondo: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.botonFondo
val CampoFondo: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.campoFondo
val Ambar: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.ambar
val Rojo: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.rojo
val RojoFondo: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.rojoFondo
val Verde: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.verde

@Composable
fun Tema(claro: Boolean = false, contenido: @Composable () -> Unit) {
    val paleta = if (claro) PaletaClara else PaletaOscura
    val esquema = if (claro) {
        lightColorScheme(
            primary = paleta.acento,
            onPrimary = paleta.sobreAcento,
            primaryContainer = paleta.apagado,
            onPrimaryContainer = paleta.texto,
            secondaryContainer = paleta.apagado,
            onSecondaryContainer = paleta.texto,
            background = paleta.fondo,
            onBackground = paleta.texto,
            surface = paleta.panel,
            onSurface = paleta.texto,
            onSurfaceVariant = paleta.gris,
            surfaceContainerHigh = Color(0xFFECEFF4),
            surfaceContainerHighest = Color(0xFFE2E6EE),
            outline = paleta.bordeSuave,
            error = paleta.rojo,
        )
    } else {
        darkColorScheme(
            primary = paleta.acento,
            onPrimary = paleta.sobreAcento,
            primaryContainer = paleta.apagado,
            onPrimaryContainer = paleta.texto,
            secondaryContainer = paleta.apagado,
            onSecondaryContainer = paleta.texto,
            background = paleta.fondo,
            onBackground = paleta.texto,
            surface = paleta.panel,
            onSurface = paleta.texto,
            onSurfaceVariant = paleta.gris,
            surfaceContainerHigh = Color(0xFF161616),
            surfaceContainerHighest = Color(0xFF222222),
            outline = Color(0xFF3A3A3A),
            error = paleta.rojo,
        )
    }
    CompositionLocalProvider(LocalPaleta provides paleta) {
        MaterialTheme(colorScheme = esquema, content = contenido)
    }
}
