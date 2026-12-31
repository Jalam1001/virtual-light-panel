package io.github.jalam1001.vlp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jalam1001.vlp.data.LuxRecordings
import io.github.jalam1001.vlp.ui.theme.Accent
import io.github.jalam1001.vlp.ui.theme.Line
import io.github.jalam1001.vlp.ui.theme.Muted
import io.github.jalam1001.vlp.ui.theme.Ok
import io.github.jalam1001.vlp.ui.theme.Panel2
import io.github.jalam1001.vlp.ui.theme.Warn
import io.github.jalam1001.vlp.ui.theme.Bg
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** v0.6.0: the Lux Meter section (Measure, Source, Recordings, Settings), built on Pocket Lux Meter. */
@Composable
fun LuxMeterScreen(act: MainActivity) {
    val lx = act.lux
    // Redraw at least twice a second while measuring, for the run time and average.
    LaunchedEffect(lx.measuring) { while (lx.measuring) { kotlinx.coroutines.delay(500); lx.touch() } }
    val view = LocalView.current
    DisposableEffect(lx.measuring, lx.keepScreenOn) {
        view.keepScreenOn = lx.measuring && lx.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    val redraw = lx.version
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.size(0.dp).testTag("lx-redraw-$redraw"))
        SubTabs(listOf("measure" to "Measure", "source" to "Source", "recordings" to "Recordings", "settings" to "Settings"), act.luxSub, "lux") { act.luxSub = it }
        lx.message?.let { Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Note(it, Warn, modifier = Modifier.testTag("lx-msg")) } }
        Box(Modifier.weight(1f)) {
            when (act.luxSub) {
                "source" -> LuxSourceTab(act)
                "recordings" -> LuxRecordingsTab(act)
                "settings" -> LuxSettingsTab(act)
                else -> LuxMeasureTab(act)
            }
        }
    }
}

@Composable
private fun Pane(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("lux-scroll"), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
}

@Composable
fun LuxMeasureTab(act: MainActivity) {
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    if (wide) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { LiveCard(act, big = true); StatsCard(act) }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { GraphCard(act, 250); UseCard(act) }
        }
    } else Pane { LiveCard(act, big = false); GraphCard(act, 210); StatsCard(act); UseCard(act) }
}

@Composable
private fun LiveCard(act: MainActivity, big: Boolean) {
    val lx = act.lux
    if (lx.version < 0) return
    VCard {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val shown = if (lx.count > 0) lx.lux() else Double.NaN
            Text(LuxState.fmtLux(shown), fontSize = if (big) 110.sp else 84.sp, fontWeight = FontWeight.Bold, lineHeight = if (big) 116.sp else 90.sp, modifier = Modifier.testTag("lx-lux"))
            Text("lux", style = MaterialTheme.typography.titleLarge, color = Muted)
            if (lx.measuring) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(Ok, CircleShape))
                Text("  Recording · ${LuxState.longTime(lx.coveredSeconds())}", color = Ok, style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("lx-state"))
            } else Text(if (lx.count > 0) "Stopped" else "Ready", color = Muted, style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("lx-state"))
            Text(if (lx.hasSensor) "This ${if (LocalConfiguration.current.smallestScreenWidthDp >= 600) "tablet" else "phone"}'s light sensor" else "This device has no light sensor", style = MaterialTheme.typography.bodyMedium)
            Text(
                if (lx.factor == 1.0) "Not calibrated" else "Factor ×${LuxState.fmtFactor(lx.factor)}",
                color = Color3.badgeText, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.background(Color3.badgeBg, RoundedCornerShape(8.dp)).border(1.dp, Color3.badgeLine, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 4.dp).testTag("lx-badge"),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { act.lux.start() }, enabled = !lx.measuring && lx.hasSensor, modifier = Modifier.weight(1f).height(52.dp).testTag("lx-start")) { Text("Start") }
            Button(onClick = { act.lux.stop() }, enabled = lx.measuring, colors = ButtonDefaults.buttonColors(containerColor = Color3.stopBg, contentColor = Color3.stopText), modifier = Modifier.weight(1f).height(52.dp).testTag("lx-stop")) { Text("Stop") }
            OutlinedButton(onClick = { act.lux.reset() }, modifier = Modifier.weight(1f).height(52.dp).testTag("lx-reset")) { Text("Reset") }
        }
    }
}

@Composable
private fun GraphCard(act: MainActivity, height: Int) {
    val lx = act.lux
    if (lx.version < 0) return
    VCard("Lux over time") {
        LuxGraph(lx.graph, lx.graphEnd(), Modifier.fillMaxWidth().height(height.dp).testTag("lx-graph"))
    }
}

