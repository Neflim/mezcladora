package io.github.neflim.mezcladora.red

import io.github.neflim.mezcladora.nucleo.DeLaPc
import io.github.neflim.mezcladora.nucleo.leerMensaje
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Una conexión TCP con la PC. Lee y escribe en hilos propios; los avisos llegan
 * desde esos hilos, así que quien los recibe tiene que pasarlos al hilo principal.
 */
class Conexion(
    private val host: String,
    private val puerto: Int,
    private val alRecibir: (DeLaPc) -> Unit,
    /** `error` es `null` si la cerró esta app. */
    private val alCerrar: (error: String?) -> Unit,
) {
    private val salida = LinkedBlockingQueue<String>()
    private val cerradaPorMi = AtomicBoolean(false)
    private val terminada = AtomicBoolean(false)

    @Volatile
    private var socket: Socket? = null

    fun abrir(primerMensaje: String) {
        salida.offer(primerMensaje)
        thread(name = "mezcladora-lectura", isDaemon = true) { leer() }
    }

    fun enviar(mensaje: String) {
        if (!terminada.get()) salida.offer(mensaje)
    }

    fun cerrar() {
        cerradaPorMi.set(true)
        terminar(null)
    }

    private fun leer() {
        try {
            val s = Socket()
            socket = s
            if (cerradaPorMi.get()) return
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(host, puerto), ESPERA_CONECTAR)
            thread(name = "mezcladora-escritura", isDaemon = true) { escribir(s) }
            val lector = s.getInputStream().bufferedReader(Charsets.UTF_8)
            while (!terminada.get()) {
                val linea = lector.readLine() ?: break
                val mensaje = leerMensaje(linea) ?: continue
                // Mientras se empareja la PC no manda nada; después manda niveles
                // varias veces por segundo, así que un silencio largo es una PC colgada.
                if (mensaje is DeLaPc.EstadoNuevo && s.soTimeout == 0) s.soTimeout = ESPERA_SILENCIO
                alRecibir(mensaje)
            }
            terminar("Se cortó la conexión con la PC")
        } catch (e: SocketTimeoutException) {
            terminar("La PC dejó de responder")
        } catch (e: IOException) {
            terminar("No se pudo conectar con la PC")
        } catch (e: IllegalArgumentException) {
            terminar("Esa dirección no es válida")
        }
    }

    private fun escribir(s: Socket) {
        try {
            val escritor = s.getOutputStream().bufferedWriter(Charsets.UTF_8)
            while (!terminada.get()) {
                val mensaje = salida.poll(500, TimeUnit.MILLISECONDS) ?: continue
                escritor.write(mensaje)
                escritor.write("\n")
                // Si hay más esperando, se mandan juntos.
                while (true) {
                    val otro = salida.poll() ?: break
                    escritor.write(otro)
                    escritor.write("\n")
                }
                escritor.flush()
            }
        } catch (e: IOException) {
            terminar("Se cortó la conexión con la PC")
        }
    }

    private fun terminar(error: String?) {
        if (terminada.getAndSet(true)) return
        try {
            socket?.close()
        } catch (e: IOException) {
            // Ya estaba cerrado.
        }
        alCerrar(if (cerradaPorMi.get()) null else error)
    }

    private companion object {
        const val ESPERA_CONECTAR = 4000
        const val ESPERA_SILENCIO = 6000
    }
}
