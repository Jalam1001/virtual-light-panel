package io.github.jalam1001.vlp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.jalam1001.vlp.BuildConfig
import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.data.Calc
import io.github.jalam1001.vlp.data.Conditions
import io.github.jalam1001.vlp.data.DeviceProfile
import io.github.jalam1001.vlp.data.LightRecord
import io.github.jalam1001.vlp.data.MeasureFiles
import io.github.jalam1001.vlp.data.MeasureModel
import io.github.jalam1001.vlp.data.Measurement
import io.github.jalam1001.vlp.data.Profiles
import io.github.jalam1001.vlp.data.Reading
import io.github.jalam1001.vlp.data.Series
import io.github.jalam1001.vlp.data.fmtNum
import io.github.jalam1001.vlp.data.jsNum
import io.github.jalam1001.vlp.session.SessionActivity
import io.github.jalam1001.vlp.ui.theme.Accent
import io.github.jalam1001.vlp.ui.theme.Bg
import io.github.jalam1001.vlp.ui.theme.Line
import io.github.jalam1001.vlp.ui.theme.Muted
import io.github.jalam1001.vlp.ui.theme.Panel2
import io.github.jalam1001.vlp.ui.theme.Warn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val stampFmt = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault())
private val QUANTITY_CHOICES = MeasureModel.QUANTITIES.filterKeys { it != "other" }.map { (k, v) -> k to v.first }
private fun qName(q: String) = MeasureModel.QUANTITIES[q]?.first ?: q
private fun qUnit(q: String) = if (q == "irradiance") "mW/cm2" else MeasureModel.QUANTITIES[q]?.second ?: ""

@Composable
fun ExperimentsScreen(act: MainActivity, st: MainState) {
    Column(Modifier.fillMaxSize()) {
        SubTabs(listOf("dashboard" to "Dashboard", "measurements" to "Measurements", "compare" to "Compare devices", "files" to "Import and export", "records" to "Session records"), act.expSub, "exp") { act.expSub = it }
        Box(Modifier.weight(1f)) {
            when (act.expSub) {
                "measurements" -> MeasurementsTab(act)
                "compare" -> CompareTab(act)
                "files" -> FilesTab(act)
                "records" -> RecordsTab(act, st)
                else -> DashboardTab(act)
            }
        }
    }
}

/** The longest series of each light keeps the light's own colour; any other series of that light takes the categorical slots in order. */
private fun chartSeries(s: List<Series>): List<ChartSeries> {
    val main = s.indices.groupBy { s[it].target }.mapValues { (_, ix) -> ix.maxBy { s[it].points.size } }
    var k = 0
    return s.mapIndexed { i, x ->
        val c = if (main[x.target] == i) TARGET_COLORS[x.target] else null
        ChartSeries(x.name, c ?: SLOTS[k++ % SLOTS.size], x.synthetic, x.points.map { ChartPoint(it.x, it.y, it.err, it.n) })
    }
}

@Composable
private fun ScrollCol(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
}

/** Status text for an unavailable calculation, from data/schemas/calc-status.json. */
@Composable
fun rememberCalcTexts(act: MainActivity) = remember { MeasureState.calcTexts(act) }

fun statusText(texts: org.json.JSONObject, code: Int): String = texts.optJSONObject("status")?.optString(code.toString())?.ifEmpty { null } ?: "Unavailable (code $code)"
fun calcName(texts: org.json.JSONObject, code: Int): String = texts.optJSONObject("calculations")?.optJSONObject(code.toString())?.optString("name")?.ifEmpty { null } ?: "Calculation $code"

// ---------- dashboard ----------

