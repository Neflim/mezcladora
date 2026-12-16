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
    private val alternativos: List<String> = emptyList(),
    private val alConectarHost: (String) -> Unit = {},
) {
    private val salida = LinkedBlockingQueue<Any>()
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
            val s = conectarSocket() ?: return
            s.soTimeout = ESPERA_CONECTAR
            thread(name = "mezcladora-escritura", isDaemon = true) { escribir(s) }
            val lector = s.getInputStream().bufferedReader(Charsets.UTF_8)
            while (!terminada.get()) {
                val linea = lector.readLine() ?: break
                val mensaje = leerMensaje(linea) ?: continue
                // Mientras se empareja la PC no manda nada; después manda niveles
                // periódicamente, así que un silencio largo es una PC colgada.
                when (mensaje) {
                    is DeLaPc.PedirCodigo -> s.soTimeout = 0
                    is DeLaPc.EstadoNuevo -> if (s.soTimeout != ESPERA_SILENCIO) s.soTimeout = ESPERA_SILENCIO
                    else -> Unit
                }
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

    /** Prueba la IP principal y, si falla, las alternativas que haya anunciado la PC. */
    private fun conectarSocket(): Socket? {
        val candidatos = (listOf(host) + alternativos).distinct()
        val espera = if (candidatos.size > 1) ESPERA_ALTERNATIVO else ESPERA_CONECTAR
        var ultimoError: Exception? = null
        for (candidato in candidatos) {
            if (cerradaPorMi.get()) return null
            val s = Socket()
            socket = s
            if (cerradaPorMi.get()) {
                try {
                    s.close()
                } catch (_: IOException) {
                }
                return null
            }
            try {
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(candidato, puerto), espera)
                alConectarHost(candidato)
                return s
            } catch (e: Exception) {
                ultimoError = e
                try {
                    s.close()
                } catch (_: IOException) {
                }
            }
        }
        throw ultimoError ?: IOException("No se pudo conectar con la PC")
    }

    private fun escribir(s: Socket) {
        try {
            val escritor = s.getOutputStream().bufferedWriter(Charsets.UTF_8)
            while (!terminada.get()) {
                val mensaje = salida.poll(500, TimeUnit.MILLISECONDS) ?: continue
                if (mensaje === FIN) break
                escritor.write(mensaje as String)
                escritor.write("\n")
                // Si hay más esperando, se mandan juntos.
                while (true) {
                    val otro = salida.poll() ?: break
                    if (otro === FIN) {
                        escritor.flush()
                        return
                    }
                    escritor.write(otro as String)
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
        salida.offer(FIN)
        try {
            socket?.close()
        } catch (e: IOException) {
            // Ya estaba cerrado.
        }
        alCerrar(if (cerradaPorMi.get()) null else error)
    }

    private companion object {
        val FIN = Any()
        const val ESPERA_CONECTAR = 4000
        const val ESPERA_ALTERNATIVO = 2500
        const val ESPERA_SILENCIO = 6000
    }
}
