package io.github.neflim.mezcladora.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.nucleo.App
import io.github.neflim.mezcladora.nucleo.Estado
import io.github.neflim.mezcladora.nucleo.ID_GENERAL
import io.github.neflim.mezcladora.nucleo.ID_MICROFONO
import io.github.neflim.mezcladora.nucleo.InfoMedios
import io.github.neflim.mezcladora.nucleo.SalidaAudio
import io.github.neflim.mezcladora.nucleo.formatearTiempo
import io.github.neflim.mezcladora.nucleo.nivelVisible
import io.github.neflim.mezcladora.nucleo.ordenarApps
import kotlin.math.roundToInt

/**
 * La mezcladora: lo que suena, el volumen general y el micrófono, las escenas, Discord, el
 * rendimiento y un volumen por cada app que usa el sonido.
 */
@Composable
fun PantallaMezcla(vm: MezcladoraViewModel) {
    val estado = vm.estado ?: return
    val (visibles, ocultas) = remember(estado.apps, vm.favoritas, vm.ocultas) {
        ordenarApps(estado.apps, vm.favoritas, vm.ocultas)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 600.dp) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp)) {
                    Cabecera(vm, estado)
                }
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        panelControles(vm, estado)
                    }
                    LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        listaApps(vm, estado, visibles, ocultas)
                    }
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "cabecera") { Cabecera(vm, estado) }
                panelControles(vm, estado)
                listaApps(vm, estado, visibles, ocultas)
            }
        }
    }
}

private fun LazyListScope.panelControles(vm: MezcladoraViewModel, estado: Estado) {
    if (vm.actualizacion != null || vm.avisoActualizacion != null) {
        item(key = "actualizacion") { TarjetaActualizacion(vm) }
    }
    vm.medios?.let { info -> item(key = "medios") { TarjetaMedios(vm, info) } }
    item(key = "general") {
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
                nivel = { vm.nivelGeneral },
                icono = { Cuadrito { Icon(Iconos.Sonido, null, Modifier.size(20.dp), tint = Texto) } },
            ) {
                if (estado.salidas.size > 1) Salidas(vm, estado.salidas)
            }
        }
    }
    estado.microfono?.let { microfono ->
        item(key = "microfono") {
            Fila(
                vm,
                id = ID_MICROFONO,
                nombre = "Micrófono",
                volumen = microfono.volumen,
                silencio = microfono.silencio,
                nivel = { vm.nivelMicrofono },
                icono = { Cuadrito { Icon(Iconos.Microfono, null, Modifier.size(20.dp), tint = Texto) } },
                iconoSonido = Iconos.Microfono,
                iconoSilencio = Iconos.MicrofonoApagado,
            ) {
                if (estado.entradas.size > 1) Entradas(vm, estado.entradas)
            }
        }
    }
    item(key = "escenas") { TarjetaEscenas(vm) }
    // Discord aparece solo si se configuró en la PC desde el menú de la bandeja.
    vm.discord?.takeIf { it.situacion != "sin_configurar" }?.let { d ->
        item(key = "discord") { TarjetaDiscord(vm, d) }
    }
    vm.rendimiento?.let { r -> item(key = "rendimiento") { TarjetaRendimiento(vm, r) } }
}

