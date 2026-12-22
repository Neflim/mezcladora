package io.github.neflim.mezcladora

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import io.github.neflim.mezcladora.nucleo.ActualizacionDisponible
import io.github.neflim.mezcladora.nucleo.Apariencia
import io.github.neflim.mezcladora.nucleo.DeLaPc
import io.github.neflim.mezcladora.nucleo.Escena
import io.github.neflim.mezcladora.nucleo.Escenas
import io.github.neflim.mezcladora.nucleo.Estado
import io.github.neflim.mezcladora.nucleo.EstadoDiscord
import io.github.neflim.mezcladora.nucleo.ID_GENERAL
import io.github.neflim.mezcladora.nucleo.InfoMedios
import io.github.neflim.mezcladora.nucleo.Mensajes
import io.github.neflim.mezcladora.nucleo.PUERTO
import io.github.neflim.mezcladora.nucleo.PcGuardada
import io.github.neflim.mezcladora.nucleo.PcsGuardadas
import io.github.neflim.mezcladora.nucleo.Rendimiento
import io.github.neflim.mezcladora.nucleo.TokensPc
import io.github.neflim.mezcladora.nucleo.consultarActualizacion
import io.github.neflim.mezcladora.nucleo.detectarJuego
import io.github.neflim.mezcladora.nucleo.leerApariencia
import io.github.neflim.mezcladora.nucleo.leerDireccion
import io.github.neflim.mezcladora.nucleo.versionCorta
import io.github.neflim.mezcladora.red.Buscador
import io.github.neflim.mezcladora.red.Conexion
import io.github.neflim.mezcladora.red.Pc
import io.github.neflim.mezcladora.red.nombreDelCelu
import io.github.neflim.mezcladora.widget.WidgetMezcladora
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.math.roundToInt

/** `adentro`: ya se está conectado a la PC. */
enum class Pantalla(val adentro: Boolean = false) {
    // Conectar, paso a paso.
    Bajar, Buscar, NoAparece, Conectando, Codigo, SinNumero,

    // Las de la barra de abajo.
    Sonido(true), Discord(true), Modos(true), Mas(true),

    // Las que se abren desde «Más» (y la música, también desde Sonido).
    Musica(true), Rendimiento(true), Ordenar(true), Dispositivos(true),
}

class MezcladoraViewModel(app: Application) : AndroidViewModel(app) {
    private val preferencias = app.getSharedPreferences("mezcladora", Context.MODE_PRIVATE)

    /** Todo lo que llega de la red se pasa a este hilo antes de tocar la pantalla. */
    private val principal = Handler(Looper.getMainLooper())
    /** Decodificación de íconos, tapas y descarga de avatares fuera del hilo principal. */
    private val trabajos = Executors.newFixedThreadPool(2) { tarea ->
        Thread(tarea, "mezcladora-imagenes").apply { isDaemon = true }
    }
    private val buscador = Buscador(app) { encontrada -> principal.post { alEncontrar(encontrada) } }

    /** Identificador fijo de este celu, para que la PC lo reconozca. */
    private val equipo: String = preferencias.getString("equipo", null)
        ?: UUID.randomUUID().toString().also { preferencias.edit().putString("equipo", it).apply() }
    private val nombreCelu: String = nombreDelCelu(app)

    /** De dónde se abrió la pantalla de adentro, para saber adónde vuelve. */
    private var anterior by mutableStateOf(Pantalla.Sonido)

    var pantalla by mutableStateOf(Pantalla.Buscar)
        private set

    /** La PC con la que se habla (o la última que se usó). */
    var pc by mutableStateOf(pcGuardada())
        private set
    val encontradas = mutableStateListOf<Pc>()
    private val tokensPorPc = TokensPc.leer(preferencias.getString("tokens_pc", null))
    var pcsGuardadas by mutableStateOf(cargarPcsGuardadas())
        private set
    var pantallaEncendida by mutableStateOf(preferencias.getBoolean("pantalla_encendida", false))
        private set
    var apariencia by mutableStateOf(
        leerApariencia(
            preferencias.getString("apariencia", null),
            if (preferencias.contains("tema_claro")) preferencias.getBoolean("tema_claro", false) else null,
        ),
    )
        private set
    val versionActual: String = try {
        @Suppress("DEPRECATION")
        versionCorta(app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "0.0.0")
    } catch (_: Exception) {
        "0.0.0"
    }
    var actualizacion by mutableStateOf<ActualizacionDisponible?>(null)
        private set
    var buscandoActualizacion by mutableStateOf(false)
        private set
    var avisoActualizacion by mutableStateOf<String?>(null)
        private set
    private var chequeoActualizacionHecho = false
    private var avisoActualizacionTurno = 0
    private var tokenActivo: String? = null
    var estado by mutableStateOf<Estado?>(null)
        private set
    var nivelGeneral by mutableStateOf(0f)
        private set
    var nivelMicrofono by mutableStateOf(0f)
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
    private val avataresPedidos = mutableMapOf<String, String>()

