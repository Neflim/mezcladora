package io.github.neflim.mezcladora.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.Pantalla
import io.github.neflim.mezcladora.nucleo.App
import io.github.neflim.mezcladora.nucleo.Apariencia
import io.github.neflim.mezcladora.nucleo.Control
import io.github.neflim.mezcladora.nucleo.ID_MICROFONO
import io.github.neflim.mezcladora.nucleo.ID_GENERAL
import io.github.neflim.mezcladora.nucleo.SalidaAudio
import kotlin.math.roundToInt

/** Todo lo que no hace falta tener a mano mientras se juega. */
@Composable
fun PantallaMas(vm: MezcladoraViewModel) {
    val estado = vm.estado
    Hoja(espacio = 10.dp) {
        item(key = "titulo") { Encabezado("Más", Modifier.padding(bottom = 4.dp)) }
        if (vm.actualizacion != null) item(key = "actualizacion") { PanelActualizacion(vm) }
        item(key = "rendimiento") {
            FilaMas(
                Iconos.Actividad,
                "Rendimiento",
                vm.rendimiento?.let(::resumenRendimiento) ?: "FPS, placa de video, procesador y memoria",
                "rendimiento",
            ) { vm.ir(Pantalla.Rendimiento) }
        }
        vm.medios?.let { info ->
            item(key = "musica") {
                FilaMas(Iconos.Musica, "Música", info.titulo.ifBlank { info.app }, "musica") { vm.ir(Pantalla.Musica) }
            }
        }
        item(key = "ordenar") {
            FilaMas(Iconos.Consola, "Ordenar la lista", "Cuáles van primero y cuáles no querés ver", "ordenar") {
                vm.ir(Pantalla.Ordenar)
            }
        }
        item(key = "dispositivos") {
            val salida = estado?.salidas?.firstOrNull { it.activa }?.nombre
            FilaMas(Iconos.Auriculares, "Micrófonos y parlantes", salida ?: "Por dónde sale y entra el sonido", "dispositivos") {
                vm.ir(Pantalla.Dispositivos)
            }
        }
        item(key = "pantalla") {
            FilaLlave(
                Iconos.PantallaEncendida,
                "Pantalla siempre prendida",
                "El celu no se apaga mientras usás la Mezcladora",
                vm.pantallaEncendida,
                "pantalla-encendida",
                vm::alternarPantallaEncendida,
            )
        }
        item(key = "apariencia") { PanelApariencia(vm) }
        item(key = "cambiar") {
            FilaMas(Iconos.Monitor, "Cambiar de PC", "Ahora usás ${estado?.pc?.ifBlank { null } ?: "esta PC"}", "cambiar-pc", vm::buscar)
        }
        item(key = "version") { FilaVersion(vm) }
    }
}

