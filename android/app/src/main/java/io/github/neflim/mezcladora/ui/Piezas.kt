package io.github.neflim.mezcladora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Las piezas de Cuentas Claras que usa esta app.

@Composable
fun Tarjeta(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) {
    val forma = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(forma)
            .background(Panel)
            .border(1.dp, Color(0xFF222222), forma)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = contenido,
    )
}

@Composable
fun Titulo(texto: String, modifier: Modifier = Modifier, color: Color = Texto) {
    Text(texto, modifier, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Nota(texto: String, modifier: Modifier = Modifier, color: Color = Gris, centrada: Boolean = false) {
    Text(
        texto,
        modifier,
        color = color,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        textAlign = if (centrada) TextAlign.Center else null,
    )
}

@Composable
fun Campo(
    valor: String,
    alCambiar: (String) -> Unit,
    ayuda: String,
    etiqueta: String,
    modifier: Modifier = Modifier,
    teclado: KeyboardType = KeyboardType.Text,
    alTerminar: (() -> Unit)? = null,
    icono: ImageVector? = null,
) {
    val foco = LocalFocusManager.current
    val forma = RoundedCornerShape(12.dp)
    BasicTextField(
        value = valor,
        onValueChange = alCambiar,
        modifier = modifier.testTag(etiqueta),
        singleLine = true,
        textStyle = TextStyle(color = Texto, fontSize = 16.sp),
        cursorBrush = SolidColor(Texto),
        keyboardOptions = KeyboardOptions(keyboardType = teclado, imeAction = ImeAction.Done),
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
                    .background(Color(0xFF090909))
                    .border(1.dp, Color(0xFF2C2C2C), forma)
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (icono != null) Icon(icono, null, Modifier.size(17.dp), tint = Gris)
                Box(Modifier.weight(1f)) {
                    if (valor.isEmpty()) Text(ayuda, color = Color(0xFF666666), fontSize = 16.sp, maxLines = 1)
                    interior()
                }
            }
        },
    )
}

@Composable
fun BotonPrincipal(texto: String, alTocar: () -> Unit, modifier: Modifier = Modifier, etiqueta: String = texto) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Blanco)
            .clickable(onClick = alTocar)
            .testTag(etiqueta)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(texto, color = Negro, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Boton(texto: String, alTocar: () -> Unit, modifier: Modifier = Modifier, color: Color = Texto) {
    val forma = RoundedCornerShape(12.dp)
    Box(
        modifier
            .clip(forma)
            .background(Color(0xFF191919))
            .border(1.dp, Color(0xFF2C2C2C), forma)
            .clickable(onClick = alTocar)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(texto, color = color, fontSize = 13.sp)
    }
}

@Composable
fun BotonIcono(
    icono: ImageVector,
    descripcion: String,
    alTocar: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFF9A9A9A),
) {
    Box(
        modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = alTocar),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icono, descripcion, Modifier.size(20.dp), tint = color)
    }
}
