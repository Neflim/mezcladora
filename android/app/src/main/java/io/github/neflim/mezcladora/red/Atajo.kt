package io.github.neflim.mezcladora.red

import android.content.Context
import android.os.Build
import android.provider.Settings
import io.github.neflim.mezcladora.nucleo.Atajos
import io.github.neflim.mezcladora.nucleo.DeLaPc
import io.github.neflim.mezcladora.nucleo.Estado
import io.github.neflim.mezcladora.nucleo.Mensajes
import io.github.neflim.mezcladora.nucleo.PUERTO
import io.github.neflim.mezcladora.nucleo.leerMensaje
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/** «Pixel de Josué»: el nombre que muestra la PC en su lista de celus. */
fun nombreDelCelu(context: Context): String =
    Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
        ?: Build.MODEL

/** Resultado de un atajo del widget o de un mosaico rápido. */
data class ResultadoAtajo(val texto: String, val activo: Boolean? = null)

/**
 * Una conexión cortita con la PC para los botones del widget y los mosaicos rápidos: entra con el
 * emparejamiento de la app, mira cómo está todo, manda el cambio y se va. Bloquea: hay que llamarla
 * fuera del hilo principal.
 */
fun hacerAtajo(context: Context, accion: String): String = hacerAtajoConEstado(context, accion).texto

fun hacerAtajoConEstado(context: Context, accion: String): ResultadoAtajo {
    val preferencias = context.getSharedPreferences("mezcladora", Context.MODE_PRIVATE)
    val host = preferencias.getString("pc_host", null)
    val token = preferencias.getString("token", null)
    val equipo = preferencias.getString("equipo", null)
    if (host == null || token == null || equipo == null) return ResultadoAtajo("Abrí la app y conectá la PC")
    val puerto = preferencias.getInt("pc_puerto", PUERTO)
    return try {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, puerto), ESPERA)
            s.soTimeout = ESPERA
            val escritor = s.getOutputStream().bufferedWriter(Charsets.UTF_8)
            val lector = s.getInputStream().bufferedReader(Charsets.UTF_8)
            fun enviar(mensaje: String) {
                escritor.write(mensaje)
                escritor.write("\n")
                escritor.flush()
            }
            enviar(Mensajes.hola(equipo, nombreDelCelu(context), token))
            var estado: Estado? = null
            val limite = System.currentTimeMillis() + ESPERA
            while (estado == null && System.currentTimeMillis() < limite) {
                val linea = lector.readLine() ?: break
                when (val mensaje = leerMensaje(linea)) {
                    is DeLaPc.EstadoNuevo -> estado = mensaje.estado
                    is DeLaPc.PedirCodigo, is DeLaPc.Rechazado -> {
                        return ResultadoAtajo("Abrí la app para emparejar el celu")
                    }
                    else -> Unit
                }
            }
            if (estado == null) return ResultadoAtajo("La PC no respondió")
            val (mensajes, textoBase) = Atajos.resolver(accion, estado)
            var texto = textoBase
            if (mensajes.isNotEmpty()) {
                mensajes.forEach(::enviar)
                // Esperamos la confirmación del cambio (o un corte breve) antes de cerrar el socket.
                s.soTimeout = ESPERA_CONFIRMAR
                val finConfirmacion = System.currentTimeMillis() + ESPERA_CONFIRMAR
                try {
                    while (System.currentTimeMillis() < finConfirmacion) {
                        val linea = lector.readLine() ?: break
                        val respuesta = leerMensaje(linea)
                        if (accion == Atajos.MEDIOS && respuesta is DeLaPc.Medios) {
                            respuesta.info?.let {
                                texto = if (it.reproduciendo) "Reproduciendo" else "En pausa"
                            }
                            break
                        }
                        if (accion != Atajos.MEDIOS && respuesta is DeLaPc.EstadoNuevo) break
                    }
                } catch (_: SocketTimeoutException) {
                    // La PC igual recibió el comando.
                }
            }
            ResultadoAtajo(texto, Atajos.estadoTrasAccion(accion, estado))
        }
    } catch (e: IOException) {
        ResultadoAtajo("No encuentro la PC. ¿Está prendida y en el mismo Wi-Fi?")
    } catch (e: IllegalArgumentException) {
        ResultadoAtajo("Abrí la app y conectá la PC")
    }
}

private const val ESPERA = 3000
private const val ESPERA_CONFIRMAR = 400
