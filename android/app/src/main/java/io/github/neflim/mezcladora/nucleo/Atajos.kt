package io.github.neflim.mezcladora.nucleo

import kotlin.math.roundToInt

// Los botones del widget: cada uno se convierte en mensajes para la PC y un texto para mostrar.

object Atajos {
    const val MENOS = "menos"
    const val MAS = "mas"
    const val SILENCIO = "silencio"
    const val MICROFONO = "microfono"
    const val MEDIOS = "medios"

    /** Cuánto cambia el volumen general cada toque. */
    private const val PASO = 0.1f

    /** Los mensajes que hay que mandar y lo que dice el widget después. */
    fun resolver(accion: String, estado: Estado): Pair<List<String>, String> {
        val general = estado.general
        return when (accion) {
            MENOS, MAS -> {
                if (general == null) return emptyList<String>() to "La PC no tiene salida de sonido"
                val paso = if (accion == MAS) PASO else -PASO
                // Redondeado de a 5 % para que no queden números como 47 %.
                val nuevo = (((general.volumen + paso) * 20).roundToInt() / 20f).coerceIn(0f, 1f)
                val mensajes = buildList {
                    add(Mensajes.volumen(ID_GENERAL, nuevo))
                    if (general.silencio && accion == MAS) add(Mensajes.silencio(ID_GENERAL, false))
                }
                mensajes to "Volumen ${(nuevo * 100).roundToInt()}%"
            }
            SILENCIO -> {
                if (general == null) return emptyList<String>() to "La PC no tiene salida de sonido"
                val silencio = !general.silencio
                listOf(Mensajes.silencio(ID_GENERAL, silencio)) to if (silencio) "PC en silencio" else "Sonido activado"
            }
            MICROFONO -> {
                val microfono = estado.microfono ?: return emptyList<String>() to "La PC no tiene micrófono"
                val silencio = !microfono.silencio
                listOf(Mensajes.silencio(ID_MICROFONO, silencio)) to
                    if (silencio) "Micrófono apagado" else "Micrófono activado"
            }
            MEDIOS -> listOf(Mensajes.medios("play_pausa")) to "Play / Pausa"
            else -> emptyList<String>() to ""
        }
    }

    /** Si el mosaico rápido (silencio o micrófono) queda activado (`true`) después del toque. */
    fun estadoTrasAccion(accion: String, estado: Estado): Boolean? = when (accion) {
        SILENCIO -> estado.general?.let { !it.silencio }
        MICROFONO -> estado.microfono?.let { !it.silencio }
        else -> null
    }
}
