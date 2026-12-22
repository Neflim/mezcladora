package io.github.neflim.mezcladora.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.Pantalla

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun App(vm: MezcladoraViewModel) {
    BackHandler(enabled = vm.puedeVolver) { vm.volver() }

    Surface(
        Modifier.fillMaxSize().semantics { testTagsAsResourceId = true },
        color = paleta.fondo,
        contentColor = paleta.texto,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val acostado = maxWidth > maxHeight && maxWidth >= 560.dp
            when {
                !vm.pantalla.adentro -> Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    PantallasConectar(vm, acostado)
                }
                acostado -> Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    // En Sonido todo lo que hace falta ya está a la vista: la consola usa el ancho entero.
                    if (vm.pantalla != Pantalla.Sonido) BarraDeCostado(vm)
                    Box(Modifier.weight(1f).fillMaxHeight()) { Adentro(vm, acostado = true) }
                }
                else -> Column(Modifier.fillMaxSize()) {
                    val arriba = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    Box(Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(arriba)) { Adentro(vm, acostado = false) }
                    BarraDeAbajo(vm)
                }
            }
        }
    }
}

@Composable
private fun Adentro(vm: MezcladoraViewModel, acostado: Boolean) {
    when (vm.pantalla) {
        Pantalla.Sonido -> PantallaSonido(vm, acostado)
        Pantalla.Discord -> PantallaDiscord(vm, acostado)
        Pantalla.Modos -> PantallaModos(vm)
        Pantalla.Mas -> PantallaMas(vm)
        Pantalla.Musica -> PantallaMusica(vm, acostado)
        Pantalla.Rendimiento -> PantallaRendimiento(vm)
        Pantalla.Ordenar -> PantallaOrdenar(vm)
        Pantalla.Dispositivos -> PantallaDispositivos(vm)
        else -> Unit
    }
}

private class Lugar(val pantalla: Pantalla, val nombre: String, val icono: ImageVector)

private val LUGARES = listOf(
    Lugar(Pantalla.Sonido, "Sonido", Iconos.Consola),
    Lugar(Pantalla.Discord, "Discord", Iconos.Auriculares),
    Lugar(Pantalla.Modos, "Modos", Iconos.Modos),
    Lugar(Pantalla.Mas, "Más", Iconos.Mas),
)

@Composable
private fun BarraDeAbajo(vm: MezcladoraViewModel) {
    val abajo = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
    Row(
        Modifier
            .fillMaxWidth()
            .background(paleta.panel)
            .windowInsetsPadding(abajo)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (l in LUGARES) BotonLugar(vm, l, Modifier.weight(1f))
    }
}

/** Con el celu acostado, los mismos cuatro lugares van al costado. */
@Composable
private fun BarraDeCostado(vm: MezcladoraViewModel) {
    Column(
        Modifier
            .fillMaxHeight()
            .background(paleta.panel)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (l in LUGARES) BotonLugar(vm, l, Modifier.width(84.dp))
    }
}

@Composable
private fun BotonLugar(vm: MezcladoraViewModel, lugar: Lugar, modifier: Modifier) {
    val elegido = vm.lugar == lugar.pantalla
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .selectable(selected = elegido, role = Role.Tab) { vm.ir(lugar.pantalla) }
            .testTag("ir-${lugar.nombre}")
            .heightIn(min = 60.dp)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Box {
            Box(
                Modifier
                    .size(60.dp, 32.dp)
                    .clip(CircleShape)
                    .background(if (elegido) paleta.columna else paleta.panel),
                contentAlignment = Alignment.Center,
            ) { Icon(lugar.icono, null, Modifier.size(22.dp)) }
            // Un puntito cuando hay una versión nueva para bajar.
            if (lugar.pantalla == Pantalla.Mas && vm.actualizacion != null) {
                Box(Modifier.align(Alignment.TopEnd).padding(end = 10.dp).size(10.dp).clip(CircleShape).background(paleta.marca))
            }
        }
        TextoQueEntra(lugar.nombre, 14.sp, peso = if (elegido) FontWeight.Bold else FontWeight.Normal)
    }
}
