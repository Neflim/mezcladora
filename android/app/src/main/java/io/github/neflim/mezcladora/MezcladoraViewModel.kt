package io.github.neflim.mezcladora

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import io.github.neflim.mezcladora.nucleo.DeLaPc
import io.github.neflim.mezcladora.nucleo.Estado
import io.github.neflim.mezcladora.nucleo.EstadoDiscord
import io.github.neflim.mezcladora.nucleo.ID_GENERAL
import io.github.neflim.mezcladora.nucleo.Mensajes
import io.github.neflim.mezcladora.nucleo.PUERTO
import io.github.neflim.mezcladora.nucleo.leerDireccion
import io.github.neflim.mezcladora.red.Buscador
import io.github.neflim.mezcladora.red.Conexion
import io.github.neflim.mezcladora.red.Pc
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread

enum class Pantalla { Buscar, Conectando, Codigo, Mezcla, Discord }

class MezcladoraViewModel(app: Application) : AndroidViewModel(app) {
    private val preferencias = app.getSharedPreferences("mezcladora", Context.MODE_PRIVATE)

    /** Todo lo que llega de la red se pasa a este hilo antes de tocar la pantalla. */
    private val principal = Handler(Looper.getMainLooper())
    private val buscador = Buscador(app) { encontrada -> principal.post { alEncontrar(encontrada) } }

    /** Identificador fijo de este celu, para que la PC lo reconozca. */
    private val equipo: String = preferencias.getString("equipo", null)
        ?: UUID.randomUUID().toString().also { preferencias.edit().putString("equipo", it).apply() }
    private val nombreCelu: String =
        Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
            ?: Build.MODEL

    var pantalla by mutableStateOf(Pantalla.Buscar)
        private set

    /** La PC con la que se habla (o la última que se usó). */
    var pc by mutableStateOf(pcGuardada())
        private set
    val encontradas = mutableStateListOf<Pc>()
    var estado by mutableStateOf<Estado?>(null)
        private set
    var nivelGeneral by mutableStateOf(0f)
        private set
    var niveles by mutableStateOf<Map<String, Float>>(emptyMap())
        private set
    val iconos = mutableStateMapOf<String, ImageBitmap>()

    /** `null` hasta que la PC diga cómo está Discord. */
    var discord by mutableStateOf<EstadoDiscord?>(null)
        private set

    /** Ids de las personas de Discord que están hablando. */
    var hablando by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Fotos de perfil de Discord, por id de persona. */
    val avatares = mutableStateMapOf<String, ImageBitmap>()
    private val avataresPedidos = mutableSetOf<String>()

    /** Mientras se arrastra un deslizador se muestra esto y no lo que diga la PC, que llega un poco atrasado. */
    val arrastrando = mutableStateMapOf<String, Float>()
    var reconectando by mutableStateOf(false)
        private set
    var aviso by mutableStateOf<String?>(null)
    var errorCodigo by mutableStateOf<String?>(null)
        private set
    var codigo by mutableStateOf("")
    var direccion by mutableStateOf("")

    private var conexion: Conexion? = null
    private var visible = false
    private var intentos = 0

    /** Mensajes de volumen por mandar, por clave: se juntan para no mandar uno por cada píxel que se mueve el dedo. */
    private val pendientes = mutableMapOf<String, String>()
    private val soltados = mutableMapOf<String, Int>()

    // ---- Ciclo de vida ----

    fun alMostrar() {
        visible = true
        val guardada = pc
        if (guardada == null) {
            buscar()
        } else if (conexion == null) {
            intentos = 0
            conectar(guardada)
        }
    }

    /** Con la app cerrada no hace falta estar conectado: la PC deja de medir y el celu no gasta batería. */
    fun alOcultar() {
        visible = false
        principal.removeCallbacksAndMessages(null)
        buscador.parar()
        cerrarConexion()
        pendientes.clear()
        soltados.clear()
        arrastrando.clear()
        reconectando = false
    }

    override fun onCleared() {
        buscador.parar()
        cerrarConexion()
    }

    // ---- Buscar y conectar ----

    fun buscar() {
        cerrarConexion()
        reconectando = false
        pantalla = Pantalla.Buscar
        buscador.empezar()
    }

