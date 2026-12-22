package io.github.neflim.mezcladora

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import io.github.neflim.mezcladora.nucleo.Apariencia
import io.github.neflim.mezcladora.red.Pc
import java.io.File
import java.lang.reflect.Modifier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Usa la app como una persona, conectada a una PC de mentira que habla el protocolo de verdad.
 * De paso deja una captura de cada pantalla en `app/build/capturas/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PantallasTest.VERTICAL)
class PantallasTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val preferencias get() = app.getSharedPreferences("mezcladora", Context.MODE_PRIVATE)
    private var escenario: ActivityScenario<MainActivity>? = null
    private lateinit var vm: MezcladoraViewModel
    private val pcs = mutableListOf<PcDeMentira>()

    /** AndroidX recuerda la primera Application: sin esto, cada prueba usaría los datos de la anterior. */
    @Before
    fun empezarDeCero() {
        val fabrica = ViewModelProvider.AndroidViewModelFactory::class.java
        val recordadas = fabrica.declaredFields.filter { Modifier.isStatic(it.modifiers) && it.type == fabrica }
        assertTrue("cambió AndroidX: revisar empezarDeCero()", recordadas.isNotEmpty())
        for (campo in recordadas) {
            campo.isAccessible = true
            campo.set(null, null)
        }
    }

    @After
    fun cerrar() {
        escenario?.close()
        pcs.forEach { it.close() }
    }

    // ---- Ayudas ----

    private fun abrir() {
        escenario?.close()
        escenario = ActivityScenario.launch(MainActivity::class.java)
        escenario!!.onActivity { vm = ViewModelProvider(it)[MezcladoraViewModel::class.java] }
        compose.waitForIdle()
    }

    private fun pc(vieja: Boolean = false, preparar: PcDeMentira.() -> Unit = {}) =
        PcDeMentira(vieja = vieja).also { pcs += it }.apply(preparar)

    /** Lo de la red llega desde otros hilos: se espera hasta que pase. */
    private fun esperar(que: String, segundos: Int = 15, condicion: () -> Boolean) {
        val limite = System.currentTimeMillis() + segundos * 1000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
            if (condicion()) return
            if (System.currentTimeMillis() > limite) throw AssertionError("No pasó: $que")
            Thread.sleep(15)
        }
    }

    private fun esta(etiqueta: String) = compose.onAllNodesWithTag(etiqueta).fetchSemanticsNodes().isNotEmpty()

    private fun seVe(texto: String) = compose.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun captura(nombre: String) {
        compose.waitForIdle()
        escenario!!.onActivity { actividad ->
            val vista = actividad.window.decorView
            val imagen = Bitmap.createBitmap(vista.width, vista.height, Bitmap.Config.ARGB_8888)
            vista.draw(Canvas(imagen))
            val carpeta = File("build/capturas").apply { mkdirs() }
            File(carpeta, "$nombre.png").outputStream().use { imagen.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun nodo(etiqueta: String): SemanticsNodeInteraction {
        if (!esta(etiqueta)) compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag(etiqueta))
        val nodo = compose.onNodeWithTag(etiqueta)
        // Lo que está fijo en la pantalla no tiene adónde desplazarse.
        runCatching { nodo.performScrollTo() }.exceptionOrNull()?.let { if (it !is AssertionError) throw it }
        return nodo
    }

    private fun tocar(vararg etiquetas: String) {
        for (e in etiquetas) {
            nodo(e).performClick()
            compose.waitForIdle()
        }
    }

    private fun numero(id: String): Int {
        val rango = compose.onNodeWithTag("volumen-$id").fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        return Math.round(rango.current * 100)
    }

    /** Las columnas que se ven, de izquierda a derecha. */
    private fun columnas(): List<String> = vm.estado!!.apps.map { it.id }.plus("general")
        .filter { esta("app-$it") }
        .sortedBy { compose.onNodeWithTag("app-$it").fetchSemanticsNode().positionInRoot.x }

    /**
     * Lo que deja guardado la 0.5.4 en el celu de alguien que ya la usa: emparejado con dos PCs, con
     * favoritas, ocultas, escenas y el tema elegido.
     */
    private fun datosViejos(pc: PcDeMentira, temaClaro: Boolean? = null) {
        val e = preferencias.edit()
            .putString("equipo", "7d1f0c1e-equipo-viejo")
            .putString("pc_host", "127.0.0.1")
            .putString("pc_nombre", pc.nombre)
            .putInt("pc_puerto", pc.puerto)
            .putString("token", pc.token)
            .putString("tokens_pc", """{"${pc.nombre}":"${pc.token}","127.0.0.1":"${pc.token}","PC-HERMANO":"token-hermano","192.168.0.22":"token-hermano"}""")
            .putString(
                "pcs_guardadas",
                """[{"nombre":"${pc.nombre}","host":"127.0.0.1","puerto":${pc.puerto}},{"nombre":"PC-HERMANO","host":"192.168.0.22","puerto":47800}]""",
            )
            .putStringSet("favoritas", setOf("discord.exe"))
            .putStringSet("ocultas", setOf("steam.exe"))
            .putString("escenas", ESCENAS_VIEJAS)
            .putBoolean("pantalla_encendida", true)
        if (temaClaro != null) e.putBoolean("tema_claro", temaClaro)
        e.commit()
    }

    private fun conectado(pc: PcDeMentira = pc(), temaClaro: Boolean? = false): PcDeMentira {
        datosViejos(pc, temaClaro)
        abrir()
        esperar("entrar a la consola") { vm.pantalla == Pantalla.Sonido && vm.discord != null && vm.rendimiento != null }
        return pc
    }

    // ---- La primera vez ----

    @Test
    fun laPrimeraVezPasoAPaso() {
        val pc = pc()
        abrir()
        assertEquals(Pantalla.Bajar, vm.pantalla)
        captura("01-bajar")
        tocar("programa-listo")
        captura("02-buscando")
        compose.runOnUiThread { vm.encontradas.add(Pc(pc.nombre, "127.0.0.1", pc.puerto)) }
        compose.onNodeWithText("¿Es esta tu PC?").fetchSemanticsNode()
        captura("03-es-esta")
        tocar("es-esta")
        esperar("que pida el número") { esta("tecla-4") }
        captura("04-codigo-vacio")

        tocar("tecla-4", "tecla-8")
        captura("05-codigo")
        tocar("tecla-borrar")
        assertEquals("4", vm.codigo)
        tocar("tecla-1", "tecla-1", "tecla-1")
        esperar("que avise que no es") { vm.errorCodigo != null }
        assertEquals("", vm.codigo)
        captura("06-codigo-mal")

        tocar("No veo ningún número")
        captura("07-sin-numero")
        pc.codigo = "9031"
        tocar("otro-numero")
        esperar("que pida el número de nuevo") { esta("tecla-9") }
        tocar("tecla-9", "tecla-0", "tecla-3", "tecla-1")
        esperar("entrar a la consola") { vm.pantalla == Pantalla.Sonido }
        assertEquals("token-viejo", preferencias.getString("token", null))

        // La segunda vez va directo.
        abrir()
        esperar("entrar sin número") { vm.pantalla == Pantalla.Sonido }
        assertEquals("token-viejo", pc.recibido.last { it.getString("tipo") == "hola" }.getString("token"))
    }

    @Test
    fun siLaPcNoAparece() {
        val pc = pc()
        abrir()
        tocar("programa-listo", "No aparece mi PC")
        captura("08-no-aparece")
        nodo("ip").performTextReplacement("cualquier cosa")
        tocar("conectar")
        assertTrue(esta("aviso"))
        nodo("ip").performTextReplacement("127.0.0.1:${pc.puerto}")
        tocar("conectar")
        esperar("que pida el número") { esta("tecla-1") }
    }

    @Test
    fun variasPcsParaElegir() {
        abrir()
        tocar("programa-listo")
        compose.runOnUiThread {
            vm.encontradas.add(Pc("PC de Josué", "192.168.0.10", 47800))
            vm.encontradas.add(Pc("DESKTOP-9F3KQ2A", "192.168.0.22", 47800))
        }
        compose.onNodeWithText("¿Cuál es tu PC?").fetchSemanticsNode()
        captura("09-varias-pcs")
    }

    // ---- Datos de antes ----

    @Test
    fun losDatosDeAntesSiguenIgual() {
        val pc = pc()
        datosViejos(pc, temaClaro = true)
        val antes = preferencias.all.toMap()
        abrir()
        esperar("entrar sin número") { vm.pantalla == Pantalla.Sonido && vm.rendimiento != null }

        val hola = pc.recibido.first()
        assertEquals("7d1f0c1e-equipo-viejo", hola.getString("equipo"))
        assertEquals(pc.token, hola.getString("token"))
        assertEquals(listOf("PC de Josué", "PC-HERMANO"), vm.pcsGuardadas.map { it.nombre })
        assertEquals(setOf("discord.exe"), vm.favoritas)
        assertEquals(setOf("steam.exe"), vm.ocultas)
        assertEquals(listOf("Modo juego", "Llamada"), vm.escenas.map { it.nombre })
        assertEquals("quien había elegido claro lo sigue viendo claro", Apariencia.Clara, vm.apariencia)
        assertTrue(vm.pantallaEncendida)

        // Usarla no cambia nada de lo guardado.
        tocar("ir-Modos")
        captura("30-modos-claro")
        tocar("ir-Más", "ir-Sonido")
        val despues = preferencias.all
        for (clave in antes.keys) {
            if (clave == "tokens_pc" || clave == "pcs_guardadas") {
                assertEquals(clave, ordenar(antes[clave] as String), ordenar(despues[clave] as String))
            } else {
                assertEquals(clave, antes[clave], despues[clave])
            }
        }
    }

    private fun ordenar(texto: String) = texto.toList().sorted()

    @Test
    fun ponerUnModoDeAntes() {
        val pc = conectado()
        tocar("ir-Modos", "escena-0")
        esperar("que llegue a la PC") { Math.round(pc.volumen("discord.exe") * 100) == 40L && pc.silencio("microfono") }
        captura("31-modo-puesto")
        assertEquals(1.0, pc.volumen("rocketleague.exe"), 0.001)
        assertTrue("también cambia la salida", pc.recibido.any { it.getString("tipo") == "salida" && it.getString("id") == "parlantes" })
    }

    @Test
    fun siNuncaEligioColoresUsaLosDelCelular() {
        val pc = pc()
        datosViejos(pc, temaClaro = null)
        abrir()
        assertEquals(Apariencia.Celular, vm.apariencia)
        esperar("entrar") { vm.pantalla == Pantalla.Sonido }
        tocar("ir-Más", "apariencia-Clara")
        assertEquals("Clara", preferencias.getString("apariencia", null))
        assertTrue("también como antes, por si vuelve a una versión vieja", preferencias.getBoolean("tema_claro", false))
    }

    // ---- La consola ----

    @Test
    fun ordenDeLasColumnas() {
        val pc = conectado()
        captura("10-sonido-oscuro")
        val ids = columnas()
        assertEquals(listOf("general", "rocketleague.exe", "discord.exe"), ids.take(3))
        assertFalse("Steam está oculta", "steam.exe" in ids)
        // Entran 4 y asoma la quinta.
        val ancho = compose.onNodeWithTag("consola").fetchSemanticsNode().size.width
        fun x(i: Int) = compose.onNodeWithTag("app-${ids[i]}").fetchSemanticsNode().let { it.positionInRoot.x to it.size.width }
        assertTrue("entran 4", x(3).first + x(3).second < ancho)
        assertTrue("asoma la quinta", x(4).first < ancho - 10 && x(4).first + x(4).second > ancho)

        // Al pasar a otra ventana el juego no pierde su lugar.
        pc.fps = null
        pc.mandarATodos(pc.rendimiento())
        esperar("que llegue") { vm.rendimiento?.fps == null }
        assertEquals("rocketleague.exe", columnas()[1])
    }

    @Test
    fun arrastrarUnaColumnaCambiaSoloSuVolumen() {
        val pc = conectado()
        val alto = compose.onNodeWithTag("volumen-rocketleague.exe").fetchSemanticsNode().size.height
        // Desde bien arriba, lejos de la manija: no salta a donde está el dedo.
        compose.onNodeWithTag("volumen-rocketleague.exe").performTouchInput {
            down(Offset(centerX, height * 0.1f))
            repeat(20) { moveBy(Offset(0f, height * 0.02f)) }
            // Aunque el dedo se vaya de costado, la lista no se corre.
            repeat(5) { moveBy(Offset(-60f, 0f)) }
        }
        captura("11-arrastrando")
        val mitad = numero("rocketleague.exe")
        compose.onNodeWithTag("volumen-rocketleague.exe").performTouchInput { up() }
        assertTrue("bajó cerca de 40 puntos, no a donde tocó: $mitad", mitad in 30..36)
        assertTrue(alto > 0)
        esperar("que llegue a la PC") { Math.round(pc.volumen("rocketleague.exe") * 100).toInt() == mitad }
        assertEquals(listOf("general", "rocketleague.exe"), columnas().take(2))
        assertEquals(0.8, pc.volumen("general"), 0.001)
        assertEquals(0.9, pc.volumen("discord.exe"), 0.001)
    }

    @Test
    fun correrLaListaNoTocaNingunVolumen() {
        val pc = conectado()
        // De costado y algo torcido, como sale con el pulgar.
        compose.onNodeWithTag("volumen-discord.exe").performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(-25f, 8f)) }
            up()
        }
        compose.waitForIdle()
        assertFalse("la lista se corrió", "general" in columnas() && compose.onNodeWithTag("app-general").fetchSemanticsNode().positionInRoot.x >= 0)
        captura("12-lista-corrida")
        Thread.sleep(150)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("no se mandó ningún volumen", pc.recibido.any { it.getString("tipo") == "volumen" })
    }

    @Test
    fun tocarUnaColumnaNoCambiaNada() {
        val pc = conectado()
        compose.onNodeWithTag("volumen-general").performTouchInput {
            down(Offset(centerX, height * 0.9f))
            up()
        }
        compose.waitForIdle()
        assertEquals(80, numero("general"))
        assertFalse(pc.recibido.any { it.getString("tipo") == "volumen" })
    }

    @Test
    fun silenciarYSubirAlgoEnSilencio() {
        val pc = conectado()
        tocar("silencio-discord.exe")
        esperar("Discord en silencio") { pc.silencio("discord.exe") && vm.estado!!.apps.first { it.id == "discord.exe" }.silencio }
        tocar("silencio-microfono")
        esperar("micrófono en silencio") { vm.estado!!.microfono!!.silencio }
        captura("13-en-silencio")
        // Bajar algo en silencio lo deja en silencio; subirlo lo vuelve a prender.
        val spotify = compose.onNodeWithTag("volumen-discord.exe")
        spotify.performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, 15f)) }; up() }
        esperar("que baje") { pc.volumen("discord.exe") < 0.85 }
        assertTrue(pc.silencio("discord.exe"))
        spotify.performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, -15f)) }; up() }
        esperar("que se prenda") { !pc.silencio("discord.exe") }
    }

    @Test
    fun casosRarosDeLaConsola() {
        val pc = conectado(pc { app("rocketleague.exe", "Rocket League", 0.03) })
        captura("14-volumen-muy-bajo")
        pc.sacarApps()
        pc.mandarEstado()
        esperar("sin apps") { vm.estado!!.apps.isEmpty() }
        captura("15-sin-apps")
    }

    @Test
    fun conUnaPcVieja() {
        val pc = pc(vieja = true) { fps = null; conMusica = false }
        datosViejos(pc)
        abrir()
        esperar("entrar") { vm.pantalla == Pantalla.Sonido }
        assertEquals(80, numero("general"))
        assertTrue(seVe("Sin micrófono"))
        captura("16-pc-vieja")
        tocar("ir-Más", "mas-dispositivos")
        assertTrue(seVe("no encuentra ningún micrófono"))
    }

    // ---- Lo demás ----

    @Test
    fun musica() {
        val pc = conectado()
        fun mando(tipo: String, clave: String, valor: String) =
            esperar("$tipo $valor") { pc.recibido.any { it.getString("tipo") == tipo && it.optString(clave) == valor } }
        tocar("medios-play")
        mando("medios", "accion", "play_pausa")
        tocar("medios-siguiente")
        mando("medios", "accion", "siguiente")
        tocar("medios-abrir")
        captura("40-musica")
        tocar("medios-anterior")
        mando("medios", "accion", "anterior")
        tocar("medios-fuente-1")
        mando("medios_fuente", "id", "chrome.exe")
        tocar("volver")
        assertEquals(Pantalla.Sonido, vm.pantalla)
    }

    @Test
    fun discordCadaPersona() {
        val pc = conectado()
        tocar("ir-Discord")
        captura("20-discord")
        assertEquals(130, numero("discord-2"))
        compose.onNodeWithTag("volumen-discord-3").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, height * 0.03f)) }
            up()
        }
        esperar("el volumen de Beto") { pc.recibido.any { it.getString("tipo") == "discord_volumen" && it.getString("id") == "3" } }
        assertTrue(pc.recibido.last { it.getString("tipo") == "discord_volumen" }.getInt("valor") in 40..60)
        tocar("silencio-discord-4", "discord-mi-silencio", "discord-ensordecido")
        esperar("los tres avisos") {
            pc.recibido.any { it.getString("tipo") == "discord_silencio" && it.getString("id") == "4" } &&
                pc.recibido.count { it.getString("tipo") == "discord_yo" } == 2
        }
        pc.mandarATodos(pc.discord("conectado", "General", "Anita" to 130, "Beto" to 100, "Nico" to 60, "Sofi" to -100, "Martín" to 100, miSilencio = true))
        esperar("silenciado") { vm.discord!!.miSilencio }
        captura("21-discord-silenciado")
        for (situacion in listOf("sin_configurar", "sin_canal", "cerrado", "error")) {
            pc.mandarATodos(pc.discord(situacion, null))
            esperar(situacion) { vm.discord!!.situacion == situacion }
            captura("22-discord-$situacion")
        }
    }

    @Test
    fun guardarYBorrarUnModo() {
        conectado()
        tocar("ir-Modos")
        captura("32-modos")
        tocar("nueva-escena")
        nodo("nombre-escena").performTextReplacement("Transmitir")
        captura("33-guardar-modo")
        tocar("guardar-escena")
        assertEquals(listOf("Modo juego", "Llamada", "Transmitir"), vm.escenas.map { it.nombre })
        assertEquals(0.7f, vm.escenas.last().ajustes["rocketleague.exe"]!!.volumen, 0.001f)
        tocar("borrar-escena-2")
        assertEquals("el primer toque solo pregunta", 3, vm.escenas.size)
        captura("34-borrar-modo")
        tocar("borrar-escena-2")
        assertEquals(listOf("Modo juego", "Llamada"), vm.escenas.map { it.nombre })
    }

    @Test
    fun masYSusPantallas() {
        val pc = conectado()
        tocar("ir-Más")
        captura("50-mas")
        nodo("buscar-actualizacion")
        captura("51-mas-abajo")
        tocar("mas-pantalla-encendida")
        assertFalse(preferencias.getBoolean("pantalla_encendida", true))
        tocar("mas-rendimiento")
        captura("52-rendimiento")
        tocar("procesos-ram")
        captura("53-rendimiento-abajo")
        tocar("volver", "mas-ordenar")
        captura("54-ordenar")
        tocar("ocultar-discord.exe", "ocultar-steam.exe", "favorita-chrome.exe")
        tocar("volver", "ir-Sonido")
        assertEquals(listOf("general", "rocketleague.exe", "chrome.exe"), columnas().take(3))
        assertFalse("discord.exe" in columnas())
        tocar("ir-Más", "mas-dispositivos")
        captura("55-dispositivos")
        tocar("salida-0")
        esperar("cambiar la salida") { pc.recibido.any { it.getString("tipo") == "salida" } }
        tocar("volver", "mas-cambiar-pc")
        compose.onNodeWithTag("guardada-PC-HERMANO").fetchSemanticsNode()
        captura("56-cambiar-pc")
    }

    // ---- Cómo se ve ----

    /** Recorre las pantallas principales y deja las capturas con ese nombre. */
    private fun recorrer(nombre: String) {
        captura("$nombre-sonido")
        for (lugar in listOf("Discord", "Modos", "Más")) {
            tocar("ir-$lugar")
            captura("$nombre-${lugar.lowercase().replace('á', 'a')}")
        }
    }

    @Test
    fun enClaro() {
        conectado(temaClaro = true)
        recorrer("60-claro")
        tocar("mas-rendimiento")
        captura("60-claro-rendimiento")
        tocar("volver", "ir-Sonido", "silencio-microfono", "medios-abrir")
        captura("60-claro-musica")
        tocar("volver")
        esperar("silencio") { vm.estado!!.microfono!!.silencio }
        captura("60-claro-en-silencio")
    }

    @Test
    fun conLetraGrande() {
        RuntimeEnvironment.setFontScale(1.5f)
        val pc = conectado()
        recorrer("61-letra-grande")
        tocar("mas-rendimiento", "procesos-ram")
        captura("61-letra-grande-rendimiento")
        tocar("volver", "mas-ordenar")
        captura("61-letra-grande-ordenar")
        assertTrue(pc.recibido.isNotEmpty())
    }

    @Test
    fun conectarConLetraGrande() {
        RuntimeEnvironment.setFontScale(1.5f)
        conectarSacandoCapturas("62-letra-grande")
    }

    @Test
    @Config(qualifiers = HORIZONTAL)
    fun acostado() {
        val pc = conectado()
        captura("70-horizontal-sonido")
        assertTrue("entran 5", columnas().size >= 5)
        recorrer("70-horizontal")
        tocar("mas-rendimiento")
        captura("70-horizontal-rendimiento")
        tocar("volver", "mas-musica")
        captura("70-horizontal-musica")
        tocar("ir-Sonido", "silencio-microfono")
        esperar("silencio") { pc.silencio("microfono") && vm.estado!!.microfono!!.silencio }
        captura("70-horizontal-en-silencio")
    }

    @Test
    @Config(qualifiers = HORIZONTAL)
    fun acostadoEnClaro() {
        conectado(temaClaro = true)
        recorrer("71-horizontal-claro")
    }

    @Test
    @Config(qualifiers = HORIZONTAL)
    fun acostadoConLetraGrande() {
        RuntimeEnvironment.setFontScale(1.5f)
        conectado()
        recorrer("72-horizontal-letra-grande")
    }

    @Test
    @Config(qualifiers = HORIZONTAL)
    fun conectarAcostado() = conectarSacandoCapturas("73-horizontal")

    @Test
    @Config(qualifiers = "es-rAR-w360dp-h640dp-320dpi")
    fun enUnCeluChico() {
        conectado()
        recorrer("80-chico")
    }

    @Test
    @Config(qualifiers = "es-rAR-w360dp-h640dp-320dpi")
    fun conectarEnUnCeluChico() = conectarSacandoCapturas("81-chico")

    @Test
    @Config(qualifiers = "es-rAR-w800dp-h1280dp-240dpi")
    fun enUnaTablet() {
        conectado()
        recorrer("82-tablet")
    }

    private fun conectarSacandoCapturas(nombre: String) {
        val pc = pc()
        abrir()
        captura("$nombre-bajar")
        tocar("programa-listo", "No aparece mi PC")
        captura("$nombre-no-aparece")
        tocar("volver")
        compose.runOnUiThread { vm.encontradas.add(Pc(pc.nombre, "127.0.0.1", pc.puerto)) }
        captura("$nombre-es-esta")
        tocar("es-esta")
        esperar("que pida el número") { esta("tecla-4") }
        tocar("tecla-4", "tecla-8")
        captura("$nombre-codigo")
        tocar("tecla-2", "tecla-7")
        esperar("entrar") { vm.pantalla == Pantalla.Sonido }
    }

    /** Contra el programa de la PC de verdad (el nuevo o uno viejo). Solo si se pide, con su log en MEZCLADORA_LOG. */
    @Test
    fun conElProgramaDeVerdad() {
        val log = System.getenv("MEZCLADORA_LOG")?.let(::File)
        assumeTrue(log != null)
        abrir()
        compose.runOnUiThread { vm.conectarA(Pc("PC", "127.0.0.1", 47800)) }
        esperar("que pida el número") { esta("tecla-1") }
        val codigo = Regex("Código: (\\d{4})").findAll(log!!.readText()).last().groupValues[1]
        tocar(*codigo.map { "tecla-$it" }.toTypedArray())
        esperar("entrar") { vm.pantalla == Pantalla.Sonido && vm.medios != null && vm.rendimiento != null }
        captura("90-programa-de-verdad")
        compose.onNodeWithTag("volumen-general").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, height * 0.03f)) }
            up()
        }
        val quedo = numero("general")
        assertTrue("bajó: $quedo", quedo < 60)
        esperar("que la PC lo confirme") { Math.round(vm.estado!!.general!!.volumen * 100) == quedo }
        tocar("silencio-microfono")
        esperar("el micrófono en silencio") { vm.estado!!.microfono!!.silencio }
        tocar("medios-siguiente")
        esperar("la canción siguiente") { vm.medios!!.titulo.endsWith("2") }
    }

    companion object {
        const val VERTICAL = "es-rAR-w411dp-h891dp-420dpi"
        const val HORIZONTAL = "es-rAR-w891dp-h411dp-land-420dpi"

        private const val ESCENAS_VIEJAS =
            """[{"nombre":"Modo juego","ajustes":{"general":{"volumen":0.800000011920929,"silencio":false},"microfono":{"volumen":0.8999999761581421,"silencio":true},"discord.exe":{"volumen":0.4000000059604645,"silencio":false},"rocketleague.exe":{"volumen":1,"silencio":false},"unaquenoesta.exe":{"volumen":1,"silencio":false}},"salida":"parlantes","entrada":null},{"nombre":"Llamada","ajustes":{"general":{"volumen":0.5,"silencio":false}},"salida":null}]"""
    }
}
