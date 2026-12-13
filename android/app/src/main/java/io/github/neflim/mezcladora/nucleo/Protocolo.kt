package io.github.neflim.mezcladora.nucleo

import org.json.JSONException
import org.json.JSONObject

// Los mensajes con la PC: una línea de JSON por mensaje. Es el mismo formato que
// `pc/src/protocolo.rs`; si se cambia uno, hay que cambiar el otro.

const val PUERTO = 47800

/** El `id` del volumen general de la PC. */
const val ID_GENERAL = "general"

data class Control(val volumen: Float, val silencio: Boolean)

data class App(val id: String, val nombre: String, val volumen: Float, val silencio: Boolean)

data class Estado(val pc: String, val general: Control?, val apps: List<App>)

/** Una persona del canal de voz de Discord. `volumen` va de 0 a 200, como en Discord. */
data class PersonaDiscord(
    val id: String,
    val nombre: String,
    val avatar: String?,
    val volumen: Int,
    val silencio: Boolean,
)

/**
 * Cómo está la conexión con Discord. `situacion` es una de: sin_configurar, cerrado,
 * autorizando, sin_canal, conectado, error.
 */
data class EstadoDiscord(
    val situacion: String,
    val mensaje: String,
    val canal: String?,
    val personas: List<PersonaDiscord>,
) {
    val conectado get() = situacion == "conectado"
}

/** Lo que manda la PC. */
sealed interface DeLaPc {
    data class PedirCodigo(val pc: String) : DeLaPc
    data class CodigoIncorrecto(val quedan: Int) : DeLaPc
    data class Emparejado(val token: String) : DeLaPc
    data class Rechazado(val motivo: String) : DeLaPc
    data class EstadoNuevo(val estado: Estado) : DeLaPc
    data class Niveles(val general: Float, val apps: Map<String, Float>) : DeLaPc
    data class Icono(val id: String, val png: String) : DeLaPc
    data class Discord(val estado: EstadoDiscord) : DeLaPc
    data class Hablando(val ids: Set<String>) : DeLaPc
}

/** Lee un mensaje de la PC. Los que no se entienden se ignoran (`null`). */
fun leerMensaje(linea: String): DeLaPc? = try {
    val j = JSONObject(linea)
    when (j.optString("tipo")) {
        "pedir_codigo" -> DeLaPc.PedirCodigo(j.optString("pc"))
        "codigo_incorrecto" -> DeLaPc.CodigoIncorrecto(j.optInt("quedan"))
        "emparejado" -> DeLaPc.Emparejado(j.getString("token"))
        "rechazado" -> DeLaPc.Rechazado(j.optString("motivo"))
        "estado" -> {
            val general = j.optJSONObject("general")?.let {
                Control(it.getDouble("volumen").toFloat(), it.getBoolean("silencio"))
            }
            val lista = j.getJSONArray("apps")
            val apps = (0 until lista.length()).map { i ->
                val a = lista.getJSONObject(i)
                App(a.getString("id"), a.getString("nombre"), a.getDouble("volumen").toFloat(), a.getBoolean("silencio"))
            }
            DeLaPc.EstadoNuevo(Estado(j.optString("pc"), general, apps))
        }
        "niveles" -> {
            val apps = j.optJSONObject("apps")
            val mapa = mutableMapOf<String, Float>()
            apps?.keys()?.forEach { id -> mapa[id] = apps.getDouble(id).toFloat() }
            DeLaPc.Niveles(j.optDouble("general", 0.0).toFloat(), mapa)
        }
        "icono" -> DeLaPc.Icono(j.getString("id"), j.getString("png"))
        "discord" -> {
            val lista = j.optJSONArray("personas")
            val personas = (0 until (lista?.length() ?: 0)).map { i ->
                val p = lista!!.getJSONObject(i)
                PersonaDiscord(
                    p.getString("id"),
                    p.getString("nombre"),
                    if (p.isNull("avatar")) null else p.optString("avatar").ifBlank { null },
                    p.getInt("volumen"),
                    p.getBoolean("silencio"),
                )
            }
            val canal = if (j.isNull("canal")) null else j.optString("canal").ifBlank { null }
            DeLaPc.Discord(EstadoDiscord(j.getString("situacion"), j.optString("mensaje"), canal, personas))
        }
        "hablando" -> {
            val ids = j.optJSONArray("ids")
            DeLaPc.Hablando((0 until (ids?.length() ?: 0)).map { ids!!.getString(it) }.toSet())
        }
        else -> null
    }
} catch (e: JSONException) {
    null
}

/** Lo que manda el celu. */
object Mensajes {
    fun hola(equipo: String, nombre: String, token: String?): String =
        JSONObject()
            .put("tipo", "hola")
            .put("equipo", equipo)
            .put("nombre", nombre)
            .put("token", token ?: JSONObject.NULL)
            .toString()

    fun codigo(codigo: String): String = JSONObject().put("tipo", "codigo").put("codigo", codigo).toString()

    fun volumen(id: String, valor: Float): String =
        JSONObject().put("tipo", "volumen").put("id", id).put("valor", valor.coerceIn(0f, 1f).toDouble()).toString()

    fun silencio(id: String, valor: Boolean): String =
        JSONObject().put("tipo", "silencio").put("id", id).put("valor", valor).toString()

    /** `valor` de 0 a 200. */
    fun discordVolumen(id: String, valor: Int): String =
        JSONObject().put("tipo", "discord_volumen").put("id", id).put("valor", valor.coerceIn(0, 200)).toString()

    fun discordSilencio(id: String, valor: Boolean): String =
        JSONObject().put("tipo", "discord_silencio").put("id", id).put("valor", valor).toString()

    fun discordReintentar(): String = JSONObject().put("tipo", "discord_reintentar").toString()
}

/** «192.168.0.10» o «192.168.0.10:47800» → host y puerto. `null` si no se entiende. */
fun leerDireccion(texto: String): Pair<String, Int>? {
    val limpio = texto.trim()
    if (limpio.isEmpty() || limpio.any { it.isWhitespace() }) return null
    val partes = limpio.split(':')
    return when (partes.size) {
        1 -> limpio to PUERTO
        2 -> {
            val puerto = partes[1].toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            if (partes[0].isEmpty()) null else partes[0] to puerto
        }
        else -> null
    }
}

/** Para dibujar el nivel: la raíz agranda los sonidos bajos, que si no casi no se ven. */
fun nivelVisible(nivel: Float): Float = kotlin.math.sqrt(nivel.coerceIn(0f, 1f))
