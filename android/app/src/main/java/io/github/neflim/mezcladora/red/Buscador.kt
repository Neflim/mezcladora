package io.github.neflim.mezcladora.red

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.net.Inet4Address
import java.net.InetAddress

/** Una PC con la Mezcladora abierta. */
data class Pc(val nombre: String, val host: String, val puerto: Int)

/**
 * Busca en el Wi-Fi las PCs que anuncian la Mezcladora (mDNS, el mismo sistema que
 * usan las impresoras). Los avisos llegan desde otro hilo.
 */
class Buscador(contexto: Context, private val alEncontrar: (Pc) -> Unit) {
    private val nsd = contexto.getSystemService(NsdManager::class.java)
    private var escucha: NsdManager.DiscoveryListener? = null
    private val pendientes = ArrayDeque<NsdServiceInfo>()
    private var resolviendo = false

    @Synchronized
    fun empezar() {
        if (escucha != null || nsd == null) return
        val nueva = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(tipo: String) {}
            override fun onDiscoveryStopped(tipo: String) {}
            override fun onStartDiscoveryFailed(tipo: String, error: Int) = olvidar(this)
            override fun onStopDiscoveryFailed(tipo: String, error: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) = encolar(info)
            override fun onServiceLost(info: NsdServiceInfo) {}
        }
        escucha = nueva
        try {
            nsd.discoverServices(SERVICIO, NsdManager.PROTOCOL_DNS_SD, nueva)
        } catch (e: RuntimeException) {
            escucha = null
        }
    }

    @Synchronized
    fun parar() {
        val actual = escucha ?: return
        escucha = null
        pendientes.clear()
        try {
            nsd?.stopServiceDiscovery(actual)
        } catch (e: RuntimeException) {
            // Ya estaba parado.
        }
    }

    @Synchronized
    private fun olvidar(fallida: NsdManager.DiscoveryListener) {
        if (escucha === fallida) escucha = null
    }

    @Synchronized
    private fun encolar(info: NsdServiceInfo) {
        if (escucha == null) return
        pendientes.add(info)
        siguiente()
    }

    /** Android resuelve de a una PC por vez. */
    @Synchronized
    private fun siguiente() {
        if (resolviendo) return
        val servicio = nsd ?: return
        val info = pendientes.removeFirstOrNull() ?: return
        resolviendo = true
        @Suppress("DEPRECATION")
        try {
            servicio.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo, error: Int) = listo()
                override fun onServiceResolved(i: NsdServiceInfo) {
                    val direccion = direcciones(i).let { lista -> lista.firstOrNull { it is Inet4Address } ?: lista.firstOrNull() }
                    direccion?.hostAddress?.let { alEncontrar(Pc(i.serviceName, it, i.port)) }
                    listo()
                }
            })
        } catch (e: RuntimeException) {
            listo()
        }
    }

    @Synchronized
    private fun listo() {
        resolviendo = false
        siguiente()
    }

    private fun direcciones(info: NsdServiceInfo): List<InetAddress> =
        if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(hostViejo(info))

    @Suppress("DEPRECATION")
    private fun hostViejo(info: NsdServiceInfo): InetAddress? = info.host

    private companion object {
        const val SERVICIO = "_mezcladora._tcp"
    }
}
