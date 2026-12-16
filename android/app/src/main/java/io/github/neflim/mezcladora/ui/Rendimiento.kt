package io.github.neflim.mezcladora.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import io.github.neflim.mezcladora.nucleo.Rendimiento
import java.util.Locale

private val Argentina: Locale = Locale.forLanguageTag("es-AR")

/** MB → «9,6 GB». */
private fun gb(mb: Long): String = "%.1f GB".format(Argentina, mb / 1024f)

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
        partes += "${it.temperatura}°C"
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
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BotonIcono(Iconos.Anterior, "Volver a la mezcladora", vm::volver, color = Texto)
                Column(Modifier.weight(1f)) {
                    Text("Rendimiento", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Nota(vm.estado?.pc?.ifBlank { null } ?: "PC")
                }
            }
        }
        if (r == null) {
            item { Nota("Esperando los datos de la PC…", Modifier.fillMaxWidth(), centrada = true) }
            return@LazyColumn
        }
        item { TarjetaFps(r) }
        item {
            val gpu = r.gpu
            if (gpu != null) {
                TarjetaGpu(gpu)
            } else {
                Tarjeta {
                    Titulo("Placa de video")
                    Nota("No encontré una placa NVIDIA. Los datos de la placa salen del driver de NVIDIA.")
                }
            }
        }
        item {
            Tarjeta(Modifier.testTag("cpu")) {
                Titulo("Procesador")
                Medida("Uso", "${r.cpu}%", r.cpu / 100f)
            }
        }
        item {
            Tarjeta(Modifier.testTag("ram")) {
                Titulo("Memoria RAM")
                val total = r.ramTotal.coerceAtLeast(1)
                Medida("En uso", "${gb(r.ramUsada)} de ${gb(r.ramTotal)}", r.ramUsada.toFloat() / total)
            }
        }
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
                    "Falta un permiso de Windows para medir los FPS. En la PC, ejecutá habilitar-fps.cmd " +
                        "(viene junto con la Mezcladora) y cerrá sesión una vez.",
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
        Medida("Temperatura", "${gpu.temperatura}°C", gpu.temperatura / 100f, colorTemperatura(gpu.temperatura))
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