    /** Lo que suena en la PC, o `null` si nada. */
    var medios by mutableStateOf<InfoMedios?>(null)
        private set
    var tapa by mutableStateOf<ImageBitmap?>(null)
        private set
    private var tapaRecibida: String? = null

    /** CPU, RAM, placa de video y FPS; llega una vez por segundo. */
    var rendimiento by mutableStateOf<Rendimiento?>(null)
        private set

    /** El id de la app que es el juego: va al lado de «Toda la PC». */
    var juego by mutableStateOf<String?>(null)
        private set

    /** Apps que van arriba de todo y apps que no se muestran (por su id). */
    var favoritas by mutableStateOf(preferencias.getStringSet("favoritas", null)?.toSet() ?: emptySet())
        private set
    var ocultas by mutableStateOf(preferencias.getStringSet("ocultas", null)?.toSet() ?: emptySet())
        private set

    var escenas by mutableStateOf(Escenas.leer(preferencias.getString("escenas", null)))
        private set

    /** El nombre de la escena que se está por guardar; `null` si no se está guardando ninguna. */
    var nombreEscena by mutableStateOf<String?>(null)

    /** La escena recién aplicada, para marcarla un ratito. */
    var escenaAplicada by mutableStateOf<String?>(null)
        private set
    private var escenaAplicadaTurno = 0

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

    private val adentro get() = pantalla.adentro
    val manejaVolumen get() = adentro && estado?.general != null
    private var visible = false
    private var intentos = 0

    /** Mensajes de volumen por mandar, por clave: se juntan para no mandar uno por cada píxel que se mueve el dedo. */
    private val pendientes = mutableMapOf<String, String>()
    private val soltados = mutableMapOf<String, Int>()

    init {
        // La primera vez de todas se empieza por la PC. Quien ya la usó entra directo.
        val nuncaConecto = pc == null && pcsGuardadas.isEmpty()
        if (nuncaConecto && !preferencias.getBoolean("programa_listo", false)) pantalla = Pantalla.Bajar
    }

    // ---- Ciclo de vida ----

