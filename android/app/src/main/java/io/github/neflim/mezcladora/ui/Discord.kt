package io.github.neflim.mezcladora.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.nucleo.EstadoDiscord
import io.github.neflim.mezcladora.nucleo.PersonaDiscord

private const val EXPLICACION = "La raya es el volumen normal (100). Cambia solo lo que escuchás vos."

private fun titulo(e: EstadoDiscord): String {
    val canal = e.canal ?: return "Canal de voz"
    return if (canal.startsWith("canal", ignoreCase = true)) canal else "Canal $canal"
}

private fun cuantos(e: EstadoDiscord): String = when (e.personas.size) {
    0 -> "Estás solo en el canal"
    1 -> "1 persona con vos en Discord"
    else -> "${e.personas.size} personas con vos en Discord"
}

/** El canal de voz: una columna por persona, de 0 a 200, con una raya en el volumen normal. */
@Composable
fun PantallaDiscord(vm: MezcladoraViewModel, acostado: Boolean) {
    val e = vm.discord
    if (e == null || !e.conectado) {
        Column(Modifier.fillMaxSize()) {
            SinCanal(vm, e, Modifier.weight(1f))
            if (!acostado) BotonMicrofono(vm, Modifier.padding(16.dp, 10.dp, 16.dp, 12.dp))
        }
        return
    }
    if (acostado) {
        Row(Modifier.fillMaxSize().padding(vertical = 10.dp)) {
            Personas(vm, e, Modifier.weight(1f), acostado = true)
            Column(
                Modifier.width(210.dp).fillMaxHeight().padding(start = 10.dp, end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Encabezado(titulo(e), tamano = 20, renglones = 1)
                Silenciarme(vm, e, Modifier.fillMaxWidth())
                Ensordecerme(vm, e, Modifier.fillMaxWidth())
                MicrofonoEnorme(vm, Modifier.weight(1f))
            }
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // En un celu chico o con letra grande, lo primero son las columnas: se achica el resto.
        val apretado = maxHeight / LocalDensity.current.fontScale < 640.dp
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.padding(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Encabezado(titulo(e), tamano = 24, renglones = 1)
                Text(cuantos(e), color = paleta.suave, fontSize = 16.sp, lineHeight = 20.sp)
            }
            Personas(vm, e, Modifier.weight(1f), acostado = false)
            if (!apretado && e.personas.isNotEmpty()) Nota(EXPLICACION, Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp))
            Column(
                Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Silenciarme(vm, e, Modifier.weight(1f))
                    Ensordecerme(vm, e, Modifier.weight(1f))
                }
                BotonMicrofono(vm, bajito = apretado)
            }
        }
    }
}

@Composable
private fun Silenciarme(vm: MezcladoraViewModel, e: EstadoDiscord, modifier: Modifier) = BotonPanel(
    if (e.miSilencio) "Silenciado" else "Silenciarme",
    if (e.miSilencio) Iconos.MicrofonoApagado else Iconos.Microfono,
    { vm.silenciarmeDiscord(!e.miSilencio) },
    modifier.testTag("discord-mi-silencio"),
    silencio = e.miSilencio,
)

@Composable
private fun Ensordecerme(vm: MezcladoraViewModel, e: EstadoDiscord, modifier: Modifier) = BotonPanel(
    if (e.ensordecido) "Ensordecido" else "Ensordecerme",
    if (e.ensordecido) Iconos.AuricularesApagados else Iconos.Auriculares,
    { vm.ensordecermeDiscord(!e.ensordecido) },
    modifier.testTag("discord-ensordecido"),
    silencio = e.ensordecido,
)