@Composable
fun DashboardTab(act: MainActivity) {
    val ms = act.mstate
    var pid by remember { mutableStateOf(ms.extras.profileId) }
    var quantity by remember { mutableStateOf("illuminance") }
    var brightDistance by remember { mutableStateOf<Double?>(null) }
    var distLevel by remember { mutableStateOf<Double?>(null) }
    var specId by remember { mutableStateOf<String?>(null) }
    val p = ms.profile(pid) ?: ms.profiles.firstOrNull() ?: return
    val mine = ms.measurements.filter { it.profileId == p.id }
    val stt = Profiles.status(p, ms.measurements)
    ScrollCol {
        VCard("Calibration dashboard") {
            Choice("Device", ms.profiles.map { it.id to it.name }, p.id, "d-profile") { pid = it; specId = null; brightDistance = null; distLevel = null }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusBadge(stt.status, Modifier.testTag("d-status"))
                Text("${plural(stt.genuine, "genuine measurement")} · ${stt.synthetic} synthetic fixture(s), not counted", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("d-counts"))
            }
            if (mine.any { it.synthetic }) Note("This dashboard includes SYNTHETIC test fixtures. They are made-up numbers for testing, not measurements of any device.", Warn, Modifier.testTag("d-synthetic"))
            Choice("Quantity", QUANTITY_CHOICES, quantity, "d-quantity") { quantity = it }
        }
        val distances = mine.mapNotNull { it.geometry.distanceCm }.distinct().sorted()
        val levels = mine.mapNotNull { it.stimulus.hardwareBrightness }.distinct().sorted()
        val bd = brightDistance?.takeIf { it in distances } ?: distances.firstOrNull()
        VCard("Response against brightness") {
            if (distances.isNotEmpty()) Choice("At distance", distances.map { jsNum(it) to "at ${jsNum(it)} cm" }, jsNum(bd!!), "d-bright-distance") { v -> brightDistance = v.toDouble() }
            val s = if (bd == null) emptyList() else Calc.responseSeries(mine, quantity, "brightness", fixedDistance = bd)
            LineChart(chartSeries(s), "Hardware brightness setting (%)", "${qName(quantity)} (${qUnit(quantity)})", "No measurements with a recorded brightness setting yet.", "Points are means of the repeated readings; bars are ±1 SD. Lines join measured points only.", "d-bright")
        }
        VCard("Response against distance") {
            Choice("Brightness", listOf("any" to "each brightness setting separately") + levels.map { jsNum(it) to "brightness ${pct(it)}" }, distLevel?.let { jsNum(it) } ?: "any", "d-dist-level") { v -> distLevel = v.toDoubleOrNull() }
            val s = if (distLevel != null) Calc.responseSeries(mine, quantity, "distance", fixedBrightness = distLevel) else {
                // One series per light, instrument and brightness setting, so points at one distance but different brightness are not joined.
                val groups = mine.map { it.stimulus.hardwareBrightness }.distinct().sortedBy { it ?: -1.0 }
                groups.flatMap { g ->
                    Calc.responseSeries(mine.filter { it.stimulus.hardwareBrightness == g }, quantity, "distance").map { x ->
                        if (groups.size > 1) x.copy(name = "${x.name} · ${g?.let { "brightness ${pct(it)}" } ?: "brightness not recorded"}") else x
                    }
                }
            }
            LineChart(chartSeries(s), "Measurement distance (cm)", "${qName(quantity)} (${qUnit(quantity)})", "No measurements at recorded distances yet.", "No inverse-square law is assumed: a display is an extended source. Lines join measured points only.", "d-dist")
            val fits = s.mapNotNull { x -> Calc.distanceExponent(x.points)?.let { x to it } }
            Hint(if (fits.isEmpty()) "A falloff exponent is shown once a series has three or more distances."
                else "Fitted from the measured points only (descriptive, not a model): " + fits.joinToString("; ") { (x, f) -> "${x.name}: falls as distance^${fmtNum(f.slope, 3)} (R² ${fmtNum(f.r2, 3)}, ${f.n} points)" } + ". Inverse square would be distance^-2.",
                Modifier.testTag("d-fit"))
        }
        VCard("Spectral channels") {
            val spec = mine.filter { it.as7341 != null || it.spectrum != null }
            val sm = spec.firstOrNull { it.id == specId } ?: spec.firstOrNull()
            if (spec.isNotEmpty()) Choice("Measurement", spec.map { it.id to "${fmtWhen(it.createdAt)} · ${Conditions.text(it)}${if (it.synthetic) " · SYNTHETIC" else ""}" }, sm!!.id, "d-spec-m") { specId = it }
            when {
                sm == null -> Hint("No measurement with a spectrum or AS7341 counts yet.", Modifier.testTag("d-spec-empty"))
                sm.as7341 != null -> {
                    val ch = Calc.as7341(sm)!!
                    val basic = ch.all { it.basic != null }
                    BarChart(ch.mapIndexed { i, c -> Bar(c.channel, if (basic) c.basic else c.rawMean, c.rawSd?.takeIf { !basic }, SLOTS[i % SLOTS.size], "${c.centreNm?.let { "about $it nm, " } ?: ""}${if (c.saturated) "SATURATED, " else ""}n = ${c.n}") },
                        if (basic) "Basic counts (relative)" else "Raw counts (relative)", "",
                        "AS7341 ${if (basic) "dark-corrected basic counts" else "raw counts (no dark reading)"}. Relative units; not spectral irradiance.${if (sm.synthetic) " SYNTHETIC fixture." else ""}", "d-spec")
                }
                else -> {
                    val sp = sm.spectrum!!
                    LineChart(listOf(ChartSeries("${sp.kind} spectrum", SLOTS[0], sm.synthetic, sp.wavelengthNm.indices.map { ChartPoint(sp.wavelengthNm[it], sp.values[it]) })),
                        "Wavelength (nm)", if (sp.kind == "absolute") "Spectral irradiance (W/(m² nm))" else "Relative value", "",
                        if (sp.spectrometerCalibrated) "From a spectrometer with a recorded calibration." else "Spectrometer calibration not recorded: spectral calculations stay unavailable.", "d-spec")
                }
            }
        }
        VCard("Repeatability") {
            val rows = mine.flatMap { m -> Calc.repeatability(m).map { m to it } }.filter { it.second.stats.n >= 1 }
            if (rows.isEmpty()) Hint("No readings yet. Statistics need at least two repeated readings.")
            Column(Modifier.horizontalScroll(rememberScrollState()).testTag("d-rep")) {
                if (rows.isNotEmpty()) TableRow(listOf("Conditions", "Quantity", "n", "Mean", "SD", "CV", "95 % CI ±"), header = true)
                rows.take(60).forEach { (m, r) ->
                    val s = r.stats
                    TableRow(listOf("${Conditions.text(m)}${if (m.synthetic) " · SYNTHETIC" else ""}", "${qName(r.quantity)} (${r.unit})", s.n.toString(), fmtNum(s.mean, 5), fmtNum(s.sd, 3), s.cv?.let { "${fmtNum(it, 3)} %" } ?: "—", fmtNum(s.ci95, 3)))
                }
            }
            Hint("Sample SD (n − 1); CV = SD ÷ mean; 95 % CI from Student's t. A single reading shows no spread.")
        }
        VCard("Parameters and provenance") {
            Text("Still missing", style = MaterialTheme.typography.titleMedium)
            Column(Modifier.testTag("d-missing")) { Profiles.missing(p, ms.measurements).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) } }
            Text("Profile values", style = MaterialTheme.typography.titleMedium)
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                TableRow(listOf("Parameter", "Value", "Provenance", "Source"), header = true)
                val pv = DeviceProfile.DISPLAY_FIELDS.map { (k, l, _) -> l to p.display[k]!! } + ("Brightness control" to p.brightnessControl) + DeviceProfile.OPTICAL_FIELDS.map { (k, l, _) -> l to p.optical[k]!! }
                pv.forEach { (l, v) -> TableRow(listOf(l, if (v.value == null) "—" else "${v.display} ${if (v.unit != "text") v.unit else ""}", PROV_NAMES.first { it.first == v.provenance }.second, v.source ?: "")) }
            }
            Text("Instruments used", style = MaterialTheme.typography.titleMedium)
            val instruments = mine.map { it.instrument }.distinctBy { it.displayName }
            if (instruments.isEmpty()) Hint("None yet.")
            instruments.forEach { i -> Text("• ${i.displayName} · ${MeasureModel.INSTRUMENT_NAMES[i.type]} · calibration ${i.calibrationStatus}${i.calibrationDate?.let { " ($it)" } ?: ""}${i.calibrationReference?.let { " · $it" } ?: ""}", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
fun TableRow(cells: List<String>, header: Boolean = false) {
    Row(Modifier.padding(vertical = 3.dp)) {
        cells.forEachIndexed { i, c ->
            Text(c, style = if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall, color = if (header) Muted else Color.Unspecified,
                modifier = Modifier.width(if (i == 0) 220.dp else 110.dp).padding(end = 8.dp))
        }
    }
}

// ---------- measurement list and detail ----------

@Composable
fun MeasurementsTab(act: MainActivity) {
    val ms = act.mstate
    var pid by remember { mutableStateOf("all") }
    var kind by remember { mutableStateOf("all") }
    var open by remember { mutableStateOf<String?>(null) }
    val list = ms.measurements.filter { (pid == "all" || it.profileId == pid) && (kind == "all" || (kind == "synthetic") == it.synthetic) }
    ScrollCol {
        VCard("Measurements") {
            Choice("Device", listOf("all" to "All devices") + ms.profiles.map { it.id to it.name }, pid, "x-profile") { pid = it }
            Choice("Kind", listOf("all" to "All", "genuine" to "Genuine only", "synthetic" to "Synthetic fixtures only"), kind, "x-kind") { kind = it }
            Text("${list.size} measurement(s) shown · ${ms.measurements.size} stored on this device", modifier = Modifier.testTag("x-count"))
        }
        list.take(300).forEach { m ->
            val summary = m.readings.joinToString(" · ") { r -> "${qName(r.quantity)} ${fmtNum(Calc.stats(r.values).mean, 4)} ${r.unit}${if (r.values.size > 1) " (n ${r.values.size})" else ""}" }
                .ifEmpty { if (m.spectrum != null) "${m.spectrum.kind} spectrum" else if (m.as7341 != null) "AS7341 counts" else "" }
            Row(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(12.dp)).border(1.dp, Line, RoundedCornerShape(12.dp)).clickable { open = m.id }.padding(14.dp).testTag("x-item-${m.id}"), verticalAlignment = Alignment.CenterVertically) {
                Dot(packedColor(swatchOf(m)), 22)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("${ms.profile(m.profileId)?.name ?: m.profileId} · ${Conditions.text(m)}", style = MaterialTheme.typography.bodyLarge)
                    Hint("${fmtWhen(m.createdAt)} · $summary")
                }
                if (m.synthetic) StatusBadge("SYNTHETIC")
            }
        }
    }
    open?.let { id -> ms.measurements.firstOrNull { it.id == id }?.let { m -> MeasurementDetail(act, m) { open = null } } }
}

