package io.github.neflim.mezcladora.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.nucleo.EstadoDiscord
import io.github.neflim.mezcladora.nucleo.PersonaDiscord
import kotlin.math.roundToInt

/** El color de Discord, solo para el puntito de la tarjeta. */
private val ColorDiscord = Color(0xFF5865F2)

/** Qué decir de Discord cuando todavía no hay canal (o algo no anda). */
private fun descripcion(e: EstadoDiscord): String = when {
    e.conectado -> {
        val cuantos = if (e.personas.size == 1) "1 persona" else "${e.personas.size} personas"
        val estadoPropio = when {
            e.ensordecido -> " · Ensordecido"
            e.miSilencio -> " · Silenciado"
            else -> ""
        }
        "${e.canal ?: "Canal de voz"} · $cuantos$estadoPropio"
    }
    e.mensaje.isNotBlank() -> e.mensaje
    e.situacion == "autorizando" -> "Conectando con Discord…"
    else -> "Sin conexión con Discord"
}

/** La tarjeta de Discord en la mezcladora: lleva a la pantalla con cada persona. */
@Composable
fun TarjetaDiscord(vm: MezcladoraViewModel, estado: EstadoDiscord) {
    Tarjeta(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { vm.abrirDiscord() }
            .testTag("discord"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(ColorDiscord),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Iconos.Personas, null, Modifier.size(20.dp), tint = Color.White)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Discord · cada persona", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Nota(descripcion(estado), color = if (estado.situacion == "error") Ambar else Gris)
            }
            Icon(Iconos.Siguiente, null, Modifier.size(18.dp), tint = Gris)
        }
    }
}

