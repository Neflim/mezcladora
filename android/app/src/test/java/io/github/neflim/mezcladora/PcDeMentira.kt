package io.github.neflim.mezcladora

import java.io.BufferedWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

/** Una PC de mentira que habla el protocolo de verdad, por TCP, para probar la app entera. */
class PcDeMentira(
    val nombre: String = "PC de Josué",
    val token: String = "token-viejo",
    /** Como una Mezcladora de antes de la 0.4: sin entradas, sin micrófono en la lista, sin progreso. */
    val vieja: Boolean = false,
) : AutoCloseable {
    private val servidor = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
    val puerto: Int get() = servidor.localPort
    var codigo = "4827"

    /** Todo lo que mandó el celu. */
    val recibido = CopyOnWriteArrayList<JSONObject>()

    private val escritores = CopyOnWriteArrayList<BufferedWriter>()
    private val apps = LinkedHashMap<String, JSONObject>()
    private val general = JSONObject().put("volumen", 0.8).put("silencio", false)
    private val microfono = JSONObject().put("volumen", 0.9).put("silencio", false)
    var fps: String? = "Rocket League"
    var conMusica = true

    init {
        app("chrome.exe", "Google Chrome", 0.5)
        app("discord.exe", "Discord", 0.9)
        app("rocketleague.exe", "Rocket League", 0.7)
        app("spotify.exe", "Spotify", 0.35, silencio = true)
        app("steam.exe", "Steam", 0.6)
        app("sistema", "Sonidos del sistema", 1.0)
        thread(isDaemon = true, name = "pc-de-mentira") {
            while (!servidor.isClosed) {
                val s = try { servidor.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) { try { atender(s) } catch (_: Exception) { } }
            }
        }
    }

    fun app(id: String, nombre: String, volumen: Double, silencio: Boolean = false) {
        apps[id] = JSONObject().put("id", id).put("nombre", nombre).put("volumen", volumen).put("silencio", silencio)
    }

    fun sacarApps() = apps.clear()

    fun volumen(id: String): Double = control(id)!!.getDouble("volumen")

    fun silencio(id: String): Boolean = control(id)!!.getBoolean("silencio")

    private fun control(id: String) = when (id) {
        "general" -> general
        "microfono" -> microfono
        else -> apps[id]
    }

    private fun atender(s: Socket) {
        val lector = s.getInputStream().bufferedReader()
        val escritor = s.getOutputStream().bufferedWriter()
        fun mandar(j: JSONObject) = synchronized(escritor) {
            escritor.write(j.toString() + "\n")
            escritor.flush()
        }
        val hola = JSONObject(lector.readLine() ?: return)
        recibido += hola
        if (hola.optString("token") != token) {
            mandar(JSONObject().put("tipo", "pedir_codigo").put("pc", nombre))
            var quedan = 3
            while (true) {
                val j = JSONObject(lector.readLine() ?: return)
                recibido += j
                if (j.optString("codigo") == codigo) break
                mandar(JSONObject().put("tipo", "codigo_incorrecto").put("quedan", --quedan))
            }
            mandar(JSONObject().put("tipo", "emparejado").put("token", token))
        }
        escritores += escritor
        mandar(estado())
        mandar(niveles())
        mandar(discord)
        mandar(JSONObject().put("tipo", "hablando").put("ids", JSONArray().put("2")))
        if (conMusica) mandar(medios())
        mandar(rendimiento())
        while (true) {
            val j = JSONObject(lector.readLine() ?: return)
            recibido += j
            when (j.getString("tipo")) {
                "volumen" -> control(j.getString("id"))?.put("volumen", j.getDouble("valor"))
                "silencio" -> control(j.getString("id"))?.put("silencio", j.getBoolean("valor"))
            }
            mandar(estado())
        }
    }

    fun mandarATodos(j: JSONObject) {
        for (e in escritores) synchronized(e) {
            try {
                e.write(j.toString() + "\n")
                e.flush()
            } catch (_: Exception) {
            }
        }
    }

    fun mandarEstado() = mandarATodos(estado())

    fun estado(): JSONObject = JSONObject().put("tipo", "estado").put("pc", nombre).put("general", general)
        .put("apps", JSONArray(apps.values)).apply {
            if (vieja) return@apply
            put("microfono", microfono)
            put("salidas", JSONArray().put(dispositivo("parlantes", "Parlantes (Realtek)", false)).put(dispositivo("auris", "Auriculares (HyperX Cloud II)", true)))
            put("entradas", JSONArray().put(dispositivo("mic-1", "Micrófono (HyperX Cloud II)", true)).put(dispositivo("mic-2", "Cámara web", false)))
        }

    private fun dispositivo(id: String, nombre: String, activa: Boolean) =
        JSONObject().put("id", id).put("nombre", nombre).put("activa", activa)

    private fun niveles() = JSONObject().put("tipo", "niveles").put("general", 0.35).put("microfono", 0.12)
        .put("apps", JSONObject().put("rocketleague.exe", 0.4).put("discord.exe", 0.2).put("chrome.exe", 0.0))

    fun rendimiento(): JSONObject = JSONObject().put("tipo", "rendimiento").put("cpu", 34).put("ram_usada", 9800).put("ram_total", 16000)
        .put("cpu_nombre", "AMD Ryzen 5 5600X").put("fps_estado", "midiendo")
        .put("fps", fps?.let { JSONObject().put("app", it).put("valor", 143.6) } ?: JSONObject.NULL)
        .put(
            "gpu",
            JSONObject().put("nombre", "NVIDIA GeForce RTX 5060").put("uso", 78).put("temperatura", 66)
                .put("vram_usada", 5200).put("vram_total", 8192).put("potencia", 120).put("ventilador", 45),
        )
        .put(
            "procesos",
            JSONArray().put(proceso("Rocket League", 28.0, 3400)).put(proceso("Google Chrome", 6.2, 2150))
                .put(proceso("Discord", 3.5, 620)).put(proceso("Spotify", 1.5, 410)),
        )

    private fun proceso(nombre: String, cpu: Double, ram: Int) = JSONObject().put("nombre", nombre).put("cpu", cpu).put("ram", ram)

    fun medios(): JSONObject = JSONObject().put("tipo", "medios").put(
        "info",
        JSONObject().put("titulo", "Una canción con un nombre bastante largo").put("artista", "La Banda de Mentira").put("app", "Spotify")
            .put("reproduciendo", true).put("tapa", JSONObject.NULL).put("posicion", 64).put("duracion", 215)
            .put(
                "fuentes",
                JSONArray().put(JSONObject().put("id", "spotify.exe").put("app", "Spotify").put("titulo", "Una canción").put("activa", true))
                    .put(JSONObject().put("id", "chrome.exe").put("app", "Chrome").put("titulo", "Un video de YouTube").put("activa", false)),
            ),
    )

    var discord: JSONObject = discord("conectado", "General", "Anita" to 130, "Beto" to 100, "Nico" to 60, "Sofi" to -100)

    /** Un volumen negativo es esa persona en silencio. */
    fun discord(situacion: String, canal: String?, vararg personas: Pair<String, Int>, miSilencio: Boolean = false): JSONObject =
        JSONObject().put("tipo", "discord").put("situacion", situacion).put("mensaje", "").put("canal", canal ?: JSONObject.NULL)
            .put("mi_silencio", miSilencio).put("ensordecido", false)
            .put(
                "personas",
                JSONArray(
                    personas.mapIndexed { i, (nombre, volumen) ->
                        JSONObject().put("id", "${i + 2}").put("nombre", nombre).put("avatar", JSONObject.NULL)
                            .put("volumen", kotlin.math.abs(volumen)).put("silencio", volumen < 0)
                    },
                ),
            )

    override fun close() {
        servidor.close()
    }
}