fun swatchOf(m: Measurement): Int {
    val t = MeasureModel.target(m.stimulus.target) ?: MeasureModel.TARGETS[3]
    val rgb = m.stimulus.rgb
    return synchronized(VlpCore) { VlpCore.measureColor(t.id, rgb[0].toDouble(), rgb[1].toDouble(), rgb[2].toDouble(), 1.0) }
}

@Composable
fun MeasurementDetail(act: MainActivity, m: Measurement, onClose: () -> Unit) {
    val texts = rememberCalcTexts(act)
    val calcs = remember(m) { Calc.calculations(m) }
    val reps = remember(m) { Calc.repeatability(m) }
    var confirm by remember { mutableStateOf(false) }
    val s = m.stimulus; val g = m.geometry; val i = m.instrument; val e = m.environment
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(20.dp).testTag("x-detail"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Measurement", style = MaterialTheme.typography.headlineSmall)
            if (m.synthetic) Note("SYNTHETIC TEST FIXTURE. Made-up numbers for software testing; not a measurement of any device.", Warn)
            ValueRow("Device", act.mstate.profile(m.profileId)?.name ?: m.profileId)
            ValueRow("Light", "${MeasureModel.target(s.target)?.name}, pixel values ${s.rgb.joinToString(", ")} (not a wavelength)")
            ValueRow("Software intensity", pct(s.softwareIntensity))
            ValueRow("Hardware brightness", s.hardwareBrightness?.let { "${pct(it)} (${if (s.hardwareBrightnessSource == "android-window") "set by the Android app" else "entered by the user"})" } ?: "not recorded")
            ValueRow("Light duration", s.durationS?.let { "${jsNum(it)} s" } ?: "—")
            ValueRow("Distance", g.distanceCm?.let { "${jsNum(it)} cm" } ?: "not recorded")
            ValueRow("Orientation", listOfNotNull(g.orientation, g.angleDeg?.let { "${jsNum(it)}°" }).joinToString(", ").ifEmpty { "—" })
            ValueRow("Instrument", "${i.displayName} · ${MeasureModel.INSTRUMENT_NAMES[i.type]}")
            ValueRow("Instrument calibration", listOfNotNull(i.calibrationStatus, i.calibrationDate, i.calibrationReference).joinToString(", "))
            ValueRow("Measured", fmtWhen(e.measuredAt))
            ValueRow("Environment", listOfNotNull(e.room, e.ambientLux?.let { "background ${jsNum(it)} lx" }, e.temperatureC?.let { "${jsNum(it)} °C" }, e.humidityPct?.let { "${jsNum(it)} % RH" }).joinToString(" · ").ifEmpty { "—" })
            ValueRow("Provenance", "${m.entry}${m.sourceFile?.let { ", $it" } ?: ""} · ${m.platform} ${m.appVersion}")
            Text("Readings", style = MaterialTheme.typography.titleMedium)
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                TableRow(listOf("Quantity", "Values", "Provenance", "Data level", "Mean", "SD", "CV", "95 % CI ±"), header = true)
                m.readings.forEachIndexed { k, r -> val st = reps[k].stats; TableRow(listOf("${qName(r.quantity)} (${r.unit})", r.values.joinToString(", ") { jsNum(it) }, r.provenance, r.dataLevel, fmtNum(st.mean, 5), fmtNum(st.sd, 3), st.cv?.let { "${fmtNum(it, 3)} %" } ?: "—", fmtNum(st.ci95, 3))) }
            }
            Text("Derived calculations", style = MaterialTheme.typography.titleMedium)
            calcs.forEach { c ->
                Column(Modifier.fillMaxWidth().testTag("x-calc-${c.calc}")) {
                    Row {
                        Text(calcName(texts, c.calc), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(if (c.status == 0) "${fmtNum(c.value, 5)} ${c.unit}${if (c.syntheticInput) " (from SYNTHETIC input)" else ""}" else "Unavailable", color = if (c.status == 0) Accent else Muted, modifier = Modifier.testTag("x-calc-${c.calc}-result"))
                    }
                    Hint(if (c.status == 0) "Derived: ${c.detail}" else statusText(texts, c.status))
                }
            }
            if (m.notes.isNotBlank()) Text("Notes: ${m.notes}", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onClose, modifier = Modifier.testTag("x-close")) { Text("Close") }
                TextButton(onClick = { confirm = true }, modifier = Modifier.testTag("x-delete")) { Text("Delete this measurement", color = Warn) }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Delete this measurement?") },
        confirmButton = { Button(onClick = { act.mstate.deleteMeasurement(m.id); confirm = false; onClose() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
    )
}

// ---------- comparison ----------

@Composable
fun CompareTab(act: MainActivity) {
    val ms = act.mstate
    val texts = rememberCalcTexts(act)
    var a by remember { mutableStateOf(ms.profiles.getOrNull(0)?.id ?: "") }
    var b by remember { mutableStateOf(ms.profiles.getOrNull(1)?.id ?: "") }
    var q by remember { mutableStateOf("illuminance") }
    ScrollCol {
        VCard("Compare devices") {
            Hint("Compares devices only where the light, settings, distance and orientation match. Other measurements are not compared.")
            Choice("First device", ms.profiles.map { it.id to it.name }, a, "c-a") { a = it }
            Choice("Second device", ms.profiles.map { it.id to it.name }, b, "c-b") { b = it }
            Choice("Quantity", QUANTITY_CHOICES, q, "c-q") { q = it }
        }
        VCard("Like-for-like results") {
            if (a.isEmpty() || b.isEmpty() || a == b) Hint("Choose two different devices.")
            else {
                val ma = ms.measurements.filter { it.profileId == a && it.readings.any { r -> r.quantity == q } }
                val mb = ms.measurements.filter { it.profileId == b && it.readings.any { r -> r.quantity == q } }
                val pairs = ma.flatMap { x -> mb.filter { y -> Conditions.match(x, y) }.map { y -> Triple(x, y, Calc.compare(x, y, q)) } }
                if (pairs.isEmpty()) Text("No equivalent conditions yet: ${statusText(texts, 12)} ${ma.size} and ${mb.size} measurement(s) of ${qName(q).lowercase()} were found.", modifier = Modifier.testTag("c-none"))
                else Column(Modifier.horizontalScroll(rememberScrollState()).testTag("c-results")) {
                    TableRow(listOf("Conditions", ms.profile(a)?.name ?: a, ms.profile(b)?.name ?: b, "Ratio", "Difference"), header = true)
                    pairs.forEach { (x, y, c) ->
                        TableRow(listOf("${Conditions.text(x)}${if (x.synthetic || y.synthetic) " · SYNTHETIC" else ""}", if (c.status == 0) "${fmtNum(c.a, 5)} ${c.unit}" else "—", if (c.status == 0) "${fmtNum(c.b, 5)} ${c.unit}" else "—",
                            if (c.status == 0) "${fmtNum(c.ratio, 4)}${c.uRatio?.let { " ± ${fmtNum(it, 2)}" } ?: " (uncertainty unknown)"}" else statusText(texts, c.status), if (c.status == 0) "${fmtNum(c.percent, 3)} %" else ""))
                    }
                }
            }
        }
        VCard("White light against distance") {
            val series = listOf(a, b).filter { it.isNotEmpty() }.distinct().mapIndexed { i, pid ->
                val s = Calc.responseSeries(ms.measurements.filter { it.profileId == pid && it.stimulus.target == "white" }, q, "distance")
                ChartSeries("${ms.profile(pid)?.name ?: pid} · white", SLOTS[i + 1], s.any { it.synthetic }, s.flatMap { it.points }.map { ChartPoint(it.x, it.y, it.err, it.n) })
            }.filter { it.points.isNotEmpty() }
            LineChart(series, "Measurement distance (cm)", "${qName(q)} (${qUnit(q)})", "No white-light distance measurements for these devices yet.", "All brightness settings; use the table above for like-for-like comparison.", "c-chart")
        }
    }
}

// ---------- files ----------

@Composable
fun FilesTab(act: MainActivity) {
    val ms = act.mstate
    var msg by remember { mutableStateOf("") }
    fun json() = "vlp-measurements-${stampFmt.format(Instant.now())}.json" to MeasureFiles.exportJson(ms.measurements, ms.profiles, BuildConfig.VERSION_NAME)
    fun csv() = "vlp-measurements-${stampFmt.format(Instant.now())}.csv" to MeasureFiles.exportCsv(ms.measurements)
    ScrollCol {
        VCard("Export") {
            Hint("JSON keeps everything, including device profiles. CSV has one row per reading. Synthetic fixtures are marked in both.")
            val n = ms.measurements.isNotEmpty()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { val (f, c) = json(); act.shareText(f, c, "application/json") }, enabled = n, modifier = Modifier.weight(1f).testTag("f-share-json")) { Text("Share JSON") }
                Button(onClick = { val (f, c) = csv(); act.shareText(f, c, "text/csv") }, enabled = n, modifier = Modifier.weight(1f).testTag("f-share-csv")) { Text("Share CSV") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { val (f, c) = json(); act.saveText(f, c) }, enabled = n, modifier = Modifier.weight(1f).testTag("f-json")) { Text("Save JSON file") }
                OutlinedButton(onClick = { val (f, c) = csv(); act.saveText(f, c) }, enabled = n, modifier = Modifier.weight(1f).testTag("f-csv")) { Text("Save CSV file") }
            }
        }
        VCard("Import") {
            Hint("Measurements (JSON or CSV), a device profile, or a sensor log. Measurements already here are skipped.")
            Button(onClick = {
                act.openFile { text, name ->
                    val r = MeasureFiles.import(text, name)
                    msg = when (r.kind) {
                        "measurements", "profile" -> { val g = ms.merge(r); "$name: ${g.added} measurement(s) added${if (g.skipped > 0) ", ${g.skipped} already here" else ""}${if (r.profiles.isNotEmpty()) ", ${r.profiles.size} profile(s)" else ""}${if (r.problems.isNotEmpty()) ". Notes: ${r.problems.take(3).joinToString("; ")}" else ""}." }
                        "sensor" -> { ms.sensorPackets = r.packets; "$name: ${r.packets.size} sensor packet(s). Open Calibration, Sensor to attach them to a measurement." }
                        "spectrum" -> "$name is a spectrum. Attach it to a measurement in the reading form."
                        else -> "$name: ${r.problems.joinToString(" ")}"
                    }
                }
            }, modifier = Modifier.testTag("f-import")) { Text("Import a file") }
        }
        VCard("Synthetic test fixtures") {
            Hint("Made-up measurements of a fictional \"Synthetic test device\", for trying the workflow. They are labelled SYNTHETIC everywhere and never count as measurements of a real device.")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { val g = ms.loadFixtures(act); msg = "${g.added} SYNTHETIC fixture measurement(s) loaded on the fictional \"Synthetic test device\"." }, modifier = Modifier.testTag("f-fixtures")) { Text("Load fixtures") }
                TextButton(onClick = { ms.removeFixtures(); msg = "Synthetic fixtures removed." }, modifier = Modifier.testTag("f-clear-fixtures")) { Text("Remove fixtures") }
            }
        }
        if (msg.isNotEmpty()) Text(msg, modifier = Modifier.testTag("f-msg"))
    }
}