/** El canal de voz: cada persona con su volumen (0 a 200%) y su silencio. */
@Composable
fun PantallaDiscord(vm: MezcladoraViewModel) {
    val estado = vm.discord
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 600.dp && estado != null && estado.conectado) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp)) {
                    CabeceraDiscord(vm, estado)
                }
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LazyColumn(
                        Modifier.weight(0.9f),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "mi-voz") { TarjetaMiVoz(vm, estado) }
                        item(key = "nota") {
                            Nota("Cambia solo lo que escuchás vos, igual que el volumen de cada persona en Discord.")
                        }
                    }
                    LazyColumn(
                        Modifier.weight(1.1f),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        personasDiscord(vm, estado)
                    }
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "cabecera") { CabeceraDiscord(vm, estado) }
                if (estado != null && (estado.conectado || estado.situacion == "sin_canal")) {
                    item(key = "mi-voz") { TarjetaMiVoz(vm, estado) }
                }
                when {
                    estado == null || !estado.conectado -> item(key = "sin-canal") { SinCanal(vm, estado) }
                    else -> {
                        personasDiscord(vm, estado)
                        if (estado.personas.isNotEmpty()) {
                            item(key = "nota") {
                                Nota(
                                    "Cambia solo lo que escuchás vos, igual que el volumen de cada persona en Discord.",
                                    Modifier.fillMaxWidth(),
                                    centrada = true,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CabeceraDiscord(vm: MezcladoraViewModel, estado: EstadoDiscord?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BotonIcono(Iconos.Anterior, "Volver a la mezcladora", vm::cerrarDiscord, color = Texto)
        Column(Modifier.weight(1f)) {
            Text("Discord", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            val canal = if (estado != null && estado.conectado) estado.canal else null
            if (canal != null) Nota(canal)
        }
    }
}

private fun LazyListScope.personasDiscord(vm: MezcladoraViewModel, estado: EstadoDiscord) {
    if (estado.personas.isEmpty()) {
        item(key = "solo") {
            Tarjeta { Nota("Estás solo en el canal. Cuando entre alguien, aparece acá.") }
        }
    } else {
        items(estado.personas, key = { it.id }) { persona -> FilaPersona(vm, persona) }
    }
}

@Composable
private fun TarjetaMiVoz(vm: MezcladoraViewModel, estado: EstadoDiscord) {
    Tarjeta {
        Titulo("Tu audio en Discord")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotonVoz(
                icono = if (estado.miSilencio) Iconos.MicrofonoApagado else Iconos.Microfono,
                texto = if (estado.miSilencio) "Silenciado" else "Silenciarme",
                activo = estado.miSilencio,
                etiqueta = "discord-mi-silencio",
                modifier = Modifier.weight(1f),
            ) { vm.silenciarmeDiscord(!estado.miSilencio) }
            BotonVoz(
                icono = if (estado.ensordecido) Iconos.AuricularesApagados else Iconos.Auriculares,
                texto = if (estado.ensordecido) "Ensordecido" else "Ensordecerme",
                activo = estado.ensordecido,
                etiqueta = "discord-ensordecido",
                modifier = Modifier.weight(1f),
            ) { vm.ensordecermeDiscord(!estado.ensordecido) }
        }
    }
}

@Composable
private fun BotonVoz(
    icono: androidx.compose.ui.graphics.vector.ImageVector,
    texto: String,
    activo: Boolean,
    etiqueta: String,
    modifier: Modifier = Modifier,
    alTocar: () -> Unit,
) {
    val forma = RoundedCornerShape(12.dp)
    val fondo = if (activo) Color(0xFF2B1417) else Color(0xFF191919)
    val borde = if (activo) Rojo else Color(0xFF2C2C2C)
    val tinta = if (activo) Rojo else Texto
    Row(
        modifier
            .clip(forma)
            .background(fondo)
            .border(1.dp, borde, forma)
            .clickable(onClick = alTocar)
            .testTag(etiqueta)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icono, null, Modifier.size(18.dp), tint = tinta)
        Text(texto, color = tinta, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun SinCanal(vm: MezcladoraViewModel, estado: EstadoDiscord?) {
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (estado?.situacion == "autorizando") {
                CircularProgressIndicator(Modifier.size(18.dp), color = Gris, strokeWidth = 2.dp)
            }
            Nota(
                estado?.let { descripcion(it) } ?: "Esperando a la PC…",
                Modifier.weight(1f),
                color = if (estado?.situacion == "error") Ambar else Gris,
            )
        }
        if (estado?.situacion == "error") Boton("Reintentar", vm::reintentarDiscord)
    }
}

@Composable
private fun FilaPersona(vm: MezcladoraViewModel, persona: PersonaDiscord) {
    val valor = vm.arrastrando[vm.claveDiscord(persona.id)] ?: (persona.volumen / 100f)
    val habla = persona.id in vm.hablando && !persona.silencio
    Tarjeta(Modifier.testTag("persona-${persona.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Avatar(vm, persona, habla)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    persona.nombre,
                    color = if (persona.silencio) Gris else Texto,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Nota(if (habla) "Hablando" else " ", color = Verde)
            }
            Text("${(valor * 100).roundToInt()}%", color = Gris, fontSize = 13.sp)
            BotonIcono(
                if (persona.silencio) Iconos.Silencio else Iconos.Sonido,
                if (persona.silencio) "Activar el sonido de ${persona.nombre}" else "Silenciar ${persona.nombre}",
                { vm.silenciarDiscord(persona.id, !persona.silencio) },
                Modifier.testTag("silencio-discord-${persona.id}"),
                color = if (persona.silencio) Rojo else Texto,
            )
        }
        Slider(
            value = valor,
            onValueChange = { vm.moverDiscord(persona.id, it) },
            onValueChangeFinished = { vm.soltarDiscord(persona.id) },
            valueRange = 0f..2f,
            modifier = Modifier.testTag("volumen-discord-${persona.id}"),
            colors = SliderDefaults.colors(
                thumbColor = Blanco,
                activeTrackColor = if (persona.silencio) Gris else Blanco,
                inactiveTrackColor = Apagado,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )
    }
}

/** La foto de perfil (o la inicial), con un anillo verde mientras habla. */
@Composable
private fun Avatar(vm: MezcladoraViewModel, persona: PersonaDiscord, habla: Boolean) {
    val anillo = if (habla) Verde else Color.Transparent
    Box(
        Modifier.size(40.dp).border(2.dp, anillo, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val imagen = vm.avatares[persona.id]
        if (imagen != null) {
            Image(imagen, null, Modifier.size(34.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        } else {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Apagado),
                contentAlignment = Alignment.Center,
            ) {
                Text(persona.nombre.take(1).uppercase(), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
