package io.github.neflim.mezcladora.nucleo

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.roundToInt

// Los mensajes con la PC: una línea de JSON por mensaje. Es el mismo formato que
// `pc/src/protocolo.rs`; si se cambia uno, hay que cambiar el otro.

const val PUERTO = 47800

/** El `id` del volumen general de la PC. */
const val ID_GENERAL = "general"

/** El `id` del micrófono de la PC. */
const val ID_MICROFONO = "microfono"

data class Control(val volumen: Float, val silencio: Boolean)

data class App(val id: String, val nombre: String, val volumen: Float, val silencio: Boolean)

/** Por dónde sale el sonido: parlantes, auriculares. `activa` es la que usa Windows ahora. */
data class SalidaAudio(val id: String, val nombre: String, val activa: Boolean)

data class Estado(
    val pc: String,
    val general: Control?,
    val apps: List<App>,
    val microfono: Control? = null,
    val salidas: List<SalidaAudio> = emptyList(),
    val entradas: List<SalidaAudio> = emptyList(),
)

/** Un reproductor multimedia abierto en la PC (Spotify, Chrome, YouTube Music…). */
data class FuenteMedios(val id: String, val app: String, val titulo: String, val activa: Boolean)

/** Lo que suena en la PC (Spotify, YouTube…). `tapa` es la imagen en base64. */
data class InfoMedios(
    val titulo: String,
    val artista: String,
    val app: String,
    val reproduciendo: Boolean,
    val tapa: String?,
    val posicion: Int? = null,
    val duracion: Int? = null,
    val fuentes: List<FuenteMedios> = emptyList(),
)

/** La placa de video. Uso y ventilador en %, temperatura en °C (si está disponible), VRAM en MB, potencia en W. */
data class Gpu(
    val nombre: String,
    val uso: Int,
    val temperatura: Int?,
    val vramUsada: Long,
    val vramTotal: Long,
    val potencia: Int?,
    val ventilador: Int?,
)

data class Fps(val app: String, val valor: Int)

/** Un programa (agrupado) con su consumo actual de CPU (%) y RAM (MB). */
data class Proceso(val nombre: String, val cpu: Float, val ram: Long)

/**
 * Cómo anda la PC. RAM en MB. `fpsEstado` es uno de: preparando, midiendo, sin_permiso, no_disponible.
 */
data class Rendimiento(
    val cpu: Int,
    val ramUsada: Long,
    val ramTotal: Long,
    val gpu: Gpu?,
    val fps: Fps?,
    val fpsEstado: String,
    val procesos: List<Proceso> = emptyList(),
    val cpuNombre: String? = null,
)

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
    val miSilencio: Boolean = false,
    val ensordecido: Boolean = false,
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
    data class Niveles(val general: Float, val apps: Map<String, Float>, val microfono: Float = 0f) : DeLaPc
    data class Icono(val id: String, val png: String) : DeLaPc
    data class Discord(val estado: EstadoDiscord) : DeLaPc
    data class Hablando(val ids: Set<String>) : DeLaPc
    data class Medios(val info: InfoMedios?) : DeLaPc
    data class RendimientoNuevo(val rendimiento: Rendimiento) : DeLaPc
}

private fun JSONObject.textoONulo(clave: String): String? =
    if (isNull(clave)) null else optString(clave).ifBlank { null }

private fun JSONObject.enteroONulo(clave: String): Int? =
    if (isNull(clave)) null else optDouble(clave).takeIf { !it.isNaN() }?.roundToInt()

private fun leerControl(j: JSONObject?): Control? =
    j?.let { Control(it.getDouble("volumen").toFloat(), it.getBoolean("silencio")) }

