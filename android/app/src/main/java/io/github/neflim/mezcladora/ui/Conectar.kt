package io.github.neflim.mezcladora.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel
import io.github.neflim.mezcladora.Pantalla
import io.github.neflim.mezcladora.nucleo.URL_PAGINA
import io.github.neflim.mezcladora.red.Pc

// Conectar, paso a paso y de a una cosa por pantalla: 1) el programa en la PC, 2) cuál es la PC,
// 3) el número. Cada paso tiene su salida para cuando algo no anda.

@Composable
fun PantallasConectar(vm: MezcladoraViewModel, acostado: Boolean) {
    when (vm.pantalla) {
        Pantalla.Bajar -> PantallaBajar(vm)
        Pantalla.NoAparece -> PantallaNoAparece(vm)
        Pantalla.Conectando -> PantallaConectando(vm)
        Pantalla.Codigo -> PantallaCodigo(vm, acostado)
        Pantalla.SinNumero -> PantallaSinNumero(vm)
        else -> PantallaBuscar(vm)
    }
}

/** Un renglón numerado. */
@Composable
fun Paso(numero: Int, texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(paleta.cabecera), contentAlignment = Alignment.Center) {
            Text("$numero", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Text(texto, Modifier.weight(1f).padding(top = 4.dp), fontSize = 17.sp, lineHeight = 23.sp)
    }
}

@Composable
private fun PantallaBajar(vm: MezcladoraViewModel) {
    val contexto = LocalContext.current
    val direccion = URL_PAGINA.removePrefix("https://")
    Hoja(
        pie = {
            BotonPrincipal("Ya lo abrí en la PC", vm::programaListo, etiqueta = "programa-listo")
            Boton(
                "Mandarme el link",
                {
                    val mandar = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "El programa de la Mezcladora para la PC: $URL_PAGINA")
                    try {
                        contexto.startActivity(Intent.createChooser(mandar, "Mandarme el link"))
                    } catch (_: Exception) {
                        // No hay con qué mandarlo: la dirección está escrita ahí arriba.
                    }
                },
                icono = Iconos.Compartir,
            )
        },
    ) {
        if (vm.puedeVolver) item(key = "volver") { Volver(vm::volver) }
        item(key = "titulo") {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Encabezado("Empecemos por la PC")
                Parrafo("Para manejar su sonido desde acá, la PC necesita un programa chiquito y gratis.", color = paleta.suave)
            }
        }
        item(key = "pasos") {
            Panel(espacio = 18.dp) {
                Paso(1, "En el navegador de la PC, entrá a:")
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(paleta.cabecera).padding(horizontal = 8.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { TextoQueEntra(direccion, 23.sp, peso = FontWeight.Bold) }
                Paso(2, "Tocá «Descargar para Windows». Abrí el archivo que bajó y, adentro, «mezcladora».")
                Paso(3, "Si Windows avisa que «protegió su PC», tocá «Más información» y después «Ejecutar de todas formas».")
            }
        }
    }
}

