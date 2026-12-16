package io.github.neflim.mezcladora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.red.Pc

/** Elegir la PC: las que aparecen solas en el Wi-Fi, o escribiendo la IP. */
@Composable
fun PantallaBuscar(vm: MezcladoraViewModel) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "encabezado") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Mezcladora", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Nota("Controlá desde acá el volumen de cada app de tu PC.")
                }
                BotonIcono(
                    if (vm.temaClaro) Iconos.Luna else Iconos.Sol,
                    if (vm.temaClaro) "Cambiar a modo oscuro" else "Cambiar a modo claro",
                    vm::alternarTemaClaro,
                    Modifier.testTag("tema"),
                    color = IconoNeutro,
                )
            }
        }
        vm.aviso?.let { texto ->
            item(key = "aviso") {
                Tarjeta { Nota(texto, color = Ambar) }
            }
        }
        if (vm.actualizacion != null || vm.avisoActualizacion != null) {
            item(key = "actualizacion") { TarjetaActualizacion(vm) }
        }
        item(key = "titulo-wifi") { Titulo("PCs en tu Wi-Fi") }
        if (vm.encontradas.isEmpty()) {
            item(key = "buscando") {
                Tarjeta {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Gris, strokeWidth = 2.dp)
                        Nota(
                            "Buscando… Abrí la Mezcladora en la PC y fijate que el celu esté en el mismo Wi-Fi.",
                            Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        items(vm.encontradas, key = { "pc-${it.nombre}" }) { pc ->
            Tarjeta(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { vm.conectarA(pc) }
                    .testTag("pc-${pc.nombre}"),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Iconos.Monitor, null, Modifier.size(22.dp), tint = Texto)
                    Column(Modifier.weight(1f)) {
                        Titulo(pc.nombre)
                        Nota(pc.host)
                    }
                }
            }
        }
        val guardadas = vm.pcsGuardadas.filter { g ->
            vm.encontradas.none { it.nombre == g.nombre || it.host == g.host }
        }
        if (guardadas.isNotEmpty()) {
            item(key = "titulo-guardadas") { Titulo("PCs guardadas") }
            items(guardadas, key = { "guardada-${it.nombre}-${it.host}" }) { g ->
                Tarjeta(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { vm.conectarA(Pc(g.nombre, g.host, g.puerto)) }
                        .testTag("guardada-${g.nombre}"),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Iconos.Monitor, null, Modifier.size(22.dp), tint = Gris)
                        Column(Modifier.weight(1f)) {
                            Titulo(g.nombre)
                            Nota(g.host)
                        }
                        BotonIcono(
                            Iconos.Cruz,
                            "Olvidar ${g.nombre}",
                            { vm.olvidarPcGuardada(g) },
                            color = Gris,
                        )
                    }
                }
            }
        }
        item(key = "titulo-ip") { Titulo("O escribí la IP de la PC") }
        item(key = "campo-ip") {
            Tarjeta {
                Nota("Aparece al tocar el ícono de la Mezcladora, al lado del reloj de la PC.")
                Campo(
                    vm.direccion,
                    { vm.direccion = it },
                    "192.168.0.10",
                    "ip",
                    teclado = KeyboardType.Uri,
                    alTerminar = vm::conectarDireccion,
                    icono = Iconos.Wifi,
                )
                BotonPrincipal("Conectar", vm::conectarDireccion, Modifier.fillMaxWidth(), etiqueta = "conectar")
            }
        }
        item(key = "pie-actualizacion") { PieActualizacion(vm) }
    }
}

@Composable
fun PantallaConectando(vm: MezcladoraViewModel) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(Modifier.size(28.dp), color = Texto, strokeWidth = 3.dp)
        Nota("Conectando con ${vm.pc?.nombre ?: "la PC"}…", centrada = true)
        Boton("Cancelar", vm::buscar)
    }
}

/** El código de 4 números que muestra la PC la primera vez. */
@Composable
fun PantallaCodigo(vm: MezcladoraViewModel) {
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    val forma = RoundedCornerShape(16.dp)

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Emparejar", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Nota(
            "En ${vm.pc?.nombre ?: "la PC"} apareció un cartel con un código de 4 números. Escribilo acá.",
            centrada = true,
        )
        BasicTextField(
            value = vm.codigo,
            onValueChange = vm::escribirCodigo,
            modifier = Modifier.focusRequester(foco).testTag("codigo"),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            textStyle = TextStyle(
                color = Texto,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 12.sp,
                textAlign = TextAlign.Center,
            ),
            cursorBrush = SolidColor(Texto),
            decorationBox = { interior ->
                Box(
                    Modifier
                        .width(220.dp)
                        .clip(forma)
                        .background(CampoFondo)
                        .border(1.dp, BordeSuave, forma)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (vm.codigo.isEmpty()) {
                        Text("· · · ·", color = IconoApagado, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    }
                    interior()
                }
            },
        )
        vm.errorCodigo?.let { Nota(it, color = Rojo, centrada = true) }
        Boton("Cancelar", vm::buscar)
    }
}
