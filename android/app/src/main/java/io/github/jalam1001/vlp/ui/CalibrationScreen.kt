package io.github.jalam1001.vlp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import io.github.jalam1001.vlp.core.MeasureTargets
import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.core.hex
import io.github.jalam1001.vlp.core.unpack
import io.github.jalam1001.vlp.data.Calc
import io.github.jalam1001.vlp.data.Conditions
import io.github.jalam1001.vlp.data.DeviceProfile
import io.github.jalam1001.vlp.data.Instrument
import io.github.jalam1001.vlp.data.MReading
import io.github.jalam1001.vlp.data.MSpectrum
import io.github.jalam1001.vlp.data.MeasureFiles
import io.github.jalam1001.vlp.data.MeasureModel
import io.github.jalam1001.vlp.data.PValue
import io.github.jalam1001.vlp.data.Profiles
import io.github.jalam1001.vlp.data.RunPlan
import io.github.jalam1001.vlp.data.fmtNum
import io.github.jalam1001.vlp.data.jsNum
import io.github.jalam1001.vlp.device.Availability
import io.github.jalam1001.vlp.device.DeviceInfo
import io.github.jalam1001.vlp.device.LightSensorReader
import io.github.jalam1001.vlp.ui.theme.Accent
import io.github.jalam1001.vlp.ui.theme.Bg
import io.github.jalam1001.vlp.ui.theme.Line
import io.github.jalam1001.vlp.ui.theme.Muted
import io.github.jalam1001.vlp.ui.theme.Ok
import io.github.jalam1001.vlp.ui.theme.Warn
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// ---------- small shared controls ----------

@Composable
fun SubTabs(items: List<Pair<String, String>>, selected: String, prefix: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (k, l) -> FilterChip(selected = selected == k, onClick = { onSelect(k) }, label = { Text(l) }, modifier = Modifier.testTag("$prefix-sub-$k")) }
    }
}

/** A labelled drop-down choice. */
@Composable
fun Choice(label: String, options: List<Pair<String, String>>, selected: String, tag: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag(tag)) {
                Text(options.firstOrNull { it.first == selected }?.second ?: "Choose", modifier = Modifier.weight(1f))
                Text("▾")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (k, l) -> DropdownMenuItem(text = { Text(l) }, onClick = { open = false; onSelect(k) }, modifier = Modifier.testTag("$tag-$k")) }
            }
        }
    }
}

/** A text field for a number that may be empty (null). */
@Composable
fun DecimalField(label: String, value: Double?, tag: String, modifier: Modifier = Modifier, onChange: (Double?) -> Unit) {
    var text by remember(value) { mutableStateOf(value?.let { jsNum(it) } ?: "") }
    OutlinedTextField(
        text, { s -> text = s.filter { it.isDigit() || it == '.' || it == '-' }.take(12); if (text.isEmpty()) onChange(null) else text.toDoubleOrNull()?.let { if (it.isFinite()) onChange(it) } },
        label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = modifier.fillMaxWidth().testTag(tag),
    )
}

@Composable
fun TextIn(label: String, value: String, tag: String, modifier: Modifier = Modifier, max: Int = 200, onChange: (String) -> Unit) {
    OutlinedTextField(value, { onChange(it.take(max)) }, label = { Text(label) }, singleLine = true, modifier = modifier.fillMaxWidth().testTag(tag))
}

