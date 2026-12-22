package io.github.neflim.mezcladora.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.MezcladoraViewModel

// Las piezas con las que se arman todas las pantallas, de la misma familia que Cuentas Claras.
// Reglas: nada de menos de 14 sp, todo lo que se toca mide 48 dp o más, y ningún ícono va sin su
// texto (salvo pausa y siguiente).

// ---- Textos ----

/** El título grande de una pantalla. */
@Composable
fun Encabezado(texto: String, modifier: Modifier = Modifier, tamano: Int = 30, renglones: Int = Int.MAX_VALUE) {
    Text(
        texto,
        modifier.semantics { heading() },
        fontSize = tamano.sp,
        lineHeight = (tamano * 1.17f).sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        maxLines = renglones,
        overflow = TextOverflow.Ellipsis,
    )
}

/** El título de una parte de la pantalla. */
@Composable
fun Titulo(texto: String, modifier: Modifier = Modifier) {
    Text(texto, modifier.semantics { heading() }, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Parrafo(texto: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, centrado: Boolean = false) {
    Text(
        texto,
        modifier,
        color = color,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        textAlign = if (centrado) TextAlign.Center else null,
    )
}

/** Una aclaración, en el color suave. */
@Composable
fun Nota(texto: String, modifier: Modifier = Modifier, color: Color = paleta.suave, renglones: Int = Int.MAX_VALUE) {
    Text(
        texto,
        modifier,
        color = color,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        maxLines = renglones,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Algo importante que hay que leer (un error, por ejemplo), en su propio recuadro. */
@Composable
fun Recuadro(texto: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(paleta.cabecera)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Iconos.Aviso, null, Modifier.size(24.dp))
        Text(texto, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 22.sp)
    }
}

// ---- Estructura ----

/** Una pantalla de adentro: lo que se desplaza y, si hace falta, un pie que siempre se ve. */
@Composable
fun Hoja(
    modifier: Modifier = Modifier,
    espacio: Dp = 16.dp,
    pie: (@Composable ColumnScope.() -> Unit)? = null,
    contenido: LazyListScope.() -> Unit,
) {
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        LazyColumn(
            Modifier.weight(1f).widthIn(max = ANCHO_LECTURA).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(espacio),
            content = contenido,
        )
        if (pie != null) {
            Column(
                Modifier
                    .widthIn(max = ANCHO_LECTURA)
                    .fillMaxWidth()
                    .padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = pie,
            )
        }
    }
}

/** En una tablet o con el celu acostado, los textos no se estiran de punta a punta. */
val ANCHO_LECTURA = 560.dp

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    espacio: Dp = 10.dp,
    fondo: Color = paleta.panel,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(fondo)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(espacio),
        content = contenido,
    )
}

// ---- Botones ----