private fun LazyListScope.listaApps(
    vm: MezcladoraViewModel,
    estado: Estado,
    visibles: List<App>,
    ocultas: List<App>,
) {
    if (vm.editando) {
        item(key = "ayuda-orden") {
            Nota("Tocá la estrella para dejar una app arriba de todo y el ojo para ocultarla.")
        }
    }
    if (estado.apps.isEmpty()) {
        item(key = "sin-apps") {
            Nota("Ninguna app está usando el sonido ahora.", Modifier.fillMaxWidth(), centrada = true)
        }
    }
    items(visibles, key = { "app:" + it.id }) { app ->
        if (vm.editando) {
            FilaEdicion(vm, app, oculta = false)
        } else {
            Fila(
                vm,
                id = app.id,
                nombre = app.nombre,
                volumen = app.volumen,
                silencio = app.silencio,
                nivel = { vm.niveles[app.id] ?: 0f },
                icono = { IconoApp(vm, app) },
            )
        }
    }
    if (ocultas.isNotEmpty()) {
        if (vm.editando) {
            item(key = "ocultas-titulo") { Titulo("Ocultas", Modifier.padding(top = 6.dp), color = Gris) }
            items(ocultas, key = { "oculta:" + it.id }) { app -> FilaEdicion(vm, app, oculta = true) }
        } else {
            item(key = "ocultas-boton") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Boton("Ocultas (${ocultas.size})", vm::alternarEdicion, Modifier.testTag("ocultas"), color = Gris)
                }
            }
        }
    }
    item(key = "pie-actualizacion") { PieActualizacion(vm) }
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
                val estadoTexto = if (vm.reconectando) "Reconectando…" else "Conectada"
                Nota(if (vm.pantallaEncendida) "$estadoTexto · Pantalla fija" else estadoTexto)
            }
        }
        BotonIcono(
            if (vm.temaClaro) Iconos.Luna else Iconos.Sol,
            if (vm.temaClaro) "Cambiar a modo oscuro" else "Cambiar a modo claro",
            vm::alternarTemaClaro,
            Modifier.testTag("tema"),
            color = IconoNeutro,
        )
        BotonIcono(
            Iconos.PantallaEncendida,
            if (vm.pantallaEncendida) "Permitir apagar la pantalla" else "Mantener la pantalla encendida",
            vm::alternarPantallaEncendida,
            Modifier.testTag("pantalla-encendida"),
            color = if (vm.pantallaEncendida) Ambar else IconoNeutro,
        )
        BotonIcono(
            if (vm.editando) Iconos.Listo else Iconos.Lapiz,
            if (vm.editando) "Terminar de ordenar" else "Ordenar la lista",
            vm::alternarEdicion,
            Modifier.testTag("editar"),
            color = if (vm.editando) Verde else IconoNeutro,
        )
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
private fun IconoApp(vm: MezcladoraViewModel, app: App) {
    val imagen = vm.iconos[app.id]
    if (imagen != null) {
        Image(imagen, null, Modifier.size(36.dp))
    } else {
        Cuadrito { Text(app.nombre.take(1).uppercase(), fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun Fila(
    vm: MezcladoraViewModel,
    id: String,
    nombre: String,
    volumen: Float,
    silencio: Boolean,
    nivel: () -> Float,
    icono: @Composable () -> Unit,
    iconoSonido: ImageVector = Iconos.Sonido,
    iconoSilencio: ImageVector = Iconos.Silencio,
    abajo: @Composable ColumnScope.() -> Unit = {},
) {
    val valor = vm.arrastrando[id] ?: volumen
    Tarjeta(Modifier.testTag("app-$id")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            icono()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        nombre,
                        Modifier.weight(1f, fill = false),
                        color = if (silencio) Gris else Texto,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (id in vm.favoritas) Icon(Iconos.Estrella, "Favorita", Modifier.size(12.dp), tint = Ambar)
                }
                Medidor(silencio, nivel)
            }
            Text("${(valor * 100).roundToInt()}%", color = Gris, fontSize = 13.sp)
            BotonIcono(
                if (silencio) iconoSilencio else iconoSonido,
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
        abajo()
    }
}

/** En modo ordenar: sin volumen, con la estrella y el ojo. */
@Composable
private fun FilaEdicion(vm: MezcladoraViewModel, app: App, oculta: Boolean) {
    val favorita = app.id in vm.favoritas
    Tarjeta(Modifier.testTag("orden-${app.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconoApp(vm, app)
            Text(
                app.nombre,
                Modifier.weight(1f),
                color = if (oculta) Gris else Texto,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!oculta) {
                BotonIcono(
                    Iconos.Estrella,
                    if (favorita) "Sacar ${app.nombre} de favoritas" else "Poner ${app.nombre} arriba",
                    { vm.alternarFavorita(app.id) },
                    Modifier.testTag("favorita-${app.id}"),
                    color = if (favorita) Ambar else IconoApagado,
                )
            }
            BotonIcono(
                if (oculta) Iconos.Ojo else Iconos.OjoTachado,
                if (oculta) "Mostrar ${app.nombre}" else "Ocultar ${app.nombre}",
                { vm.alternarOculta(app.id) },
                Modifier.testTag("ocultar-${app.id}"),
                color = if (oculta) Texto else IconoNeutro,
            )
        }
    }
}

/** Auriculares, parlantes…: la que está marcada es la que usa Windows. */
@Composable
private fun Salidas(vm: MezcladoraViewModel, salidas: List<SalidaAudio>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Nota("Sale por")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            salidas.forEachIndexed { i, salida ->
                Chip(
                    salida.nombre,
                    elegido = salida.activa,
                    alTocar = { if (!salida.activa) vm.elegirSalida(salida.id) },
                    modifier = Modifier.testTag("salida-$i"),
                )
            }
        }
    }
}

/** Micrófonos conectados: el que está marcado es el que usa Windows. */
@Composable
private fun Entradas(vm: MezcladoraViewModel, entradas: List<SalidaAudio>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Nota("Entra por")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            entradas.forEachIndexed { i, entrada ->
                Chip(
                    entrada.nombre,
                    elegido = entrada.activa,
                    alTocar = { if (!entrada.activa) vm.elegirEntrada(entrada.id) },
                    modifier = Modifier.testTag("entrada-$i"),
                )
            }
        }
    }
}

