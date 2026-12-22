package io.github.neflim.mezcladora.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.neflim.mezcladora.nucleo.nivelVisible
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/** Un canal de la consola: la columna entera es el deslizador, y abajo su nombre y «Silenciar». */
@Composable
fun Canal(
    id: String,
    nombre: String,
    valor: Float,
    silencio: Boolean,
    nivel: () -> Float,
    ancho: Dp,
    alMover: (Float) -> Unit,
    alSoltar: () -> Unit,
    alSilenciar: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** 1 para las apps (0 a 100) y 2 para Discord (0 a 200, con una raya en 100). */
    maximo: Float = 1f,
    principal: Boolean = false,
    renglones: Int = 2,
    arriba: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier.width(ancho).fillMaxHeight().testTag("app-$id"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        arriba?.invoke()
        Deslizador(id, nombre, valor, maximo, silencio, principal, nivel, alMover, alSoltar, alSilenciar, Modifier.weight(1f))
        // El mismo alto para todos, así los botones quedan en línea aunque un nombre ocupe dos renglones.
        val altoNombre = with(LocalDensity.current) { 19.sp.toDp() * renglones } + 2.dp
        Box(Modifier.fillMaxWidth().height(altoNombre), contentAlignment = Alignment.Center) {
            TextoQueEntra(nombre, 16.sp, peso = FontWeight.SemiBold, renglones = renglones)
        }
        BotonSilenciar(id, nombre, silencio) { alSilenciar(!silencio) }
    }
}

@Composable
private fun BotonSilenciar(id: String, nombre: String, silencio: Boolean, alTocar: () -> Unit) {
    val tinta = if (silencio) paleta.sobreSilencio else paleta.texto
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (silencio) paleta.silencio else paleta.panel)
            .clickable(role = Role.Button, onClick = alTocar)
            .testTag("silencio-$id")
            .semantics {
                contentDescription = if (silencio) "Activar el sonido de $nombre" else "Silenciar $nombre"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Icon(if (silencio) Iconos.Silencio else Iconos.Sonido, null, Modifier.size(24.dp), tint = tinta)
        TextoQueEntra(if (silencio) "En silencio" else "Silenciar", 14.sp, color = tinta, peso = FontWeight.Medium)
    }
}

@Composable
private fun Deslizador(
    id: String,
    nombre: String,
    valor: Float,
    maximo: Float,
    silencio: Boolean,
    principal: Boolean,
    nivel: () -> Float,
    alMover: (Float) -> Unit,
    alSoltar: () -> Unit,
    alSilenciar: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val p = paleta
    val relleno = when {
        silencio -> p.columnaSilencio
        principal -> p.principal
        else -> p.columna
    }
    val sobreRelleno = if (principal && !silencio) p.sobrePrincipal else p.texto
    val medidor = rememberTextMeasurer()
    val numero = (valor * 100).roundToInt()
    val estilo = TextStyle(fontFamily = Rubik, fontSize = 25.sp, fontWeight = FontWeight.Bold)
    val sonando = nivelAnimado(silencio, nivel)

    val actual by rememberUpdatedState(valor)
    val callado by rememberUpdatedState(silencio)
    val mover by rememberUpdatedState(alMover)
    val soltar by rememberUpdatedState(alSoltar)
    val silenciar by rememberUpdatedState(alSilenciar)

    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .testTag("volumen-$id")
            .semantics {
                contentDescription = "Volumen de $nombre"
                stateDescription = if (silencio) "$numero, en silencio" else "$numero"
                progressBarRangeInfo = ProgressBarRangeInfo(valor, 0f..maximo)
                setProgress { pedido ->
                    mover(pedido.coerceIn(0f, maximo))
                    soltar()
                    true
                }
            }
            .pointerInput(maximo) {
                awaitEachGesture {
                    val dedo = awaitFirstDown(requireUnconsumed = false)
                    // Primero se mira para dónde va el dedo. Si va más de costado que para arriba o
                    // abajo, el gesto entero es de la lista y la columna no se mueve ni un punto.
                    var recorrido = Offset.Zero
                    while (true) {
                        val cambio = awaitPointerEvent().changes.firstOrNull { it.id == dedo.id }
                        if (cambio == null || !cambio.pressed || cambio.isConsumed) return@awaitEachGesture
                        recorrido += cambio.positionChange()
                        if (recorrido.getDistance() > viewConfiguration.touchSlop) {
                            if (abs(recorrido.x) >= abs(recorrido.y)) return@awaitEachGesture
                            cambio.consume()
                            break
                        }
                    }
                    // De acá en más es de la columna, aunque el dedo se vaya de costado. El volumen
                    // cambia según cuánto se mueve el dedo: tocar en cualquier parte nunca pega un salto.
                    val inicial = actual
                    var crudo = inicial
                    var ultimo = redondo(inicial)
                    try {
                        while (true) {
                            val cambio = awaitPointerEvent().changes.firstOrNull { it.id == dedo.id }
                            if (cambio == null || !cambio.pressed) break
                            crudo = (crudo - cambio.positionChange().y / size.height * maximo).coerceIn(0f, maximo)
                            cambio.consume()
                            val nuevo = conIman(redondo(crudo), maximo)
                            if (nuevo != ultimo) {
                                ultimo = nuevo
                                mover(nuevo)
                                // Subir algo que está en silencio es querer escucharlo, igual que con
                                // los botones de volumen del celu.
                                if (callado && nuevo > inicial + 0.02f) silenciar(false)
                            }
                        }
                    } finally {
                        soltar()
                    }
                }
            }
            .drawBehind {
                drawRect(p.panel)
                val fraccion = (valor / maximo).coerceIn(0f, 1f)
                val alto = size.height * fraccion
                val tope = size.height - alto
                drawRect(relleno, Offset(0f, tope), Size(size.width, alto))
                // Lo que suena ahora mismo: una barrita finita al costado, que sube hasta el volumen.
                val pie = size.height - 26.dp.toPx()
                val suena = (pie - tope - 12.dp.toPx()) * sonando.value
                if (suena > 4.dp.toPx()) {
                    val fina = 4.dp.toPx()
                    drawRoundRect(
                        sobreRelleno.copy(alpha = 0.5f),
                        Offset(7.dp.toPx(), pie - suena),
                        Size(fina, suena),
                        CornerRadius(fina / 2),
                    )
                }
                if (maximo > 1f) {
                    val y = size.height * (1f - 1f / maximo)
                    val sobre = y > tope
                    drawRect(
                        if (sobre) sobreRelleno.copy(alpha = 0.45f) else p.borde,
                        Offset(0f, y - 1.dp.toPx()),
                        Size(size.width, 2.dp.toPx()),
                    )
                }
                val texto = medidor.measure("$numero", estilo)
                val baseNumero = size.height - 14.dp.toPx() - texto.size.height
                manija(fraccion, tope, baseNumero, sobreRelleno, p.texto)
                // El número va siempre abajo. Donde lo tapa lo relleno usa un color y donde no, el otro.
                val lugar = Offset((size.width - texto.size.width) / 2f, baseNumero)
                clipRect(bottom = tope) { drawText(texto, p.texto, lugar) }
                clipRect(top = tope) { drawText(texto, sobreRelleno, lugar) }
            },
    )
}

