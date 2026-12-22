package io.github.neflim.mezcladora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.nucleo.Escena
import io.github.neflim.mezcladora.nucleo.Estado
import io.github.neflim.mezcladora.nucleo.ID_GENERAL
import io.github.neflim.mezcladora.nucleo.ID_MICROFONO

/**
 * Los modos: volúmenes guardados que se ponen de un toque. En el código y en los datos se siguen
 * llamando «escenas», así nadie pierde las que ya guardó.
 */
@Composable
fun PantallaModos(vm: MezcladoraViewModel) {
    val nombre = vm.nombreEscena
    if (nombre != null) {
        GuardarModo(vm, nombre)
        return
    }
    // Borrar pide un segundo toque en el mismo botón.
    var porBorrar by rememberSaveable { mutableStateOf<String?>(null) }
    Hoja(
        espacio = 12.dp,
        pie = { BotonPrincipal("Guardar cómo está ahora", vm::empezarEscena, etiqueta = "nueva-escena") },
    ) {
        item(key = "titulo") {
            Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Encabezado("Modos")
                Parrafo(
                    if (vm.escenas.isEmpty()) {
                        "Dejá todo como te gusta para jugar o para una llamada y guardalo. Después lo volvés a poner de un toque."
                    } else {
                        "Tocá uno y la PC queda como la guardaste."
                    },
                    color = paleta.suave,
                )
            }
        }
        itemsIndexed(vm.escenas, key = { _, e -> e.nombre }) { i, modo ->
            FilaModo(
                modo,
                detalle(modo, vm.estado),
                i,
                puesto = vm.escenaAplicada == modo.nombre,
                porBorrar = porBorrar == modo.nombre,
                alPoner = {
                    porBorrar = null
                    vm.aplicarEscena(modo)
                },
                alBorrar = {
                    if (porBorrar == modo.nombre) {
                        porBorrar = null
                        vm.borrarEscena(modo)
                    } else {
                        porBorrar = modo.nombre
                    }
                },
            )
        }
    }
}

/** «5 volúmenes · micrófono en silencio · Auriculares (USB)». */
private fun detalle(modo: Escena, estado: Estado?): String {
    val partes = mutableListOf<String>()
    val apps = modo.ajustes.keys.count { it != ID_GENERAL && it != ID_MICROFONO }
    partes += when (apps) {
        0 -> "Toda la PC"
        1 -> "1 app"
        else -> "$apps apps"
    }
    modo.ajustes[ID_MICROFONO]?.let { if (it.silencio) partes += "micrófono en silencio" }
    estado?.salidas?.firstOrNull { it.id == modo.salida }?.let { partes += it.nombre }
    return partes.joinToString(" · ")
}

@Composable
private fun FilaModo(
    modo: Escena,
    detalle: String,
    lugar: Int,
    puesto: Boolean,
    porBorrar: Boolean,
    alPoner: () -> Unit,
    alBorrar: () -> Unit,
) {
    val tinta = if (puesto) paleta.sobreAcento else paleta.texto
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(if (puesto) paleta.acento else paleta.panel),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClickLabel = "Poner este modo", onClick = alPoner)
                .testTag("escena-$lugar")
                .heightIn(min = 76.dp)
                .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(if (puesto) Iconos.Listo else Iconos.Modos, null, Modifier.size(28.dp), tint = tinta)
            Column(Modifier.weight(1f)) {
                Text(modo.nombre, color = tinta, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold)
                Nota(if (puesto) "Listo, ya está puesto" else detalle, color = if (puesto) tinta else paleta.suave)
            }
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = alBorrar)
                .testTag("borrar-escena-$lugar")
                .semantics { contentDescription = if (porBorrar) "Confirmar: borrar ${modo.nombre}" else "Borrar ${modo.nombre}" }
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (porBorrar) "¿Borrar?" else "Borrar",
                color = tinta,
                fontSize = 16.sp,
                fontWeight = if (porBorrar) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun GuardarModo(vm: MezcladoraViewModel, nombre: String) {
    val pisa = vm.escenas.any { it.nombre.equals(nombre.trim(), ignoreCase = true) }
    Hoja {
        item(key = "volver") { Volver(vm::cancelarEscena) }
        item(key = "titulo") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Encabezado("Guardar este modo")
                Parrafo(
                    "Se guarda cómo está todo ahora: los volúmenes, lo que está en silencio, el micrófono y por dónde sale el sonido.",
                    color = paleta.suave,
                )
            }
        }
        item(key = "nombre") {
            Campo(
                "¿Cómo se llama?",
                nombre,
                { vm.nombreEscena = it.take(30) },
                ejemplo = "Por ejemplo, Jugar",
                etiqueta = "nombre-escena",
                alTerminar = vm::guardarEscena,
            )
        }
        if (pisa) item(key = "pisa") { Recuadro("Ya tenés un modo con ese nombre. Si guardás, se reemplaza.") }
        item(key = "guardar") { BotonPrincipal("Guardar", vm::guardarEscena, etiqueta = "guardar-escena") }
    }
}