// ---------- v0.2.0 session records ----------

@Composable
fun RecordsTab(act: MainActivity, st: MainState) {
    var filter by remember { mutableStateOf("all") }
    var confirmClear by remember { mutableStateOf(false) }
    val list = st.records.filter { filter == "all" || it.type == filter }
    Columns(
        left = {
            VCard("Records") {
                val n = st.records.size
                val nm = st.records.count { it.type == "measurement" }
                Text("${plural(n, "record")} on this device · ${plural(nm, "measurement")} · ${plural(n - nm, "session")}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("records-count"))
                Hint("Every light session is recorded automatically. Measurement readings now go in the reading form; these records keep the session timing and this device's own sensor readings.")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { act.shareExport("json") }, enabled = n > 0, modifier = Modifier.weight(1f).testTag("export-json")) { Text("Share JSON") }
                    Button(onClick = { act.shareExport("csv") }, enabled = n > 0, modifier = Modifier.weight(1f).testTag("export-csv")) { Text("Share CSV") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { act.saveExport("json") }, enabled = n > 0, modifier = Modifier.weight(1f).testTag("save-json")) { Text("Save JSON file") }
                    OutlinedButton(onClick = { act.saveExport("csv") }, enabled = n > 0, modifier = Modifier.weight(1f).testTag("save-csv")) { Text("Save CSV file") }
                }
            }
            VCard("Exposure arithmetic") {
                Text("Energy density D (J/cm²) = irradiance I (mW/cm²) × time t (s) ÷ 1000. The app computes it only from irradiance measured with a calibrated radiometer (or a calibrated absolute spectrum). It never derives irradiance from pixel values or lux, and equal energy delivered at different irradiances need not have equal biological effects.", style = MaterialTheme.typography.bodyMedium)
            }
            if (st.records.isNotEmpty()) TextButton(onClick = { confirmClear = true }, modifier = Modifier.testTag("clear-records")) { Text("Delete all records", color = Color(0xFFFF6B5E)) }
        },
        right = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "All", "measurement" to "Measurements", "session" to "Sessions").forEach { (k, l) ->
                    FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(l) })
                }
            }
            if (list.isEmpty()) Hint("No records yet. Run a session from Light Panel or a measurement from Calibration.")
            list.forEach { r -> RecordCard(r) { act.editRecordId = r.id } }
        },
    )
    act.editRecordId?.let { id ->
        st.records.firstOrNull { it.id == id }?.let { r -> RecordEditor(r, onDismiss = { act.editRecordId = null }, onSave = { st.store().updateRecord(it); st.refreshRecords(); act.editRecordId = null }, onDelete = { st.store().deleteRecord(r.id); st.refreshRecords(); act.editRecordId = null }) }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Delete all records?") },
            text = { Text("This removes every session record stored on this device. Measurements in Experiments are kept. Export first if you want to keep them.") },
            confirmButton = { Button(onClick = { st.store().clearRecords(); st.refreshRecords(); confirmClear = false }) { Text("Delete all") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun RecordCard(r: LightRecord, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().background(Panel2, shape).border(1.dp, Line, shape).clickable(onClick = onOpen).padding(14.dp).testTag("record-${r.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Dot(runCatching { packedColor(r.displayedHex.removePrefix("#").toInt(16)) }.getOrDefault(Color.Black), 20)
            Text(if (r.type == "measurement") r.modeName else "${r.modeCode} ${r.modeName}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(if (r.type == "measurement") "Measurement" else "Session", style = MaterialTheme.typography.labelSmall, color = Accent)
        }
        Hint("${fmtWhen(r.startedAt)} · ${SessionActivity.fmtTime(r.exposureS * 1000)} of ${SessionActivity.fmtTime(r.plannedS * 1000)} · ${r.endReason}")
        Hint("RGB ${r.rgb.joinToString(", ")} · intensity ${pct(r.softwareIntensity)} · brightness ${r.hardwareBrightness?.let { pct(it) } ?: "system"}" +
            (r.ambientLux?.let { " · sensor %.0f lux".format(it) } ?: ""))
        val rd = r.readings.filterNot { it.isEmpty }
        if (rd.isNotEmpty() || r.distanceCm.isNotBlank()) Text(
            (rd.joinToString("; ") { "${it.quantity} ${it.value} ${it.unit}".trim() }) + if (r.distanceCm.isNotBlank()) " at ${r.distanceCm} cm" else "",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
fun RecordEditor(r: LightRecord, onDismiss: () -> Unit, onSave: (LightRecord) -> Unit, onDelete: () -> Unit) {
    var instrument by remember(r.id) { mutableStateOf(r.instrument) }
    val readings = remember(r.id) { List(3) { i -> r.readings.getOrNull(i) ?: Reading("", "", "") }.map { mutableStateOf(it) } }
    var distance by remember(r.id) { mutableStateOf(r.distanceCm) }
    var notes by remember(r.id) { mutableStateOf(r.notes) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(20.dp).testTag("record-editor"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (r.type == "measurement") "Measurement record" else "Session record", style = MaterialTheme.typography.headlineSmall)
            VCard {
                ValueRow("Light", if (r.type == "measurement") r.modeName else "${r.modeCode} ${r.modeName}")
                ValueRow("Started", fmtWhen(r.startedAt))
                ValueRow("Exposure", "${"%.1f".format(r.exposureS)} s of ${"%.0f".format(r.plannedS)} s", valueTag = "ed-exposure")
                ValueRow("Ended", r.endReason)
                ValueRow("RGB pixel values", r.rgb.joinToString(", "))
                ValueRow("Shown as", r.displayedHex)
                ValueRow("Hardware brightness", r.hardwareBrightness?.let { pct(it) } ?: "system setting")
                ValueRow("Software intensity", pct(r.softwareIntensity))
                ValueRow("Ambient light sensor", r.ambientLux?.let { "%.1f lux".format(it) } ?: "unavailable")
                Hint(r.ambientNote)
                ValueRow("Battery", r.batteryPercent?.let { "$it %" + if (r.charging == true) ", charging" else "" } ?: "unavailable")
                ValueRow("Thermal status", r.thermalStatus)
                ValueRow("Device", "${r.device["manufacturer"] ?: ""} ${r.device["model"] ?: ""} · Android ${r.device["android_release"] ?: "?"}")
            }
            Text("External instrument", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(instrument, { instrument = it.take(120) }, label = { Text("Instrument (make, model)") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("ed-instrument"))
            readings.forEachIndexed { i, s ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(s.value.quantity, { s.value = s.value.copy(quantity = it.take(60)) }, label = { Text("Quantity") }, placeholder = { Text("Illuminance") }, singleLine = true, modifier = Modifier.weight(1.3f).testTag("ed-q$i"))
                    OutlinedTextField(s.value.value, { s.value = s.value.copy(value = it.take(30)) }, label = { Text("Reading") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f).testTag("ed-v$i"))
                    OutlinedTextField(s.value.unit, { s.value = s.value.copy(unit = it.take(20)) }, label = { Text("Unit") }, placeholder = { Text("lux") }, singleLine = true, modifier = Modifier.weight(0.8f).testTag("ed-u$i"))
                }
            }
            OutlinedTextField(distance, { distance = it.take(20) }, label = { Text("Measurement distance (cm)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag("ed-distance"))
            OutlinedTextField(notes, { notes = it.take(2000) }, label = { Text("Experimental notes") }, minLines = 3, modifier = Modifier.fillMaxWidth().testTag("ed-notes"))
            Hint("Readings are stored exactly as you type them, with the unit you give. The app does not convert or interpret them.")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onSave(r.copy(instrument = instrument, readings = readings.map { it.value }.filterNot { it.isEmpty }, distanceCm = distance, notes = notes)) }, modifier = Modifier.weight(1f).testTag("ed-save")) { Text("Save record") }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Close") }
            }
            TextButton(onClick = onDelete, modifier = Modifier.testTag("ed-delete")) { Text("Delete this record", color = Color(0xFFFF6B5E)) }
        }
    }
}

fun plural(n: Int, word: String): String = "$n $word" + if (n == 1) "" else "s"
