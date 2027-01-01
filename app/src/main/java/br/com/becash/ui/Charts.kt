package br.com.becash.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.math.BigInteger

internal data class Series(val name: String, val color: Color, val values: List<BigInteger>)

private val chartHeight = 140.dp

/** Animação de crescimento reiniciada quando os dados mudam. */
@Composable
private fun rememberGrowth(key: Any): Animatable<Float, *> {
    val growth = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { growth.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
    return growth
}

/** Barras agrupadas. Toque em um grupo para ver os valores. Float é usado só para desenhar. */
@Composable
internal fun BarChart(labels: List<String>, series: List<Series>) {
    if (labels.isEmpty()) return
    // Começa no último intervalo com valor, para não destacar um período futuro vazio.
    var selected by remember(labels, series) {
        mutableIntStateOf(
            labels.indices.lastOrNull { i -> series.any { it.values[i].signum() != 0 } } ?: labels.lastIndex,
        )
    }
    val growth = rememberGrowth(series.map { it.values })
    val maximum = series.flatMap { it.values }.maxOfOrNull { it.abs() }?.takeIf { it.signum() > 0 }
        ?: BigInteger.ONE
    val highlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    val baseline = MaterialTheme.colorScheme.outlineVariant
    val index = selected.coerceIn(0, labels.lastIndex)
    val summary = series.joinToString(" · ") { "${it.name} ${money(it.values[index])}" }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("${labels[index]}: $summary", style = MaterialTheme.typography.labelMedium)
        Canvas(
            Modifier.fillMaxWidth().height(chartHeight)
                .semantics { contentDescription = "Gráfico de barras. ${labels[index]}: $summary" }
                .pointerInput(labels.size) {
                    detectTapGestures { selected = (it.x / (size.width.toFloat() / labels.size)).toInt().coerceIn(0, labels.lastIndex) }
                },
        ) {
            val slot = size.width / labels.size
            drawRoundRect(highlight, Offset(slot * index, 0f), Size(slot, size.height), CornerRadius(8.dp.toPx()))
            val gap = 2.dp.toPx()
            val barWidth = ((slot * 0.72f - gap * (series.size - 1)) / series.size).coerceIn(2f, 22.dp.toPx())
            val groupWidth = barWidth * series.size + gap * (series.size - 1)
            series.forEachIndexed { s, item ->
                item.values.forEachIndexed { i, value ->
                    val ratio = value.abs().toFloat() / maximum.toFloat()
                    val height = (size.height - 4.dp.toPx()) * ratio * growth.value
                    if (height > 0f) {
                        drawRoundRect(
                            item.color,
                            Offset(slot * i + (slot - groupWidth) / 2 + s * (barWidth + gap), size.height - height),
                            Size(barWidth, height),
                            CornerRadius(4.dp.toPx()),
                        )
                    }
                }
            }
            drawLine(baseline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        }
        AxisLabels(labels)
        if (series.size > 1) Legend(series.map { it.name to it.color })
    }
}

/** Linha de evolução (saldos, reservas, cotações). Aceita valores negativos. */
@Composable
internal fun LineChart(
    labels: List<String>,
    values: List<Float>,
    describe: (Int) -> String,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    if (labels.isEmpty() || values.size != labels.size) return
    var selected by remember(labels, values) { mutableIntStateOf(values.lastIndex) }
    val growth = rememberGrowth(values)
    val index = selected.coerceIn(0, values.lastIndex)
    val zero = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surface
    val high = values.max()
    val low = values.min()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("${labels[index]}: ${describe(index)}", style = MaterialTheme.typography.labelMedium)
        Canvas(
            Modifier.fillMaxWidth().height(chartHeight)
                .semantics { contentDescription = "Gráfico de linha. ${labels[index]}: ${describe(index)}" }
                .pointerInput(values.size) {
                    detectTapGestures { selected = (it.x / (size.width.toFloat() / values.size)).toInt().coerceIn(0, values.lastIndex) }
                },
        ) {
            // Inclui o zero para a linha não exagerar pequenas variações de saldo.
            val top = maxOf(high, 0f)
            val bottom = minOf(low, 0f)
            val range = (top - bottom).takeIf { it > 0f } ?: 1f
            val padding = 6.dp.toPx()
            val slot = size.width / values.size
            fun point(i: Int) = Offset(
                slot * i + slot / 2,
                padding + (size.height - 2 * padding) * (1f - (values[i] - bottom) / range),
            )
            val zeroY = padding + (size.height - 2 * padding) * (1f - (0f - bottom) / range)
            drawLine(zero, Offset(0f, zeroY), Offset(size.width, zeroY), 1.dp.toPx())
            val path = Path().apply {
                values.indices.forEach { i -> point(i).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
            }
            val area = Path().apply {
                addPath(path)
                lineTo(point(values.lastIndex).x, zeroY)
                lineTo(point(0).x, zeroY)
                close()
            }
            drawPath(area, color.copy(alpha = 0.12f * growth.value))
            drawPath(path, color.copy(alpha = growth.value), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(color, 5.dp.toPx(), point(index))
            drawCircle(surface, 2.5.dp.toPx(), point(index))
        }
        AxisLabels(labels)
    }
}

@Composable
private fun AxisLabels(labels: List<String>) {
    val step = (labels.size + 5) / 6
    Row(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            Text(
                if (index % step == 0) label else "",
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
        }
    }
}

@Composable
private fun Legend(items: List<Pair<String, Color>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { (name, color) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(8.dp).background(color, CircleShape))
                Text(name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Barra horizontal proporcional, usada nas categorias e nos objetivos. */
@Composable
internal fun RatioBar(ratio: Float, color: Color = MaterialTheme.colorScheme.primary) {
    val growth = rememberGrowth(ratio)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = radius)
        val width = size.width * ratio.coerceIn(0f, 1f) * growth.value
        if (width > 0f) drawRoundRect(color, size = Size(maxOf(width, size.height), size.height), cornerRadius = radius)
    }
}
