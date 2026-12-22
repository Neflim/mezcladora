package io.github.neflim.mezcladora.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.Pantalla
import io.github.neflim.mezcladora.nucleo.App
import io.github.neflim.mezcladora.nucleo.Estado
import io.github.neflim.mezcladora.nucleo.ID_GENERAL
import io.github.neflim.mezcladora.nucleo.ID_MICROFONO
import io.github.neflim.mezcladora.nucleo.InfoMedios
import io.github.neflim.mezcladora.nucleo.formatearTiempo
import io.github.neflim.mezcladora.nucleo.nombreCorto
import io.github.neflim.mezcladora.nucleo.ordenarColumnas

/** La consola: una columna por cada cosa que suena, el micrófono siempre a mano y la música. */
@Composable
fun PantallaSonido(vm: MezcladoraViewModel, acostado: Boolean) {
    val estado = vm.estado ?: return
    if (acostado) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Con letra grande hace falta un poco más para que entren los nombres de los botones.
            val derecha = (maxWidth * 0.33f * LocalDensity.current.fontScale.coerceIn(1f, 1.2f)).coerceIn(240.dp, 380.dp)
            Row(Modifier.fillMaxSize().padding(vertical = 12.dp)) {
                Consola(vm, estado, Modifier.weight(1f), acostado = true)
                CostadoDeSonido(vm, Modifier.width(derecha).padding(start = 4.dp, end = 16.dp))
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            CabeceraPc(vm, estado)
            Consola(vm, estado, Modifier.weight(1f), acostado = false)
            Column(
                Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                vm.medios?.let { FilaMusica(vm, it) }
                BotonMicrofono(vm)
            }
        }
    }
}

@Composable
private fun CabeceraPc(vm: MezcladoraViewModel, estado: Estado) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Encabezado(estado.pc.ifBlank { "Tu PC" }, Modifier.weight(1f), tamano = 24, renglones = 1)
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (vm.reconectando) paleta.borde else paleta.marca))
        Nota(if (vm.reconectando) "Reconectando…" else "Conectada", Modifier.testTag("conexion"), renglones = 1)
    }
}

/** Un canal para dibujar: `app` es `null` en «Toda la PC». */
private class DatosCanal(val id: String, val nombre: String, val app: App?)