@Composable
fun StatusBadge(status: String, modifier: Modifier = Modifier) {
    val (text, c) = when (status) {
        "pending" -> "Calibration pending" to Accent
        "collected" -> "Measured, not validated" to Color(0xFF8DB8F2)
        "validated" -> "Validated" to Ok
        "SYNTHETIC" -> "SYNTHETIC" to Color(0xFFFF9FD0)
        else -> status to Muted
    }
    Text(text, style = MaterialTheme.typography.labelSmall, color = c, modifier = modifier.border(1.dp, c.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
}

val CAL_STATUS_NAMES = listOf("unknown" to "Unknown", "uncalibrated" to "Uncalibrated", "factory" to "Factory calibrated (stated accuracy)", "traceable" to "Traceable certificate")
val PROV_NAMES = listOf("measured" to "Measured", "manufacturer" to "Manufacturer-specified", "estimated" to "Estimated", "unavailable" to "Unavailable")

fun parseValues(text: String): List<Double>? {
    val parts = text.split(Regex("[,;\\s]+")).filter { it.isNotEmpty() }
    val vals = parts.map { it.toDoubleOrNull() }
    return if (vals.any { it == null || !it.isFinite() }) null else vals.map { it!! }
}

// ---------- the Calibration section ----------

@Composable
fun CalibrationScreen(act: MainActivity, st: MainState) {
    Column(Modifier.fillMaxSize()) {
        SubTabs(listOf("measure" to "Measure", "run" to "Distance and brightness run", "profiles" to "Device profiles", "sensor" to "Sensor", "estimate" to "Estimate without an instrument"), act.calSub, "cal") { act.calSub = it }
        Box(Modifier.weight(1f)) {
            when (act.calSub) {
                "run" -> RunTab(act, st)
                "profiles" -> ProfilesTab(act)
                "sensor" -> SensorTab(act)
                "estimate" -> EstimateTab(act)
                else -> MeasureTab(act, st)
            }
        }
    }
    act.mstate.form?.let { ReadingForm(act, it) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeasureTab(act: MainActivity, st: MainState) {
    val ms = act.mstate
    var confirm by remember { mutableStateOf(false) }
    Columns(
        left = {
            VCard("Measurement mode") {
                Hint("Shows one steady, uniform colour for an external instrument to read. The reading form opens when the light ends.")
                val m = st.measure
                Choice("Device showing the light", ms.profiles.map { it.id to (it.name + if (it.isSynthetic) " · SYNTHETIC" else "") }, ms.extras.profileId, "m-profile") { id -> ms.updateExtras { it.copy(profileId = id) } }
                Text("Colour", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MeasureTargets.ALL.forEach { t ->
                        FilterChip(
                            selected = m.target == t.id,
                            onClick = { st.updateMeasure { it.copy(target = t.id) } },
                            label = { Text(t.name) },
                            leadingIcon = { Dot(packedColor(st.measureColor(m.copy(target = t.id), 1.0)), 14) },
                            modifier = Modifier.testTag("target-${t.key}"),
                        )
                    }
                }
                if (m.target == MeasureTargets.CUSTOM) {
                    listOf("Red", "Green", "Blue").forEachIndexed { i, name ->
                        SliderRow(name, m.custom[i].toFloat(), 0f..255f, m.custom[i].toString(), "custom-$i") { v ->
                            st.updateMeasure { c -> c.copy(custom = c.custom.toMutableList().also { it[i] = v.roundToInt() }) }
                        }
                    }
                }
                SwitchRow("Set hardware brightness", m.setHwBrightness, "m-hw-switch") { v -> st.updateMeasure { it.copy(setHwBrightness = v) } }
                if (m.setHwBrightness) SliderRow("Hardware brightness", m.hwBrightness.toFloat(), 0f..1f, pct(m.hwBrightness), "m-hw") { v -> st.updateMeasure { it.copy(hwBrightness = (v * 100).roundToInt() / 100.0) } }
                else Hint("System brightness is left as it is and recorded as not set by the app.")
                SliderRow("Software intensity", m.intensity.toFloat(), 0f..st.limit.toFloat(), pct(m.intensity), "m-intensity") { v -> st.updateMeasure { it.copy(intensity = (v * 100).roundToInt() / 100.0) } }
                Hint("Software intensity is limited to ${pct(st.limit)} in Settings.")
                NumberField("Measurement duration (s)", m.durationSec, 10, 3600, "m-duration") { v -> st.updateMeasure { it.copy(durationSec = v) } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10, 30, 60, 120, 300).forEach { v -> FilterChip(selected = m.durationSec == v, onClick = { st.updateMeasure { it.copy(durationSec = v) } }, label = { Text(if (v < 60) "$v s" else "${v / 60} min") }) }
                }
            }
            VCard("Instrument and position") { InstrumentFields(act) }
            VCard("Active settings") { MeasureSummary(st) }
            Button(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth().height(58.dp).testTag("measure-review")) {
                Text("Review and start measurement", style = MaterialTheme.typography.titleMedium)
            }
            OutlinedButton(onClick = {
                act.openMeasurementForm(st.measurementRequest(), null, null, "no light shown by the app", null, null)
            }, modifier = Modifier.fillMaxWidth().testTag("m-entry")) { Text("Enter readings without showing the light") }
        },
        right = {
            CapabilitiesCard(act)
            DeviceCard(act)
        },
    )
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Start this measurement?") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { MeasureSummary(st); Hint("${ms.profile(ms.extras.profileId)?.name ?: "No device"} · ${ms.extras.distanceCm?.let { "${jsNum(it)} cm" } ?: "distance not recorded"} · ${ms.extras.instrument.displayName}") } },
            confirmButton = {
                Button(onClick = { confirm = false; act.startMeasurement() }, modifier = Modifier.testTag("measure-start")) { Text("Start full screen") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstrumentFields(act: MainActivity) {
    val ms = act.mstate
    val e = ms.extras
    DecimalField("Measurement distance (cm)", e.distanceCm, "m-distance") { v -> ms.updateExtras { it.copy(distanceCm = v) } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MeasureModel.DEFAULT_DISTANCES.forEach { d -> FilterChip(selected = e.distanceCm == d, onClick = { ms.updateExtras { it.copy(distanceCm = d) } }, label = { Text("${jsNum(d)} cm") }, modifier = Modifier.testTag("m-dist-${jsNum(d)}")) }
    }
    Hint("Instrument distance from the screen surface. These are measurement distances, not recommended viewing or exposure distances.")
    TextIn("Orientation", e.orientation, "m-orientation") { v -> ms.updateExtras { it.copy(orientation = v) } }
    DecimalField("Angle from the screen normal (°)", e.angleDeg, "m-angle") { v -> ms.updateExtras { it.copy(angleDeg = v) } }
    Choice("Instrument", MeasureModel.INSTRUMENT_TYPES.map { it to (MeasureModel.INSTRUMENT_NAMES[it] ?: it) }, e.instrument.type, "i-type") { t -> ms.updateExtras { it.copy(instrument = it.instrument.copy(type = t)) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextIn("Make", e.instrument.make ?: "", "i-make", Modifier.weight(1f), 80) { v -> ms.updateExtras { it.copy(instrument = it.instrument.copy(make = v.ifBlank { null })) } }
        TextIn("Model", e.instrument.model ?: "", "i-model", Modifier.weight(1f), 80) { v -> ms.updateExtras { it.copy(instrument = it.instrument.copy(model = v.ifBlank { null })) } }
    }
    TextIn("Serial number (optional)", e.instrument.serial ?: "", "i-serial", max = 80) { v -> ms.updateExtras { it.copy(instrument = it.instrument.copy(serial = v.ifBlank { null })) } }
    val locked = e.instrument.type == "as7341" || e.instrument.type == "android-light-sensor"
    if (locked) Hint("This kind of sensor is always recorded as uncalibrated.")
    else Choice("Instrument calibration", CAL_STATUS_NAMES, e.instrument.calibrationStatus, "i-cal") { c -> ms.updateExtras { it.copy(instrument = it.instrument.copy(calibrationStatus = c)) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextIn("Calibration date", e.instrument.calibrationDate ?: "", "i-cal-date", Modifier.weight(1f), 40) { v -> ms.updateExtras { it.copy(instrument = it.instrument.copy(calibrationDate = v.ifBlank { null })) } }
        TextIn("Certificate or specification", e.instrument.calibrationReference ?: "", "i-cal-ref", Modifier.weight(1f)) { v -> ms.updateExtras { it.copy(instrument = it.instrument.copy(calibrationReference = v.ifBlank { null })) } }
    }
}

@Composable
fun MeasureSummary(st: MainState) {
    val m = st.measure
    val shown = st.measureColor()
    val px = unpack(st.measureColor(m, 1.0))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.height(56.dp).fillMaxWidth(0.25f).background(packedColor(shown), RoundedCornerShape(10.dp)).border(1.dp, Line, RoundedCornerShape(10.dp)))
        Column {
            Text(MeasureTargets.byId(m.target).name, style = MaterialTheme.typography.titleMedium)
            Hint("Shown as ${hex(shown)} after intensity")
        }
    }
    ValueRow("RGB pixel values", px.joinToString(", "), valueTag = "sum-rgb")
    ValueRow("Hardware brightness", if (m.setHwBrightness) pct(m.hwBrightness) else "system setting", valueTag = "sum-hw")
    ValueRow("Software intensity", pct(m.intensity), valueTag = "sum-intensity")
    ValueRow("Duration", if (m.durationSec < 60) "${m.durationSec} s" else "${m.durationSec / 60} min ${m.durationSec % 60} s", valueTag = "sum-duration")
    Hint("RGB values are requested pixel values, not measured wavelengths. Brightness and intensity are settings, not measured irradiance. The light fades in over 3 seconds, then stays steady.")
}

// ---------- reading form ----------

private class RowState(q: String, unit: String, values: String = "") {
    var quantity by mutableStateOf(q)
    var unit by mutableStateOf(unit)
    var values by mutableStateOf(values)
    var provenance by mutableStateOf("measured")
    var uncertainty by mutableStateOf("")
}

@Composable
fun ReadingForm(act: MainActivity, f: PendingForm) {
    val ms = act.mstate
    val defaultQ = when (f.instrument.type) { "radiometer" -> "irradiance"; "luminance-meter" -> "luminance"; else -> "illuminance" }
    val plan = ms.plan
    val rows = remember(f) {
        mutableStateListOf<RowState>().also { l ->
            if (f.as7341 == null) l += RowState(if (f.step != null && plan != null) plan.quantity else defaultQ, if (f.step != null && plan != null) plan.unit else (MeasureModel.QUANTITIES[defaultQ]!!.second), f.sensorLux?.let { fmtNum(it, 4) } ?: "")
        }
    }
    var room by remember(f) { mutableStateOf("") }
    var ambient by remember(f) { mutableStateOf<Double?>(null) }
    var temp by remember(f) { mutableStateOf<Double?>(null) }
    var hum by remember(f) { mutableStateOf<Double?>(null) }
    var notes by remember(f) { mutableStateOf(f.notes) }
    var msg by remember(f) { mutableStateOf("") }
    var spectrum by remember(f) { mutableStateOf<MeasureFiles.SpectrumData?>(null) }
    var spectrumName by remember(f) { mutableStateOf("") }
    var spectrumKind by remember(f) { mutableStateOf("relative") }
    var spectrumCal by remember(f) { mutableStateOf(false) }
    var lux by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(f) {
        val r = LightSensorReader(act) { lux = it }
        r.start()
        onDispose { r.stop() }
    }
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(20.dp).testTag("m-form"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Readings", style = MaterialTheme.typography.headlineSmall)
            Text("${ms.profile(f.step?.let { plan?.profileId } ?: ms.extras.profileId)?.name ?: "No device"} · ${Conditions.text(f.stimulus, f.geometry)} · ${f.stimulus.durationS?.let { "${jsNum(it)} s" } ?: "—"} · light ${f.ended} · ${f.instrument.displayName} (${f.instrument.calibrationStatus})",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("mf-summary"))
            if (f.step != null && plan != null) Note("Run step ${f.step.index + 1} of ${f.step.total}. Enter ${plan.repeats} repeated readings.", modifier = Modifier.testTag("mf-plan"))
            if (f.prefillNote != null) Note(f.prefillNote, Ok, modifier = Modifier.testTag("mf-prefill"))
            else if (f.sensorLux != null) Hint("Prefilled from this device's light sensor during the light (uncalibrated).")
            rows.forEachIndexed { i, r ->
                VCard {
                    Choice("Quantity", MeasureModel.QUANTITIES.map { (k, v) -> k to v.first }, r.quantity, "mf-q$i") { q -> r.quantity = q; r.unit = MeasureModel.QUANTITIES[q]!!.second }
                    TextIn("Unit", r.unit, "mf-u$i", max = 20) { r.unit = it }
                    OutlinedTextField(r.values, { r.values = it.take(2000) }, label = { Text("Readings, separated by commas") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), modifier = Modifier.fillMaxWidth().testTag("mf-v$i"))
                    Choice("Provenance", PROV_NAMES.dropLast(1), r.provenance, "mf-p$i") { r.provenance = it }
                    TextIn("Uncertainty of one reading (±, optional)", r.uncertainty, "mf-unc$i", max = 20) { r.uncertainty = it }
                    Row {
                        if (f.instrument.type == "android-light-sensor") TextButton(onClick = { lux?.let { v -> r.values = listOf(r.values, fmtNum(v.toDouble(), 4)).filter { it.isNotBlank() }.joinToString(", ") } }, modifier = Modifier.testTag("mf-read-sensor$i")) { Text("Add this device's sensor reading${lux?.let { " (${fmtNum(it.toDouble(), 4)} lx)" } ?: ""}") }
                        TextButton(onClick = { rows.removeAt(i) }) { Text("Remove", color = Warn) }
                    }
                }
            }
            TextButton(onClick = { rows += RowState(defaultQ, MeasureModel.QUANTITIES[defaultQ]!!.second) }, modifier = Modifier.testTag("mf-add")) { Text("Add another quantity") }
            TextIn("Room and lighting", room, "mf-room") { room = it }
            DecimalField("Background light, display off (lx)", ambient, "mf-ambient") { ambient = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField("Temperature (°C)", temp, "mf-temp", Modifier.weight(1f)) { temp = it }
                DecimalField("Humidity (%)", hum, "mf-hum", Modifier.weight(1f)) { hum = it }
            }
            VCard("Measured spectrum (optional)") {
                Hint("A CSV with wavelength in nm and value. RGB values are never turned into a spectrum.")
                OutlinedButton(onClick = { act.openFile { text, name -> val sp = MeasureFiles.parseSpectrumCsv(text); if (sp == null) msg = "$name is not a two-column wavelength, value CSV." else { spectrum = sp; spectrumName = name } } }, modifier = Modifier.testTag("mf-spectrum")) { Text(if (spectrum == null) "Attach a spectrum file" else "Replace $spectrumName") }
                spectrum?.let { sp ->
                    Hint("${sp.wavelengthNm.size} points, ${jsNum(sp.wavelengthNm.first())} to ${jsNum(sp.wavelengthNm.last())} nm")
                    Choice("Kind", listOf("relative" to "Relative (arbitrary units)", "absolute" to "Absolute, W/(m² nm)"), spectrumKind, "mf-spectrum-kind") { spectrumKind = it }
                    SwitchRow("Spectrometer has a valid spectral calibration", spectrumCal, "mf-spectrum-cal") { spectrumCal = it }
                }
            }
            f.as7341?.let { a -> Note("AS7341 counts attached: gain ${fmtNum(VlpCore.asGain(a.again), 3)}×, ${fmtNum(VlpCore.asIntegrationMs(a.atime, a.astep), 4)} ms${if (a.dark != null) ", with a dark reading" else ", no dark reading (counts stay raw)"}. Relative units only.", modifier = Modifier.testTag("mf-as7341")) }
            OutlinedTextField(notes, { notes = it.take(4000) }, label = { Text("Experimental notes") }, minLines = 3, modifier = Modifier.fillMaxWidth().testTag("mf-notes"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    val readings = mutableListOf<MReading>()
                    for (r in rows) {
                        if (r.values.isBlank()) continue
                        val vals = parseValues(r.values) ?: run { msg = "Readings must be numbers, separated by commas."; return@Button }
                        val unc = r.uncertainty.trim().toDoubleOrNull()
                        readings += MReading(r.quantity, "", r.unit.trim(), vals, r.provenance, if (f.instrument.calibrated) "calibrated" else "raw", unc, if (unc != null) "entered by the user" else null)
                    }
                    val sp = spectrum?.let { MSpectrum(spectrumKind, if (spectrumKind == "absolute") "W/(m2 nm)" else "relative", it.wavelengthNm, it.values, "measured", "raw", spectrumCal) }
                    val err = ms.saveForm(readings, sp, room, ambient, temp, hum, notes)
                    if (err != null) msg = err else if (f.step != null) act.calSub = "run"
                }, modifier = Modifier.weight(1f).testTag("mf-save")) { Text("Save measurement") }
                OutlinedButton(onClick = { ms.form = null }, modifier = Modifier.weight(1f).testTag("mf-cancel")) { Text("Discard") }
            }
            if (msg.isNotEmpty()) Text(msg, color = Warn, modifier = Modifier.testTag("mf-msg"))
        }
    }
}

// ---------- distance and brightness run ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RunTab(act: MainActivity, st: MainState) {
    val ms = act.mstate
    val plan = ms.plan
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (plan == null) RunForm(act, st) else {
            val steps = plan.steps()
            val next = plan.next()
            VCard("Run in progress") {
                Text("${ms.profile(plan.profileId)?.name ?: plan.profileId} · ${plan.instrument.displayName} · ${MeasureModel.QUANTITIES[plan.quantity]?.first ?: plan.quantity} in ${plan.unit}", style = MaterialTheme.typography.bodyLarge)
                Text("${plan.done.size} of ${steps.size} steps recorded", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("r-progress"))
                Hint("Distances are measurement distances from the screen surface, not exposure advice. Each step shows the light for ${plan.durationS} s, then asks for ${plan.repeats} readings.")
                if (next != null) {
                    Note("Next: ${MeasureModel.target(next.target)?.name} at ${if (plan.levelKind == "hardware") "brightness" else "intensity"} ${pct(next.level)}, instrument at ${jsNum(next.distanceCm)} cm.", modifier = Modifier.testTag("r-next-text"))
                    Button(onClick = { act.startMeasurement(next) }, modifier = Modifier.fillMaxWidth().height(56.dp).testTag("r-next")) { Text("Show light for this step") }
                    OutlinedButton(onClick = {
                        val req = st.measurementRequest().let { r ->
                            val t = MeasureModel.target(next.target)!!
                            r.copy(target = t.id, hwBrightness = if (plan.levelKind == "hardware") next.level else r.hwBrightness, intensity = if (plan.levelKind == "software") next.level else plan.softwareIntensity)
                        }
                        act.openMeasurementForm(req, next, null, "no light shown by the app", null, null)
                    }, modifier = Modifier.fillMaxWidth().testTag("r-entry")) { Text("Enter readings for this step without the light") }
                } else Note("All steps are recorded. The curves are in Experiments, Dashboard.", Ok, Modifier.testTag("r-done"))
                OutlinedButton(onClick = { ms.discardPlan() }, modifier = Modifier.testTag("r-discard")) { Text("End this run") }
            }
            VCard("Steps") {
                steps.forEach { s ->
                    Row(Modifier.fillMaxWidth().testTag("r-step-${s.index}"), verticalAlignment = Alignment.CenterVertically) {
                        Text("${s.index + 1}.", modifier = Modifier.padding(end = 8.dp), color = Muted)
                        Text("${MeasureModel.target(s.target)?.name} · ${pct(s.level)} · ${jsNum(s.distanceCm)} cm", modifier = Modifier.weight(1f))
                        Text(if (s.key in plan.done) "recorded" else "to do", color = if (s.key in plan.done) Ok else Muted, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RunForm(act: MainActivity, st: MainState) {
    val ms = act.mstate
    var targets by remember { mutableStateOf(setOf("white")) }
    var kind by remember { mutableStateOf("hardware") }
    var levels by remember { mutableStateOf("0.25, 0.5, 1") }
    var distances by remember { mutableStateOf("5, 10, 20, 30, 50") }
    var repeats by remember { mutableIntStateOf(3) }
    var duration by remember { mutableIntStateOf(30) }
    var quantity by remember { mutableStateOf("illuminance") }
    var unit by remember { mutableStateOf("lx") }
    var msg by remember { mutableStateOf("") }
    VCard("Distance and brightness run") {
        Hint("Plans a series of steps: each light, at each level, at each distance. The device and instrument come from Measure. No inverse-square relation is assumed; each point is what you measure.")
        Choice("Device showing the light", ms.profiles.map { it.id to it.name }, ms.extras.profileId, "r-profile") { id -> ms.updateExtras { it.copy(profileId = id) } }
        Text("Lights", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MeasureModel.TARGETS.filter { it.key != "custom" }.forEach { t ->
                FilterChip(selected = t.key in targets, onClick = { targets = if (t.key in targets) targets - t.key else targets + t.key }, label = { Text(t.name) }, modifier = Modifier.testTag("r-t-${t.key}"))
            }
        }
        Choice("Levels change", listOf("hardware" to "Hardware brightness", "software" to "Software intensity"), kind, "r-kind") { kind = it }
        TextIn("Levels, 0 to 1, separated by commas", levels, "r-levels") { levels = it }
        if (kind == "software") Hint("Software levels above ${pct(st.limit)} are held at the limit set in Settings.")
        TextIn("Distances in cm, separated by commas", distances, "r-distances") { distances = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { NumberField("Repeats per step", repeats, 1, 20, "r-repeats") { repeats = it } }
            Box(Modifier.weight(1f)) { NumberField("Light per step (s)", duration, 5, 3600, "r-duration") { duration = it } }
        }
        Choice("Quantity", MeasureModel.QUANTITIES.filterKeys { it != "other" }.map { (k, v) -> k to v.first }, quantity, "r-quantity") { quantity = it; unit = MeasureModel.QUANTITIES[it]!!.second }
        TextIn("Unit", unit, "r-unit", max = 20) { unit = it }
        Hint("Instrument: ${ms.extras.instrument.displayName} (${ms.extras.instrument.calibrationStatus}). Change it in Measure.")
        Button(onClick = {
            val l = parseValues(levels); val d = parseValues(distances)
            msg = when {
                targets.isEmpty() -> "Choose at least one light."
                l == null || l.isEmpty() || l.any { it !in 0.0..1.0 } -> "Levels must be numbers from 0 to 1."
                d == null || d.isEmpty() || d.any { it <= 0 || it > 1000 } -> "Distances must be numbers from 0 to 1000 cm."
                else -> {
                    ms.createPlan(RunPlan.create(ms.extras.profileId, MeasureModel.TARGETS.map { it.key }.filter { it in targets }, l, kind, d, repeats, duration, quantity, unit.trim(), ms.extras.orientation, ms.extras.instrument, st.measure.intensity.coerceAtMost(st.limit)))
                    ""
                }
            }
        }, modifier = Modifier.fillMaxWidth().testTag("r-create")) { Text("Create run") }
        if (msg.isNotEmpty()) Text(msg, color = Warn, modifier = Modifier.testTag("r-msg"))
    }
}

// ---------- device profiles ----------

@Composable
fun ProfilesTab(act: MainActivity) {
    val ms = act.mstate
    var editing by remember { mutableStateOf<String?>(null) }
    var make by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("phone") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Note("Device optical values stay Unavailable until they are measured or taken from a named manufacturer source. Calibration stays pending until genuine measurements exist.")
        ms.profiles.forEach { p ->
            val stt = Profiles.status(p, ms.measurements)
            VCard(modifier = Modifier.testTag("p-${p.id}")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        Hint("${p.role.ifBlank { p.kind }} · ${plural(stt.genuine, "genuine measurement")}${if (stt.synthetic > 0) " · ${stt.synthetic} synthetic" else ""}")
                    }
                    StatusBadge(if (p.isSynthetic) "SYNTHETIC" else stt.status, Modifier.testTag("p-status-${p.id}"))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { editing = p.id }, modifier = Modifier.testTag("p-edit-${p.id}")) { Text("Edit") }
                    if (!p.builtin) TextButton(onClick = { ms.message = ms.deleteProfile(p.id) ?: "Deleted ${p.name}." }, modifier = Modifier.testTag("p-delete-${p.id}")) { Text("Delete", color = Warn) }
                }
            }
        }
        VCard("Add a device") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextIn("Manufacturer", make, "p-new-make", Modifier.weight(1f), 80) { make = it }
                TextIn("Model", model, "p-new-model", Modifier.weight(1f), 80) { model = it }
            }
            Choice("Kind", listOf("phone" to "Phone", "tablet" to "Tablet", "monitor" to "Monitor", "lighting" to "Lighting", "other" to "Other"), kind, "p-new-kind") { kind = it }
            Button(onClick = {
                if (make.isBlank() || model.isBlank()) ms.message = "Enter the manufacturer and model."
                else { editing = ms.addProfile(make.trim(), model.trim(), kind); make = ""; model = ""; ms.message = "" }
            }, modifier = Modifier.testTag("p-add")) { Text("Add device") }
        }
        if (ms.message.isNotEmpty()) Text(ms.message, color = Warn, modifier = Modifier.testTag("p-msg"))
    }
    editing?.let { id -> ms.profile(id)?.let { p -> ProfileEditor(act, p) { editing = null } } }
}

private class FieldState(val group: String, val key: String, val label: String, v: PValue) {
    var value by mutableStateOf(v.value?.let { if (it is Double) jsNum(it) else it.toString() } ?: "")
    var provenance by mutableStateOf(v.provenance)
    var source by mutableStateOf(v.source ?: "")
    val unit = v.unit
    fun toValue(): PValue {
        if (provenance == "unavailable") return PValue(null, unit, "unavailable", null)
        val t = value.trim()
        val numeric = unit != "text" && unit != "px" && t.toDoubleOrNull()?.isFinite() == true
        return PValue(if (t.isEmpty()) null else if (numeric) t.toDouble() else t, unit, provenance, source.trim().ifEmpty { null })
    }
}

@Composable
fun ProfileEditor(act: MainActivity, p: DeviceProfile, onClose: () -> Unit) {
    val ms = act.mstate
    val fields = remember(p.id) {
        DeviceProfile.DISPLAY_FIELDS.map { (k, l, _) -> FieldState("display", k, l, p.display[k]!!) } +
            FieldState("brightness", "", "Brightness control", p.brightnessControl) +
            DeviceProfile.OPTICAL_FIELDS.map { (k, l, _) -> FieldState("optical", k, l, p.optical[k]!!) }
    }
    var cal by remember(p.id) { mutableStateOf(p.calStatus) }
    var vBy by remember(p.id) { mutableStateOf(p.validatedBy ?: "") }
    var at by remember(p.id) { mutableStateOf(p.validatedAt ?: "") }
    var method by remember(p.id) { mutableStateOf(p.method ?: "") }
    var notes by remember(p.id) { mutableStateOf(p.notes) }
    var msg by remember(p.id) { mutableStateOf("") }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(20.dp).testTag("p-editor"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(p.name, style = MaterialTheme.typography.headlineSmall)
            Hint("Each value is Measured, Manufacturer-specified, Estimated or Unavailable. Anything other than Unavailable needs its source.")
            fields.forEach { f ->
                VCard(f.label) {
                    Choice("Provenance", PROV_NAMES, f.provenance, "pf-p-${f.group}-${f.key}") { f.provenance = it }
                    if (f.provenance != "unavailable") {
                        TextIn("Value${if (f.unit != "text") " (${f.unit})" else ""}", f.value, "pf-v-${f.group}-${f.key}") { f.value = it }
                        TextIn("Source", f.source, "pf-s-${f.group}-${f.key}", max = 300) { f.source = it }
                    }
                }
            }
            VCard("Calibration") {
                Choice("Status", listOf("pending" to "Pending", "collected" to "Measured, not validated", "validated" to "Validated"), cal, "p-cal-status") { cal = it }
                TextIn("Validated by", vBy, "p-cal-by", max = 80) { vBy = it }
                TextIn("Validated on (date)", at, "p-cal-at", max = 40) { at = it }
                TextIn("Validation method", method, "p-cal-method", max = 300) { method = it }
                Hint("Validated needs genuine measurements, who validated it, the date and the method.")
            }
            OutlinedTextField(notes, { notes = it.take(2000) }, label = { Text("Notes") }, minLines = 2, modifier = Modifier.fillMaxWidth().testTag("p-notes"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    val disp = fields.filter { it.group == "display" }.associate { it.key to it.toValue() }
                    val opt = fields.filter { it.group == "optical" }.associate { it.key to it.toValue() }
                    val bc = fields.first { it.group == "brightness" }.toValue()
                    val bad = fields.firstOrNull { it.provenance != "unavailable" && (it.value.isBlank() || it.source.isBlank()) }
                    if (bad != null) { msg = "${bad.label}: a value other than Unavailable needs both the value and its source."; return@Button }
                    val next = p.copy(display = disp, optical = opt, brightnessControl = bc, calStatus = cal, validatedBy = vBy.trim().ifEmpty { null }, validatedAt = at.trim().ifEmpty { null }, method = method.trim().ifEmpty { null }, notes = notes)
                    val err = ms.saveProfile(next)
                    if (err != null) msg = err else onClose()
                }, modifier = Modifier.weight(1f).testTag("p-save")) { Text("Save") }
                OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f).testTag("p-cancel")) { Text("Cancel") }
            }
            if (msg.isNotEmpty()) Text(msg, color = Warn, modifier = Modifier.testTag("p-editor-msg"))
        }
    }
}

