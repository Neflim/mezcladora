package io.github.neflim.mezcladora.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.Pantalla

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun App(vm: MezcladoraViewModel) {
    BackHandler(enabled = vm.pantalla == Pantalla.Codigo || vm.pantalla == Pantalla.Conectando) {
        vm.buscar()
    }
    BackHandler(enabled = vm.pantalla == Pantalla.Discord || vm.pantalla == Pantalla.Rendimiento) { vm.volver() }
    BackHandler(enabled = vm.pantalla == Pantalla.Mezcla && (vm.editando || vm.nombreEscena != null)) {
        if (vm.nombreEscena != null) vm.cancelarEscena() else vm.alternarEdicion()
    }

    Surface(
        Modifier.fillMaxSize().semantics { testTagsAsResourceId = true },
        color = Fondo,
        contentColor = Texto,
    ) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            when (vm.pantalla) {
                Pantalla.Buscar -> PantallaBuscar(vm)
                Pantalla.Conectando -> PantallaConectando(vm)
                Pantalla.Codigo -> PantallaCodigo(vm)
                Pantalla.Mezcla -> PantallaMezcla(vm)
                Pantalla.Discord -> PantallaDiscord(vm)
                Pantalla.Rendimiento -> PantallaRendimiento(vm)
            }
        }
    }
}
