package io.github.neflim.mezcladora.nucleo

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
}