@Composable
private fun Consola(vm: MezcladoraViewModel, estado: Estado, modifier: Modifier, acostado: Boolean) {
    // Mientras se arrastra una columna las demás no cambian de lugar abajo del dedo.
    val orden = remember { mutableListOf<String>() }
    val nuevas = ordenarColumnas(estado.apps, vm.juego, vm.favoritas, vm.ocultas)
    val apps = if (vm.arrastrando.isEmpty()) {
        nuevas
    } else {
        nuevas.sortedBy { a -> orden.indexOf(a.id).let { if (it < 0) Int.MAX_VALUE else it } }
    }
    orden.clear()
    apps.mapTo(orden) { it.id }

    val general = estado.general
    val canales = buildList {
        if (general != null) add(DatosCanal(ID_GENERAL, "Toda la PC", null))
        apps.forEach { add(DatosCanal(it.id, nombreCorto(it.nombre), it)) }
    }
    val hueco = if (acostado) 10.dp else 8.dp

    BoxWithConstraints(modifier) {
        val ancho = anchoDeColumna(
            maxWidth,
            canales.size,
            LocalDensity.current.fontScale,
            quiere = if (acostado) 5 else 4,
            hueco = hueco,
        )
        LazyRow(
            Modifier.fillMaxSize().testTag("consola"),
            contentPadding = PaddingValues(horizontal = MARGEN),
            horizontalArrangement = Arrangement.spacedBy(hueco),
        ) {
            items(canales, key = { it.id }) { c ->
                val app = c.app
                val silencio = app?.silencio ?: (general?.silencio == true)
                Canal(
                    id = c.id,
                    nombre = c.nombre,
                    valor = vm.arrastrando[c.id] ?: app?.volumen ?: general?.volumen ?: 0f,
                    silencio = silencio,
                    nivel = { if (app == null) vm.nivelGeneral else vm.niveles[c.id] ?: 0f },
                    ancho = ancho,
                    alMover = { vm.mover(c.id, it) },
                    alSoltar = { vm.soltar(c.id) },
                    alSilenciar = { vm.silenciar(c.id, it) },
                    principal = app == null,
                    renglones = if (acostado) 1 else 2,
                    modifier = Modifier.animateItem(),
                )
            }
            if (general == null) {
                item(key = "sin-salida") {
                    Aclaracion("La PC no tiene por dónde sacar sonido. ¿Están desconectados los parlantes?")
                }
            } else if (apps.isEmpty()) {
                item(key = "sin-apps") {
                    Aclaracion(
                        if (estado.apps.isEmpty()) {
                            "Cuando un juego o una app haga ruido en la PC, aparece acá con su propio volumen."
                        } else {
                            "Tenés todas las apps ocultas. Las podés volver a mostrar en Más, Ordenar la lista."
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Aclaracion(texto: String) {
    Box(Modifier.width(230.dp).fillMaxHeight().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Parrafo(texto, color = paleta.suave, centrado = true)
    }
}

/** Con el celu acostado: el micrófono enorme, la música y adónde ir. */
@Composable
private fun CostadoDeSonido(vm: MezcladoraViewModel, modifier: Modifier) {
    Column(modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MicrofonoEnorme(vm, Modifier.weight(1f))
        vm.medios?.let { info ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotonPausa(vm, info, Modifier.weight(1f).heightIn(min = 52.dp), paleta.panel)
                BotonSiguiente(vm, Modifier.weight(1f).heightIn(min = 52.dp), paleta.panel)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotonApilado("Discord", Iconos.Auriculares, Modifier.weight(1f).testTag("ir-Discord")) { vm.ir(Pantalla.Discord) }
            BotonApilado("Modos", Iconos.Modos, Modifier.weight(1f).testTag("ir-Modos")) { vm.ir(Pantalla.Modos) }
            BotonApilado("Más", Iconos.Mas, Modifier.weight(1f).testTag("ir-Más")) { vm.ir(Pantalla.Mas) }
        }
    }
}

@Composable
private fun BotonApilado(texto: String, icono: ImageVector, modifier: Modifier, alTocar: () -> Unit) {
    Column(
        modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(paleta.panel)
            .clickable(role = Role.Button, onClick = alTocar)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Icon(icono, null, Modifier.size(22.dp))
        TextoQueEntra(texto, 14.sp, peso = FontWeight.Medium)
    }
}

// ---- Micrófono ----

/** El botón grande del micrófono de la PC, fijo abajo en Sonido y en Discord. */
@Composable
fun BotonMicrofono(vm: MezcladoraViewModel, modifier: Modifier = Modifier, bajito: Boolean = false) {
    val microfono = vm.estado?.microfono
    val silencio = microfono?.silencio == true
    val tinta = if (silencio) paleta.sobreSilencio else paleta.texto
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (bajito) 58.dp else 76.dp)
            .fondoMicrofono(vm, silencio, 24.dp, 2.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(if (silencio) Iconos.MicrofonoApagado else Iconos.Microfono, null, Modifier.size(34.dp), tint = tinta)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                when {
                    microfono == null -> "Sin micrófono"
                    silencio -> "Micrófono silenciado"
                    else -> "Micrófono prendido"
                },
                color = tinta,
                fontSize = 21.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.Bold,
            )
            if (!bajito) {
                Text(
                    when {
                        microfono == null -> "La PC no encuentra ninguno"
                        silencio -> "Tocá para que te escuchen"
                        else -> "Tocá para silenciarte"
                    },
                    color = tinta,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

@Composable
fun MicrofonoEnorme(vm: MezcladoraViewModel, modifier: Modifier = Modifier) {
    val microfono = vm.estado?.microfono
    val silencio = microfono?.silencio == true
    val tinta = if (silencio) paleta.sobreSilencio else paleta.texto
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val icono = (maxHeight * 0.36f).coerceIn(30.dp, 84.dp)
        Column(
            Modifier.fillMaxSize().fondoMicrofono(vm, silencio, 28.dp, 3.dp, parado = true).padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Icon(if (silencio) Iconos.MicrofonoApagado else Iconos.Microfono, null, Modifier.size(icono), tint = tinta)
            TextoQueEntra(
                when {
                    microfono == null -> "Sin micrófono"
                    silencio -> "Micrófono\nsilenciado"
                    else -> "Micrófono\nprendido"
                },
                24.sp,
                color = tinta,
                peso = FontWeight.Bold,
                renglones = 2,
            )
        }
    }
}

/** Con borde cuando está prendido, todo rosa cuando está en silencio. Se llena un poco al hablar. */
@Composable
private fun Modifier.fondoMicrofono(vm: MezcladoraViewModel, silencio: Boolean, esquina: Dp, borde: Dp, parado: Boolean = false): Modifier {
    val hay = vm.estado?.microfono != null
    val voz = nivelAnimado(silencio || !hay) { vm.nivelMicrofono }
    val forma = RoundedCornerShape(esquina)
    val color = paleta.marca.copy(alpha = 0.15f)
    return this
        .clip(forma)
        .background(if (silencio) paleta.silencio else paleta.panel)
        .drawBehind {
            val v = voz.value
            when {
                v <= 0f -> Unit
                parado -> drawRect(color, Offset(0f, size.height * (1f - v)), Size(size.width, size.height * v))
                else -> drawRect(color, Offset.Zero, Size(size.width * v, size.height))
            }
        }
        .then(if (silencio) Modifier else Modifier.border(borde, if (hay) paleta.acento else paleta.borde, forma))
        .clickable(enabled = hay, role = Role.Switch) { vm.silenciar(ID_MICROFONO, !silencio) }
        .testTag("silencio-microfono")
        .semantics { if (hay) contentDescription = if (silencio) "Activar el micrófono" else "Silenciar el micrófono" }
}

// ---- Música ----

@Composable
private fun BotonPausa(vm: MezcladoraViewModel, info: InfoMedios, modifier: Modifier = Modifier, fondo: Color = Color.Transparent) {
    BotonSoloIcono(
        if (info.reproduciendo) Iconos.Pausa else Iconos.Reproducir,
        if (info.reproduciendo) "Pausar" else "Reproducir",
        { vm.medio("play_pausa") },
        modifier.testTag("medios-play"),
        fondo,
    )
}

@Composable
private fun BotonSiguiente(vm: MezcladoraViewModel, modifier: Modifier = Modifier, fondo: Color = Color.Transparent) {
    BotonSoloIcono(Iconos.PistaSiguiente, "Siguiente", { vm.medio("siguiente") }, modifier.testTag("medios-siguiente"), fondo)
}

private fun deQuien(info: InfoMedios) = listOf(info.artista, info.app).filter { it.isNotBlank() }.joinToString(" · ")

private fun progreso(info: InfoMedios): Float? {
    val duracion = info.duracion?.takeIf { it > 0 } ?: return null
    return ((info.posicion ?: 0).toFloat() / duracion).coerceIn(0f, 1f)
}

/** Lo que suena, en una fila: tocando el título se abre el resto (tapa, progreso, anterior, reproductor). */
@Composable
private fun FilaMusica(vm: MezcladoraViewModel, info: InfoMedios) {
    val avance = progreso(info)
    val marca = paleta.marca
    val pista = paleta.borde.copy(alpha = 0.45f)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(paleta.panel)
            .drawBehind {
                if (avance != null) {
                    val alto = 3.dp.toPx()
                    val margen = 16.dp.toPx()
                    val y = size.height - alto - 1.dp.toPx()
                    val largo = size.width - margen * 2
                    drawRoundRect(pista, Offset(margen, y), Size(largo, alto), CornerRadius(alto / 2))
                    drawRoundRect(marca, Offset(margen, y), Size(largo * avance, alto), CornerRadius(alto / 2))
                }
            }
            .testTag("medios"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClickLabel = "Ver más de la música") { vm.ir(Pantalla.Musica) }
                .testTag("medios-abrir")
                .heightIn(min = 60.dp)
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Tapa(vm, 44.dp, 12.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    info.titulo.ifBlank { "Sin título" },
                    Modifier.testTag("medios-titulo"),
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(deQuien(info), color = paleta.suave, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        BotonPausa(vm, info, Modifier.size(52.dp))
        BotonSiguiente(vm, Modifier.padding(end = 4.dp).size(52.dp))
    }
}

@Composable
private fun Tapa(vm: MezcladoraViewModel, lado: Dp, esquina: Dp) {
    val tapa = vm.tapa
    val forma = RoundedCornerShape(esquina)
    if (tapa != null) {
        Image(tapa, null, Modifier.size(lado).clip(forma), contentScale = ContentScale.Crop)
    } else {
        Box(Modifier.size(lado).clip(forma).background(paleta.cabecera), contentAlignment = Alignment.Center) {
            Icon(Iconos.Musica, null, Modifier.size(lado * 0.5f))
        }
    }
}

/** Todo lo de la música: tapa, progreso, anterior, pausa, siguiente y qué reproductor se maneja. */
@Composable
fun PantallaMusica(vm: MezcladoraViewModel, acostado: Boolean) {
    val info = vm.medios
    Hoja(espacio = 18.dp) {
        item(key = "volver") { Volver(vm::volver) }
        if (info == null) {
            item(key = "nada") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Encabezado("No suena nada")
                    Parrafo("Poné música o un video en la PC y lo manejás desde acá.", color = paleta.suave)
                }
            }
            return@Hoja
        }
        item(key = "que-suena") {
            if (acostado) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Tapa(vm, 120.dp, 22.dp)
                    TituloMusica(info, Modifier.weight(1f), TextAlign.Start)
                }
            } else {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Tapa(vm, 220.dp, 28.dp)
                    TituloMusica(info, Modifier.fillMaxWidth(), TextAlign.Center)
                }
            }
        }
        progreso(info)?.let { avance ->
            item(key = "progreso") {
                Column(Modifier.testTag("medios-progreso"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Barra(avance)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Nota(formatearTiempo((info.posicion ?: 0).coerceIn(0, info.duracion ?: 0)))
                        Nota(formatearTiempo(info.duracion ?: 0))
                    }
                }
            }
        }
        item(key = "controles") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotonPanel(
                    "Anterior",
                    Iconos.PistaAnterior,
                    { vm.medio("anterior") },
                    Modifier.weight(1.5f).testTag("medios-anterior"),
                    alto = 64.dp,
                )
                BotonPausa(vm, info, Modifier.weight(1f).heightIn(min = 64.dp), paleta.columna)
                BotonSiguiente(vm, Modifier.weight(1f).heightIn(min = 64.dp), paleta.panel)
            }
        }
        if (info.fuentes.size > 1) {
            item(key = "reproductores") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Titulo("¿Qué querés manejar?")
                    info.fuentes.forEachIndexed { i, fuente ->
                        BotonOpcion(
                            fuente.app,
                            fuente.activa,
                            { if (!fuente.activa) vm.elegirFuenteMedios(fuente.id) },
                            Modifier.testTag("medios-fuente-$i"),
                            detalle = fuente.titulo.ifBlank { null },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TituloMusica(info: InfoMedios, modifier: Modifier, lado: TextAlign) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            info.titulo.ifBlank { "Sin título" },
            Modifier.fillMaxWidth(),
            fontSize = 24.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.Bold,
            textAlign = lado,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(deQuien(info), Modifier.fillMaxWidth(), color = paleta.suave, fontSize = 17.sp, lineHeight = 22.sp, textAlign = lado)
    }
}

/** Una barra que solo muestra cuánto hay (no se toca). */
@Composable
fun Barra(fraccion: Float, modifier: Modifier = Modifier) {
    val ancho = animateFloatAsState(fraccion.coerceIn(0f, 1f), tween(300), label = "barra")
    val fondo = paleta.borde.copy(alpha = 0.45f)
    val color = paleta.marca
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 8.dp)
            .clip(CircleShape)
            .drawBehind {
                drawRect(fondo)
                drawRect(color, size = Size(size.width * ancho.value, size.height))
            }
            .clearAndSetSemantics { },
    )
}