@Composable
private fun StatsCard(act: MainActivity) {
    val lx = act.lux
    if (lx.version < 0) return
    val n = lx.count > 0 || lx.coveredSeconds() > 0
    VCard("This session") {
        ValueRow("Minimum", if (n) "${LuxState.fmtLux(lx.minLux())} lx" else "–", valueTag = "lx-min")
        HorizontalDivider(color = Line)
        ValueRow("Maximum", if (n) "${LuxState.fmtLux(lx.maxLux())} lx" else "–", valueTag = "lx-max")
        HorizontalDivider(color = Line)
        val avg = lx.averageLux()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Average (time-weighted)", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 16.dp))
            Text(if (avg.isFinite()) "${LuxState.fmtLux(avg)} lx" else "–", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Accent, modifier = Modifier.testTag("lx-avg"))
        }
        HorizontalDivider(color = Line)
        val vh = lx.luxHours()
        ValueRow("Lux-hours", if (n) "${if (vh < 100) String.format(Locale.US, "%.2f", vh) else String.format(Locale.US, "%.1f", vh)} lx·h" else "–", valueTag = "lx-hours")
        HorizontalDivider(color = Line)
        ValueRow("Run time", LuxState.longTime(lx.coveredSeconds()), valueTag = "lx-time")
        HorizontalDivider(color = Line)
        ValueRow("Readings", "${String.format(Locale.US, "%,d", lx.count)} (shown every ${LuxState.fmtInterval(lx.intervalMs)})", valueTag = "lx-count")
    }
}

@Composable
private fun UseCard(act: MainActivity) {
    val lx = act.lux
    if (lx.version < 0) return
    val avg = lx.averageLux()
    VCard("Use this reading") {
        Button(onClick = { act.useLuxInEstimate() }, enabled = avg.isFinite(), modifier = Modifier.fillMaxWidth().height(54.dp).testTag("lx-use-estimate")) { Text("Use average in Estimate", style = MaterialTheme.typography.titleMedium) }
        OutlinedButton(onClick = { act.saveLuxAsMeasurement() }, enabled = avg.isFinite(), modifier = Modifier.fillMaxWidth().height(54.dp).testTag("lx-use-measure")) { Text("Save as a measurement", style = MaterialTheme.typography.titleMedium) }
        Hint("Estimate turns the average into estimated melanopic EDI (Calibration, Estimate without an instrument). A saved measurement opens the Calibration reading form with the lux filled in and this device's light sensor marked uncalibrated; you check it and tap Save.")
    }
}

@Composable
fun LuxSourceTab(act: MainActivity) {
    val lx = act.lux
    if (lx.version < 0) return
    val info = lx.sensorInfo()
    Pane {
        VCard("Light source") {
            Row(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(12.dp)).border(1.5.dp, if (info != null) Accent else Line, RoundedCornerShape(12.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = info != null, onClick = {}, enabled = info != null)
                Column(Modifier.padding(start = 8.dp)) {
                    Text("This device's light sensor", style = MaterialTheme.typography.titleMedium)
                    Text(if (info != null) "Found and working" else "Not found on this device", color = if (info != null) Ok else Warn, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("lx-sensor-state"))
                }
            }
            Text("The sensor sits at the top front of most phones and tablets, next to the front camera. Face the screen toward the light you want to measure.", style = MaterialTheme.typography.bodyMedium)
        }
        if (info != null) VCard("Sensor details") {
            ValueRow("Name", info.name, valueTag = "lx-sensor-name")
            ValueRow("Maker", info.vendor)
            ValueRow("Range", "0 to ${LuxState.fmtLux(info.maxRange.toDouble())} lx")
            ValueRow("Resolution", "${LuxCsvNum(info.resolution.toDouble())} lx")
            ValueRow("Power", "${LuxCsvNum(info.powerMa.toDouble())} mA")
            ValueRow("Reports", info.reporting)
            Hint("A sensor that only reports changes may give few readings under steady light. The app keeps the last value between reports, as Pocket Lux Meter does.")
        } else Note("This device has no light sensor, so Measure stays off. Calibration, Estimate without an instrument still takes a typed lux value.", modifier = Modifier.testTag("lx-nosensor"))
    }
}

private fun LuxCsvNum(v: Double): String = io.github.jalam1001.vlp.data.LuxCsv.number(v)