@Composable
private fun PantallaBuscar(vm: MezcladoraViewModel) {
    val guardadas = vm.pcsGuardadas.filter { g ->
        vm.encontradas.none { it.nombre == g.nombre || (it.host == g.host && it.puerto == g.puerto) }
    }
    val unica = vm.encontradas.singleOrNull()?.takeIf { guardadas.isEmpty() }
    Hoja(
        espacio = 12.dp,
        pie = {
            Boton("No aparece mi PC", vm::noAparece)
            if (vm.pcsGuardadas.isEmpty()) Boton("Todavía no bajé el programa", vm::verComoBajar)
        },
    ) {
        item(key = "titulo") {
            Column(Modifier.padding(top = 8.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Encabezado(
                    when {
                        unica != null -> "¿Es esta tu PC?"
                        vm.encontradas.isNotEmpty() || guardadas.isNotEmpty() -> "¿Cuál es tu PC?"
                        else -> "Buscando tu PC…"
                    },
                )
                if (vm.encontradas.isEmpty()) {
                    Parrafo("Tiene que estar prendida, con la Mezcladora abierta y en el mismo Wi-Fi que el celu.", color = paleta.suave)
                }
            }
        }
        vm.aviso?.let { item(key = "aviso") { Recuadro(it, Modifier.testTag("aviso")) } }
        if (vm.actualizacion != null) item(key = "actualizacion") { PanelActualizacion(vm) }
        if (unica != null) {
            item(key = "unica") {
                Panel(Modifier.testTag("pc-${unica.nombre}"), espacio = 18.dp) {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Iconos.Monitor, null, Modifier.size(72.dp))
                        TextoQueEntra(unica.nombre, 26.sp, peso = FontWeight.Bold, renglones = 2)
                    }
                    BotonPrincipal("Sí, es esta", { vm.conectarA(unica) }, etiqueta = "es-esta")
                }
            }
        } else {
            items(vm.encontradas, key = { "pc-${it.nombre}" }) { pc ->
                FilaPc(pc.nombre, "En tu Wi-Fi ahora", "pc-${pc.nombre}", { vm.conectarA(pc) })
            }
        }
        if (vm.encontradas.isEmpty()) {
            item(key = "buscando") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(Modifier.size(28.dp), color = paleta.marca, strokeWidth = 4.dp)
                    Nota("Buscando en tu Wi-Fi…")
                }
            }
        }
        if (guardadas.isNotEmpty()) {
            item(key = "titulo-guardadas") { Titulo("Las que ya usaste", Modifier.padding(top = 8.dp)) }
            items(guardadas, key = { "guardada-${it.nombre}-${it.host}-${it.puerto}" }) { g ->
                FilaPc(
                    g.nombre,
                    g.host,
                    "guardada-${g.nombre}",
                    { vm.conectarA(Pc(g.nombre, g.host, g.puerto)) },
                    alOlvidar = { vm.olvidarPcGuardada(g) },
                )
            }
        }
    }
}

@Composable
private fun FilaPc(nombre: String, detalle: String, etiqueta: String, alTocar: () -> Unit, alOlvidar: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(paleta.panel),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = alTocar)
                .testTag(etiqueta)
                .heightIn(min = 76.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(Iconos.Monitor, null, Modifier.size(30.dp))
            Column(Modifier.weight(1f)) {
                Text(nombre, fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Nota(detalle)
            }
        }
        if (alOlvidar != null) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = alOlvidar)
                    .semantics { contentDescription = "Olvidar $nombre" }
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Olvidar", fontSize = 16.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

@Composable
private fun PantallaNoAparece(vm: MezcladoraViewModel) {
    Hoja {
        item(key = "volver") { Volver(vm::volver) }
        item(key = "titulo") { Encabezado("Si tu PC no aparece") }
        item(key = "revisar") {
            Panel(espacio = 14.dp) {
                Paso(1, "Fijate que en la PC esté el ícono de la Mezcladora, al lado del reloj. A veces se esconde detrás de una flechita.")
                Paso(2, "El celu tiene que estar en el Wi-Fi de tu casa, no con datos.")
                Paso(3, "Si Windows preguntó por la red y no tocaste «Permitir», la PC no se deja ver. Buscá en Windows «Permitir una aplicación a través de Firewall» y marcá «Privada» en la Mezcladora.")
            }
        }
        item(key = "ip") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Campo(
                    "O escribí su número de red",
                    vm.direccion,
                    { vm.direccion = it },
                    ejemplo = "192.168.0.10",
                    etiqueta = "ip",
                    teclado = KeyboardType.Uri,
                    alTerminar = vm::conectarDireccion,
                )
                Nota("Se ve en la PC, tocando el ícono de la Mezcladora al lado del reloj.")
                vm.aviso?.let { Recuadro(it, Modifier.testTag("aviso")) }
                BotonPrincipal("Conectar", vm::conectarDireccion, etiqueta = "conectar")
            }
        }
        item(key = "version") { Nota("Mezcladora ${vm.versionActual}") }
    }
}

@Composable
private fun PantallaConectando(vm: MezcladoraViewModel) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(Modifier.size(52.dp), color = paleta.marca, strokeWidth = 6.dp)
        Parrafo("Conectando con ${vm.pc?.nombre ?: "la PC"}…", centrado = true)
        Boton("Elegir otra PC", vm::buscar, Modifier.widthIn(max = 320.dp), etiqueta = "cancelar")
    }
}

