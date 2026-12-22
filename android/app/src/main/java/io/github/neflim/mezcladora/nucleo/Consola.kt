package io.github.neflim.mezcladora.nucleo

// Lo que decide cómo se muestra la consola: qué columna va primero, cuál es el juego y con qué colores.

enum class Apariencia(val etiqueta: String) {
    Celular("Como el celular"),
    Clara("Clara"),
    Oscura("Oscura"),
}

/**
 * La apariencia guardada. Hasta la 0.5 solo se guardaba `tema_claro`, y recién al tocar el sol o la
 * luna: si está, alguien lo eligió y se respeta.
 */
fun leerApariencia(guardada: String?, temaClaro: Boolean?): Apariencia =
    Apariencia.entries.firstOrNull { it.name == guardada }
        ?: when (temaClaro) {
            true -> Apariencia.Clara
            false -> Apariencia.Oscura
            null -> Apariencia.Celular
        }

/** Programas que dibujan en pantalla y a veces tienen FPS, pero no son un juego. */
private val NO_SON_JUEGOS = setOf(
    "discord.exe", "chrome.exe", "msedge.exe", "firefox.exe", "opera.exe", "brave.exe", "vivaldi.exe",
    "spotify.exe", "steam.exe", "steamwebhelper.exe", "epicgameslauncher.exe", "obs64.exe", "obs32.exe",
    "explorer.exe", "vlc.exe", "whatsapp.exe", "telegram.exe", "wmplayer.exe", "teams.exe", "zoom.exe",
)

/**
 * El id de la app que es el juego, si se sabe. La PC manda con los FPS el nombre de lo que está
 * adelante, que es el mismo que usa en la lista de apps. Al pasar un momento a otra ventana ese dato
 * se va: se sigue con el juego [anterior] mientras esté en la lista, para que las columnas no salten.
 */
fun detectarJuego(fps: Fps?, apps: List<App>, anterior: String?): String? =
    fps?.let { f -> apps.firstOrNull { it.nombre.equals(f.app, ignoreCase = true) && it.id.lowercase() !in NO_SON_JUEGOS }?.id }
        ?: anterior?.takeIf { id -> apps.any { it.id == id } }

/** El orden de las columnas después de «Toda la PC»: el juego, las favoritas y el resto. */
fun ordenarColumnas(apps: List<App>, juego: String?, favoritas: Set<String>, ocultas: Set<String>): List<App> =
    ordenarApps(apps, favoritas, ocultas).first.sortedBy { if (it.id == juego) 0 else 1 }

/** «Google Chrome» → «Chrome»: en una columna angosta la marca sobra. */
fun nombreCorto(nombre: String): String =
    listOf("Google ", "Microsoft ", "Mozilla ").firstOrNull { nombre.startsWith(it) && nombre.length > it.length }
        ?.let { nombre.removePrefix(it) }
        ?: nombre
