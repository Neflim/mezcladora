package io.github.neflim.mezcladora.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.nucleo.Gpu
import io.github.neflim.mezcladora.nucleo.Proceso
import io.github.neflim.mezcladora.nucleo.Rendimiento
import java.util.Locale
import kotlin.math.roundToInt

private val Argentina: Locale = Locale.forLanguageTag("es-AR")

/** MB → «9,6 GB». */
private fun gb(mb: Long): String = "%.1f GB".format(Argentina, mb / 1024f)

/** MB → «420 MB» o «2,1 GB». */
private fun memoriaCorta(mb: Long): String = if (mb >= 1024) gb(mb) else "$mb MB"

private fun cpuCorta(cpu: Float): String =
    if (cpu in 0.05f..9.94f) "%.1f%%".format(Argentina, cpu) else "${cpu.roundToInt()}%"

private fun colorTemperatura(grados: Int): Color = when {
    grados >= 83 -> Rojo
    grados >= 72 -> Ambar
    else -> Verde
}

/** Una línea corta para la tarjeta de la mezcladora. */
private fun resumen(r: Rendimiento): String {
    val partes = mutableListOf<String>()
    r.fps?.let { partes += "${it.valor} FPS" }
    r.gpu?.let {
        partes += "GPU ${it.uso}%"
        it.temperatura?.let { temp -> partes += "${temp}°C" }
    }
    partes += "CPU ${r.cpu}%"
    if (r.gpu == null) partes += "RAM ${gb(r.ramUsada)}"
    return partes.joinToString(" · ")
}

/** La tarjeta en la mezcladora: lleva a la pantalla de rendimiento. */
@Composable
fun TarjetaRendimiento(vm: MezcladoraViewModel, r: Rendimiento) {
    Tarjeta(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { vm.abrirRendimiento() }
            .testTag("rendimiento"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Apagado),
                contentAlignment = Alignment.Center,
            ) { Icon(Iconos.Actividad, null, Modifier.size(20.dp), tint = Verde) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Rendimiento", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Nota(resumen(r))
            }
            Icon(Iconos.Siguiente, null, Modifier.size(18.dp), tint = Gris)
        }
    }
}

/** FPS del juego, placa de video, procesador y memoria. */
@Composable
fun PantallaRendimiento(vm: MezcladoraViewModel) {
    val r = vm.rendimiento
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 600.dp && r != null) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp)) {
                    CabeceraRendimiento(vm)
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
                        tarjetasGraficos(r)
                    }
                    LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        tarjetasSistema(r)
                    }
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "cabecera") { CabeceraRendimiento(vm) }
                if (r == null) {
                    item(key = "esperando") {
                        Nota("Esperando los datos de la PC…", Modifier.fillMaxWidth(), centrada = true)
                    }
                    return@LazyColumn
                }
                tarjetasGraficos(r)
                tarjetasSistema(r)
            }
        }
    }
}

@Composable
private fun CabeceraRendimiento(vm: MezcladoraViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BotonIcono(Iconos.Anterior, "Volver a la mezcladora", vm::volver, color = Texto)
        Column(Modifier.weight(1f)) {
            Text("Rendimiento", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Nota(vm.estado?.pc?.ifBlank { null } ?: "PC")
        }
    }
}

private fun LazyListScope.tarjetasGraficos(r: Rendimiento) {
    item(key = "fps") { TarjetaFps(r) }
    item(key = "gpu") {
        val gpu = r.gpu
        if (gpu != null) {
            TarjetaGpu(gpu)
        } else {
            Tarjeta {
                Titulo("Placa de video")
                Nota("No encontré una placa de video dedicada o compatible en esta PC.")
            }
        }
    }
}

private fun LazyListScope.tarjetasSistema(r: Rendimiento) {
    item(key = "cpu") {
        Tarjeta(Modifier.testTag("cpu")) {
            Titulo("Procesador")
            Medida("Uso", "${r.cpu}%", r.cpu / 100f)
        }
    }
    item(key = "ram") {
        Tarjeta(Modifier.testTag("ram")) {
            Titulo("Memoria RAM")
            val total = r.ramTotal.coerceAtLeast(1)
            Medida("En uso", "${gb(r.ramUsada)} de ${gb(r.ramTotal)}", r.ramUsada.toFloat() / total)
        }
    }
    if (r.procesos.isNotEmpty()) {
        item(key = "procesos") { TarjetaProcesos(r) }
    }
}

