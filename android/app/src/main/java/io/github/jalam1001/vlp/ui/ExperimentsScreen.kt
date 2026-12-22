package io.github.jalam1001.vlp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import io.github.jalam1001.vlp.data.LightRecord
import io.github.jalam1001.vlp.data.Reading
import io.github.jalam1001.vlp.session.SessionActivity
import io.github.jalam1001.vlp.ui.theme.Accent
import io.github.jalam1001.vlp.ui.theme.Bg
import io.github.jalam1001.vlp.ui.theme.Line
import io.github.jalam1001.vlp.ui.theme.Panel2

@Composable
fun ExperimentsScreen(act: MainActivity, st: MainState) {
    var filter by remember { mutableStateOf("all") }
    var confirmClear by remember { mutableStateOf(false) }
    val list = st.records.filter { filter == "all" || it.type == filter }
    Columns(
        left = {
            VCard("Records") {
                val n = st.records.size
                val nm = st.records.count { it.type == "measurement" }
                Text("${plural(n, "record")} on this device · ${plural(nm, "measurement")} · ${plural(n - nm, "session")}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("records-count"))
                Hint("Every session and measurement is recorded automatically. Open a record to add external instrument readings, the measurement distance and notes.")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { act.shareExport("json") }, enabled = n > 0, modifier = Modifier.weight(1f).testTag("export-json")) { Text("Share JSON") }
                    Button(onClick = { act.shareExport("csv") }, enabled = n > 0, modifier = Modifier.weight(1f).testTag("export-csv")) { Text("Share CSV") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { act.saveExport("json") }, enabled = n > 0, modifier = Modifier.weight(1f).testTag("save-json")) { Text("Save JSON file") }
                    OutlinedButton(onClick = { act.saveExport("csv") }, enabled = n > 0, modifier = Modifier.weight(1f).testTag("save-csv")) { Text("Save CSV file") }
                }
                Hint("Exports hold settings and the device's own sensor readings. They are preliminary measurement records, not an optical calibration (planned for v0.3.0).")
            }
            VCard("Exposure arithmetic") {
                Text("Energy density D (J/cm²) = irradiance I (mW/cm²) × time t (s) ÷ 1000. The core implements this formula, but the app only uses it with irradiance that was actually measured. It never derives irradiance from pixel values or lux, and equal energy delivered at different irradiances need not have equal biological effects.", style = MaterialTheme.typography.bodyMedium)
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
            text = { Text("This removes every session and measurement record stored on this device. Export first if you want to keep them.") },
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