@Composable
fun Volver(alTocar: () -> Unit, modifier: Modifier = Modifier, texto: String = "Volver") {
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = alTocar)
            .testTag("volver")
            .heightIn(min = 48.dp)
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Iconos.Anterior, null, Modifier.size(24.dp))
        Text(texto, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun BotonPrincipal(texto: String, alTocar: () -> Unit, modifier: Modifier = Modifier, etiqueta: String = texto) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(paleta.acento)
            .clickable(role = Role.Button, onClick = alTocar)
            .testTag(etiqueta)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            texto,
            color = paleta.sobreAcento,
            fontSize = 19.sp,
            lineHeight = 23.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun Boton(
    texto: String,
    alTocar: () -> Unit,
    modifier: Modifier = Modifier,
    etiqueta: String = texto,
    icono: ImageVector? = null,
) {
    val forma = RoundedCornerShape(18.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(forma)
            .border(2.dp, paleta.borde, forma)
            .clickable(role = Role.Button, onClick = alTocar)
            .testTag(etiqueta)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        if (icono != null) Icon(icono, null, Modifier.size(22.dp))
        Text(texto, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

/** Un botón relleno del color de los paneles, con su ícono adelante. */
@Composable
fun BotonPanel(
    texto: String,
    icono: ImageVector,
    alTocar: () -> Unit,
    modifier: Modifier = Modifier,
    silencio: Boolean = false,
    alto: Dp = 56.dp,
) {
    val tinta = if (silencio) paleta.sobreSilencio else paleta.texto
    val base = modifier
        .heightIn(min = alto)
        .clip(RoundedCornerShape(18.dp))
        .background(if (silencio) paleta.silencio else paleta.panel)
        .clickable(role = Role.Button, onClick = alTocar)
        .padding(horizontal = 8.dp, vertical = 6.dp)
    if (LocalDensity.current.fontScale > 1.2f) {
        // Con letra grande el texto necesita el ancho entero.
        Column(
            base,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Icon(icono, null, Modifier.size(22.dp), tint = tinta)
            TextoQueEntra(texto, 16.sp, color = tinta, peso = FontWeight.Medium)
        }
        return
    }
    Row(
        base,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icono, null, Modifier.size(22.dp), tint = tinta)
        TextoQueEntra(texto, 16.sp, color = tinta, peso = FontWeight.Medium)
    }
}

/** Solo para pausa y siguiente, que se entienden sin texto. */
@Composable
fun BotonSoloIcono(
    icono: ImageVector,
    descripcion: String,
    alTocar: () -> Unit,
    modifier: Modifier = Modifier,
    fondo: Color = Color.Transparent,
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(fondo)
            .clickable(role = Role.Button, onClick = alTocar)
            .semantics { contentDescription = descripcion },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icono, null, Modifier.size(24.dp))
    }
}

// ---- Campos ----

@Composable
fun Campo(
    titulo: String,
    valor: String,
    alCambiar: (String) -> Unit,
    ejemplo: String,
    etiqueta: String,
    modifier: Modifier = Modifier,
    teclado: KeyboardType = KeyboardType.Text,
    alTerminar: (() -> Unit)? = null,
) {
    val foco = LocalFocusManager.current
    val forma = RoundedCornerShape(16.dp)
    val estilo = TextStyle(color = paleta.texto, fontSize = 18.sp, fontFamily = Rubik)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Titulo(titulo)
        BasicTextField(
            value = valor,
            onValueChange = alCambiar,
            modifier = Modifier.fillMaxWidth().testTag(etiqueta).semantics { contentDescription = titulo },
            singleLine = true,
            textStyle = estilo,
            cursorBrush = SolidColor(paleta.texto),
            keyboardOptions = KeyboardOptions(
                capitalization = if (teclado == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                keyboardType = teclado,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    foco.clearFocus()
                    alTerminar?.invoke()
                },
            ),
            decorationBox = { interior ->
                Row(
                    Modifier
                        .clip(forma)
                        .background(paleta.panel)
                        .border(2.dp, paleta.borde, forma)
                        .heightIn(min = 58.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        if (valor.isEmpty()) Text(ejemplo, style = estilo, color = paleta.suave, maxLines = 1)
                        interior()
                    }
                }
            },
        )
    }
}

/** Algo para elegir entre varios: el elegido lleva borde y una tilde. */
@Composable
fun BotonOpcion(
    nombre: String,
    elegida: Boolean,
    alElegir: () -> Unit,
    modifier: Modifier = Modifier,
    detalle: String? = null,
) {
    val forma = RoundedCornerShape(16.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(forma)
            .background(if (elegida) paleta.cabecera else paleta.panel)
            .border(2.dp, if (elegida) paleta.acento else paleta.borde, forma)
            .selectable(selected = elegida, role = Role.RadioButton, onClick = alElegir)
            .heightIn(min = 54.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(nombre, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            if (detalle != null) Nota(detalle, color = if (elegida) paleta.texto else paleta.suave)
        }
        if (elegida) Icon(Iconos.Listo, null, Modifier.size(24.dp))
    }
}

// ---- Actualizaciones ----

/** Aparece cuando hay una versión nueva. */
@Composable
fun PanelActualizacion(vm: MezcladoraViewModel) {
    val nueva = vm.actualizacion ?: return
    val contexto = LocalContext.current
    Panel(Modifier.testTag("actualizacion-disponible"), fondo = paleta.cabecera) {
        Titulo("Hay una versión nueva")
        Nota("Tenés la ${vm.versionActual} y salió la ${nueva.version}. No perdés nada al actualizar.", color = paleta.texto)
        BotonPrincipal(
            "Descargar",
            {
                try {
                    contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(nueva.url)))
                } catch (_: Exception) {
                    // Sin navegador no hay cómo bajarla.
                }
            },
            etiqueta = "descargar-actualizacion",
        )
    }
}