/** Los 5 programas que más CPU o RAM están usando en este momento. */
@Composable
private fun TarjetaProcesos(r: Rendimiento) {
    var porRam by remember { mutableStateOf(false) }
    val lista = remember(r.procesos, porRam) {
        if (porRam) {
            r.procesos.sortedWith(compareByDescending<Proceso> { it.ram }.thenByDescending { it.cpu }).take(5)
        } else {
            r.procesos.sortedWith(compareByDescending<Proceso> { it.cpu }.thenByDescending { it.ram }).take(5)
        }
    }
    val ramTotal = r.ramTotal.coerceAtLeast(1)
    Tarjeta(Modifier.testTag("procesos")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Titulo("Qué consume más", Modifier.weight(1f))
            PastillaMetrica("CPU", elegido = !porRam, etiqueta = "procesos-cpu") { porRam = false }
            PastillaMetrica("RAM", elegido = porRam, etiqueta = "procesos-ram") { porRam = true }
        }
        lista.forEachIndexed { i, p ->
            val fraccion = if (porRam) {
                p.ram.toFloat() / ramTotal
            } else {
                p.cpu / 100f
            }.coerceIn(0f, 1f)
            val colorBarra = when {
                !porRam && p.cpu >= 70f -> Rojo
                !porRam && p.cpu >= 40f -> Ambar
                porRam && fraccion >= 0.45f -> Ambar
                else -> Blanco
            }
            Column(Modifier.testTag("proceso-$i"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        p.nombre,
                        Modifier.weight(1f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val principal = if (porRam) memoriaCorta(p.ram) else cpuCorta(p.cpu)
                    val secundario = if (porRam) cpuCorta(p.cpu) else memoriaCorta(p.ram)
                    Text(secundario, color = Gris, fontSize = 12.sp)
                    Text(principal, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .drawBehind {
                            drawRect(Color(0xFF1C1C1C))
                            if (fraccion > 0f) {
                                val radio = size.height / 2f
                                drawRoundRect(
                                    color = colorBarra,
                                    size = Size(size.width * fraccion, size.height),
                                    cornerRadius = CornerRadius(radio, radio),
                                )
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun PastillaMetrica(texto: String, elegido: Boolean, etiqueta: String, alTocar: () -> Unit) {
    val forma = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(forma)
            .background(if (elegido) Blanco else Color(0xFF191919))
            .border(1.dp, if (elegido) Blanco else Color(0xFF2C2C2C), forma)
            .clickable(onClick = alTocar)
            .testTag(etiqueta)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(texto, color = if (elegido) Negro else Gris, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TarjetaFps(r: Rendimiento) {
    Tarjeta(Modifier.testTag("fps")) {
        val fps = r.fps
        if (fps != null) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${fps.valor}", fontSize = 44.sp, fontWeight = FontWeight.Bold, lineHeight = 44.sp)
                Text("FPS", color = Gris, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(fps.app, color = Gris, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Titulo("FPS")
            when (r.fpsEstado) {
                "sin_permiso" -> Nota(
                    "Falta un permiso de Windows para medir los FPS. En la PC, tocá el ícono de la Mezcladora " +
                        "al lado del reloj, elegí «Habilitar medición de FPS…» y cerrá sesión una vez.",
                    color = Ambar,
                )
                "no_disponible" -> Nota("Windows no deja medir los FPS en esta PC.")
                "preparando" -> Nota("Preparando la medición…")
                else -> Nota("Abrí un juego y acá aparecen sus FPS.")
            }
        }
    }
}

@Composable
private fun TarjetaGpu(gpu: Gpu) {
    Tarjeta(Modifier.testTag("gpu")) {
        Text(
            gpu.nombre.removePrefix("NVIDIA ").ifBlank { "Placa de video" },
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Medida("Uso", "${gpu.uso}%", gpu.uso / 100f)
        gpu.temperatura?.let { temp ->
            Medida("Temperatura", "${temp}°C", temp / 100f, colorTemperatura(temp))
        }
        val total = gpu.vramTotal.coerceAtLeast(1)
        Medida(
            "Memoria de video",
            "${gb(gpu.vramUsada)} de ${gb(gpu.vramTotal)}",
            gpu.vramUsada.toFloat() / total,
        )
        if (gpu.potencia != null || gpu.ventilador != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                gpu.potencia?.let { Dato("Consumo", "$it W") }
                gpu.ventilador?.let { Dato("Ventilador", "$it%") }
            }
        }
    }
}

@Composable
private fun Medida(nombre: String, valor: String, fraccion: Float, color: Color = Blanco) {
    val ancho = animateFloatAsState(fraccion.coerceIn(0f, 1f), tween(400), label = nombre)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row {
            Text(nombre, Modifier.weight(1f), color = Gris, fontSize = 13.sp)
            Text(valor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .drawBehind {
                    drawRect(Color(0xFF1C1C1C))
                    val f = ancho.value
                    if (f > 0f) {
                        val radio = size.height / 2f
                        drawRoundRect(
                            color = color,
                            size = Size(size.width * f, size.height),
                            cornerRadius = CornerRadius(radio, radio),
                        )
                    }
                },
        )
    }
}

@Composable
private fun Dato(nombre: String, valor: String) {
    Column {
        Text(nombre, color = Gris, fontSize = 12.sp)
        Text(valor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
