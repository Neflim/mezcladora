package io.github.neflim.mezcladora.nucleo

import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

const val URL_PAGINA = "https://mezcladora.pages.dev"
private const val URL_VERSIONES = "$URL_PAGINA/versiones.json"
private const val PREFIJO_RELEASE = "https://github.com/Neflim/mezcladora/releases/download/"

/** Una versión más nueva disponible para descargar. */
data class ActualizacionDisponible(val version: String, val url: String)

/** `0.5.3-build.22` → `0.5.3`. */
fun versionCorta(version: String): String =
    version.trim().trimStart('v', 'V').substringBefore('-').substringBefore('+').trim()

/** Compara versiones tipo `0.5.3` o `v0.5.3-build.22`. */
fun esVersionMasNueva(remota: String, local: String): Boolean {
    val r = parsearPartes(remota) ?: return false
    val l = parsearPartes(local) ?: return false
    val largo = maxOf(r.size, l.size)
    for (i in 0 until largo) {
        val vr = r.getOrElse(i) { 0 }
        val vl = l.getOrElse(i) { 0 }
        if (vr != vl) return vr > vl
    }
    return false
}

private fun parsearPartes(version: String): List<Int>? {
    val limpia = versionCorta(version)
    if (limpia.isEmpty()) return null
    val partes = limpia.split('.').map { it.toIntOrNull() ?: return null }
    return partes.takeIf { it.isNotEmpty() }
}

/** Lee `versiones.json` y devuelve `ActualizacionDisponible` solo si hay una versión más nueva. */
fun leerActualizacionAndroid(json: String, versionActual: String): ActualizacionDisponible? {
    val raiz = try {
        JSONObject(json)
    } catch (_: JSONException) {
        return null
    }
    val android = raiz.optJSONObject("android") ?: return null
    val version = versionCorta(android.optString("version"))
    if (version.isEmpty() || !esVersionMasNueva(version, versionActual)) return null

    val archivo = android.optString("archivo").trim()
    val urlDirecta = android.optString("url_directa").trim()
    val url = when {
        archivo.startsWith("descargas/") && archivo.endsWith(".apk") -> "$URL_PAGINA/$archivo"
        urlDirecta.startsWith(PREFIJO_RELEASE) && urlDirecta.endsWith(".apk") -> urlDirecta
        else -> URL_PAGINA
    }
    return ActualizacionDisponible(version, url)
}

/** Consulta `versiones.json` por HTTPS (llamar siempre fuera del hilo principal). */
fun consultarActualizacion(versionActual: String): Result<ActualizacionDisponible?> = runCatching {
    val conexion = (URL(URL_VERSIONES).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 8000
        requestMethod = "GET"
    }
    try {
        if (conexion.responseCode !in 200..299) {
            error("HTTP ${conexion.responseCode}")
        }
        val texto = conexion.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        leerActualizacionAndroid(texto, versionActual)
    } finally {
        conexion.disconnect()
    }
}
