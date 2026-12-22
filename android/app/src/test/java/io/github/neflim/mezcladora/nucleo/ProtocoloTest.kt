package io.github.neflim.mezcladora.nucleo

import io.github.neflim.mezcladora.red.elegirDirecciones
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocoloTest {
    // Copiados de lo que manda el programa de la PC.

    @Test
    fun leeElEstado() {
        val linea = """{"tipo":"estado","pc":"ESCRITORIO","general":{"volumen":0.5,"silencio":false},""" +
            """"apps":[{"id":"discord.exe","nombre":"Discord","volumen":1.0,"silencio":true}]}"""
        val m = leerMensaje(linea) as DeLaPc.EstadoNuevo
        assertEquals("ESCRITORIO", m.estado.pc)
        assertEquals(Control(0.5f, false), m.estado.general)
        assertEquals(listOf(App("discord.exe", "Discord", 1.0f, true)), m.estado.apps)
    }

    @Test
    fun estadoSinParlantes() {
        val m = leerMensaje("""{"tipo":"estado","pc":"PC","general":null,"apps":[]}""") as DeLaPc.EstadoNuevo
        assertNull(m.estado.general)
        assertTrue(m.estado.apps.isEmpty())
    }

    @Test
    fun leeLosNiveles() {
        val m = leerMensaje("""{"tipo":"niveles","general":0.25,"apps":{"chrome.exe":0.125,"sistema":0.0}}""")
        assertEquals(DeLaPc.Niveles(0.25f, mapOf("chrome.exe" to 0.125f, "sistema" to 0f)), m)
    }

    @Test
    fun leeElEmparejamiento() {
        assertEquals(DeLaPc.PedirCodigo("PC"), leerMensaje("""{"tipo":"pedir_codigo","pc":"PC"}"""))
        assertEquals(DeLaPc.CodigoIncorrecto(2), leerMensaje("""{"tipo":"codigo_incorrecto","quedan":2}"""))
        assertEquals(DeLaPc.Emparejado("abc"), leerMensaje("""{"tipo":"emparejado","token":"abc"}"""))
        assertEquals(DeLaPc.Rechazado("No"), leerMensaje("""{"tipo":"rechazado","motivo":"No"}"""))
        assertEquals(DeLaPc.Icono("a.exe", "iVBO"), leerMensaje("""{"tipo":"icono","id":"a.exe","png":"iVBO"}"""))
    }

    @Test
    fun ignoraLoQueNoEntiende() {
        assertNull(leerMensaje("""{"tipo":"algo_nuevo"}"""))
        assertNull(leerMensaje("no es json"))
        assertNull(leerMensaje("""{"tipo":"estado"}"""))
    }

    @Test
    fun armaLosMensajes() {
        val hola = JSONObject(Mensajes.hola("equipo-1", "Pixel", null))
        assertEquals("hola", hola.getString("tipo"))
        assertTrue(hola.isNull("token"))
        assertEquals("tok", JSONObject(Mensajes.hola("e", "n", "tok")).getString("token"))

        val volumen = JSONObject(Mensajes.volumen("discord.exe", 1.5f))
        assertEquals("volumen", volumen.getString("tipo"))
        assertEquals(1.0, volumen.getDouble("valor"), 0.0001)

        val silencio = JSONObject(Mensajes.silencio(ID_GENERAL, true))
        assertEquals("general", silencio.getString("id"))
        assertTrue(silencio.getBoolean("valor"))

        assertEquals("0427", JSONObject(Mensajes.codigo("0427")).getString("codigo"))
    }

    @Test
    fun leeDiscord() {
        val linea = """{"tipo":"discord","situacion":"conectado","mensaje":"","canal":"General","personas":[""" +
            """{"id":"2","nombre":"Anita","avatar":"https://cdn/a.png","volumen":150,"silencio":false},""" +
            """{"id":"3","nombre":"beto","avatar":null,"volumen":100,"silencio":true}]}"""
        val e = (leerMensaje(linea) as DeLaPc.Discord).estado
        assertTrue(e.conectado)
        assertEquals("General", e.canal)
        assertEquals(PersonaDiscord("2", "Anita", "https://cdn/a.png", 150, false), e.personas[0])
        assertNull(e.personas[1].avatar)

        val sinCanal = leerMensaje("""{"tipo":"discord","situacion":"sin_canal","mensaje":"Entrá","canal":null,"personas":[]}""")
        assertEquals(EstadoDiscord("sin_canal", "Entrá", null, emptyList()), (sinCanal as DeLaPc.Discord).estado)

        assertEquals(DeLaPc.Hablando(setOf("2")), leerMensaje("""{"tipo":"hablando","ids":["2"]}"""))
        assertEquals(DeLaPc.Hablando(emptySet()), leerMensaje("""{"tipo":"hablando","ids":[]}"""))
    }

    @Test
    fun armaLosMensajesDeDiscord() {
        val v = JSONObject(Mensajes.discordVolumen("2", 250))
        assertEquals("discord_volumen", v.getString("tipo"))
        assertEquals(200, v.getInt("valor"))
        assertTrue(JSONObject(Mensajes.discordSilencio("2", true)).getBoolean("valor"))
        val yo = JSONObject(Mensajes.discordYo(silencio = true, ensordecido = false))
        assertEquals("discord_yo", yo.getString("tipo"))
        assertTrue(yo.getBoolean("silencio"))
        assertEquals(false, yo.getBoolean("ensordecido"))
        assertEquals("discord_reintentar", JSONObject(Mensajes.discordReintentar()).getString("tipo"))
    }

    @Test
    fun leeDirecciones() {
        assertEquals("192.168.0.10" to PUERTO, leerDireccion(" 192.168.0.10 "))
        assertEquals("192.168.0.10" to 5000, leerDireccion("192.168.0.10:5000"))
        assertNull(leerDireccion(""))
        assertNull(leerDireccion("192.168.0.10:abc"))
        assertNull(leerDireccion("192.168 .0.10"))
        assertNull(leerDireccion(":5000"))
    }

    @Test
    fun nivelesVisibles() {
        assertEquals(0.5f, nivelVisible(0.25f), 0.0001f)
        assertEquals(1f, nivelVisible(3f), 0.0001f)
        assertEquals(0f, nivelVisible(-1f), 0.0001f)
    }

    @Test
    fun leeMicrofonoYSalidas() {
        val linea = """{"tipo":"estado","pc":"vm","general":{"volumen":0.6,"silencio":false},""" +
            """"microfono":{"volumen":0.8,"silencio":false},"salidas":[""" +
            """{"id":"parlantes","nombre":"Parlantes (Realtek)","activa":true},""" +
            """{"id":"auriculares","nombre":"Auriculares (USB)","activa":false}],"entradas":[""" +
            """{"id":"mic-usb","nombre":"Micrófono USB","activa":true},""" +
            """{"id":"mic-hd","nombre":"Auriculares (Mic)","activa":false}],""" +
            """"apps":[{"id":"discord.exe","nombre":"Discord","volumen":1.0,"silencio":false}]}"""
        val e = (leerMensaje(linea) as DeLaPc.EstadoNuevo).estado
        assertEquals(Control(0.8f, false), e.microfono)
        assertEquals(SalidaAudio("auriculares", "Auriculares (USB)", false), e.salidas[1])
        assertTrue(e.salidas[0].activa)
        assertEquals(SalidaAudio("mic-usb", "Micrófono USB", true), e.entradas[0])
        assertEquals(SalidaAudio("mic-hd", "Auriculares (Mic)", false), e.entradas[1])

        val niveles = leerMensaje("""{"tipo":"niveles","general":0.453,"microfono":0.8,"apps":{}}""")
        assertEquals(0.8f, (niveles as DeLaPc.Niveles).microfono, 0.0001f)
    }

    @Test
    fun leeLosMedios() {
        val linea = """{"tipo":"medios","info":{"titulo":"Canción","artista":"La Banda","app":"Spotify",""" +
            """"reproduciendo":true,"tapa":"iVBO","posicion":64,"duracion":215,"fuentes":[""" +
            """{"id":"spotify.exe","app":"Spotify","titulo":"Canción","activa":true},""" +
            """{"id":"chrome.exe","app":"Chrome","titulo":"Video","activa":false}]}}"""
        assertEquals(
            DeLaPc.Medios(
                InfoMedios(
                    "Canción",
                    "La Banda",
                    "Spotify",
                    true,
                    "iVBO",
                    64,
                    215,
                    listOf(
                        FuenteMedios("spotify.exe", "Spotify", "Canción", true),
                        FuenteMedios("chrome.exe", "Chrome", "Video", false),
                    ),
                ),
            ),
            leerMensaje(linea),
        )
        assertEquals("1:04", formatearTiempo(64))
        assertEquals("1:01:05", formatearTiempo(3665))
        assertEquals(DeLaPc.Medios(null), leerMensaje("""{"tipo":"medios","info":null}"""))
        val sinTapa = leerMensaje(
            """{"tipo":"medios","info":{"titulo":"a","artista":"","app":"Chrome","reproduciendo":false,"tapa":null}}""",
        ) as DeLaPc.Medios
        assertNull(sinTapa.info!!.tapa)
        assertNull(sinTapa.info!!.duracion)
        assertTrue(sinTapa.info!!.fuentes.isEmpty())
    }

    @Test
    fun leeElRendimiento() {
        val linea = """{"tipo":"rendimiento","cpu":57.0,"cpu_nombre":"AMD Ryzen 5 5600X","ram_usada":9800,"ram_total":16000,"gpu":""" +
            """{"nombre":"NVIDIA GeForce RTX 5060","uso":94,"temperatura":65,"vram_usada":5200,""" +
            """"vram_total":8192,"potencia":120,"ventilador":45},"fps":{"app":"Juego","valor":133.0},""" +
            """"fps_estado":"midiendo","procesos":[{"nombre":"Juego","cpu":32.5,"ram":3400},{"nombre":"Chrome","cpu":4.0,"ram":2100}]}"""
        val r = (leerMensaje(linea) as DeLaPc.RendimientoNuevo).rendimiento
        assertEquals(57, r.cpu)
        assertEquals("AMD Ryzen 5 5600X", r.cpuNombre)
        assertEquals(16000L, r.ramTotal)
        assertEquals(Gpu("NVIDIA GeForce RTX 5060", 94, 65, 5200, 8192, 120, 45), r.gpu)
        assertEquals(Fps("Juego", 133), r.fps)
        assertEquals("midiendo", r.fpsEstado)
        assertEquals(listOf(Proceso("Juego", 32.5f, 3400), Proceso("Chrome", 4.0f, 2100)), r.procesos)

        val sinGpu = """{"tipo":"rendimiento","cpu":3.4,"ram_usada":1,"ram_total":2,"gpu":null,"fps":null,""" +
            """"fps_estado":"sin_permiso"}"""
        val s = (leerMensaje(sinGpu) as DeLaPc.RendimientoNuevo).rendimiento
        assertNull(s.cpuNombre)
        assertNull(s.gpu)
        assertNull(s.fps)
        assertEquals("sin_permiso", s.fpsEstado)

        val gpuSinVentilador = """{"tipo":"rendimiento","cpu":1,"ram_usada":1,"ram_total":2,"gpu":{"nombre":"x",""" +
            """"uso":1,"temperatura":40,"vram_usada":1,"vram_total":2,"potencia":null,"ventilador":null},""" +
            """"fps":null,"fps_estado":"midiendo"}"""
        val g = (leerMensaje(gpuSinVentilador) as DeLaPc.RendimientoNuevo).rendimiento.gpu!!
        assertNull(g.potencia)
        assertNull(g.ventilador)

        val gpuSinOpcionales = """{"tipo":"rendimiento","cpu":1,"ram_usada":1,"ram_total":2,"gpu":{"nombre":"AMD Radeon RX 7800 XT",""" +
            """"uso":42,"temperatura":null,"vram_usada":2048,"vram_total":16384},"fps":null,"fps_estado":"midiendo"}"""
        val g2 = (leerMensaje(gpuSinOpcionales) as DeLaPc.RendimientoNuevo).rendimiento.gpu!!
        assertEquals(42, g2.uso)
        assertNull(g2.temperatura)
        assertNull(g2.potencia)
        assertNull(g2.ventilador)
    }

    @Test
    fun armaSalidaYMedios() {
        val salida = JSONObject(Mensajes.salida("auriculares"))
        assertEquals("salida", salida.getString("tipo"))
        assertEquals("auriculares", salida.getString("id"))
        val entrada = JSONObject(Mensajes.entrada("mic-usb"))
        assertEquals("entrada", entrada.getString("tipo"))
        assertEquals("mic-usb", entrada.getString("id"))
        val medios = JSONObject(Mensajes.medios("play_pausa"))
        assertEquals("medios", medios.getString("tipo"))
        assertEquals("play_pausa", medios.getString("accion"))
        val fuente = JSONObject(Mensajes.mediosFuente("chrome.exe"))
        assertEquals("medios_fuente", fuente.getString("tipo"))
        assertEquals("chrome.exe", fuente.getString("id"))
    }

    @Test
    fun guardaTokensYPcsMultiples() {
        val tokens = mapOf("ESCRITORIO" to "tok1", "NOTEBOOK" to "tok2")
        assertEquals(tokens, TokensPc.leer(TokensPc.escribir(tokens)))
        assertTrue(TokensPc.leer("roto").isEmpty())

        val pcs = listOf(PcGuardada("ESCRITORIO", "192.168.0.10", 47800), PcGuardada("NOTEBOOK", "192.168.0.20", 47800))
        assertEquals(pcs, PcsGuardadas.leer(PcsGuardadas.escribir(pcs)))
        assertTrue(PcsGuardadas.leer("roto").isEmpty())
    }

    private val estadoDePrueba = Estado(
        pc = "PC",
        general = Control(0.6f, false),
        apps = listOf(App("discord.exe", "Discord", 1f, false), App("spotify.exe", "Spotify", 0.4f, true)),
        microfono = Control(0.8f, false),
        salidas = listOf(SalidaAudio("parlantes", "Parlantes", true), SalidaAudio("auriculares", "Auriculares", false)),
    )

    @Test
    fun escenasSeGuardanYSeLeen() {
        val escena = Escenas.capturar("Modo juego", estadoDePrueba)
        assertEquals("parlantes", escena.salida)
        assertEquals(Ajuste(0.4f, true), escena.ajustes["spotify.exe"])
        assertEquals(Ajuste(0.8f, false), escena.ajustes[ID_MICROFONO])
        val otra = Escena("Llamada", mapOf(ID_GENERAL to Ajuste(0.3f, false)))
        assertEquals(listOf(escena, otra), Escenas.leer(Escenas.escribir(listOf(escena, otra))))
        assertTrue(Escenas.leer(null).isEmpty())
        assertTrue(Escenas.leer("roto").isEmpty())
    }

    @Test
    fun aplicarUnaEscenaSoloTocaLoQueExiste() {
        val escena = Escena(
            "Modo juego",
            mapOf("discord.exe" to Ajuste(1f, false), "juego.exe" to Ajuste(0.5f, false)),
            salida = "auriculares",
        )
        val (salida, volumenes) = Escenas.mensajes(escena, estadoDePrueba)
        assertEquals("auriculares", JSONObject(salida!!).getString("id"))
        // juego.exe no está abierto: solo Discord (volumen y silencio).
        assertEquals(2, volumenes.size)
        assertTrue(volumenes.all { JSONObject(it).getString("id") == "discord.exe" })

        // Si ya sale por ahí, no se cambia.
        val yaElegida = escena.copy(salida = "parlantes")
        assertNull(Escenas.mensajes(yaElegida, estadoDePrueba).first)
    }

    @Test
    fun ordenaFavoritasYSeparaOcultas() {
        val apps = listOf(App("a", "A", 1f, false), App("b", "B", 1f, false), App("c", "C", 1f, false))
        val (visibles, ocultas) = ordenarApps(apps, favoritas = setOf("c"), ocultas = setOf("b"))
        assertEquals(listOf("c", "a"), visibles.map { it.id })
        assertEquals(listOf("b"), ocultas.map { it.id })
    }

    @Test
    fun losBotonesDelWidget() {
        val (mas, texto) = Atajos.resolver(Atajos.MAS, estadoDePrueba)
        assertEquals(0.7, JSONObject(mas.single()).getDouble("valor"), 0.001)
        assertEquals("Volumen 70%", texto)

        val silenciada = estadoDePrueba.copy(general = Control(0.98f, true))
        val (subir, textoSubir) = Atajos.resolver(Atajos.MAS, silenciada)
        assertEquals(2, subir.size) // volumen y quitar el silencio
        assertEquals("Volumen 100%", textoSubir)

        val (menos, _) = Atajos.resolver(Atajos.MENOS, estadoDePrueba.copy(general = Control(0.03f, false)))
        assertEquals(0.0, JSONObject(menos.single()).getDouble("valor"), 0.001)

        val (silencio, textoSilencio) = Atajos.resolver(Atajos.SILENCIO, estadoDePrueba)
        assertTrue(JSONObject(silencio.single()).getBoolean("valor"))
        assertEquals("PC en silencio", textoSilencio)

        val (mic, textoMic) = Atajos.resolver(Atajos.MICROFONO, estadoDePrueba)
        assertEquals(ID_MICROFONO, JSONObject(mic.single()).getString("id"))
        assertEquals("Micrófono apagado", textoMic)

        val (nada, textoNada) = Atajos.resolver(Atajos.MICROFONO, estadoDePrueba.copy(microfono = null))
        assertTrue(nada.isEmpty())
        assertEquals("La PC no tiene micrófono", textoNada)

        val (play, textoPlay) = Atajos.resolver(Atajos.MEDIOS, estadoDePrueba)
        assertEquals("medios", JSONObject(play.single()).getString("tipo"))
        assertEquals("Play / Pausa", textoPlay)
        assertEquals(true, Atajos.estadoTrasAccion(Atajos.SILENCIO, estadoDePrueba))
    }

    @Test
    fun eligeLaIpv4DeLaMismaRedEnDescubrimiento() {
        assertEquals(
            listOf("192.168.0.15", "172.24.16.1"),
            elegirDirecciones(
                txtIp = "192.168.0.15",
                direcciones = listOf("fe80::1%wlan0", "172.24.16.1", "169.254.1.2", "127.0.0.1", "192.168.0.15"),
                locales = listOf("192.168.0.42"),
            ),
        )
        assertEquals(
            listOf("192.168.1.20", "172.28.160.1"),
            elegirDirecciones(
                txtIp = null,
                direcciones = listOf("172.28.160.1", "192.168.1.20"),
                locales = listOf("192.168.1.99"),
            ),
        )
        assertEquals(
            listOf("192.168.0.15"),
            elegirDirecciones(
                txtIp = "192.168.0.15",
                direcciones = listOf("fe80::abcd"),
                locales = listOf("192.168.0.42"),
            ),
        )
    }

    @Test
    fun detectaVersionMasNuevaEnActualizador() {
        assertTrue(esVersionMasNueva("0.5.3", "0.5.2"))
        assertTrue(esVersionMasNueva("v0.5.10-build.30", "0.5.3"))
        assertTrue(!esVersionMasNueva("0.5.3", "0.5.3"))
        assertTrue(!esVersionMasNueva("0.5.2", "0.5.3"))

        val json = """{"android":{"archivo":"descargas/mezcladora.apk","version":"0.6.0","tamano":1300000}}"""
        val disp = leerActualizacionAndroid(json, "0.5.3-build.22")
        assertEquals(ActualizacionDisponible("0.6.0", "$URL_PAGINA/descargas/mezcladora.apk"), disp)
        assertNull(leerActualizacionAndroid(json, "0.6.0"))
        assertNull(leerActualizacionAndroid("roto", "0.5.3"))
    }

    @Test
    fun detectaElJuegoYLoRecuerda() {
        val apps = listOf(
            App("chrome.exe", "Google Chrome", 1f, false),
            App("rocketleague.exe", "Rocket League", 1f, false),
        )
        assertEquals("rocketleague.exe", detectarJuego(Fps("Rocket League", 144), apps, null))
        // Un navegador con un video en pantalla completa también tiene FPS, pero no es un juego.
        assertNull(detectarJuego(Fps("Google Chrome", 60), apps, null))
        assertEquals("rocketleague.exe", detectarJuego(Fps("Google Chrome", 60), apps, "rocketleague.exe"))
        assertEquals("rocketleague.exe", detectarJuego(null, apps, "rocketleague.exe"))
        // Al cerrarlo se olvida.
        assertNull(detectarJuego(null, apps.take(1), "rocketleague.exe"))
    }

    @Test
    fun ordenaLasColumnas() {
        val apps = listOf("chrome", "discord", "juego", "spotify").map { App(it, it, 1f, false) }
        val orden = ordenarColumnas(apps, "juego", setOf("spotify"), setOf("discord")).map { it.id }
        assertEquals(listOf("juego", "spotify", "chrome"), orden)
        assertEquals(listOf("spotify", "chrome"), ordenarColumnas(apps, "juego", setOf("spotify"), setOf("discord", "juego")).map { it.id })
    }

    @Test
    fun respetaLaAparienciaDeAntes() {
        assertEquals(Apariencia.Clara, leerApariencia(null, true))
        assertEquals(Apariencia.Oscura, leerApariencia(null, false))
        assertEquals(Apariencia.Celular, leerApariencia(null, null))
        assertEquals(Apariencia.Celular, leerApariencia("Celular", true))
        assertEquals(Apariencia.Clara, leerApariencia("cualquiera", true))
    }

    @Test
    fun acortaNombresLargos() {
        assertEquals("Chrome", nombreCorto("Google Chrome"))
        assertEquals("Edge", nombreCorto("Microsoft Edge"))
        assertEquals("Google ", nombreCorto("Google "))
        assertEquals("Rocket League", nombreCorto("Rocket League"))
    }
}