@Composable
fun LuxRecordingsTab(act: MainActivity) {
    val lx = act.lux
    var list by remember { mutableStateOf(lx.recordings.list()) }
    LaunchedEffect(lx.version) { list = lx.recordings.list() }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf("") }
    Pane {
        VCard("Saved sessions (${list.size})") {
            if (list.isEmpty()) Hint("No recordings yet. With Settings, Save each session on, every session you stop is kept here.")
            list.forEach { r ->
                Column(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(12.dp)).border(1.dp, Line, RoundedCornerShape(12.dp)).padding(14.dp).testTag("lx-rec"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.started)), style = MaterialTheme.typography.titleMedium)
                    Text("${LuxState.longTime(r.seconds)} · avg ${LuxState.fmtLux(r.average)} lx · max ${LuxState.fmtLux(r.max)} lx", color = Muted, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { act.shareLuxRecording(r.name) }, modifier = Modifier.weight(1f).testTag("lx-share")) { Text("Share") }
                        OutlinedButton(onClick = { saved = act.saveLuxRecording(r.name) }, modifier = Modifier.weight(1f).testTag("lx-savefile")) { Text("Save file") }
                        Button(onClick = { confirmDelete = r.name }, colors = ButtonDefaults.buttonColors(containerColor = Color3.stopBg, contentColor = Color3.stopText), modifier = Modifier.weight(1f).testTag("lx-delete")) { Text("Delete") }
                    }
                }
            }
        }
        VCard {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { saved = list.mapNotNull { act.saveLuxRecording(it.name).takeIf { s -> s.startsWith("Saved") } }.size.let { n -> if (n == 0) "Nothing was saved." else "Saved $n file${if (n == 1) "" else "s"} to ${LuxRecordings.FOLDER}." } }, enabled = list.isNotEmpty(), modifier = Modifier.weight(1f).height(50.dp).testTag("lx-saveall")) { Text("Save all as CSV") }
                Button(onClick = { confirmAll = true }, enabled = list.isNotEmpty(), colors = ButtonDefaults.buttonColors(containerColor = Color3.stopBg, contentColor = Color3.stopText), modifier = Modifier.weight(1f).height(50.dp).testTag("lx-delall")) { Text("Delete all…") }
            }
            if (saved.isNotEmpty()) Text(saved, color = Ok, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("lx-saved"))
            Hint("Delete all asks once more before anything is removed. Save file puts the CSV in ${LuxRecordings.FOLDER}. The CSV columns are the same as Pocket Lux Meter's, plus a column that names the source.")
        }
    }
    confirmDelete?.let { name ->
        AlertDialog(onDismissRequest = { confirmDelete = null }, title = { Text("Delete this recording?") }, text = { Text("It cannot be brought back.") },
            confirmButton = { TextButton(onClick = { lx.recordings.delete(name); confirmDelete = null; list = lx.recordings.list() }, modifier = Modifier.testTag("lx-delete-yes")) { Text("Delete", color = Warn) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep it") } })
    }
    if (confirmAll) AlertDialog(onDismissRequest = { confirmAll = false }, title = { Text("Delete all recordings?") }, text = { Text("All ${list.size} Lux Meter recordings in this app will be removed. They cannot be brought back.") },
        confirmButton = { TextButton(onClick = { lx.recordings.deleteAll(); confirmAll = false; list = lx.recordings.list() }, modifier = Modifier.testTag("lx-delall-yes")) { Text("Delete all", color = Warn) } },
        dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Keep them") } })
}

@Composable
fun LuxSettingsTab(act: MainActivity) {
    val lx = act.lux
    if (lx.version < 0) return
    var factorText by remember { mutableStateOf(LuxState.fmtFactor(lx.factor)) }
    var factorMsg by remember { mutableStateOf("") }
    Pane {
        VCard("Recording") {
            Choice("Recording interval", lx.intervals.map { it.toString() to LuxState.fmtInterval(it) }, lx.intervalMs.toString(), "lx-interval") { lx.setInterval(it.toLong()) }
            Hint("Choices: ${lx.intervals.joinToString(", ") { LuxState.fmtInterval(it) }}")
            SwitchRow("Save each session", lx.saveSessions, "lx-save") { lx.setSave(it) }
            SwitchRow("Keep the screen on", lx.keepScreenOn, "lx-wake") { lx.setKeepScreenOn(it) }
            if (lx.measuring) Note("Stop measuring to change these settings.", Warn, modifier = Modifier.testTag("lx-lockmsg"))
        }
        VCard("Calibration factor") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(factorText, { factorText = it.take(12) }, singleLine = true, enabled = !lx.measuring, modifier = Modifier.width(120.dp).testTag("lx-factor"))
                Button(onClick = {
                    val v = factorText.replace(',', '.').trim().toDoubleOrNull()
                    factorMsg = if (v != null && lx.setFactor(v)) "" else if (lx.measuring) "Stop measuring first." else "The calibration factor must be a number from 0.01 to 100."
                    if (factorMsg.isNotEmpty()) factorText = LuxState.fmtFactor(lx.factor)
                }, enabled = !lx.measuring, modifier = Modifier.height(52.dp).testTag("lx-applyf")) { Text("Apply") }
                OutlinedButton(onClick = { lx.setFactor(1.0); factorText = "1"; factorMsg = "" }, enabled = !lx.measuring, modifier = Modifier.height(52.dp).testTag("lx-resetf")) { Text("Use 1.0") }
            }
            if (factorMsg.isNotEmpty()) Text(factorMsg, color = Warn, modifier = Modifier.testTag("lx-factor-msg"))
            Text("Shown lux = sensor lux × factor (0.01 to 100). Leave it at 1.0 unless you have compared this device with a calibrated lux meter: factor = meter reading ÷ this app's reading.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Step graph of shown lux against elapsed time (a value holds until the next reading). */
@Composable
fun LuxGraph(buf: LuxSamples, endSeconds: Double, modifier: Modifier) {
    Canvas(modifier.background(Bg, RoundedCornerShape(10.dp)).border(1.dp, Line, RoundedCornerShape(10.dp))) {
        val dens = density
        val l = 52f * dens; val r = 16f * dens; val t = 12f * dens; val b = 28f * dens
        val pw = size.width - l - r; val ph = size.height - t - b
        var vmax = 0.0
        for (i in 0 until buf.size) vmax = max(vmax, buf.value(i).toDouble())
        val top = niceTop(vmax)
        val tEnd = maxOf(endSeconds, if (buf.size > 0) buf.time(buf.size - 1) else 0.0, 10.0)
        fun x(s: Double) = (l + s / tEnd * pw).toFloat()
        fun y(v: Double) = (t + ph - v / top * ph).toFloat()
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.rgb(0xE9, 0xED, 0xF2); textSize = 13f * dens; isAntiAlias = true }
        for (i in 0..4) {
            val v = top * i / 4; val yy = y(v)
            drawLine(Line, Offset(l, yy), Offset(l + pw, yy), strokeWidth = 1f * dens)
            paint.textAlign = android.graphics.Paint.Align.RIGHT
            drawContext.canvas.nativeCanvas.drawText(fmtAxis(v), l - 6f * dens, yy + 4f * dens, paint)
        }
        val step = niceStep(tEnd)
        var s = 0.0
        while (s <= tEnd + 1e-9) {
            val xx = x(s)
            paint.textAlign = if (xx > l + pw - 24f * dens) android.graphics.Paint.Align.RIGHT else if (s == 0.0) android.graphics.Paint.Align.LEFT else android.graphics.Paint.Align.CENTER
            drawContext.canvas.nativeCanvas.drawText(clockText(s), if (xx > l + pw - 24f * dens) l + pw else xx, t + ph + 18f * dens, paint)
            s += step
        }
        drawLine(Muted, Offset(l, t), Offset(l, t + ph), strokeWidth = 2f * dens)
        drawLine(Muted, Offset(l, t + ph), Offset(l + pw, t + ph), strokeWidth = 2f * dens)
        if (buf.size == 0) return@Canvas
        val p = Path()
        for (i in 0 until buf.size) {
            val xx = x(buf.time(i)); val yy = y(buf.value(i).toDouble())
            if (i == 0 || buf.breakBefore(i)) p.moveTo(xx, yy) else { p.lineTo(xx, y(buf.value(i - 1).toDouble())); p.lineTo(xx, yy) }
        }
        drawPath(p, Accent, style = Stroke(width = 3f * dens))
        val n = buf.size - 1
        drawCircle(Accent, 4.5f * dens, Offset(x(buf.time(n)), y(buf.value(n).toDouble())))
    }
}

private fun niceTop(v: Double): Double {
    if (v <= 0.0) return 100.0
    val p = 10.0.pow(floor(log10(v)))
    for (m in listOf(1.0, 2.0, 2.5, 5.0, 10.0)) if (m * p >= v * 1.05) return m * p
    return 10 * p
}
private fun niceStep(t: Double): Double { for (s in listOf(5.0, 10.0, 15.0, 30.0, 60.0, 120.0, 300.0, 600.0, 900.0, 1800.0, 3600.0, 7200.0, 14400.0)) if (t / s <= 5) return s; return 28800.0 }
private fun fmtAxis(v: Double): String = if (v >= 10000) "${(v / 1000).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }}k" else (Math.round(v * 10) / 10.0).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
private fun clockText(sec: Double): String {
    val s = sec.toLong().coerceAtLeast(0)
    val h = s / 3600; val m = (s / 60) % 60; val r = s % 60
    return if (h > 0) "$h:${"%02d".format(m)}:${"%02d".format(r)}" else "$m:${"%02d".format(r)}"
}

/** Badge and stop-button colours, the same as the web app's. */
object Color3 {
    val badgeBg = androidx.compose.ui.graphics.Color(0xFF3A2A10)
    val badgeLine = androidx.compose.ui.graphics.Color(0xFFA8741F)
    val badgeText = androidx.compose.ui.graphics.Color(0xFFFFE2B0)
    val stopBg = androidx.compose.ui.graphics.Color(0xFF3A1D14)
    val stopText = androidx.compose.ui.graphics.Color(0xFFFFD7C9)
}