/** Lo que suena ahora (0 a 1), suavizado. Llega 10 veces por segundo: solo se vuelve a dibujar, sin rearmar nada. */
@Composable
fun nivelAnimado(silencio: Boolean, nivel: () -> Float): State<Float> {
    val leer by rememberUpdatedState(nivel)
    val animado = remember { Animatable(0f) }
    LaunchedEffect(silencio) {
        snapshotFlow { if (silencio) 0f else nivelVisible(leer()) }.collectLatest { animado.animateTo(it, tween(90)) }
    }
    return animado.asState()
}

/** La rayita de donde «se agarra». Con el volumen muy bajo queda arriba del número, sin taparlo. */
private fun DrawScope.manija(fraccion: Float, tope: Float, baseNumero: Float, adentro: Color, afuera: Color) {
    val grosor = 8.dp.toPx()
    val bajada = (8f + fraccion * 16f).dp.toPx()
    val y = minOf(tope + bajada - grosor, baseNumero - grosor - 4.dp.toPx())
    drawRoundRect(
        if (y >= tope) adentro else afuera,
        Offset(size.width * 0.21f, y),
        Size(size.width * 0.58f, grosor),
        CornerRadius(grosor / 2),
    )
}

private fun redondo(valor: Float) = (valor * 100).roundToInt() / 100f

/** En Discord, cerca del 100 se queda en 100: es el volumen normal y tiene que ser fácil volver. */
private fun conIman(valor: Float, maximo: Float) = if (maximo > 1f && abs(valor - 1f) <= 0.03f) 1f else valor

/** Un texto centrado que se achica un poco (nunca a menos de 14 sp) antes de cortarse. */
@Composable
fun TextoQueEntra(
    texto: String,
    tamano: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = paleta.texto,
    peso: FontWeight = FontWeight.Normal,
    renglones: Int = 1,
) {
    BasicText(
        texto,
        modifier,
        style = TextStyle(
            color = color,
            fontFamily = Rubik,
            fontSize = tamano,
            fontWeight = peso,
            textAlign = TextAlign.Center,
            lineHeight = 1.18.em,
        ),
        maxLines = renglones,
        overflow = TextOverflow.Ellipsis,
        autoSize = if (tamano > 14.sp) TextAutoSize.StepBased(14.sp, tamano, 0.5.sp) else null,
    )
}

/** El espacio a cada costado de la lista de columnas. */
val MARGEN = 16.dp

/** Cuánto mide cada columna para que entren [quiere] y asome la siguiente. */
fun anchoDeColumna(disponible: Dp, cantidad: Int, letra: Float, quiere: Int, hueco: Dp, asoma: Dp = 14.dp): Dp {
    // «En silencio» tiene que entrar entero, también con letra grande.
    val minimo = 73.dp * letra
    fun ancho(n: Int) =
        if (cantidad > n) (disponible - MARGEN - hueco * n - asoma) / n else (disponible - MARGEN * 2 - hueco * (n - 1)) / n
    var n = if (cantidad in 3 until quiere) cantidad else quiere
    while (n > 1 && ancho(n) < minimo) n--
    while (ancho(n) > 124.dp * maxOf(1f, letra)) n++
    return ancho(n)
}
