package io.github.jalam1001.vlp.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.jalam1001.vlp.core.MeasureTargets
import io.github.jalam1001.vlp.core.hex
import io.github.jalam1001.vlp.core.unpack
import io.github.jalam1001.vlp.device.Availability
import io.github.jalam1001.vlp.device.DeviceInfo
import io.github.jalam1001.vlp.device.LightSensorReader
import io.github.jalam1001.vlp.ui.theme.Line
import io.github.jalam1001.vlp.ui.theme.Muted
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalibrationScreen(act: MainActivity, st: MainState) {
    var confirm by remember { mutableStateOf(false) }
    Columns(
        left = {
            VCard("Measurement mode") {
                Hint("Shows one steady, uniform colour for an external instrument to read. This is groundwork for optical characterisation in v0.3.0, not a calibration.")
                val m = st.measure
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
                SliderRow("Software intensity", m.intensity.toFloat(), 0f..st.limit.toFloat(), pct(m.intensity), "m-intensity") { v -> st.updateMeasure { it.copy(intensity = (v * 100).roundToInt() / 100.0) } }
                Hint("Software intensity is limited to ${pct(st.limit)} in Settings.")
                NumberField("Measurement duration (s)", m.durationSec, 10, 3600, "m-duration") { v -> st.updateMeasure { it.copy(durationSec = v) } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10, 30, 60, 120, 300).forEach { v -> FilterChip(selected = m.durationSec == v, onClick = { st.updateMeasure { it.copy(durationSec = v) } }, label = { Text(if (v < 60) "$v s" else "${v / 60} min") }) }
                }
            }
            VCard("Active settings") { MeasureSummary(st) }
            Button(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth().height(58.dp).testTag("measure-review")) {
                Text("Review and start measurement", style = MaterialTheme.typography.titleMedium)
            }
        },
        right = {
            CapabilitiesCard(act)
            DeviceCard(act)
            TestDevicesCard(act)
        },
    )
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Start this measurement?") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { MeasureSummary(st) } },
            confirmButton = {
                Button(onClick = { confirm = false; act.startSession(st.measurementRequest()) }, modifier = Modifier.testTag("measure-start")) { Text("Start full screen") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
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
            Triple("Spectral measurement", Availability.UNSUPPORTED, "Needs an external instrument (v0.3.0)"),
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

@Composable
fun TestDevicesCard(act: MainActivity) {
    val devices = remember {
        runCatching {
            act.assets.list("devices").orEmpty().sorted().map { f ->
                val o = JSONObject(act.assets.open("devices/$f").bufferedReader().readText())
                var total = 0
                var unavailable = 0
                fun walk(x: Any?) {
                    when (x) {
                        is JSONObject -> if (x.has("provenance")) { total++; if (x.optString("provenance") == "unavailable") unavailable++ } else x.keys().forEach { walk(x.get(it)) }
                        is org.json.JSONArray -> for (i in 0 until x.length()) walk(x.get(i))
                    }
                }
                walk(o)
                Triple("${o.optString("manufacturer")} ${o.optString("model")}", o.optString("role"), "$unavailable of $total values unavailable")
            }
        }.getOrDefault(emptyList())
    }
    VCard("Test devices") {
        Hint("Every optical value is recorded as Unavailable until it is measured or taken from a named manufacturer source. No value here is estimated or invented.")
        devices.forEach { (name, role, summary) ->
            Column {
                Text(name, style = MaterialTheme.typography.titleSmall)
                Hint("$role · optical values: $summary")
            }
        }
        if (devices.isEmpty()) Hint("Device list not available.")
    }
}