    fun alMostrar() {
        visible = true
        if (!chequeoActualizacionHecho) {
            chequeoActualizacionHecho = true
            revisarActualizacion(silencioso = true)
        }
        val guardada = pc
        if (guardada == null) {
            // Se queda en el paso donde estaba (por ejemplo, si salió a mandarse el link).
            buscador.empezar()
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
        principal.removeCallbacksAndMessages(null)
        buscador.parar()
        cerrarConexion()
        trabajos.shutdownNow()
    }

    // ---- Buscar y conectar ----

    private fun limpiarEstadoSesion() {
        estado = null
        nivelGeneral = 0f
        nivelMicrofono = 0f
        niveles = emptyMap()
        iconos.clear()
        discord = null
        hablando = emptySet()
        medios = null
        tapa = null
        tapaRecibida = null
        rendimiento = null
        juego = null
        nombreEscena = null
        escenaAplicada = null
        pendientes.clear()
        soltados.clear()
        arrastrando.clear()
        reconectando = false
    }

    fun buscar() {
        cerrarConexion()
        limpiarEstadoSesion()
        pantalla = Pantalla.Buscar
        buscador.empezar()
    }

    /** El programa ya está en la PC: a buscarla. */
    fun programaListo() {
        preferencias.edit().putBoolean("programa_listo", true).apply()
        aviso = null
        pantalla = Pantalla.Buscar
        buscador.empezar()
    }

    fun verComoBajar() {
        aviso = null
        pantalla = Pantalla.Bajar
    }

    fun noAparece() {
        aviso = null
        pantalla = Pantalla.NoAparece
    }

    private fun alEncontrar(encontrada: Pc) {
        val indice = encontradas.indexOfFirst { it.nombre == encontrada.nombre }
        if (indice >= 0) {
            if (encontradas[indice] != encontrada) encontradas[indice] = encontrada
        } else {
            encontradas.add(encontrada)
        }
        // La PC de siempre con otra IP (el router se la cambió): se usa la nueva.
        val actual = pc
        if (actual != null && actual.nombre == encontrada.nombre && actual.host != encontrada.host) {
            pc = encontrada
            guardarPc(encontrada)
        }
        if (pcsGuardadas.any { it.nombre == encontrada.nombre && it.host != encontrada.host }) {
            recordarPc(encontrada)
        }
    }

    fun olvidarPcGuardada(guardada: PcGuardada) {
        pcsGuardadas = pcsGuardadas.filterNot { it.nombre == guardada.nombre && it.host == guardada.host }
        preferencias.edit().putString("pcs_guardadas", PcsGuardadas.escribir(pcsGuardadas)).apply()
    }

    fun conectarA(destino: Pc) {
        aviso = null
        intentos = 0
        conectar(destino)
    }

    fun conectarDireccion() {
        val leida = leerDireccion(direccion)
        if (leida == null) {
            aviso = "Escribí los números que muestra la PC, con sus puntos. Por ejemplo: 192.168.0.10"
            return
        }
        val (host, puerto) = leida
        conectarA(Pc(host, host, puerto))
    }

    private fun conectar(destino: Pc) {
        cerrarConexion()
        pc = destino
        if (!adentro) pantalla = Pantalla.Conectando
        lateinit var nueva: Conexion
        nueva = Conexion(
            destino.host,
            destino.puerto,
            alRecibir = { mensaje -> principal.post { if (conexion === nueva) recibir(mensaje) } },
            alCerrar = { error -> principal.post { if (conexion === nueva) alCortarse(error) } },
            alternativos = destino.alternativos,
            alConectarHost = { hostActivo ->
                principal.post {
                    if (conexion === nueva && pc?.host != hostActivo) {
                        pc = pc?.copy(host = hostActivo, alternativos = emptyList())
                    }
                }
            },
        )
        conexion = nueva
        val token = tokenPara(destino)
        tokenActivo = token
        nueva.abrir(Mensajes.hola(equipo, nombreCelu, token))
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
                    "Ese número no es. Fijate bien en la PC: te queda 1 intento."
                } else {
                    "Ese número no es. Te quedan ${mensaje.quedan} intentos."
                }
            }
            is DeLaPc.Emparejado -> {
                tokenActivo = mensaje.token
                guardarToken(pc, mensaje.token)
            }
            is DeLaPc.Rechazado -> irABuscar(mensaje.motivo)
            is DeLaPc.EstadoNuevo -> {
                estado = mensaje.estado
                if (!adentro) pantalla = Pantalla.Sonido
                juego = detectarJuego(rendimiento?.fps, mensaje.estado.apps, juego)
                reconectando = false
                intentos = 0
                aviso = null
                pc?.let {
                    val conNombre = it.copy(nombre = mensaje.estado.pc.ifBlank { it.nombre })
                    pc = conNombre
                    guardarPc(conNombre)
                    tokenActivo?.let { tok -> guardarToken(conNombre, tok) }
                    recordarPc(conNombre)
                }
                buscador.parar()
            }
            is DeLaPc.Niveles -> {
                nivelGeneral = mensaje.general
                nivelMicrofono = mensaje.microfono
                niveles = mensaje.apps
            }
            is DeLaPc.Medios -> {
                medios = mensaje.info
                val nueva = mensaje.info?.tapa
                if (nueva != tapaRecibida) {
                    tapaRecibida = nueva
                    if (nueva == null) {
                        tapa = null
                    } else {
                        ejecutarTrabajo {
                            val imagen = decodificar(nueva, maxLado = 200)
                            principal.post { if (tapaRecibida == nueva) tapa = imagen }
                        }
                    }
                }
            }
            is DeLaPc.RendimientoNuevo -> {
                rendimiento = mensaje.rendimiento
                juego = detectarJuego(mensaje.rendimiento.fps, estado?.apps.orEmpty(), juego)
            }
            is DeLaPc.Icono -> {
                val actual = conexion
                ejecutarTrabajo {
                    val imagen = decodificar(mensaje.png)
                    if (imagen != null) {
                        principal.post { if (conexion === actual) iconos[mensaje.id] = imagen }
                    }
                }
            }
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
        if (destino == null || pantalla == Pantalla.Codigo || pantalla == Pantalla.SinNumero) {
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
        reconectando = adentro
        // Mientras tanto se busca por si la PC cambió de IP.
        buscador.empezar()
        principal.postDelayed({ if (visible && conexion == null) conectar(pc ?: destino) }, 1500L * intentos)
    }

