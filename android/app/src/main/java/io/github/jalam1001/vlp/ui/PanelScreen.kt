package io.github.jalam1001.vlp.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.jalam1001.vlp.core.Modes
import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.core.hex
import io.github.jalam1001.vlp.core.unpack
import io.github.jalam1001.vlp.session.SessionActivity
import io.github.jalam1001.vlp.ui.theme.Accent
import io.github.jalam1001.vlp.ui.theme.Line
import io.github.jalam1001.vlp.ui.theme.Muted
import io.github.jalam1001.vlp.ui.theme.Panel2
import io.github.jalam1001.vlp.ui.theme.Warn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/** Two columns on a tablet, one on a phone. */
@Composable
fun Columns(left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) {
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    if (wide) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = left)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = right)
        }
    } else {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).testTag("scroll"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { left(); right() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PanelScreen(act: MainActivity, st: MainState) {
    val c = st.panel
    val perRow = if (LocalConfiguration.current.screenWidthDp >= 600) 3 else 2
    Columns(
        left = {
            VCard("Mode") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = perRow) {
                    Modes.ALL.forEach { m -> ModeTile(m.id, m.code, m.name, st.swatch(m.id), m.id == c.mode, Modifier.weight(1f)) { st.updatePanel { it.copy(mode = m.id) } } }
                }
                val mode = Modes.byId(c.mode)
                Text(mode.description, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("mode-desc"))
                mode.experimentalText?.let { Note("Experimental mode. $it", Warn, Modifier.testTag("experimental")) }
                ModeKnowledgeLink(act, mode.code)
            }
            VCard("Light") { LightControls(st) }
            VCard("Screen brightness") {
                SwitchRow("Set the screen brightness for the session", c.setHwBrightness, "hw-switch") { v -> st.updatePanel { it.copy(setHwBrightness = v) } }
                if (c.setHwBrightness) {
                    SliderRow("Hardware brightness", c.hwBrightness.toFloat(), 0.01f..1f, pct(c.hwBrightness), "hw") { v -> st.updatePanel { it.copy(hwBrightness = (v * 100).roundToInt() / 100.0) } }
                }
                Hint("Hardware brightness sets this app's window brightness while the light is on, separately from software intensity. Your system brightness setting is not changed, and the screen goes back to it when the session ends. It is a setting, not a measured light output.")
            }
        },
        right = {
            VCard("Preview") {
                val col = st.previewColor()
                Box(Modifier.fillMaxWidth().height(132.dp).background(packedColor(col), RoundedCornerShape(14.dp)).border(1.dp, Line, RoundedCornerShape(14.dp)).testTag("swatch"))
                ValueRow("Pixel value", hex(col), valueTag = "ro-hex")
                ValueRow("RGB", unpack(col).joinToString(", "))
                ValueRow("Nominal relative luminance", "%.1f %%".format(VlpCore.relativeLuminance(col) * 100))
                Hint("Nominal values assume an sRGB display. They are not measurements of this screen's light output.")
                Button(
                    onClick = { act.startSession(st.sessionRequest()) },
                    modifier = Modifier.fillMaxWidth().height(58.dp).testTag("start"),
                ) {
                    Text("Start ${Modes.byId(c.mode).name.lowercase()} · ${SessionActivity.fmtTime(st.totalMs())}", style = MaterialTheme.typography.titleMedium)
                }
                Hint("During a session: tap the light for controls. Double tap, Back or STOP ends it at once. Leaving the app or locking the screen also ends it.")
            }
            PresetsCard(st)
            HistoryCard(st)
        },
    )
}