    private fun alEncontrar(encontrada: Pc) {
        if (encontrada !in encontradas) {
            encontradas.removeAll { it.nombre == encontrada.nombre }
            encontradas.add(encontrada)
        }
        // La PC de siempre con otra IP (el router se la cambió): se usa la nueva.
        val actual = pc
        if (actual != null && actual.nombre == encontrada.nombre && actual.host != encontrada.host) {
            pc = encontrada
            guardarPc(encontrada)
        }
    }

    fun conectarA(destino: Pc) {
        aviso = null
        intentos = 0
        conectar(destino)
    }

    fun conectarDireccion() {
        val leida = leerDireccion(direccion)
        if (leida == null) {
            aviso = "Escribí la IP que muestra la PC, por ejemplo 192.168.0.10"
            return
        }
        val (host, puerto) = leida
        conectarA(Pc(host, host, puerto))
    }

    private fun conectar(destino: Pc) {
        cerrarConexion()
        pc = destino
        if (pantalla != Pantalla.Mezcla && pantalla != Pantalla.Discord) pantalla = Pantalla.Conectando
        lateinit var nueva: Conexion
        nueva = Conexion(
            destino.host,
            destino.puerto,
            alRecibir = { mensaje -> principal.post { if (conexion === nueva) recibir(mensaje) } },
            alCerrar = { error -> principal.post { if (conexion === nueva) alCortarse(error) } },
        )
        conexion = nueva
        nueva.abrir(Mensajes.hola(equipo, nombreCelu, preferencias.getString("token", null)))
    }

    private fun cerrarConexion() {
        val actual = conexion ?: return
        conexion = null
        actual.cerrar()
    }

    private fun recibir(mensaje: DeLaPc) {
        when (mensaje) {
            is DeLaPc.PedirCodigo -> {
                pantalla = Pantalla.Codigo
                codigo = ""
                errorCodigo = null
                pc = pc?.let { it.copy(nombre = mensaje.pc.ifBlank { it.nombre }) }
            }
            is DeLaPc.CodigoIncorrecto -> {
                codigo = ""
                errorCodigo = if (mensaje.quedan == 1) {
                    "Código incorrecto. Te queda 1 intento."
                } else {
                    "Código incorrecto. Te quedan ${mensaje.quedan} intentos."
                }
            }
            is DeLaPc.Emparejado -> preferencias.edit().putString("token", mensaje.token).apply()
            is DeLaPc.Rechazado -> irABuscar(mensaje.motivo)
            is DeLaPc.EstadoNuevo -> {
                estado = mensaje.estado
                if (pantalla != Pantalla.Discord) pantalla = Pantalla.Mezcla
                reconectando = false
                intentos = 0
                aviso = null
                pc?.let {
                    val conNombre = it.copy(nombre = mensaje.estado.pc.ifBlank { it.nombre })
                    pc = conNombre
                    guardarPc(conNombre)
                }
                buscador.parar()
            }
            is DeLaPc.Niveles -> {
                nivelGeneral = mensaje.general
                niveles = mensaje.apps
            }
            is DeLaPc.Icono -> decodificar(mensaje.png)?.let { iconos[mensaje.id] = it }
            is DeLaPc.Discord -> {
                discord = mensaje.estado
                if (!mensaje.estado.conectado) hablando = emptySet()
                mensaje.estado.personas.forEach { p -> p.avatar?.let { pedirAvatar(p.id, it) } }
            }
            is DeLaPc.Hablando -> hablando = mensaje.ids
        }
    }

    private fun alCortarse(error: String?) {
        conexion = null
        if (!visible || error == null) return
        val destino = pc
        if (destino == null || pantalla == Pantalla.Codigo) {
            irABuscar(error)
            return
        }
        intentos++
        if (intentos > REINTENTOS) {
            irABuscar(
                "No encuentro a ${destino.nombre}. Fijate que la PC esté prendida, con la Mezcladora " +
                    "abierta y en el mismo Wi-Fi que el celu.",
            )
            return
        }
        reconectando = pantalla == Pantalla.Mezcla || pantalla == Pantalla.Discord
        // Mientras tanto se busca por si la PC cambió de IP.
        buscador.empezar()
        principal.postDelayed({ if (visible && conexion == null) conectar(pc ?: destino) }, 1500L * intentos)
    }

    private fun irABuscar(motivo: String) {
        cerrarConexion()
        aviso = motivo
        reconectando = false
        pantalla = Pantalla.Buscar
        buscador.empezar()
    }

    // ---- Emparejar ----

