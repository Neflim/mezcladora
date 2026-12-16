package io.github.neflim.mezcladora.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// Trazos de Lucide (licencia ISC), como en Cuentas Claras.
private fun icono(nombre: String, vararg trazos: String): ImageVector {
    val vector = ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f)
    for (trazo in trazos) {
        vector.addPath(
            pathData = PathParser().parsePathString(trazo).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return vector.build()
}

object Iconos {
    private const val PARLANTE = "M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6" +
        "a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z"

    val Sonido = icono("sonido", PARLANTE, "M16 9a5 5 0 0 1 0 6", "M19.364 18.364a9 9 0 0 0 0-12.728")
    val Silencio = icono("silencio", PARLANTE, "M22 9l-6 6", "M16 9l6 6")
    val Monitor = icono(
        "monitor",
        "M4 3h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
        "M8 21h8",
        "M12 17v4",
    )
    val Cambiar = icono(
        "cambiar",
        "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8",
        "M21 3v5h-5",
        "M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16",
        "M8 16H3v5",
    )
    val Personas = icono(
        "personas",
        "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2",
        "M5 7a4 4 0 1 0 8 0a4 4 0 1 0-8 0",
        "M22 21v-2a4 4 0 0 0-3-3.87",
        "M16 3.13a4 4 0 0 1 0 7.75",
    )
    val Anterior = icono("anterior", "m15 18-6-6 6-6")
    val Siguiente = icono("siguiente", "m9 18 6-6-6-6")
    val Microfono = icono(
        "microfono",
        "M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3z",
        "M19 10v2a7 7 0 0 1-14 0v-2",
        "M12 19v3",
    )
    val MicrofonoApagado = icono(
        "microfono-apagado",
        "M2 2l20 20",
        "M18.89 13.23A7.12 7.12 0 0 0 19 12v-2",
        "M5 10v2a7 7 0 0 0 12 5",
        "M15 9.34V5a3 3 0 0 0-5.68-1.33",
        "M9 9v3a3 3 0 0 0 5.12 2.12",
        "M12 19v3",
    )
    val Reproducir = icono("reproducir", "M6 3l14 9-14 9z")
    val Pausa = icono(
        "pausa",
        "M7 4h2a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z",
        "M15 4h2a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-2a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z",
    )
    val PistaAnterior = icono("pista-anterior", "M19 20L9 12l10-8z", "M5 19V5")
    val PistaSiguiente = icono("pista-siguiente", "M5 4l10 8-10 8z", "M19 5v14")
    val Musica = icono(
        "musica",
        "M9 18V5l12-2v13",
        "M3 18a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
        "M15 16a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
    )
    val Actividad = icono("actividad", "M22 12h-4l-3 9L9 3l-3 9H2")
    val Lapiz = icono("lapiz", "M17 3a2.85 2.83 0 1 1 4 4L7.5 20.5 2 22l1.5-5.5z")
    val Listo = icono("listo", "M20 6L9 17l-5-5")
    val Estrella = icono(
        "estrella",
        "M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z",
    )
    val Ojo = icono(
        "ojo",
        "M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7z",
        "M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
    )
    val OjoTachado = icono(
        "ojo-tachado",
        "M2 2l20 20",
        "M6.71 6.71C3.9 8.4 2 12 2 12s3.5 7 10 7c1.94 0 3.62-.62 5-1.5",
        "M10.73 5.08A10 10 0 0 1 12 5c6.5 0 10 7 10 7a13 13 0 0 1-1.67 2.68",
        "M14.12 14.12a3 3 0 1 1-4.24-4.24",
    )
    val Cruz = icono("cruz", "M18 6L6 18", "M6 6l12 12")
    val Wifi = icono(
        "wifi",
        "M12 20h.01",
        "M2 8.82a15 15 0 0 1 20 0",
        "M5 12.859a10 10 0 0 1 14 0",
        "M8.5 16.429a5 5 0 0 1 7 0",
    )
    val Auriculares = icono(
        "auriculares",
        "M3 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a9 9 0 0 1 18 0v7a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3",
    )
    val AuricularesApagados = icono(
        "auriculares-apagados",
        "M2 2l20 20",
        "M21 14h-1.343",
        "M9.128 3.47A9 9 0 0 1 21 12v3.343",
        "M20.414 20.414A2 2 0 0 1 19 21h-1a2 2 0 0 1-2-2v-3",
        "M3 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a9 9 0 0 1 2.636-6.364",
    )
    val Sol = icono(
        "sol",
        "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8",
        "M12 2v2",
        "M12 20v2",
        "M4.93 4.93l1.41 1.41",
        "M17.66 17.66l1.41 1.41",
        "M2 12h2",
        "M20 12h2",
        "M6.34 17.66l-1.41 1.41",
        "M19.07 4.93l-1.41 1.41",
    )
    val Luna = icono(
        "luna",
        "M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9z",
    )
    val PantallaEncendida = icono(
        "pantalla-encendida",
        "M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z",
        "M12 18h.01",
    )
    val Descargar = icono(
        "descargar",
        "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4",
        "M7 10l5 5 5-5",
        "M12 15V3",
    )
}