@Composable
fun ModeTile(id: Int, code: String, name: String, swatch: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .background(if (selected) Accent.copy(alpha = 0.12f) else Panel2, shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Accent else Line, shape)
            .clickable(onClick = onClick)
            .padding(12.dp)
            .testTag("mode-$id"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(code, style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.weight(1f))
            if (id == 3) Box(Modifier.width(30.dp).height(14.dp).background(Brush.horizontalGradient(listOf(Color.Black, Color(0xFFFF8A2A), packedColor(swatch))), RoundedCornerShape(7.dp)))
            else Dot(packedColor(swatch), 16)
        }
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LightControls(st: MainState) {
    val c = st.panel
    val m = c.mode
    val p = st.params()
    @Composable
    fun chan(i: Int, name: String) {
        val lo = VlpCore.modeMin(m, i).toFloat()
        val hi = VlpCore.modeMax(m, i).toFloat()
        SliderRow(name, p[i].toFloat(), lo..hi, p[i].roundToInt().toString(), "p$i") { v -> st.setParam(i, v.roundToInt().toDouble()) }
    }
    when (m) {
        1 -> SliderRow("Apparent colour temperature", p[0].toFloat(), VlpCore.modeMin(1, 0).toFloat()..VlpCore.modeMax(1, 0).toFloat(), "${p[0].roundToInt()} K", "p0") { v -> st.setParam(0, (v / 100).roundToInt() * 100.0) }
        2 -> { chan(0, "Red"); chan(1, "Green"); chan(2, "Blue") }
        4 -> { chan(0, "Red"); chan(1, "Green (max ${VlpCore.modeMax(4, 1).roundToInt()})"); LockedRow("Blue") }
        5 -> { LockedRow("Red"); chan(1, "Green"); LockedRow("Blue") }
        6 -> { chan(0, "Red"); LockedRow("Green"); LockedRow("Blue") }
        3 -> {
            val s = c.sunrise
            val lim = st.limit.toFloat()
            SliderRow("Start intensity", s.startI.toFloat(), 0f..lim, pct(s.startI), "sr-start") { v -> st.updatePanel { it.copy(sunrise = it.sunrise.copy(startI = (v * 100).roundToInt() / 100.0)) } }
            SliderRow("Final intensity", s.endI.toFloat(), 0f..lim, pct(s.endI), "sr-end") { v -> st.updatePanel { it.copy(sunrise = it.sunrise.copy(endI = (v * 100).roundToInt() / 100.0)) } }
            SliderRow("Final apparent colour temperature", s.endCct.toFloat(), VlpCore.modeMin(3, 0).toFloat()..VlpCore.modeMax(3, 0).toFloat(), "${s.endCct.roundToInt()} K", "sr-cct") { v -> st.updatePanel { it.copy(sunrise = it.sunrise.copy(endCct = (v / 100).roundToInt() * 100.0)) } }
            var open by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
                OutlinedTextField(
                    value = Modes.PROFILES[s.profile], onValueChange = {}, readOnly = true, label = { Text("Transition profile") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable).testTag("sr-profile"),
                )
                ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    Modes.PROFILES.forEachIndexed { i, name ->
                        DropdownMenuItem(text = { Text(name) }, onClick = { open = false; st.updatePanel { it.copy(sunrise = it.sunrise.copy(profile = i)) } })
                    }
                }
            }
            NumberField("Hold at final colour (min)", s.holdMin, 0, 120, "sr-hold") { v -> st.updatePanel { it.copy(sunrise = it.sunrise.copy(holdMin = v)) } }
        }
    }
    if (m != 3) {
        SliderRow("Software intensity", c.intensity.toFloat(), 0f..st.limit.toFloat(), pct(c.intensity), "intensity") { v -> st.updatePanel { it.copy(intensity = (v * 100).roundToInt() / 100.0) } }
        Hint("Limited to ${pct(st.limit)} in Settings. Starts at a conservative ${pct(VlpCore.defaultIntensity())}. Intensity scales linear light, so 50 % asks for half the nominal light output.")
    }
    val dur = if (m == 3) c.sunrise.riseMin else c.durationMin
    val setDur = { v: Int -> st.updatePanel { if (m == 3) it.copy(sunrise = it.sunrise.copy(riseMin = v)) else it.copy(durationMin = v) } }
    NumberField(if (m == 3) "Rise time (min)" else "Duration (min)", dur, 1, 180, "duration") { setDur(it) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(5, 10, 15, 20, 30).forEach { v -> FilterChip(selected = dur == v, onClick = { setDur(v) }, label = { Text("$v min") }, modifier = Modifier.testTag("dur-$v")) }
    }
}

@Composable
fun NumberField(label: String, value: Int, min: Int, max: Int, tag: String, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { s ->
            text = s.filter { it.isDigit() }.take(4)
            text.toIntOrNull()?.let { if (it in min..max) onChange(it) }
        },
        label = { Text(label) },
        supportingText = { Text("$min to $max") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}

@Composable
fun PresetsCard(st: MainState) {
    VCard("Presets") {
        var name by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("Preset name") }, singleLine = true, modifier = Modifier.weight(1f).testTag("preset-name"))
            Button(onClick = { st.savePreset(name); name = "" }, enabled = name.isNotBlank(), modifier = Modifier.testTag("preset-save")) { Text("Save") }
        }
        if (st.presets.isEmpty()) Hint("No presets yet. Set up a light and save it here; presets stay on this device.")
        st.presets.forEach { pr ->
            val mode = Modes.byId(pr.config.mode)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("preset-${pr.name}")) {
                Column(Modifier.weight(1f)) {
                    Text(pr.name, style = MaterialTheme.typography.titleSmall)
                    val detail = if (pr.config.mode == 3) "${pr.config.sunrise.riseMin} min rise to ${pct(pr.config.sunrise.endI)}" else "${pct(pr.config.intensity)} · ${pr.config.durationMin} min"
                    Hint("${mode.code} ${mode.name} · $detail")
                }
                TextButton(onClick = { st.loadPreset(pr) }) { Text("Load") }
                TextButton(onClick = { st.deletePreset(pr) }) { Text("Delete", color = Muted) }
            }
        }
    }
}

private val whenFmt = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault())

fun fmtWhen(iso: String): String = runCatching { whenFmt.format(Instant.parse(iso)) }.getOrDefault(iso)

@Composable
fun HistoryCard(st: MainState) {
    VCard("Session history") {
        val h = st.records.filter { it.type == "session" }.take(20)
        if (h.isEmpty()) Hint("No sessions yet.")
        h.forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("history-item")) {
                Dot(runCatching { packedColor(r.displayedHex.removePrefix("#").toInt(16)) }.getOrDefault(Color.Black), 20)
                Column(Modifier.weight(1f)) {
                    Text("${r.modeCode} ${r.modeName} · ${SessionActivity.fmtTime(r.exposureS * 1000)} of ${SessionActivity.fmtTime(r.plannedS * 1000)}", style = MaterialTheme.typography.bodyMedium)
                    Hint("${fmtWhen(r.startedAt)} · ${r.endReason}")
                }
            }
        }
        if (h.isNotEmpty()) Hint("Full records, with export, are in Experiments.")
    }
}
