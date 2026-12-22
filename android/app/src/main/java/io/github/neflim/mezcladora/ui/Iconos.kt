package io.github.neflim.mezcladora.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// Trazos propios del rediseño y de Lucide (licencia ISC), como en Cuentas Claras.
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

/** Un ícono relleno, sin trazo: pausa y siguiente. */
private fun relleno(nombre: String, vararg formas: String): ImageVector {
    val vector = ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f)
    for (forma in formas) {
        vector.addPath(pathData = PathParser().parsePathString(forma).toNodes(), fill = SolidColor(Color.Black))
    }
    return vector.build()
}

object Iconos {
    private const val PARLANTE = "M11 5 6 9H3v6h3l5 4z"

    val Sonido = icono("sonido", PARLANTE, "M15.5 9a4 4 0 0 1 0 6M18.5 6.5a8 8 0 0 1 0 11")
    val Silencio = icono("silencio", PARLANTE, "m16 9.5 5 5m0-5-5 5")

    // Los de la barra de abajo.
    val Consola = icono("consola", "M5 4v16M12 4v16M19 4v16", "M3 15h4M10 8h4M17 12h4M3 14.4h4M10 7.4h4M17 11.4h4M3 15.6h4M10 8.6h4M17 12.6h4")
    val Modos = icono("modos", "m12 3 9 5-9 5-9-5zM3.5 13 12 17.7 20.5 13")
    val Mas = icono("mas", "M4 6h16M4 12h16M4 18h16")

    val BorrarNumero = icono("borrar-numero", "M9 5h11v14H9l-6-7zM12 9.5l5 5m0-5-5 5")
    val Aviso = icono("aviso", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0", "M12 7.5v5.5", "M12 16.5h.01")
    val Compartir = icono("compartir", "M4 12v7a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-7", "M16 7l-4-4-4 4", "M12 3v12")
    val Apariencia = icono("apariencia", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0", "M12 3v18", "M12 8h7.500", "M12 12h9", "M12 16h7.500")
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
    val Anterior = icono("anterior", "m15 5-7 7 7 7")
    val Siguiente = icono("siguiente", "m9 18 6-6-6-6")
    val Microfono = icono(
        "microfono",
        "M12 2.5a3 3 0 0 0-3 3v5.5a3 3 0 0 0 6 0V5.5a3 3 0 0 0-3-3z",
        "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21.5",
    )
    val MicrofonoApagado = icono(
        "microfono-apagado",
        "M12 2.5a3 3 0 0 0-3 3v5.5a3 3 0 0 0 6 0V5.5a3 3 0 0 0-3-3z",
        "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21.5M3.5 3.5l17 17",
    )
    val Reproducir = relleno("reproducir", "M7 5.2v13.600a1 1 0 0 0 1.520.850l11-6.800a1 1 0 0 0 0-1.700l-11-6.800A1 1 0 0 0 7 5.200z")
    val Pausa = relleno(
        "pausa",
        "M7.2 5h1.6A1.2 1.2 0 0 1 10 6.200v11.600A1.2 1.2 0 0 1 8.800 19H7.2A1.2 1.2 0 0 1 6 17.800V6.2A1.2 1.2 0 0 1 7.2 5z",
        "M15.2 5h1.6A1.2 1.2 0 0 1 18 6.200v11.600A1.2 1.2 0 0 1 16.800 19h-1.6A1.2 1.2 0 0 1 14 17.800V6.2A1.2 1.2 0 0 1 15.2 5z",
    )
    val PistaAnterior = relleno(
        "pista-anterior",
        "M19 5.500v13a1 1 0 0 1-1.600.8L9 12.800a1 1 0 0 1 0-1.600l8.400-6.500A1 1 0 0 1 19 5.500z",
        "M5.200 5h.6A1.200 1.200 0 0 1 7 6.200v11.600A1.200 1.200 0 0 1 5.800 19h-.6A1.200 1.200 0 0 1 4 17.800V6.200A1.200 1.200 0 0 1 5.200 5z",
    )
    val PistaSiguiente = relleno(
        "pista-siguiente",
        "M5 5.5v13a1 1 0 0 0 1.6.8l8.4-6.5a1 1 0 0 0 0-1.6L6.6 4.7A1 1 0 0 0 5 5.5z",
        "M18.2 5h.6A1.2 1.2 0 0 1 20 6.200v11.600a1.200 1.200 0 0 1-1.200 1.200h-.6a1.200 1.200 0 0 1-1.200-1.200V6.200A1.200 1.200 0 0 1 18.200 5z",
    )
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
        "M4 14v-2a8 8 0 0 1 16 0v2",
        "M4.8 14h.9a1.8 1.8 0 0 1 1.8 1.8v2.9a1.8 1.8 0 0 1-1.8 1.8h-.9a1.8 1.8 0 0 1-1.8-1.8v-2.9a1.8 1.8 0 0 1 1.8-1.8z",
        "M18.3 14h.9a1.8 1.8 0 0 1 1.8 1.8v2.9a1.8 1.8 0 0 1-1.8 1.8h-.9a1.8 1.8 0 0 1-1.8-1.8v-2.9a1.8 1.8 0 0 1 1.8-1.8z",
    )
    val AuricularesApagados = icono(
        "auriculares-apagados",
        "M4 14v-2a8 8 0 0 1 16 0v2",
        "M4.8 14h.9a1.8 1.8 0 0 1 1.8 1.8v2.9a1.8 1.8 0 0 1-1.8 1.8h-.9a1.8 1.8 0 0 1-1.8-1.8v-2.9a1.8 1.8 0 0 1 1.8-1.8z",
        "M18.3 14h.9a1.8 1.8 0 0 1 1.8 1.8v2.9a1.8 1.8 0 0 1-1.8 1.8h-.9a1.8 1.8 0 0 1-1.8-1.8v-2.9a1.8 1.8 0 0 1 1.8-1.8z",
        "M3 3l18 18",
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