    private fun irABuscar(motivo: String) {
        cerrarConexion()
        limpiarEstadoSesion()
        aviso = motivo
        pantalla = Pantalla.Buscar
        buscador.empezar()
    }

    // ---- Emparejar ----

    /** Una tecla del teclado de números. Con el cuarto número se manda solo. */
    fun tecla(numero: Int) {
        if (codigo.length >= 4) return
        codigo += numero
        errorCodigo = null
        if (codigo.length == 4) conexion?.enviar(Mensajes.codigo(codigo))
    }

    fun borrarTecla() {
        if (codigo.length < 4) codigo = codigo.dropLast(1)
    }

    fun noVeoNumero() {
        if (pantalla == Pantalla.Codigo) pantalla = Pantalla.SinNumero
    }

    fun volverAlCodigo() {
        if (pantalla == Pantalla.SinNumero) pantalla = Pantalla.Codigo
    }

    /** Empieza de nuevo con la misma PC, para que muestre otro número. */
    fun pedirOtroNumero() {
        val destino = pc ?: return buscar()
        cerrarConexion()
        pantalla = Pantalla.Conectando
        // Un respiro para que la PC cierre el número anterior: muestra uno solo a la vez.
        principal.postDelayed({ if (visible && conexion == null) conectarA(destino) }, 500)
    }

    // ---- Moverse por la app ----

    fun ir(destino: Pantalla) {
        if (!adentro || !destino.adentro) return
        nombreEscena = null
        anterior = if (destino == Pantalla.Musica && pantalla == Pantalla.Sonido) Pantalla.Sonido else Pantalla.Mas
        pantalla = destino
    }

    /** Cuál de los cuatro lugares de la barra está marcado: lo que se abre desde uno sigue siendo ese. */
    val lugar
        get() = when (pantalla) {
            Pantalla.Musica, Pantalla.Rendimiento, Pantalla.Ordenar, Pantalla.Dispositivos -> anterior
            else -> pantalla
        }

    /** Un paso atrás. */
    fun volver() {
        when (pantalla) {
            Pantalla.NoAparece -> {
                aviso = null
                pantalla = Pantalla.Buscar
            }
            Pantalla.Bajar -> if (preferencias.getBoolean("programa_listo", false)) pantalla = Pantalla.Buscar
            Pantalla.Conectando, Pantalla.Codigo -> buscar()
            Pantalla.SinNumero -> volverAlCodigo()
            Pantalla.Musica, Pantalla.Rendimiento, Pantalla.Ordenar, Pantalla.Dispositivos -> pantalla = anterior
            Pantalla.Modos -> if (nombreEscena != null) nombreEscena = null else pantalla = Pantalla.Sonido
            Pantalla.Discord, Pantalla.Mas -> pantalla = Pantalla.Sonido
            Pantalla.Buscar, Pantalla.Sonido -> Unit
        }
    }

    /** Si «Atrás» hace algo adentro de la app o sale de ella. */
    val puedeVolver
        get() = pantalla != Pantalla.Buscar && pantalla != Pantalla.Sonido &&
            (pantalla != Pantalla.Bajar || preferencias.getBoolean("programa_listo", false))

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

    fun silenciarDiscord(id: String, silencio: Boolean) {
        conexion?.enviar(Mensajes.discordSilencio(id, silencio))
    }

    fun silenciarmeDiscord(silencio: Boolean) {
        conexion?.enviar(Mensajes.discordYo(silencio = silencio))
    }

    fun ensordecermeDiscord(ensordecido: Boolean) {
        conexion?.enviar(Mensajes.discordYo(ensordecido = ensordecido))
    }

    fun reintentarDiscord() {
        conexion?.enviar(Mensajes.discordReintentar())
    }