    fun escribirCodigo(texto: String) {
        codigo = texto.filter(Char::isDigit).take(4)
        if (codigo.length == 4) {
            errorCodigo = null
            conexion?.enviar(Mensajes.codigo(codigo))
        }
    }

    // ---- Volumen ----

    fun mover(id: String, valor: Float) = programar(id, valor, Mensajes.volumen(id, valor))

    fun soltar(id: String) = soltarClave(id)

    /** Lo que se muestra mientras se arrastra el volumen de una persona de Discord (0 a 2). */
    fun claveDiscord(id: String) = "discord:$id"

    /** `valor` de 0 a 2 (0 a 200%). */
    fun moverDiscord(id: String, valor: Float) =
        programar(claveDiscord(id), valor, Mensajes.discordVolumen(id, Math.round(valor * 100)))

    fun soltarDiscord(id: String) = soltarClave(claveDiscord(id))

    private fun programar(clave: String, valor: Float, mensaje: String) {
        arrastrando[clave] = valor
        soltados.remove(clave)
        val habiaPendientes = pendientes.isNotEmpty()
        pendientes[clave] = mensaje
        if (!habiaPendientes) principal.postDelayed({ enviarPendientes() }, CADA_ENVIO)
    }

    private fun soltarClave(clave: String) {
        enviarPendientes()
        // Se sigue mostrando el valor elegido un ratito, hasta que la PC confirme.
        val vuelta = (soltados[clave] ?: 0) + 1
        soltados[clave] = vuelta
        principal.postDelayed({
            if (soltados[clave] == vuelta) {
                soltados.remove(clave)
                arrastrando.remove(clave)
            }
        }, 800)
    }

    private fun enviarPendientes() {
        for (mensaje in pendientes.values) conexion?.enviar(mensaje)
        pendientes.clear()
    }

    fun silenciar(id: String, silencio: Boolean) {
        conexion?.enviar(Mensajes.silencio(id, silencio))
    }

    // ---- Discord ----

    fun abrirDiscord() {
        if (discord != null) pantalla = Pantalla.Discord
    }

    fun cerrarDiscord() {
        if (pantalla == Pantalla.Discord) pantalla = Pantalla.Mezcla
    }

    fun silenciarDiscord(id: String, silencio: Boolean) {
        conexion?.enviar(Mensajes.discordSilencio(id, silencio))
    }

    fun reintentarDiscord() {
        conexion?.enviar(Mensajes.discordReintentar())
    }

    /** Baja la foto de perfil desde Discord (por internet), una sola vez por persona. */
    private fun pedirAvatar(id: String, direccion: String) {
        if (!avataresPedidos.add(id)) return
        thread(name = "mezcladora-avatar", isDaemon = true) {
            val imagen = try {
                val conexionWeb = URL(direccion).openConnection().apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                conexionWeb.getInputStream().use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
            principal.post {
                if (imagen != null) avatares[id] = imagen else avataresPedidos.remove(id)
            }
        }
    }

    /** Los botones de volumen del celu manejan el volumen general de la PC. */
    fun cambiarGeneral(paso: Float): Boolean {
        val general = estado?.general ?: return false
        if (pantalla != Pantalla.Mezcla && pantalla != Pantalla.Discord) return false
        val actual = arrastrando[ID_GENERAL] ?: general.volumen
        val nuevo = (actual + paso).coerceIn(0f, 1f)
        mover(ID_GENERAL, nuevo)
        soltar(ID_GENERAL)
        if (general.silencio && paso > 0) silenciar(ID_GENERAL, false)
        return true
    }

    // ---- Guardado ----

    private fun pcGuardada(): Pc? {
        val host = preferencias.getString("pc_host", null) ?: return null
        val nombre = preferencias.getString("pc_nombre", null) ?: host
        return Pc(nombre, host, preferencias.getInt("pc_puerto", PUERTO))
    }

    private fun guardarPc(p: Pc) {
        preferencias.edit()
            .putString("pc_host", p.host)
            .putString("pc_nombre", p.nombre)
            .putInt("pc_puerto", p.puerto)
            .apply()
    }

    private fun decodificar(png: String): ImageBitmap? = try {
        val bytes = Base64.decode(png, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (e: IllegalArgumentException) {
        null
    }

    private companion object {
        const val REINTENTOS = 3
        const val CADA_ENVIO = 40L
    }
}