// ---------- optional AS7341 sensor ----------

@Composable
fun SensorTab(act: MainActivity) {
    val ms = act.mstate
    var gain by remember { mutableIntStateOf(4) }
    var atime by remember { mutableIntStateOf(29) }
    var astep by remember { mutableIntStateOf(599) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Note("The optional ESP32 + AS7341 sensor gives raw channel counts in relative units. It is not a calibrated spectrometer, so its readings are always recorded as uncalibrated. Hardware testing is pending.")
        VCard("Connection") {
            ValueRow("Bluetooth Low Energy", if (act.ble?.connected == true) "connected" else "not connected", valueTag = "s-conn")
            ValueRow("USB serial", "not supported in this app")
            ValueRow("Sensor log file import", "supported")
            Text(act.sensorStatus, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("s-status"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { act.connectSensor() }, modifier = Modifier.testTag("s-ble")) { Text("Connect over Bluetooth") }
                OutlinedButton(onClick = {
                    act.openFile { text, name ->
                        val r = MeasureFiles.import(text, name)
                        if (r.kind != "sensor") act.sensorStatus = "No sensor packets in $name."
                        else { ms.sensorPackets = r.packets; act.sensorStatus = "Read ${r.packets.size} packet(s) from $name${if (r.rejected > 0) "; ${r.rejected} rejected" else ""}." }
                    }
                }, modifier = Modifier.testTag("s-file")) { Text("Import a sensor log") }
            }
            Hint("USB serial needs the web app in a browser that supports Web Serial.")
        }
        VCard("Sensor settings") {
            NumberField("Gain step (0 to 10)", gain, 0, 10, "s-gain") { gain = it }
            Hint("Gain ${fmtNum(VlpCore.asGain(gain), 3)}×")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { NumberField("ATIME", atime, 0, 255, "s-atime") { atime = it } }
                Box(Modifier.weight(1f)) { NumberField("ASTEP", astep, 0, 65534, "s-astep") { astep = it } }
            }
            Hint("Integration time ${fmtNum(VlpCore.asIntegrationMs(atime, astep), 4)} ms; full scale ${jsNum(VlpCore.asFullScale(atime, astep))} counts.", Modifier.testTag("s-tint"))
            val on = act.ble?.connected == true
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { act.ble?.send("SET $gain $atime $astep") }, enabled = on, modifier = Modifier.testTag("s-apply")) { Text("Apply") }
                OutlinedButton(onClick = { act.ble?.send("DARK") }, enabled = on, modifier = Modifier.testTag("s-dark")) { Text("Dark reading") }
                TextButton(onClick = { ms.sensorPackets = emptyList() }, modifier = Modifier.testTag("s-clear")) { Text("Clear") }
            }
            Hint("Take the dark reading with the screen off or the sensor covered.")
        }
        val block = MeasureFiles.as7341FromPackets(ms.sensorPackets)
        VCard("Latest readings") {
            val last = ms.sensorPackets.lastOrNull { !it.dark }
            BarChart(
                bars = if (last == null) emptyList() else MeasureModel.AS7341_CHANNELS.mapIndexed { i, ch -> Bar(ch + (MeasureModel.AS7341_CENTRE_NM[i]?.let { " $it nm" } ?: ""), last.counts[ch]?.toDouble(), color = SLOTS[0]) },
                yLabel = "Counts (raw)", empty = "No light readings yet.", tag = "s-chart",
            )
            Hint("${ms.sensorPackets.count { !it.dark }} light and ${ms.sensorPackets.count { it.dark }} dark packet(s).")
            Button(onClick = {
                val b = block ?: return@Button
                val req = act.state.measurementRequest()
                act.openMeasurementForm(req, null, null, "measured with the sensor", null, null)
                act.mstate.form = act.mstate.form?.copy(as7341 = b.block, instrument = Instrument("as7341", "ams OSRAM", "AS7341", null, "uncalibrated", null, null), entry = if (act.ble?.connected == true) "sensor-ble" else "file-import")
            }, enabled = block != null, modifier = Modifier.testTag("s-use")) { Text("Use these readings") }
        }
    }
}

