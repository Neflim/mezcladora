package io.github.neflim.mezcladora.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.R
import io.github.neflim.mezcladora.nucleo.Apariencia

/** Todos los colores de la app. Cada uno que lleva texto encima tiene su par legible. */
@Immutable
data class Paleta(
    val oscura: Boolean,
    val fondo: Color,
    val texto: Color,
    val suave: Color,
    val panel: Color,
    val cabecera: Color,
    val columna: Color,
    /** La columna «Toda la PC». */
    val principal: Color,
    val sobrePrincipal: Color,
    val acento: Color,
    val sobreAcento: Color,
    /** El puntito de «Conectada» y las barras que marcan cuánto hay. */
    val marca: Color,
    /** El borde de lo que se toca. */
    val borde: Color,
    /** Rosa (bordó en claro): quiere decir siempre «en silencio», y nada más lo usa. */
    val silencio: Color,
    val sobreSilencio: Color,
    val columnaSilencio: Color,
)

val Noche = Paleta(
    oscura = true,
    fondo = Color(0xFF0E1B22),
    texto = Color(0xFFEAF4F4),
    suave = Color(0xFF9DB5BB),
    panel = Color(0xFF17282F),
    cabecera = Color(0xFF17444B),
    columna = Color(0xFF2B6F73),
    principal = Color(0xFF8FE0CF),
    sobrePrincipal = Color(0xFF0E1B22),
    acento = Color(0xFF8FE0CF),
    sobreAcento = Color(0xFF0E1B22),
    marca = Color(0xFF8FE0CF),
    borde = Color(0xFF4E6C76),
    silencio = Color(0xFFFF9DB5),
    sobreSilencio = Color(0xFF35101D),
    columnaSilencio = Color(0xFF4A2B39),
)

val Dia = Paleta(
    oscura = false,
    fondo = Color(0xFFEDF5F4),
    texto = Color(0xFF12282E),
    suave = Color(0xFF47626A),
    panel = Color(0xFFFFFFFF),
    cabecera = Color(0xFFBFE5DD),
    columna = Color(0xFFB4E0D8),
    principal = Color(0xFF6CC3B4),
    sobrePrincipal = Color(0xFF12282E),
    acento = Color(0xFF12282E),
    sobreAcento = Color(0xFFFFFFFF),
    marca = Color(0xFF1F8576),
    borde = Color(0xFF6F8A90),
    silencio = Color(0xFFA3274F),
    sobreSilencio = Color(0xFFFFFFFF),
    columnaSilencio = Color(0xFFF3D3DF),
)

private val LocalPaleta = staticCompositionLocalOf { Noche }

/** La paleta que está en uso. */
val paleta: Paleta
    @Composable
    @ReadOnlyComposable
    get() = LocalPaleta.current

@Composable
fun Apariencia.esOscura(): Boolean = when (this) {
    Apariencia.Celular -> isSystemInDarkTheme()
    Apariencia.Clara -> false
    Apariencia.Oscura -> true
}

val Rubik = FontFamily(
    Font(R.font.rubik_regular, FontWeight.Normal),
    Font(R.font.rubik_media, FontWeight.Medium),
    Font(R.font.rubik_seminegra, FontWeight.SemiBold),
    Font(R.font.rubik_negra, FontWeight.Bold),
)

private fun TextStyle.rubik() = copy(fontFamily = Rubik, letterSpacing = 0.sp)

private val Letra = Typography().run {
    copy(
        displayLarge = displayLarge.rubik(),
        displayMedium = displayMedium.rubik(),
        displaySmall = displaySmall.rubik(),
        headlineLarge = headlineLarge.rubik(),
        headlineMedium = headlineMedium.rubik(),
        headlineSmall = headlineSmall.rubik(),
        titleLarge = titleLarge.rubik(),
        titleMedium = titleMedium.rubik(),
        titleSmall = titleSmall.rubik(),
        bodyLarge = bodyLarge.rubik(),
        bodyMedium = bodyMedium.rubik(),
        bodySmall = bodySmall.rubik(),
        labelLarge = labelLarge.rubik(),
        labelMedium = labelMedium.rubik(),
        labelSmall = labelSmall.rubik(),
    )
}

@Composable
fun Tema(oscuro: Boolean, contenido: @Composable () -> Unit) {
    val p = if (oscuro) Noche else Dia
    val base = if (oscuro) darkColorScheme() else lightColorScheme()
    MaterialTheme(
        colorScheme = base.copy(
            primary = p.acento,
            onPrimary = p.sobreAcento,
            background = p.fondo,
            onBackground = p.texto,
            surface = p.fondo,
            onSurface = p.texto,
            onSurfaceVariant = p.suave,
            outline = p.borde,
        ),
        typography = Letra,
    ) {
        CompositionLocalProvider(
            LocalPaleta provides p,
            LocalTextStyle provides TextStyle(fontFamily = Rubik, letterSpacing = 0.sp, color = p.texto),
            content = contenido,
        )
    }
}
