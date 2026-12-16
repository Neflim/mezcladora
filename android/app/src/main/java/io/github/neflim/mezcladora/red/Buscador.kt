package io.github.neflim.mezcladora.red

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.annotation.RequiresApi
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.Executors

/** Una PC con la Mezcladora abierta. `alternativos` guarda otras IPv4 por si la primera no responde. */
data class Pc(
    val nombre: String,
    val host: String,
    val puerto: Int,
    val alternativos: List<String> = emptyList(),
)

/**
 * Busca en el Wi-Fi las PCs que anuncian la Mezcladora (mDNS, el mismo sistema que
 * usan las impresoras). Los avisos llegan desde otro hilo.
 */
class Buscador(contexto: Context, private val alEncontrar: (Pc) -> Unit) {
    private val nsd = contexto.getSystemService(NsdManager::class.java)
    private val ejecutor = Executors.newSingleThreadExecutor { tarea ->
        Thread(tarea, "mezcladora-nsd").apply { isDaemon = true }
    }
    private var escucha: NsdManager.DiscoveryListener? = null
    private val pendientes = ArrayDeque<NsdServiceInfo>()
    private val callbacks = mutableMapOf<String, Any>()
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
        if (Build.VERSION.SDK_INT >= 34) {
            pararCallbacks()
        }
        try {
            nsd?.stopServiceDiscovery(actual)
        } catch (e: RuntimeException) {
            // Ya estaba parado.
        }
    }

    @RequiresApi(34)
    private fun pararCallbacks() {
        val servicio = nsd ?: return
        for (cb in callbacks.values) {
            CallbacksApi34.desregistrar(servicio, cb)
        }
        callbacks.clear()
    }

    @Synchronized
    private fun olvidar(fallida: NsdManager.DiscoveryListener) {
        if (escucha === fallida) escucha = null
    }

    @Synchronized
    private fun encolar(info: NsdServiceInfo) {
        if (escucha == null) return
        if (Build.VERSION.SDK_INT >= 34) {
            registrarCallback(info)
        } else {
            pendientes.add(info)
            siguiente()
        }
    }

    @RequiresApi(34)
    private fun registrarCallback(info: NsdServiceInfo) {
        val servicio = nsd ?: return
        val clave = info.serviceName
        if (clave in callbacks) return
        val registrado = CallbacksApi34.registrar(
            servicio = servicio,
            info = info,
            ejecutor = ejecutor,
            alFallar = { synchronized(this@Buscador) { callbacks.remove(clave) } },
            alActualizar = { actualizada -> procesarResuelto(actualizada) },
        )
        if (registrado != null) {
            callbacks[clave] = registrado
        }
    }

    /** En Android anterior a 14 se resuelve de a una PC por vez. */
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
                    procesarResuelto(i)
                    listo()
                }
            })
        } catch (e: RuntimeException) {
            listo()
        }
    }

    private fun procesarResuelto(info: NsdServiceInfo) {
        if (info.port <= 0) return
        val txtIp = info.attributes["ip"]?.toString(Charsets.UTF_8)?.trim()?.takeIf { it.isNotEmpty() }
        val resueltas = direcciones(info).mapNotNull { it.hostAddress }
        val elegidas = elegirDirecciones(txtIp, resueltas, ipsLocalesDelCelu())
        val principal = elegidas.firstOrNull() ?: return
        alEncontrar(Pc(info.serviceName, principal, info.port, elegidas.drop(1)))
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

/** Aísla `ServiceInfoCallback` (API 34+) para que Android 8–13 nunca cargue la clase. */
@RequiresApi(34)
private object CallbacksApi34 {
    fun registrar(
        servicio: NsdManager,
        info: NsdServiceInfo,
        ejecutor: java.util.concurrent.Executor,
        alFallar: () -> Unit,
        alActualizar: (NsdServiceInfo) -> Unit,
    ): Any? {
        val cb = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = alFallar()
            override fun onServiceUpdated(actualizada: NsdServiceInfo) = alActualizar(actualizada)
            override fun onServiceLost() {}
            override fun onServiceInfoCallbackUnregistered() {}
        }
        return try {
            servicio.registerServiceInfoCallback(info, ejecutor, cb)
            cb
        } catch (e: RuntimeException) {
            null
        }
    }

    fun desregistrar(servicio: NsdManager, cb: Any) {
        try {
            servicio.unregisterServiceInfoCallback(cb as NsdManager.ServiceInfoCallback)
        } catch (e: RuntimeException) {
            // Ya estaba dado de baja.
        }
    }
}

/**
 * Ordena las direcciones IPv4 que anunció una PC: prioriza las que están en la misma subred `/24`
 * que el celu, después la IP declarada en el TXT (`ip`), luego otras IPv4 privadas, y descarta
 * loopback, link-local (`169.254.x.x`) e IPv6 (la PC escucha por IPv4 `0.0.0.0`).
 */
internal fun elegirDirecciones(
    txtIp: String?,
    direcciones: List<String>,
    locales: List<String>,
): List<String> {
    val limpias = buildList {
        txtIp?.let(::limpiarIpv4)?.let(::add)
        for (raw in direcciones) {
            limpiarIpv4(raw)?.let(::add)
        }
    }.distinct()
    if (limpias.isEmpty()) return emptyList()

    val prefijos24 = locales.mapNotNull(::prefijo24).toSet()
    val prefijos16 = locales.mapNotNull(::prefijo16).toSet()
    val txtLimpia = txtIp?.let(::limpiarIpv4)

    return limpias.sortedBy { ip ->
        val misma24 = prefijo24(ip) in prefijos24
        val misma16 = prefijo16(ip) in prefijos16
        val esTxt = ip == txtLimpia
        val esPrivada = esIpv4Privada(ip)
        when {
            misma24 && esTxt -> 0
            misma24 -> 1
            esTxt -> 2
            misma16 && esPrivada -> 3
            esPrivada -> 4
            else -> 5
        }
    }
}

private fun limpiarIpv4(raw: String): String? {
    val texto = raw.trim().substringBefore('%')
    val partes = texto.split('.')
    if (partes.size != 4) return null
    val octetos = partes.map { it.toIntOrNull() ?: return null }
    if (octetos.any { it !in 0..255 }) return null
    // Descartamos 0.x.x.x, loopback (127.x) y link-local APIPA (169.254.x).
    if (octetos[0] == 0 || octetos[0] == 127) return null
    if (octetos[0] == 169 && octetos[1] == 254) return null
    return octetos.joinToString(".")
}

private fun esIpv4Privada(ip: String): Boolean {
    val o = ip.split('.').mapNotNull(String::toIntOrNull)
    if (o.size != 4) return false
    return o[0] == 10 ||
        (o[0] == 192 && o[1] == 168) ||
        (o[0] == 172 && o[1] in 16..31)
}

private fun prefijo24(ip: String): String? {
    val o = ip.split('.')
    return if (o.size == 4) "${o[0]}.${o[1]}.${o[2]}" else null
}

private fun prefijo16(ip: String): String? {
    val o = ip.split('.')
    return if (o.size == 4) "${o[0]}.${o[1]}" else null
}

private fun ipsLocalesDelCelu(): List<String> = try {
    NetworkInterface.getNetworkInterfaces()
        ?.toList()
        .orEmpty()
        .filter { !it.isLoopback && it.isUp }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .mapNotNull { it.hostAddress?.let(::limpiarIpv4) }
} catch (e: Exception) {
    emptyList()
}
