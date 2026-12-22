package io.github.neflim.mezcladora.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

/** Con palabras: el rosa es solo para «en silencio», y un color solo no dice si está bien o mal. */
private fun comoEstaLaTemperatura(grados: Int): String = when {
    grados >= 83 -> "muy caliente"
    grados >= 72 -> "caliente"
    else -> "bien"
}

/** Una línea corta para la pantalla «Más». */
fun resumenRendimiento(r: Rendimiento): String {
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

/** FPS del juego, placa de video, procesador y memoria. */
@Composable
fun PantallaRendimiento(vm: MezcladoraViewModel) {
    val r = vm.rendimiento
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 600.dp && r != null) {
            Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Volver(vm::volver)
                    Encabezado("Rendimiento", tamano = 24)
                }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) { tarjetasGraficos(r) }
                    LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) { tarjetasSistema(r) }
                }
            }
        } else {
            Hoja(espacio = 12.dp) {
                item(key = "volver") { Volver(vm::volver) }
                item(key = "titulo") { Encabezado("Rendimiento", Modifier.padding(bottom = 4.dp)) }
                if (r == null) {
                    item(key = "esperando") { Parrafo("Esperando los datos de la PC…", color = paleta.suave) }
                    return@Hoja
                }
                tarjetasGraficos(r)
                tarjetasSistema(r)
            }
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
            Panel {
                Titulo("Placa de video")
                Nota("No encontré una placa de video dedicada o compatible en esta PC.")
            }
        }
    }
}

private fun LazyListScope.tarjetasSistema(r: Rendimiento) {
    item(key = "cpu") {
        Panel(Modifier.testTag("cpu")) {
            val nombre = r.cpuNombre
            if (nombre != null) {
                Text(
                    nombre,
                    fontSize = 19.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Medida("Uso de CPU", "${r.cpu}%", r.cpu / 100f)
            } else {
                Titulo("Procesador")
                Medida("Uso", "${r.cpu}%", r.cpu / 100f)
            }
        }
    }
    item(key = "ram") {
        Panel(Modifier.testTag("ram")) {
            Titulo("Memoria RAM")
            val total = r.ramTotal.coerceAtLeast(1)
            Medida("En uso", "${gb(r.ramUsada)} de ${gb(r.ramTotal)}", r.ramUsada.toFloat() / total)
        }
    }
    if (r.procesos.isNotEmpty()) {
        item(key = "procesos") { TarjetaProcesos(r) }
    }
}

/** Los programas que más consumen, como en el Administrador de tareas. Tocando CPU o RAM se ordena. */
@Composable
private fun TarjetaProcesos(r: Rendimiento) {
    var porRam by rememberSaveable { mutableStateOf(false) }
    val lista = remember(r.procesos, porRam) {
        if (porRam) {
            r.procesos.sortedWith(compareByDescending<Proceso> { it.ram }.thenByDescending { it.cpu }).take(8)
        } else {
            r.procesos.sortedWith(compareByDescending<Proceso> { it.cpu }.thenByDescending { it.ram }).take(8)
        }
    }
    val letra = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val anchoCpu = 62.dp * letra
    val anchoRam = 78.dp * letra
    Panel(Modifier.testTag("procesos"), espacio = 0.dp) {
        Titulo("Qué consume más")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Nota("Programa", Modifier.weight(1f))
            Orden("CPU", !porRam, anchoCpu, "procesos-cpu") { porRam = false }
            Orden("RAM", porRam, anchoRam, "procesos-ram") { porRam = true }
        }
        lista.forEachIndexed { i, p ->
            HorizontalDivider(thickness = 1.dp, color = paleta.borde.copy(alpha = 0.5f))
            Row(
                Modifier.fillMaxWidth().testTag("proceso-$i").padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    p.nombre,
                    Modifier.weight(1f).padding(end = 6.dp),
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Cifra(cpuCorta(p.cpu), !porRam, anchoCpu)
                Cifra(memoriaCorta(p.ram), porRam, anchoRam)
            }
        }
    }
}

@Composable
private fun Orden(nombre: String, elegido: Boolean, ancho: Dp, etiqueta: String, alTocar: () -> Unit) {
    Box(
        Modifier
            .width(ancho)
            .clip(RoundedCornerShape(10.dp))
            .selectable(selected = elegido, role = Role.Tab, onClick = alTocar)
            .testTag(etiqueta)
            .semantics { contentDescription = "Ordenar por $nombre" }
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(
            if (elegido) "$nombre ↓" else nombre,
            color = if (elegido) paleta.texto else paleta.suave,
            fontSize = 15.sp,
            fontWeight = if (elegido) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun Cifra(texto: String, elegida: Boolean, ancho: Dp) {
    Text(
        texto,
        Modifier.width(ancho),
        color = if (elegida) paleta.texto else paleta.suave,
        fontSize = 15.sp,
        fontWeight = if (elegida) FontWeight.SemiBold else FontWeight.Normal,
        textAlign = TextAlign.End,
        maxLines = 1,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
    )
}

@Composable
private fun TarjetaFps(r: Rendimiento) {
    Panel(Modifier.testTag("fps")) {
        val fps = r.fps
        if (fps != null) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${fps.valor}", fontSize = 44.sp, fontWeight = FontWeight.Bold, lineHeight = 44.sp)
                Text("FPS", color = paleta.suave, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(fps.app, color = paleta.suave, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Titulo("FPS")
            when (r.fpsEstado) {
                "sin_permiso" -> Nota(
                    "Falta un permiso de Windows para medir los FPS. En la PC, tocá el ícono de la Mezcladora " +
                        "al lado del reloj, elegí «Habilitar medición de FPS…» y cerrá sesión una vez.",
                    color = paleta.texto,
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
    Panel(Modifier.testTag("gpu")) {
        Text(
            gpu.nombre.removePrefix("NVIDIA ").ifBlank { "Placa de video" },
            fontSize = 19.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Medida("Uso", "${gpu.uso}%", gpu.uso / 100f)
        gpu.temperatura?.let { temp ->
            Medida("Temperatura", "${temp}°C, ${comoEstaLaTemperatura(temp)}", temp / 100f)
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
private fun Medida(nombre: String, valor: String, fraccion: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(nombre, Modifier.weight(1f), color = paleta.suave, fontSize = 16.sp, lineHeight = 20.sp)
            Text(valor, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        Barra(fraccion)
    }
}

@Composable
private fun Dato(nombre: String, valor: String) {
    Column {
        Text(nombre, color = paleta.suave, fontSize = 15.sp)
        Text(valor, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}