/** El número de 4 cifras que muestra la PC la primera vez, con un teclado propio y grande. */
@Composable
private fun PantallaCodigo(vm: MezcladoraViewModel, acostado: Boolean) {
    if (acostado) {
        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Volver(vm::volver)
                TextosCodigo(vm, tamano = 26)
                Casilleros(vm.codigo)
                NoVeoNumero(vm)
            }
            TecladoNumerico(vm, Modifier.weight(1f).fillMaxHeight())
        }
        return
    }
    Column(
        Modifier.fillMaxSize().padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = ANCHO_LECTURA).fillMaxHeight()) {
            Volver(vm::volver)
            Spacer(Modifier.size(12.dp))
            TextosCodigo(vm, tamano = 30)
            Spacer(Modifier.size(22.dp))
            Casilleros(vm.codigo)
            Spacer(Modifier.size(16.dp))
            // Ocupa lo que sobra, con las teclas abajo, donde llega el pulgar.
            Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                TecladoNumerico(vm, Modifier.heightIn(max = 334.dp).fillMaxHeight())
            }
            Spacer(Modifier.size(16.dp))
            NoVeoNumero(vm)
        }
    }
}

@Composable
private fun NoVeoNumero(vm: MezcladoraViewModel) = Boton("No veo ningún número", vm::noVeoNumero)

@Composable
private fun ColumnScope.TextosCodigo(vm: MezcladoraViewModel, tamano: Int) {
    Encabezado("Ahora mirá la PC", tamano = tamano)
    Spacer(Modifier.size(if (tamano >= 30) 8.dp else 0.dp))
    val error = vm.errorCodigo
    Text(
        error ?: "Apareció un número grande. Escribilo acá.",
        Modifier.testTag("mensaje-codigo").semantics { liveRegion = LiveRegionMode.Polite },
        color = if (error != null) paleta.texto else paleta.suave,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        fontWeight = if (error != null) FontWeight.SemiBold else FontWeight.Normal,
    )
}

@Composable
private fun Casilleros(codigo: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .testTag("codigo")
            .clearAndSetSemantics {
                contentDescription = if (codigo.isEmpty()) "Todavía no escribiste ningún número" else "Escribiste ${codigo.toList().joinToString(" ")}"
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (i in 0 until 4) {
            val forma = RoundedCornerShape(22.dp)
            val sigue = i == codigo.length
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 80.dp)
                    .clip(forma)
                    .background(paleta.panel)
                    .border(if (sigue) 3.dp else 2.dp, if (sigue) paleta.acento else paleta.borde, forma),
                contentAlignment = Alignment.Center,
            ) {
                Text(codigo.getOrNull(i)?.toString().orEmpty(), fontSize = 42.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun TecladoNumerico(vm: MezcladoraViewModel, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (fila in listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (n in fila) Tecla(vm, n, Modifier.weight(1f))
            }
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Spacer(Modifier.weight(1f))
            Tecla(vm, 0, Modifier.weight(1f))
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(role = Role.Button, onClick = vm::borrarTecla)
                    .testTag("tecla-borrar"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                Icon(Iconos.BorrarNumero, null, Modifier.size(26.dp))
                TextoQueEntra("Borrar", 16.sp, peso = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun Tecla(vm: MezcladoraViewModel, numero: Int, modifier: Modifier) {
    Box(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(22.dp))
            .background(paleta.panel)
            .clickable(role = Role.Button) { vm.tecla(numero) }
            .testTag("tecla-$numero"),
        contentAlignment = Alignment.Center,
    ) {
        Text("$numero", fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PantallaSinNumero(vm: MezcladoraViewModel) {
    Hoja(
        pie = {
            BotonPrincipal("Mostrar otro número", vm::pedirOtroNumero, etiqueta = "otro-numero")
            Boton("Elegir otra PC", vm::buscar)
        },
    ) {
        item(key = "volver") { Volver(vm::volverAlCodigo, texto = "Ya lo vi, volver") }
        item(key = "titulo") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Encabezado("Si no ves el número")
                Parrafo("Está en una ventana de la Mezcladora, en ${vm.pc?.nombre ?: "la PC"}.", color = paleta.suave)
            }
        }
        item(key = "revisar") {
            Panel(espacio = 14.dp) {
                Paso(1, "Si tenés un juego en pantalla completa, salí con Alt + Tab.")
                Paso(2, "Si tenés más de un monitor, mirá en todos.")
                Paso(3, "Si no fue esa la PC que se conectó, elegí otra.")
            }
        }
    }
}