// ---------- this device ----------

@Composable
fun CapabilitiesCard(act: MainActivity) {
    VCard("Native capabilities on this device") {
        val ls = remember { DeviceInfo.lightSensor(act) }
        val headroom = remember { DeviceInfo.thermalHeadroom(act) }
        val rows = listOf(
            Triple("Window brightness control", Availability.AVAILABLE, "Per-app, restored when a session ends"),
            Triple("Immersive full screen", Availability.AVAILABLE, "System bars hidden during a session"),
            Triple("Keep screen awake", Availability.AVAILABLE, "While a session runs, if enabled in Settings"),
            Triple("Device and display identification", Availability.AVAILABLE, "Manufacturer, model, resolution, refresh rate"),
            Triple("Ambient light sensor", if (ls != null) Availability.AVAILABLE else Availability.UNSUPPORTED, if (ls != null) "Uncalibrated lux" else "No sensor reported"),
            Triple("Battery level and charging", Availability.AVAILABLE, "From the battery service"),
            Triple("Thermal status", Availability.AVAILABLE, "Severe or higher ends a session"),
            Triple("Thermal headroom forecast", if (headroom.isNaN()) Availability.UNSUPPORTED else Availability.AVAILABLE, if (headroom.isNaN()) "Device gives no forecast" else "Checked every 10 s in a session"),
            Triple("Bluetooth sensor link", if (act.packageManager.hasSystemFeature("android.hardware.bluetooth_le")) Availability.AVAILABLE else Availability.UNSUPPORTED, "For the optional AS7341 sensor"),
            Triple("Spectral measurement", Availability.UNSUPPORTED, "Needs an external instrument"),
        )
        rows.forEach { (name, a, detail) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("cap-$name")) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge)
                    Hint(detail)
                }
                AvailabilityBadge(a)
            }
        }
    }
}