@Composable
private fun Renglon(icono: ImageVector, titulo: String, detalle: String, modifier: Modifier, final: @Composable () -> Unit) {
    Row(
        modifier
            .heightIn(min = 72.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icono, null, Modifier.size(26.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titulo, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
            Nota(detalle, renglones = 3)
        }
        final()
    }
}

@Composable
private fun FilaMas(icono: ImageVector, titulo: String, detalle: String, etiqueta: String, alTocar: () -> Unit) {
    Renglon(
        icono,
        titulo,
        detalle,
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(paleta.panel)
            .clickable(role = Role.Button, onClick = alTocar)
            .testTag("mas-$etiqueta"),
    ) { Icon(Iconos.Siguiente, null, Modifier.size(22.dp), tint = paleta.suave) }
}

@Composable
private fun FilaLlave(icono: ImageVector, titulo: String, detalle: String, prendida: Boolean, etiqueta: String, alTocar: () -> Unit) {
    Renglon(
        icono,
        titulo,
        detalle,
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(paleta.panel)
            .toggleable(prendida, role = Role.Switch) { alTocar() }
            .testTag("mas-$etiqueta"),
    ) {
        // Dice «Sí» o «No» en vez de dejar que se adivine por el color.
        Box(
            Modifier
                .clip(CircleShape)
                .background(if (prendida) paleta.acento else paleta.borde.copy(alpha = 0.35f))
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Text(
                if (prendida) "Sí" else "No",
                color = if (prendida) paleta.sobreAcento else paleta.texto,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun PanelApariencia(vm: MezcladoraViewModel) {
    Panel(espacio = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Iconos.Apariencia, null, Modifier.size(26.dp))
            Text("Apariencia", fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (a in Apariencia.entries) {
                BotonOpcion(a.etiqueta, vm.apariencia == a, { vm.elegirApariencia(a) }, Modifier.testTag("apariencia-${a.name}"))
            }
        }
    }
}

@Composable
private fun FilaVersion(vm: MezcladoraViewModel) {
    val detalle = when {
        vm.buscandoActualizacion -> "Buscando…"
        vm.avisoActualizacion != null -> vm.avisoActualizacion!!
        else -> "Tenés la versión ${vm.versionActual}. Tocá para ver si hay una más nueva."
    }
    Renglon(
        Iconos.Descargar,
        "Actualizaciones",
        detalle,
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(paleta.panel)
            .clickable(enabled = !vm.buscandoActualizacion, role = Role.Button, onClick = vm::buscarActualizaciones)
            .testTag("buscar-actualizacion"),
    ) {
        if (vm.buscandoActualizacion) CircularProgressIndicator(Modifier.size(22.dp), color = paleta.marca, strokeWidth = 3.dp)
    }
}

// ---- Ordenar la lista ----

@Composable
fun PantallaOrdenar(vm: MezcladoraViewModel) {
    val apps = vm.estado?.apps.orEmpty()
    Hoja(espacio = 10.dp) {
        item(key = "volver") { Volver(vm::volver) }
        item(key = "titulo") {
            Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Encabezado("Ordenar la lista")
                Parrafo(
                    "Primero va «Toda la PC», después el juego que tengas abierto y después tus favoritas.",
                    color = paleta.suave,
                )
            }
        }
        if (apps.isEmpty()) {
            item(key = "nada") { Parrafo("Ninguna app está usando el sonido ahora.") }
        }
        // Acá no cambian de lugar al tocarlas: si no, la fila se escaparía del dedo.
        items(apps, key = { it.id }) { app -> FilaOrden(vm, app) }
    }
}

@Composable
private fun FilaOrden(vm: MezcladoraViewModel, app: App) {
    val favorita = app.id in vm.favoritas
    val oculta = app.id in vm.ocultas
    Panel(Modifier.testTag("orden-${app.id}"), espacio = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val imagen = vm.iconos[app.id]
            if (imagen != null) {
                Image(imagen, null, Modifier.size(36.dp))
            } else {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(paleta.cabecera), contentAlignment = Alignment.Center) {
                    Text(app.nombre.take(1).uppercase(), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(
                app.nombre,
                Modifier.weight(1f),
                fontSize = 18.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Marca("Favorita", Iconos.Estrella, favorita, "favorita-${app.id}", "${app.nombre}: favorita", Modifier.weight(1f)) {
                vm.alternarFavorita(app.id)
            }
            Marca(if (oculta) "Oculta" else "Ocultar", Iconos.OjoTachado, oculta, "ocultar-${app.id}", "${app.nombre}: ocultar", Modifier.weight(1f)) {
                vm.alternarOculta(app.id)
            }
        }
    }
}

@Composable
private fun Marca(
    texto: String,
    icono: ImageVector,
    puesta: Boolean,
    etiqueta: String,
    descripcion: String,
    modifier: Modifier,
    alTocar: () -> Unit,
) {
    val tinta = if (puesta) paleta.sobreAcento else paleta.texto
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (puesta) paleta.acento else paleta.borde.copy(alpha = 0.28f))
            .toggleable(puesta, role = Role.Checkbox) { alTocar() }
            .testTag(etiqueta)
            .semantics { contentDescription = descripcion }
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icono, null, Modifier.size(20.dp), tint = tinta)
        TextoQueEntra(texto, 16.sp, color = tinta, peso = FontWeight.Medium)
    }
}

// ---- Micrófonos y parlantes ----

@Composable
fun PantallaDispositivos(vm: MezcladoraViewModel) {
    val estado = vm.estado
    Hoja(espacio = 12.dp) {
        item(key = "volver") { Volver(vm::volver) }
        item(key = "titulo") { Encabezado("Micrófonos y parlantes") }
        item(key = "salidas-titulo") { Titulo("El sonido sale por", Modifier.padding(top = 6.dp)) }
        dispositivos(estado?.salidas.orEmpty(), "salida", "La PC no tiene por dónde sacar sonido.", vm::elegirSalida)
        estado?.general?.let { c ->
            item(key = "volumen-general") { VolumenLargo(vm, "Volumen de toda la PC", ID_GENERAL, c) }
        }
        item(key = "entradas-titulo") { Titulo("Te escuchan por", Modifier.padding(top = 14.dp)) }
        dispositivos(estado?.entradas.orEmpty(), "entrada", "La PC no encuentra ningún micrófono.", vm::elegirEntrada)
        estado?.microfono?.let { c ->
            item(key = "volumen-microfono") { VolumenLargo(vm, "Volumen de tu micrófono", ID_MICROFONO, c) }
        }
    }
}

private fun LazyListScope.dispositivos(
    lista: List<SalidaAudio>,
    etiqueta: String,
    siNoHay: String,
    alElegir: (String) -> Unit,
) {
    if (lista.isEmpty()) item(key = "$etiqueta-nada") { Nota(siNoHay) }
    lista.forEachIndexed { i, d ->
        item(key = "$etiqueta-${d.id}") {
            BotonOpcion(d.nombre, d.activa, { if (!d.activa) alElegir(d.id) }, Modifier.testTag("$etiqueta-$i"))
        }
    }
}

@Composable
private fun VolumenLargo(vm: MezcladoraViewModel, titulo: String, id: String, control: Control) {
    val valor = vm.arrastrando[id] ?: control.volumen
    val apagado = Color.Transparent
    Panel(espacio = 4.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(titulo, Modifier.weight(1f), fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            Text("${(valor * 100).roundToInt()}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = valor,
            onValueChange = { vm.mover(id, it) },
            onValueChangeFinished = { vm.soltar(id) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("volumen-$id").semantics { contentDescription = titulo },
            colors = SliderDefaults.colors(
                thumbColor = paleta.texto,
                activeTrackColor = if (control.silencio) paleta.columnaSilencio else paleta.principal,
                inactiveTrackColor = paleta.borde.copy(alpha = 0.45f),
                activeTickColor = apagado,
                inactiveTickColor = apagado,
            ),
        )
        if (control.silencio) Nota("Está en silencio")
    }
}