/** Una pastilla para elegir (salidas, escenas). */
@Composable
private fun Chip(
    texto: String,
    elegido: Boolean,
    alTocar: () -> Unit,
    modifier: Modifier = Modifier,
    final: (@Composable () -> Unit)? = null,
) {
    val forma = RoundedCornerShape(50)
    Row(
        modifier
            .clip(forma)
            .background(if (elegido) Blanco else BotonFondo)
            .border(1.dp, if (elegido) Blanco else BordeSuave, forma)
            .clickable(onClick = alTocar)
            .padding(start = 12.dp, end = if (final == null) 12.dp else 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            texto,
            color = if (elegido) Negro else Texto,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        final?.invoke()
    }
}

/** Lo que suena en la PC, con anterior, play/pausa y siguiente. */
@Composable
private fun TarjetaMedios(vm: MezcladoraViewModel, info: InfoMedios) {
    Tarjeta(Modifier.testTag("medios")) {
        if (info.fuentes.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                info.fuentes.forEachIndexed { i, fuente ->
                    Chip(
                        fuente.app,
                        elegido = fuente.activa,
                        alTocar = { if (!fuente.activa) vm.elegirFuenteMedios(fuente.id) },
                        modifier = Modifier.testTag("medios-fuente-$i"),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val tapa = vm.tapa
            if (tapa != null) {
                Image(
                    tapa,
                    "Tapa",
                    Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Apagado),
                    contentAlignment = Alignment.Center,
                ) { Icon(Iconos.Musica, null, Modifier.size(22.dp), tint = Gris) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    info.titulo.ifBlank { "Sin título" },
                    Modifier.testTag("medios-titulo"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(info.artista, info.app).filter { it.isNotBlank() }.joinToString(" · "),
                    color = Gris,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val duracion = info.duracion
        if (duracion != null && duracion > 0) {
            val posicion = (info.posicion ?: 0).coerceIn(0, duracion)
            val progreso = posicion.toFloat() / duracion.toFloat()
            val colorPista = BarraFondo
            val colorProgreso = Blanco
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .drawBehind {
                            drawRect(colorPista)
                            if (progreso > 0f) {
                                drawRect(colorProgreso, size = Size(size.width * progreso, size.height))
                            }
                        },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatearTiempo(posicion), color = Gris, fontSize = 11.sp)
                    Text(formatearTiempo(duracion), color = Gris, fontSize = 11.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            BotonIcono(
                Iconos.PistaAnterior,
                "Anterior",
                { vm.medio("anterior") },
                Modifier.testTag("medios-anterior"),
                color = Texto,
            )
            BotonIcono(
                if (info.reproduciendo) Iconos.Pausa else Iconos.Reproducir,
                if (info.reproduciendo) "Pausar" else "Reproducir",
                { vm.medio("play_pausa") },
                Modifier.testTag("medios-play"),
                color = Texto,
            )
            BotonIcono(
                Iconos.PistaSiguiente,
                "Siguiente",
                { vm.medio("siguiente") },
                Modifier.testTag("medios-siguiente"),
                color = Texto,
            )
        }
    }
}

/** Volúmenes guardados que se aplican de un toque. */
@Composable
private fun TarjetaEscenas(vm: MezcladoraViewModel) {
    Tarjeta(Modifier.testTag("escenas")) {
        val nombre = vm.nombreEscena
        if (nombre != null) {
            Titulo("Guardar cómo está todo ahora")
            Campo(
                nombre,
                { vm.nombreEscena = it.take(30) },
                ayuda = "Nombre, por ejemplo Modo juego",
                etiqueta = "nombre-escena",
                modifier = Modifier.fillMaxWidth(),
                alTerminar = vm::guardarEscena,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotonPrincipal("Guardar", vm::guardarEscena, etiqueta = "guardar-escena")
                Boton("Cancelar", vm::cancelarEscena)
            }
        } else {
            ListaEscenas(vm)
        }
    }
}

@Composable
private fun ListaEscenas(vm: MezcladoraViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Titulo("Escenas", Modifier.weight(1f))
            Text(
                "+ Guardar",
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = vm::empezarEscena)
                    .testTag("nueva-escena")
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                color = Gris,
                fontSize = 13.sp,
            )
        }
        if (vm.escenas.isEmpty()) {
            Nota("Dejá los volúmenes como te gustan (para jugar, para una llamada) y guardalos acá para volver a ponerlos de un toque.")
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                vm.escenas.forEachIndexed { i, escena ->
                    Chip(
                        if (vm.escenaAplicada == escena.nombre) "✓ ${escena.nombre}" else escena.nombre,
                        elegido = vm.escenaAplicada == escena.nombre,
                        alTocar = { if (!vm.editando) vm.aplicarEscena(escena) },
                        modifier = Modifier.testTag("escena-$i"),
                        final = if (vm.editando) {
                            {
                                Box(
                                    Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .clickable { vm.borrarEscena(escena) }
                                        .testTag("borrar-escena-$i"),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(Iconos.Cruz, "Borrar ${escena.nombre}", Modifier.size(14.dp), tint = Rojo) }
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            if (vm.editando) Nota("Tocá la cruz para borrar una escena.")
        }
    }
}

/** Una barrita que se mueve con lo que suena ahora, dibujada sin relayout por cuadro. */
@Composable
private fun Medidor(silencio: Boolean, nivel: () -> Float) {
    val ancho = animateFloatAsState(if (silencio) 0f else nivelVisible(nivel()), tween(90), label = "nivel")
    val colorFondo = BarraFondo
    val colorNivel = Verde
    Box(
        Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .drawBehind {
                drawRect(colorFondo)
                val fraccion = ancho.value
                if (fraccion > 0f) {
                    drawRect(colorNivel, size = Size(size.width * fraccion, size.height))
                }
            },
    )
}