@Composable
fun DeviceCard(act: MainActivity) {
    var lux by remember { mutableStateOf<Float?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val r = LightSensorReader(act) { lux = it }
        r.start()
        onDispose { r.stop() }
    }
    LaunchedEffect(Unit) { while (true) { delay(2000); tick++ } }
    val sections = remember { DeviceInfo.sections(act) }
    VCard("Device characteristics") {
        Hint("Read from Android now. These are not optical measurements.")
        val battery = remember(tick) { DeviceInfo.battery(act) }
        val thermal = remember(tick) { DeviceInfo.thermalStatus(act) }
        val headroom = remember(tick) { DeviceInfo.thermalHeadroom(act) }
        val hasLight = remember { DeviceInfo.lightSensor(act) != null }
        Text("Live", style = MaterialTheme.typography.titleMedium)
        FactRow("Ambient light", when {
            !hasLight -> "Not supported (no sensor)"
            lux == null -> "Waiting for a reading"
            else -> "%.1f lux (uncalibrated)".format(lux)
        }, if (hasLight) Availability.AVAILABLE else Availability.UNSUPPORTED, "live-lux")
        FactRow("Battery", battery.percent?.let { "$it % · ${if (battery.charging == true) "charging" else "not charging"} · ${battery.plugged}" } ?: "Unavailable",
            if (battery.percent != null) Availability.AVAILABLE else Availability.UNAVAILABLE, "live-battery")
        FactRow("Battery temperature", battery.temperatureC?.let { "%.1f °C".format(it) } ?: "Unavailable", if (battery.temperatureC != null) Availability.AVAILABLE else Availability.UNAVAILABLE, "live-batt-temp")
        FactRow("Thermal status", DeviceInfo.thermalStatusName(thermal), Availability.AVAILABLE, "live-thermal")
        FactRow("Thermal headroom", if (headroom.isNaN()) "Not supported" else "%.2f (1.0 = severe throttling expected)".format(headroom),
            if (headroom.isNaN()) Availability.UNSUPPORTED else Availability.AVAILABLE, "live-headroom")
        sections.forEach { s ->
            Text(s.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
            s.facts.forEach { f -> FactRow(f.label, f.value, f.availability, null) }
        }
    }
}

@Composable
fun FactRow(label: String, value: String, a: Availability, tag: String?) {
    Column(if (tag != null) Modifier.testTag(tag) else Modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.weight(1f))
            if (a != Availability.AVAILABLE) AvailabilityBadge(a)
        }
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