    /** Baja la foto de perfil desde Discord (por internet), una sola vez por persona y URL. */
    private fun pedirAvatar(id: String, direccion: String) {
        if (!direccion.startsWith("https://")) return
        if (avataresPedidos[id] == direccion) return
        avataresPedidos[id] = direccion
        ejecutarTrabajo {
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
                if (avataresPedidos[id] != direccion) return@post
                if (imagen != null) avatares[id] = imagen else avataresPedidos.remove(id)
            }
        }
    }

    /** Los botones de volumen del celu manejan el volumen general de la PC. */
    fun cambiarGeneral(paso: Float): Boolean {
        val general = estado?.general ?: return false
        if (!adentro) return false
        val actual = arrastrando[ID_GENERAL] ?: general.volumen
        val nuevo = (((actual + paso) * 100).roundToInt() / 100f).coerceIn(0f, 1f)
        mover(ID_GENERAL, nuevo)
        soltar(ID_GENERAL)
        if (general.silencio && paso > 0) silenciar(ID_GENERAL, false)
        return true
    }

    // ---- Música, salidas y rendimiento ----

    /** `accion`: «play_pausa», «siguiente» o «anterior». */
    fun medio(accion: String) {
        conexion?.enviar(Mensajes.medios(accion))
    }

    fun elegirFuenteMedios(id: String) {
        conexion?.enviar(Mensajes.mediosFuente(id))
    }

    fun elegirSalida(id: String) {
        conexion?.enviar(Mensajes.salida(id))
    }

    fun elegirEntrada(id: String) {
        conexion?.enviar(Mensajes.entrada(id))
    }

    fun alternarPantallaEncendida() {
        pantallaEncendida = !pantallaEncendida
        preferencias.edit().putBoolean("pantalla_encendida", pantallaEncendida).apply()
    }

    fun elegirApariencia(nueva: Apariencia) {
        apariencia = nueva
        val cambios = preferencias.edit().putString("apariencia", nueva.name)
        // Se sigue guardando como antes, por si alguna vez se vuelve a una versión vieja.
        if (nueva == Apariencia.Celular) cambios.remove("tema_claro") else cambios.putBoolean("tema_claro", nueva == Apariencia.Clara)
        cambios.apply()
    }

    fun buscarActualizaciones() {
        if (buscandoActualizacion) return
        revisarActualizacion(silencioso = false)
    }

    private fun revisarActualizacion(silencioso: Boolean) {
        if (!silencioso) {
            buscandoActualizacion = true
            avisoActualizacion = null
        }
        ejecutarTrabajo {
            val resultado = consultarActualizacion(versionActual)
            principal.post {
                buscandoActualizacion = false
                resultado.onSuccess { nueva ->
                    actualizacion = nueva
                    if (!silencioso && nueva == null) {
                        mostrarAvisoActualizacion("Ya tenés la última versión (v$versionActual).")
                    }
                }.onFailure {
                    if (!silencioso) {
                        mostrarAvisoActualizacion("No se pudo revisar actualizaciones. Fijate tu conexión.")
                    }
                }
            }
        }
    }

    private fun mostrarAvisoActualizacion(texto: String) {
        val turno = ++avisoActualizacionTurno
        avisoActualizacion = texto
        principal.postDelayed({
            if (avisoActualizacionTurno == turno) avisoActualizacion = null
        }, 4500)
    }

    // ---- Ordenar la lista ----

    fun alternarFavorita(id: String) {
        favoritas = if (id in favoritas) favoritas - id else favoritas + id
        preferencias.edit().putStringSet("favoritas", HashSet(favoritas)).apply()
    }

    fun alternarOculta(id: String) {
        ocultas = if (id in ocultas) ocultas - id else ocultas + id
        preferencias.edit().putStringSet("ocultas", HashSet(ocultas)).apply()
    }

    // ---- Modos (guardados como «escenas», el nombre que tenían antes) ----

    fun empezarEscena() {
        nombreEscena = ""
    }

    fun cancelarEscena() {
        nombreEscena = null
    }

    /** Guarda cómo está todo ahora con el nombre escrito. Si ya había una con ese nombre, la reemplaza. */
    fun guardarEscena() {
        val nombre = nombreEscena?.trim()?.take(30)
        val actual = estado
        if (nombre.isNullOrEmpty() || actual == null) return
        val nueva = Escenas.capturar(nombre, actual)
        val lugar = escenas.indexOfFirst { it.nombre.equals(nombre, ignoreCase = true) }
        escenas = if (lugar >= 0) escenas.toMutableList().also { it[lugar] = nueva } else escenas + nueva
        guardarEscenas()
        nombreEscena = null
    }

    fun borrarEscena(escena: Escena) {
        escenas = escenas - escena
        guardarEscenas()
    }

    fun aplicarEscena(escena: Escena) {
        val actual = estado ?: return
        val enviar = conexion ?: return
        val (salida, volumenes) = Escenas.mensajes(escena, actual)
        val entrada = Escenas.entrada(escena, actual)
        if (entrada != null) enviar.enviar(entrada)
        if (salida == null) {
            volumenes.forEach(enviar::enviar)
        } else {
            // Se espera a que Windows cambie de salida antes de tocar los volúmenes.
            enviar.enviar(salida)
            principal.postDelayed({ if (conexion === enviar) volumenes.forEach(enviar::enviar) }, 600)
        }
        val turno = ++escenaAplicadaTurno
        escenaAplicada = escena.nombre
        principal.postDelayed({ if (escenaAplicadaTurno == turno) escenaAplicada = null }, 2500)
    }

    private fun guardarEscenas() {
        preferencias.edit().putString("escenas", Escenas.escribir(escenas)).apply()
    }

    // ---- Guardado ----

    private fun pcGuardada(): Pc? {
        val host = preferencias.getString("pc_host", null) ?: return null
        val nombre = preferencias.getString("pc_nombre", null) ?: host
        return Pc(nombre, host, preferencias.getInt("pc_puerto", PUERTO))
    }

    private fun guardarPc(p: Pc) {
        val nombreAnterior = preferencias.getString("pc_nombre", null)
        preferencias.edit()
            .putString("pc_host", p.host)
            .putString("pc_nombre", p.nombre)
            .putInt("pc_puerto", p.puerto)
            .apply()
        if (nombreAnterior != p.nombre) WidgetMezcladora.actualizar(getApplication())
    }

    private fun tokenPara(p: Pc): String? {
        tokensPorPc[p.nombre]?.let { return it }
        tokensPorPc[p.host]?.let { return it }
        // Migración transparente desde v0.3.x: solo se reutiliza el token viejo si coincide con la última PC.
        val viejoNombre = preferencias.getString("pc_nombre", null)
        val viejoHost = preferencias.getString("pc_host", null)
        return if (p.nombre == viejoNombre || p.host == viejoHost) {
            preferencias.getString("token", null)
        } else {
            null
        }
    }

    private fun guardarToken(p: Pc?, token: String) {
        if (p != null) {
            if (p.nombre.isNotBlank()) tokensPorPc[p.nombre] = token
            if (p.host.isNotBlank()) tokensPorPc[p.host] = token
        }
        preferencias.edit()
            .putString("token", token)
            .putString("tokens_pc", TokensPc.escribir(tokensPorPc))
            .apply()
    }

    private fun cargarPcsGuardadas(): List<PcGuardada> {
        val lista = PcsGuardadas.leer(preferencias.getString("pcs_guardadas", null))
        if (lista.isNotEmpty()) return lista
        val ultima = pcGuardada() ?: return emptyList()
        return listOf(PcGuardada(ultima.nombre, ultima.host, ultima.puerto))
    }

    private fun recordarPc(p: Pc) {
        val nueva = PcGuardada(p.nombre, p.host, p.puerto)
        val filtradas = pcsGuardadas.filterNot { it.nombre == p.nombre || (it.host == p.host && it.puerto == p.puerto) }
        pcsGuardadas = (listOf(nueva) + filtradas).take(6)
        preferencias.edit().putString("pcs_guardadas", PcsGuardadas.escribir(pcsGuardadas)).apply()
    }

    private fun ejecutarTrabajo(tarea: () -> Unit) {
        if (trabajos.isShutdown) return
        try {
            trabajos.execute(tarea)
        } catch (_: RejectedExecutionException) {
            // El ViewModel se estaba cerrando.
        }
    }

    private fun decodificar(base64: String, maxLado: Int = 0): ImageBitmap? = try {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        val opciones = BitmapFactory.Options()
        if (maxLado > 0) {
            opciones.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opciones)
            var muestra = 1
            val mayor = maxOf(opciones.outWidth, opciones.outHeight)
            while (mayor / (muestra * 2) >= maxLado) muestra *= 2
            opciones.inJustDecodeBounds = false
            opciones.inSampleSize = muestra
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opciones)?.asImageBitmap()
    } catch (e: IllegalArgumentException) {
        null
    }

    private companion object {
        const val REINTENTOS = 3
        const val CADA_ENVIO = 40L
    }
}
