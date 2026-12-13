package io.github.neflim.mezcladora.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.nucleo.Estado
import io.github.neflim.mezcladora.nucleo.ID_GENERAL
import io.github.neflim.mezcladora.nucleo.nivelVisible
import kotlin.math.roundToInt

/** La mezcladora: el volumen general y uno por cada app que usa el sonido. */
@Composable
fun PantallaMezcla(vm: MezcladoraViewModel) {
    val estado = vm.estado ?: return
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Cabecera(vm, estado) }
        item {
            val general = estado.general
            if (general == null) {
                Tarjeta { Nota("La PC no tiene por dónde sacar sonido. ¿Están desconectados los parlantes?") }
            } else {
                Fila(
                    vm,
                    id = ID_GENERAL,
                    nombre = "Volumen general",
                    volumen = general.volumen,
                    silencio = general.silencio,
                    nivel = vm.nivelGeneral,
                    icono = { Cuadrito { Icon(Iconos.Sonido, null, Modifier.size(20.dp), tint = Texto) } },
                )
            }
        }
        // Discord aparece solo si se configuró en la PC (conectar-discord.cmd).
        vm.discord?.takeIf { it.situacion != "sin_configurar" }?.let { d ->
            item { TarjetaDiscord(vm, d) }
        }
        if (estado.apps.isEmpty()) {
            item { Nota("Ninguna app está usando el sonido ahora.", Modifier.fillMaxWidth(), centrada = true) }
        }
        items(estado.apps, key = { it.id }) { app ->
            Fila(
                vm,
                id = app.id,
                nombre = app.nombre,
                volumen = app.volumen,
                silencio = app.silencio,
                nivel = vm.niveles[app.id] ?: 0f,
                icono = {
                    val imagen = vm.iconos[app.id]
                    if (imagen != null) {
                        Image(imagen, null, Modifier.size(36.dp))
                    } else {
                        Cuadrito { Text(app.nombre.take(1).uppercase(), fontWeight = FontWeight.SemiBold) }
                    }
                },
            )
        }
    }
}

@Composable
private fun Cabecera(vm: MezcladoraViewModel, estado: Estado) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                estado.pc.ifBlank { "PC" },
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (vm.reconectando) Ambar else Verde))
                Nota(if (vm.reconectando) "Reconectando…" else "Conectada")
            }
        }
        BotonIcono(Iconos.Cambiar, "Cambiar de PC", vm::buscar)
    }
}

@Composable
private fun Cuadrito(contenido: @Composable () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Apagado),
        contentAlignment = Alignment.Center,
    ) { contenido() }
}

@Composable
private fun Fila(
    vm: MezcladoraViewModel,
    id: String,
    nombre: String,
    volumen: Float,
    silencio: Boolean,
    nivel: Float,
    icono: @Composable () -> Unit,
) {
    val valor = vm.arrastrando[id] ?: volumen
    Tarjeta(Modifier.testTag("app-$id")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            icono()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    nombre,
                    color = if (silencio) Gris else Texto,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Medidor(if (silencio) 0f else nivel)
            }
            Text("${(valor * 100).roundToInt()}%", color = Gris, fontSize = 13.sp)
            BotonIcono(
                if (silencio) Iconos.Silencio else Iconos.Sonido,
                if (silencio) "Activar el sonido de $nombre" else "Silenciar $nombre",
                { vm.silenciar(id, !silencio) },
                Modifier.testTag("silencio-$id"),
                color = if (silencio) Rojo else Texto,
            )
        }
        Slider(
            value = valor,
            onValueChange = { vm.mover(id, it) },
            onValueChangeFinished = { vm.soltar(id) },
            modifier = Modifier.testTag("volumen-$id"),
            colors = SliderDefaults.colors(
                thumbColor = Blanco,
                activeTrackColor = if (silencio) Gris else Blanco,
                inactiveTrackColor = Apagado,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )
    }
}

/** Una barrita que se mueve con lo que suena ahora. */
@Composable
private fun Medidor(nivel: Float) {
    val ancho by animateFloatAsState(nivelVisible(nivel), tween(90), label = "nivel")
    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0xFF1C1C1C))) {
        Box(Modifier.fillMaxWidth(ancho).fillMaxHeight().background(Verde))
    }
}
