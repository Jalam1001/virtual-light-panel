package io.github.jalam1001.vlp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jalam1001.vlp.data.fmtNum
import io.github.jalam1001.vlp.ui.theme.Line
import io.github.jalam1001.vlp.ui.theme.Muted
import io.github.jalam1001.vlp.ui.theme.Panel
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

/*
 * Charts for the calibration dashboard, the same forms as the web app's
 * web/js/charts.js: measured points joined by straight lines (nothing fitted
 * or extrapolated), ±1 SD error bars, one y axis, a tap shows a point's
 * value, and every chart has a data table.
 */

val TARGET_COLORS = mapOf(
    "red" to Color(0xFFEB6263), "green" to Color(0xFF0AAC23), "blue" to Color(0xFF338CED), "cyan" to Color(0xFF00A888),
    "amber" to Color(0xFFD28E05), "white" to Color(0xFFD9DEE5), "custom" to Color(0xFFE24D8B),
)
val SLOTS = listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B, 0xFF0AAC23, 0xFF9887EF, 0xFFEB6263).map { Color(it) }

data class ChartPoint(val x: Double, val y: Double, val err: Double? = null, val n: Int? = null)
data class ChartSeries(val name: String, val color: Color, val synthetic: Boolean, val points: List<ChartPoint>)
data class Bar(val label: String, val value: Double?, val err: Double? = null, val color: Color = SLOTS[0], val note: String = "")