/** Lee un mensaje de la PC. Los que no se entienden se ignoran (`null`). */
fun leerMensaje(linea: String): DeLaPc? = try {
    val j = JSONObject(linea)
    when (j.optString("tipo")) {
        "pedir_codigo" -> DeLaPc.PedirCodigo(j.optString("pc"))
        "codigo_incorrecto" -> DeLaPc.CodigoIncorrecto(j.optInt("quedan"))
        "emparejado" -> DeLaPc.Emparejado(j.getString("token"))
        "rechazado" -> DeLaPc.Rechazado(j.optString("motivo"))
        "estado" -> {
            val lista = j.getJSONArray("apps")
            val apps = (0 until lista.length()).map { i ->
                val a = lista.getJSONObject(i)
                App(a.getString("id"), a.getString("nombre"), a.getDouble("volumen").toFloat(), a.getBoolean("silencio"))
            }
            val listaSalidas = j.optJSONArray("salidas") ?: JSONArray()
            val salidas = (0 until listaSalidas.length()).map { i ->
                val s = listaSalidas.getJSONObject(i)
                SalidaAudio(s.getString("id"), s.getString("nombre"), s.optBoolean("activa"))
            }
            val listaEntradas = j.optJSONArray("entradas") ?: JSONArray()
            val entradas = (0 until listaEntradas.length()).map { i ->
                val e = listaEntradas.getJSONObject(i)
                SalidaAudio(e.getString("id"), e.getString("nombre"), e.optBoolean("activa"))
            }
            DeLaPc.EstadoNuevo(
                Estado(
                    j.optString("pc"),
                    leerControl(j.optJSONObject("general")),
                    apps,
                    leerControl(j.optJSONObject("microfono")),
                    salidas,
                    entradas,
                ),
            )
        }
        "niveles" -> {
            val apps = j.optJSONObject("apps")
            val mapa = mutableMapOf<String, Float>()
            apps?.keys()?.forEach { id -> mapa[id] = apps.optDouble(id, 0.0).toFloat() }
            DeLaPc.Niveles(
                j.optDouble("general", 0.0).toFloat(),
                mapa,
                j.optDouble("microfono", 0.0).toFloat(),
            )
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
            DeLaPc.Discord(
                EstadoDiscord(
                    j.getString("situacion"),
                    j.optString("mensaje"),
                    canal,
                    personas,
                    j.optBoolean("mi_silencio", false),
                    j.optBoolean("ensordecido", false),
                ),
            )
        }
        "hablando" -> {
            val ids = j.optJSONArray("ids")
            DeLaPc.Hablando((0 until (ids?.length() ?: 0)).map { ids!!.getString(it) }.toSet())
        }
        "medios" -> {
            val info = j.optJSONObject("info")?.let {
                val listaFuentes = it.optJSONArray("fuentes")
                val fuentes = (0 until (listaFuentes?.length() ?: 0)).map { i ->
                    val f = listaFuentes!!.getJSONObject(i)
                    FuenteMedios(
                        f.getString("id"),
                        f.optString("app"),
                        f.optString("titulo"),
                        f.optBoolean("activa"),
                    )
                }
                InfoMedios(
                    it.optString("titulo"),
                    it.optString("artista"),
                    it.optString("app"),
                    it.optBoolean("reproduciendo"),
                    it.textoONulo("tapa"),
                    it.enteroONulo("posicion"),
                    it.enteroONulo("duracion"),
                    fuentes,
                )
            }
            DeLaPc.Medios(info)
        }
        "rendimiento" -> {
            val gpu = j.optJSONObject("gpu")?.let {
                Gpu(
                    it.optString("nombre"),
                    it.optInt("uso"),
                    it.enteroONulo("temperatura"),
                    it.optLong("vram_usada"),
                    it.optLong("vram_total"),
                    it.enteroONulo("potencia"),
                    it.enteroONulo("ventilador"),
                )
            }
            val fps = j.optJSONObject("fps")?.let { Fps(it.optString("app"), Math.round(it.optDouble("valor")).toInt()) }
            val listaProcesos = j.optJSONArray("procesos")
            val procesos = (0 until (listaProcesos?.length() ?: 0)).map { i ->
                val p = listaProcesos!!.getJSONObject(i)
                Proceso(p.optString("nombre"), p.optDouble("cpu", 0.0).toFloat(), p.optLong("ram"))
            }
            DeLaPc.RendimientoNuevo(
                Rendimiento(
                    Math.round(j.optDouble("cpu")).toInt(),
                    j.optLong("ram_usada"),
                    j.optLong("ram_total"),
                    gpu,
                    fps,
                    j.optString("fps_estado", "preparando"),
                    procesos,
                    j.textoONulo("cpu_nombre"),
                ),
            )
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

    fun discordYo(silencio: Boolean? = null, ensordecido: Boolean? = null): String =
        JSONObject().put("tipo", "discord_yo").apply {
            if (silencio != null) put("silencio", silencio)
            if (ensordecido != null) put("ensordecido", ensordecido)
        }.toString()

    fun discordReintentar(): String = JSONObject().put("tipo", "discord_reintentar").toString()

    fun salida(id: String): String = JSONObject().put("tipo", "salida").put("id", id).toString()

    fun entrada(id: String): String = JSONObject().put("tipo", "entrada").put("id", id).toString()

    /** `accion`: «play_pausa», «siguiente» o «anterior». */
    fun medios(accion: String): String = JSONObject().put("tipo", "medios").put("accion", accion).toString()

    fun mediosFuente(id: String): String = JSONObject().put("tipo", "medios_fuente").put("id", id).toString()
}

/** Cómo deja una escena el volumen de algo. */
data class Ajuste(val volumen: Float, val silencio: Boolean)

/**
 * Volúmenes guardados para aplicar de un toque: «Modo juego». Las claves son ids de apps, general o
 * micrófono. `salida` y `entrada` son los dispositivos de audio elegidos.
 */
data class Escena(
    val nombre: String,
    val ajustes: Map<String, Ajuste>,
    val salida: String? = null,
    val entrada: String? = null,
)

/** Las escenas se guardan en el celu como JSON. */
object Escenas {
    fun escribir(escenas: List<Escena>): String {
        val lista = JSONArray()
        for (escena in escenas) {
            val ajustes = JSONObject()
            for ((id, ajuste) in escena.ajustes) {
                ajustes.put(id, JSONObject().put("volumen", ajuste.volumen.toDouble()).put("silencio", ajuste.silencio))
            }
            lista.put(
                JSONObject()
                    .put("nombre", escena.nombre)
                    .put("ajustes", ajustes)
                    .put("salida", escena.salida ?: JSONObject.NULL)
                    .put("entrada", escena.entrada ?: JSONObject.NULL),
            )
        }
        return lista.toString()
    }

    fun leer(texto: String?): List<Escena> = try {
        val lista = JSONArray(texto ?: "[]")
        (0 until lista.length()).map { i ->
            val e = lista.getJSONObject(i)
            val ajustes = e.getJSONObject("ajustes")
            Escena(
                e.getString("nombre"),
                ajustes.keys().asSequence().associateWith { id ->
                    val a = ajustes.getJSONObject(id)
                    Ajuste(a.getDouble("volumen").toFloat().coerceIn(0f, 1f), a.getBoolean("silencio"))
                },
                e.textoONulo("salida"),
                e.textoONulo("entrada"),
            )
        }
    } catch (e: JSONException) {
        emptyList()
    }

    /**
     * Lo que hay que mandarle a la PC para aplicar la escena, solo con lo que existe ahora: el cambio
     * de salida (si hace falta) y después los volúmenes.
     */
    fun mensajes(escena: Escena, estado: Estado): Pair<String?, List<String>> {
        val existen = buildSet {
            if (estado.general != null) add(ID_GENERAL)
            if (estado.microfono != null) add(ID_MICROFONO)
            estado.apps.forEach { add(it.id) }
        }
        // La salida va primero: el volumen general es el de la salida que quede elegida.
        val salida = escena.salida?.takeIf { id -> estado.salidas.any { it.id == id && !it.activa } }
        val volumenes = escena.ajustes.filterKeys { it in existen }.flatMap { (id, ajuste) ->
            listOf(Mensajes.volumen(id, ajuste.volumen), Mensajes.silencio(id, ajuste.silencio))
        }
        return salida?.let { Mensajes.salida(it) } to volumenes
    }

    /** El cambio de micrófono de entrada de la escena, si hace falta. */
    fun entrada(escena: Escena, estado: Estado): String? =
        escena.entrada
            ?.takeIf { id -> estado.entradas.any { it.id == id && !it.activa } }
            ?.let { Mensajes.entrada(it) }

    /** Una foto de cómo está todo ahora. */
    fun capturar(nombre: String, estado: Estado): Escena {
        val ajustes = linkedMapOf<String, Ajuste>()
        estado.general?.let { ajustes[ID_GENERAL] = Ajuste(it.volumen, it.silencio) }
        estado.microfono?.let { ajustes[ID_MICROFONO] = Ajuste(it.volumen, it.silencio) }
        estado.apps.forEach { ajustes[it.id] = Ajuste(it.volumen, it.silencio) }
        return Escena(
            nombre,
            ajustes,
            estado.salidas.firstOrNull { it.activa }?.id,
            estado.entradas.firstOrNull { it.activa }?.id,
        )
    }
}

/** Tokens de emparejamiento guardados por PC (por nombre o IP) para alternar sin re-emparejar. */
object TokensPc {
    fun escribir(tokens: Map<String, String>): String {
        val j = JSONObject()
        for ((k, v) in tokens) j.put(k, v)
        return j.toString()
    }

    fun leer(texto: String?): MutableMap<String, String> = try {
        val j = JSONObject(texto ?: "{}")
        val mapa = linkedMapOf<String, String>()
        j.keys().forEach { k -> j.optString(k).takeIf { it.isNotBlank() }?.let { mapa[k] = it } }
        mapa
    } catch (_: JSONException) {
        linkedMapOf()
    }
}

/** PC recordada para reconectar rápido incluso antes de que aparezca por mDNS. */
data class PcGuardada(val nombre: String, val host: String, val puerto: Int = PUERTO)

object PcsGuardadas {
    fun escribir(pcs: List<PcGuardada>): String {
        val lista = JSONArray()
        for (p in pcs) {
            lista.put(JSONObject().put("nombre", p.nombre).put("host", p.host).put("puerto", p.puerto))
        }
        return lista.toString()
    }

    fun leer(texto: String?): List<PcGuardada> = try {
        val lista = JSONArray(texto ?: "[]")
        (0 until lista.length()).mapNotNull { i ->
            val p = lista.getJSONObject(i)
            val nombre = p.optString("nombre").ifBlank { return@mapNotNull null }
            val host = p.optString("host").ifBlank { return@mapNotNull null }
            PcGuardada(nombre, host, p.optInt("puerto", PUERTO))
        }
    } catch (_: JSONException) {
        emptyList()
    }
}

/** 64 → «1:04», 3661 → «1:01:01». */
fun formatearTiempo(segundos: Int): String {
    val total = segundos.coerceAtLeast(0)
    val horas = total / 3600
    val minutos = (total % 3600) / 60
    val segs = total % 60
    return if (horas > 0) {
        "%d:%02d:%02d".format(horas, minutos, segs)
    } else {
        "%d:%02d".format(minutos, segs)
    }
}

/** Las apps en el orden de la lista: primero las favoritas; las ocultas aparte. */
fun ordenarApps(apps: List<App>, favoritas: Set<String>, ocultas: Set<String>): Pair<List<App>, List<App>> {
    val (escondidas, visibles) = apps.partition { it.id in ocultas }
    return visibles.sortedBy { if (it.id in favoritas) 0 else 1 } to escondidas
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