@Composable
private fun Personas(vm: MezcladoraViewModel, e: EstadoDiscord, modifier: Modifier, acostado: Boolean) {
    if (e.personas.isEmpty()) {
        Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Parrafo("Cuando entre alguien al canal, aparece acá con su volumen.", color = paleta.suave, centrado = true)
        }
        return
    }
    BoxWithConstraints(modifier) {
        val ancho = anchoDeColumna(
            maxWidth,
            e.personas.size,
            LocalDensity.current.fontScale,
            quiere = if (acostado) 5 else 4,
            hueco = 10.dp,
        )
        LazyRow(
            Modifier.fillMaxSize().testTag("personas"),
            contentPadding = PaddingValues(horizontal = MARGEN),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(e.personas, key = { it.id }) { persona ->
                val habla = persona.id in vm.hablando && !persona.silencio
                Canal(
                    id = "discord-${persona.id}",
                    nombre = persona.nombre,
                    valor = vm.arrastrando[vm.claveDiscord(persona.id)] ?: (persona.volumen / 100f),
                    silencio = persona.silencio,
                    nivel = { 0f },
                    ancho = ancho,
                    alMover = { vm.moverDiscord(persona.id, it) },
                    alSoltar = { vm.soltarDiscord(persona.id) },
                    alSilenciar = { vm.silenciarDiscord(persona.id, it) },
                    maximo = 2f,
                    renglones = 1,
                    arriba = { Avatar(vm, persona, habla, if (acostado) 40.dp else 50.dp) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

/** La foto de perfil (o la inicial), con un aro mientras habla. */
@Composable
private fun Avatar(vm: MezcladoraViewModel, persona: PersonaDiscord, habla: Boolean, lado: Dp) {
    Box(
        Modifier
            .size(lado + 10.dp)
            .border(4.dp, if (habla) paleta.marca else Color.Transparent, CircleShape)
            .semantics { contentDescription = if (habla) "${persona.nombre} está hablando" else "Foto de ${persona.nombre}" },
        contentAlignment = Alignment.Center,
    ) {
        val imagen = vm.avatares[persona.id]
        if (imagen != null) {
            Image(imagen, null, Modifier.size(lado).clip(CircleShape), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.size(lado).clip(CircleShape).background(paleta.cabecera), contentAlignment = Alignment.Center) {
                Text(persona.nombre.take(1).uppercase(), fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Cuando no hay a quién mostrar: qué pasa y qué hacer. */
@Composable
private fun SinCanal(vm: MezcladoraViewModel, e: EstadoDiscord?, modifier: Modifier) {
    val situacion = e?.situacion
    Hoja(modifier) {
        item(key = "titulo") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Encabezado(
                    when (situacion) {
                        null -> "Esperando a la PC…"
                        "sin_configurar" -> "El volumen de cada amigo"
                        "sin_canal" -> "Entrá a un canal de voz"
                        "autorizando" -> "Mirá Discord en la PC"
                        "cerrado" -> "Discord está cerrado"
                        else -> "No me pude conectar con Discord"
                    },
                )
                val texto = when (situacion) {
                    null -> null
                    "sin_configurar" ->
                        "Subí al que habla bajito y bajá al que grita, sin salir del juego. Hay que prepararlo una sola vez en la PC."
                    "sin_canal" -> "Cuando estés en un canal de Discord, acá aparece cada persona con su propio volumen."
                    "autorizando" -> e.mensaje.ifBlank { "Aceptá el cartel que aparece en Discord." }
                    "cerrado" -> e.mensaje.ifBlank { "Abrí Discord en la PC. El del navegador no sirve: tiene que ser el programa." }
                    else -> e.mensaje.ifBlank { "Fijate que Discord esté abierto en la PC." }
                }
                if (texto != null) Parrafo(texto, color = paleta.suave)
            }
        }
        if (situacion == null || situacion == "autorizando") {
            item(key = "esperando") { CircularProgressIndicator(Modifier.size(32.dp), color = paleta.marca, strokeWidth = 4.dp) }
        }
        if (situacion == "sin_configurar") {
            item(key = "pasos") {
                Panel(espacio = 14.dp) {
                    Titulo("En la PC")
                    Paso(1, "Tocá el ícono de la Mezcladora, al lado del reloj.")
                    Paso(2, "Elegí «Conectar con Discord…».")
                    Paso(3, "Seguí los pasos de esa ventana. Es gratis.")
                }
            }
        }
        if (e != null && situacion == "sin_canal") {
            item(key = "mi-voz") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Silenciarme(vm, e, Modifier.weight(1f))
                    Ensordecerme(vm, e, Modifier.weight(1f))
                }
            }
        }
        if (situacion == "error") {
            item(key = "reintentar") { BotonPrincipal("Probar de nuevo", vm::reintentarDiscord, etiqueta = "reintentar-discord") }
        }
    }
}