private fun niceTicks(lo0: Double, hi0: Double, count: Int = 5): List<Double> {
    var lo = lo0; var hi = hi0
    if (!(hi > lo)) { val d = abs(lo).takeIf { it > 0 } ?: 1.0; lo -= d * 0.5; hi += d * 0.5 }
    val span = hi - lo
    val mag = 10.0.pow(floor(log10(span / count)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { span / it <= count + 0.5 }
    val out = mutableListOf<Double>()
    var v = floor(lo / step) * step
    while (v <= hi + step * 0.5) { out += (v / step).roundToLong() * step; v += step }
    return out
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LineChart(series: List<ChartSeries>, xLabel: String, yLabel: String, empty: String, note: String = "", tag: String = "chart") {
    val pts = series.flatMap { it.points }
    if (pts.isEmpty()) { Hint(empty, Modifier.testTag("$tag-empty")); return }
    val tm = rememberTextMeasurer()
    var sel by remember(series) { mutableStateOf<Pair<ChartSeries, ChartPoint>?>(null) }
    var table by remember { mutableStateOf(false) }
    val xt = niceTicks(minOf(0.0, pts.minOf { it.x }), pts.maxOf { it.x })
    val yt = niceTicks(minOf(0.0, pts.minOf { it.y - (it.err ?: 0.0) }), pts.maxOf { it.y + (it.err ?: 0.0) })
    Column(Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (series.size > 1 || series.any { it.synthetic }) FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            series.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(18.dp).height(3.dp).background(s.color))
                    Text("  ${s.name}${if (s.synthetic) " · SYNTHETIC" else ""}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(1.7f).testTag("$tag-canvas").pointerInput(series) {
                detectTapGestures { o ->
                    val (l, r, t, b) = frame(size.width.toFloat(), size.height.toFloat())
                    var best: Pair<ChartSeries, ChartPoint>? = null; var bd = Float.MAX_VALUE
                    for (s in series) for (p in s.points) {
                        val px = l + ((p.x - xt.first()) / (xt.last() - xt.first())).toFloat() * (r - l)
                        val py = t + (1 - ((p.y - yt.first()) / (yt.last() - yt.first())).toFloat()) * (b - t)
                        val d = (px - o.x) * (px - o.x) + (py - o.y) * (py - o.y)
                        if (d < bd) { bd = d; best = s to p }
                    }
                    sel = if (bd < 60f * 60f) best else null
                }
            },
        ) {
            val (l, r, t, b) = frame(size.width, size.height)
            fun sx(x: Double) = l + ((x - xt.first()) / (xt.last() - xt.first())).toFloat() * (r - l)
            fun sy(y: Double) = t + (1 - ((y - yt.first()) / (yt.last() - yt.first())).toFloat()) * (b - t)
            for (v in yt) {
                drawLine(Line, Offset(l, sy(v)), Offset(r, sy(v)), 1f)
                label(tm, fmtNum(v, 3), Offset(4f, sy(v) - 8f))
            }
            for (v in xt) label(tm, fmtNum(v, 3), Offset(sx(v) - 10f, b + 6f))
            drawLine(Muted, Offset(l, sy(yt.first())), Offset(r, sy(yt.first())), 1.5f)
            for (s in series) {
                val sorted = s.points.sortedBy { it.x }
                if (sorted.size > 1) {
                    val path = Path().apply { sorted.forEachIndexed { i, p -> if (i == 0) moveTo(sx(p.x), sy(p.y)) else lineTo(sx(p.x), sy(p.y)) } }
                    drawPath(path, s.color, style = Stroke(width = 2.dp.toPx(), pathEffect = if (s.synthetic) PathEffect.dashPathEffect(floatArrayOf(14f, 8f)) else null))
                }
                for (p in sorted) {
                    p.err?.let { e -> drawLine(s.color, Offset(sx(p.x), sy(p.y - e)), Offset(sx(p.x), sy(p.y + e)), 1.5.dp.toPx()) }
                    drawCircle(Panel, 6.dp.toPx(), Offset(sx(p.x), sy(p.y)))
                    drawCircle(s.color, 4.dp.toPx(), Offset(sx(p.x), sy(p.y)))
                }
            }
        }
        Text("$yLabel against $xLabel", style = MaterialTheme.typography.labelSmall, color = Muted)
        sel?.let { (s, p) -> Text("${s.name}${if (s.synthetic) " (SYNTHETIC)" else ""}: ${fmtNum(p.y, 4)}${p.err?.let { " ± ${fmtNum(it, 3)} SD" } ?: ""}${p.n?.let { ", n = $it" } ?: ""} at ${fmtNum(p.x, 4)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("$tag-selected")) }
        if (note.isNotEmpty()) Hint(note)
        TextButton(onClick = { table = !table }, modifier = Modifier.testTag("$tag-table-toggle")) { Text(if (table) "Hide data table" else "Data table") }
        if (table) series.forEach { s -> s.points.forEach { p -> Hint("${s.name}${if (s.synthetic) " (SYNTHETIC)" else ""} · x ${fmtNum(p.x, 4)} · y ${fmtNum(p.y, 5)}${p.err?.let { " · SD ${fmtNum(it, 4)}" } ?: ""}${p.n?.let { " · n $it" } ?: ""}") } }
    }
}

@Composable
fun BarChart(bars: List<Bar>, yLabel: String, empty: String, note: String = "", tag: String = "bars") {
    if (bars.none { it.value != null }) { Hint(empty, Modifier.testTag("$tag-empty")); return }
    val tm = rememberTextMeasurer()
    var sel by remember(bars) { mutableStateOf<Bar?>(null) }
    var table by remember { mutableStateOf(false) }
    val yt = niceTicks(minOf(0.0, bars.minOf { it.value ?: 0.0 }), bars.maxOf { (it.value ?: 0.0) + (it.err ?: 0.0) })
    Column(Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(1.9f).testTag("$tag-canvas").pointerInput(bars) {
                detectTapGestures { o ->
                    val (l, r, _, _) = frame(size.width.toFloat(), size.height.toFloat())
                    val i = ((o.x - l) / ((r - l) / bars.size)).toInt()
                    sel = bars.getOrNull(i)
                }
            },
        ) {
            val (l, r, t, b) = frame(size.width, size.height)
            fun sy(y: Double) = t + (1 - ((y - yt.first()) / (yt.last() - yt.first())).toFloat()) * (b - t)
            for (v in yt) { drawLine(Line, Offset(l, sy(v)), Offset(r, sy(v)), 1f); label(tm, fmtNum(v, 3), Offset(4f, sy(v) - 8f)) }
            val bw = (r - l) / bars.size
            bars.forEachIndexed { i, bar ->
                val v = bar.value ?: 0.0
                val x = l + i * bw + 3f
                val top = sy(maxOf(0.0, v)); val bot = sy(minOf(0.0, v))
                drawRect(bar.color, Offset(x, top), androidx.compose.ui.geometry.Size(bw - 6f, maxOf(1f, bot - top)))
                bar.err?.let { e -> drawLine(Color(0xFFE9EDF2), Offset(x + (bw - 6f) / 2, sy(v - e)), Offset(x + (bw - 6f) / 2, sy(v + e)), 1.5.dp.toPx()) }
                label(tm, bar.label, Offset(x, b + 6f))
            }
        }
        Text(yLabel, style = MaterialTheme.typography.labelSmall, color = Muted)
        sel?.let { Text("${it.label}: ${fmtNum(it.value, 4)}${it.err?.let { e -> " ± ${fmtNum(e, 3)} SD" } ?: ""}${if (it.note.isNotEmpty()) " · ${it.note}" else ""}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("$tag-selected")) }
        if (note.isNotEmpty()) Hint(note)
        TextButton(onClick = { table = !table }) { Text(if (table) "Hide data table" else "Data table") }
        if (table) bars.forEach { Hint("${it.label} · ${fmtNum(it.value, 5)}${it.err?.let { e -> " · SD ${fmtNum(e, 4)}" } ?: ""}${if (it.note.isNotEmpty()) " · ${it.note}" else ""}") }
    }
}

private data class Frame(val l: Float, val r: Float, val t: Float, val b: Float)
private fun frame(w: Float, h: Float) = Frame(w * 0.12f, w - 36f, 10f, h - 40f)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.label(tm: TextMeasurer, s: String, at: Offset) {
    drawText(tm, s, at, style = TextStyle(color = Muted, fontSize = 11.sp))
}

@Suppress("unused")
private fun ceilTo(v: Double) = ceil(v)
