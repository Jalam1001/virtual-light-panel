package io.github.jalam1001.vlp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.jalam1001.vlp.BuildConfig
import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.data.Kb
import io.github.jalam1001.vlp.ui.theme.Accent
import io.github.jalam1001.vlp.ui.theme.Line
import io.github.jalam1001.vlp.ui.theme.Muted
import io.github.jalam1001.vlp.ui.theme.Ok
import io.github.jalam1001.vlp.ui.theme.Panel2
import io.github.jalam1001.vlp.ui.theme.Warn
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.sin

// Labels shared with the web app (web/js/kbui.js).
val VER_LABEL = mapOf("unreviewed" to "Unreviewed", "source_verified" to "Source verified", "scientifically_reviewed" to "Scientifically reviewed", "approved_for_guidance" to "Approved for practical guidance", "superseded_or_withdrawn" to "Superseded or withdrawn")
val EVI_LABEL = mapOf(
    "established_clinical_or_guideline" to "Established clinical application or authoritative guideline", "systematic_review_human" to "Systematic review or meta-analysis of human studies",
    "controlled_human" to "Controlled human study", "preliminary_or_observational_human" to "Preliminary or observational human study", "animal" to "Animal study",
    "cellular_or_laboratory" to "Cellular or laboratory study", "hypothesis_or_theoretical" to "Hypothesis or theoretical proposal",
)
val CAT_LABEL = mapOf("clinical" to "Established clinical protocol", "experimental" to "Published experimental conditions", "unverified" to "Unverified or incomplete", "summary" to "Study-level summary (not a protocol)", "reviewed" to "Reviewed practical recommendation", "not_approved" to "Not approved as guidance")
val OVERALL_LABEL = mapOf("achievable" to "Physically achievable based on validated measurements", "partial" to "Partially achievable", "not_achievable" to "Not achievable with the selected device", "insufficient" to "Insufficient measurement data")
val OUTCOME_LABEL = listOf("Met", "Not met", "Not possible with a display", "No device measurement", "Measured but not validated", "Not reported by the protocol", "Protocol incomplete", "Needs expert spectral comparison")
private val MISSING_TEXT = mapOf(
    "wavelength" to "Peak wavelengths from a calibrated spectroradiometer", "irradiance" to "Irradiance from a calibrated radiometer", "illuminance" to "Illuminance from a calibrated lux meter",
    "luminance" to "Luminance from a calibrated luminance meter", "area" to "Measured active area", "distance" to "Measurements at the protocol's distance",
    "spd" to "Spectrum from a calibrated spectroradiometer", "bandwidth" to "Bandwidth of the display primaries", "energy_density" to "Irradiance (energy density follows from it)",
)
private val SYNTH_COLOR = Color(0xFFFF9FD0)
private val GROUP_COLOR = mapOf("light" to Color(0xFFFFB547), "targets" to Color(0xFF7FD18B), "mechanisms" to Color(0xFF9AD0FF), "outcomes" to Color(0xFFFF8A65), "researchers" to Color(0xFFD7B8FF),
    "publications" to Color(0xFFE9EDF2), "protocols" to Color(0xFFFFD08A), "hardware" to Color(0xFF8FD3D3), "other" to Color(0xFF9AA5B1))
private val REGION_BRUSH = mapOf(
    "UVC" to listOf(Color(0xFF4B2A7A)), "UVB" to listOf(Color(0xFF5D34A0)), "UVA" to listOf(Color(0xFF7646C4)),
    "violet_blue" to listOf(Color(0xFF7A3CFF), Color(0xFF3D5CFF), Color(0xFF1FA6FF)), "green" to listOf(Color(0xFF22D3A6), Color(0xFF4CE04C), Color(0xFFB6E83A)),
    "yellow_amber" to listOf(Color(0xFFE8E83A), Color(0xFFFFC233), Color(0xFFFF9A1F)), "red" to listOf(Color(0xFFFF5A1F), Color(0xFFE0221A), Color(0xFF7A0D0D)),
    "NIR_IRA" to listOf(Color(0xFF4A1212)), "longwave_IR" to listOf(Color(0xFF2A0D0D)),
)

fun human(s: String) = s.replace('_', ' ').replaceFirstChar { it.uppercase() }
private fun JSONObject.o(k: String): Any? = opt(k).takeUnless { it == null || it == JSONObject.NULL }
private fun idTag(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

private fun label(kb: KbState, id: String) = Kb.nodeInfo(kb.index, id)?.title ?: id

@Composable
private fun Badge(text: String, color: Color = Muted, tag: String? = null) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = color,
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp).let { if (tag != null) it.testTag(tag) else it })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Badges(kb: KbState, r: Kb.Rec) {
    val rec = r.rec
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Badge(kb.spec.types.getValue(r.type).label)
        if (r.synthetic) Badge("SYNTHETIC", SYNTH_COLOR)
        (rec.o("evidence") as? String)?.let { Badge(EVI_LABEL[it] ?: it) }
        if (r.dataset != Kb.BUILTIN_DATASET) {
            val v = (rec.o("verification") as? JSONObject)?.optString("status") ?: ""
            Badge(VER_LABEL[v] ?: v, if (v == "approved_for_guidance" || v == "scientifically_reviewed") Ok else Muted)
        }
        if (r.type == "protocols") Badge(CAT_LABEL.getValue(Kb.protocolCategory(rec)), Accent)
        if (r.type == "recommendations") Kb.recommendationCategory(rec).let { Badge(CAT_LABEL.getValue(it), if (it == "reviewed") Ok else Accent) }
        if ((r.type == "protocols" || r.type == "recommendations") && Kb.highRisk(rec)) Badge("High risk: never run from the app", Warn)
    }
}

@Composable
private fun ItemRow(kb: KbState, id: String, trailing: (@Composable () -> Unit)? = null, onOpen: () -> Unit) {
    val r = kb.index.records[id] ?: return
    Row(
        Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(12.dp)).clickable(onClick = onOpen).padding(12.dp).testTag("kb-item-${idTag(id)}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(r.title, style = MaterialTheme.typography.bodyLarge)
            Hint(id)
            Badges(kb, r)
        }
        trailing?.invoke()
    }
}

private fun stamp() = java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).format(java.util.Date())

fun openRecord(act: MainActivity, id: String) {
    act.kb.selected = id
    act.kbSub = "browse"
    act.section = Section.KNOWLEDGE
}

fun showModeKnowledge(act: MainActivity, mode: String) {
    act.kb.query = ""; act.kb.typeFilter = null; act.kb.filters = Kb.Filters(mode = mode); act.kb.selected = null
    act.kbSub = "browse"; act.section = Section.KNOWLEDGE
}

private fun banner(kb: KbState): String {
    val n = kb.index.order.size - kb.spec.builtinObjectives.size
    val real = kb.index.order.count { val r = kb.index.records.getValue(it); !r.synthetic && r.dataset != Kb.BUILTIN_DATASET }
    val sets = kb.genuineDatasets
    return if (sets == 0) {
        if (n == 0) "No scientific datasets are installed yet. The reviewed datasets will be supplied separately; until then the browser holds only the three principal health objectives. You can import a dataset, or load SYNTHETIC test data to try the tools (Data)."
        else "No scientific datasets are installed yet. $n SYNTHETIC test records are loaded for trying the tools."
    } else {
        val reviewed = kb.index.order.count {
            val r = kb.index.records.getValue(it)
            !r.synthetic && r.dataset != Kb.BUILTIN_DATASET && r.rec.optJSONObject("verification")?.optString("status") in listOf("scientifically_reviewed", "approved_for_guidance")
        }
        "$real scientific record${if (real == 1) "" else "s"} from $sets dataset${if (sets == 1) "" else "s"}${if (kb.syntheticLoaded) ", plus ${n - real} SYNTHETIC test records" else ""}. Search, filters and links work offline." +
            if (reviewed == 0) " Records are checked against their sources but have not had a scientific review yet, so no recommendation is shown as guidance." else ""
    }
}

// ======================= Knowledge =======================

@Composable
fun KnowledgeScreen(act: MainActivity) {
    val kb = act.kb
    Column(Modifier.fillMaxSize()) {
        SubTabs(listOf("browse" to "Browse", "spectrum" to "Spectrum", "graph" to "Graph", "data" to "Data"), act.kbSub, "kb") { act.kbSub = it }
        when (act.kbSub) {
            "spectrum" -> SpectrumView(act)
            "graph" -> GraphView(act)
            "data" -> DataView(act)
            else -> BrowseView(act)
        }
    }
}

@Composable
private fun BannerNotes(kb: KbState) {
    Note(banner(kb), modifier = Modifier.testTag("kb-banner"))
    if (kb.syntheticLoaded) Note("SYNTHETIC test data is loaded. Those records are invented for software testing; they are not publications, measurements, results or recommendations.", SYNTH_COLOR, Modifier.testTag("kb-synthetic"))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrowseView(act: MainActivity) {
    val kb = act.kb
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    val sel = kb.selected?.takeIf { kb.index.records.containsKey(it) }
    Columns(
        left = {
            BannerNotes(kb)
            if (!wide && sel != null) {
                OutlinedButton(onClick = { kb.selected = null }, modifier = Modifier.testTag("kb-back")) { Text("Back to the list") }
                RecordDetail(act, sel)
                return@Columns
            }
            VCard("Search") {
                TextIn("Search all records", kb.query, "kb-q") { kb.query = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(kb.typeFilter == null, { kb.typeFilter = null }, { Text("All") }, modifier = Modifier.testTag("kb-by-all"))
                    kb.spec.order.forEach { t -> FilterChip(kb.typeFilter == t, { kb.typeFilter = t }, { Text(kb.spec.types.getValue(t).label) }, modifier = Modifier.testTag("kb-by-$t")) }
                }
                Filters(kb)
            }
            val ids = Kb.search(kb.index, kb.query, kb.filters.copy(types = kb.typeFilter?.let { listOf(it) }))
            Text("${ids.size} record${if (ids.size == 1) "" else "s"}${if (ids.size > 200) " (first 200 shown; narrow the search)" else ""}.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("kb-count"))
            ids.take(200).forEach { id -> ItemRow(kb, id) { kb.selected = id } }
        },
        right = {
            if (wide) {
                if (sel != null) RecordDetail(act, sel) else Hint("Choose a record to see its details and related records.")
            }
            DisplayCard()
            ReferencesCard()
        },
    )
}

@Composable
private fun Filters(kb: KbState) {
    val f = kb.filters
    fun opts(enumName: String, all: String, labels: Map<String, String>? = null) = listOf("" to all) + (kb.spec.enums[enumName] ?: emptyList()).map { it to (labels?.get(it) ?: human(it)) }
    Choice("Spectral region", listOf("" to "All regions") + kb.spec.regions.map { it.code to it.name }, f.region ?: "", "kb-region") { kb.filters = f.copy(region = it.ifEmpty { null }) }
    Choice("Biological system", opts("system", "All systems"), f.system ?: "", "kb-system") { kb.filters = f.copy(system = it.ifEmpty { null }) }
    val objs = Kb.search(kb.index, "", Kb.Filters(types = listOf("objectives")))
    Choice("Health objective", listOf("" to "All health objectives") + objs.map { it to label(kb, it) }, f.objective ?: "", "kb-objective") { kb.filters = f.copy(objective = it.ifEmpty { null }) }
    Choice("Evidence", opts("evidence", "Any evidence class", EVI_LABEL), f.evidence ?: "", "kb-evidence") { kb.filters = f.copy(evidence = it.ifEmpty { null }) }
    Choice("Verification", opts("verification", "Any verification status", VER_LABEL), f.verification ?: "", "kb-verification") { kb.filters = f.copy(verification = it.ifEmpty { null }) }
    Choice("Light mode", listOf("" to "Any mode") + (kb.spec.enums["mode"] ?: emptyList()).map { it to it }, f.mode ?: "", "kb-mode") { kb.filters = f.copy(mode = it.ifEmpty { null }) }
}

/** Where a value comes from, as text (publication, place, derivation, note). */
private fun provText(kb: KbState, v: Any?): String {
    val p = (v as? JSONObject)?.optJSONObject("provenance") ?: return ""
    return listOfNotNull(p.o("publication")?.let { label(kb, it.toString()) }, p.o("location")?.toString(), p.o("derivation")?.let { "derived: $it" }, p.o("note")?.toString()).filter { it.isNotEmpty() }.joinToString(", ")
}

/** A short state-aware text for tables (comparison), as on the web. */
private fun cellText(q: Any?): String {
    val st = Kb.fieldState(q)
    if (st == "reported" || st == "derived") return Kb.formatQuantity(q)
    val o = q as? JSONObject
    if (st == "conflicting" && o != null && (o.optString("status") == "reported" || o.optString("status") == "derived")) return "${Kb.formatQuantity(q)} · ${Kb.FIELD_STATE_LABEL.getValue("conflicting")}"
    return Kb.FIELD_STATE_LABEL.getValue(st)
}

private fun stateColor(st: String) = when (st) { "reported", "derived" -> Ok; "conflicting" -> Warn; "not_applicable" -> Muted; else -> Accent }

private fun fieldValue(kb: KbState, f: Kb.Field, v: Any?): String? {
    if (v == null || v == JSONObject.NULL) return null
    if (f.type in listOf("quantity", "tquantity", "spd")) return Kb.describeQuantity(v)
    if (f.type == "objects") return null
    if (f.type == "enum") return if (f.enum == "evidence") EVI_LABEL[v.toString()] ?: v.toString() else human(v.toString())
    if (v is JSONArray) {
        if (v.length() == 0) return null
        return (0 until v.length()).map { i -> v.opt(i).let { x -> if (f.enum == "region") kb.spec.regionByCode[x.toString()]?.name ?: x.toString() else x.toString() } }.joinToString("; ")
    }
    if (v is JSONObject) return null
    return v.toString()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordDetail(act: MainActivity, id: String) {
    val kb = act.kb
    val r = kb.index.records[id] ?: return
    var msg by remember(id) { mutableStateOf("") }
    VCard(modifier = Modifier.testTag("kb-detail")) {
        if (r.synthetic) Note("SYNTHETIC test record: invented for software testing. Not a publication, measurement, result or recommendation.", SYNTH_COLOR)
        Text(r.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("kb-detail-title"))
        Hint("$id · dataset ${r.dataset}")
        Badges(kb, r)
        if (r.type == "publications") Kb.publicationLinks(r.rec).forEach { l ->
            TextButton(onClick = { runCatching { act.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(l.url))) } }) { Text(l.label) }
        }
        if (r.type == "protocols") Hint("A record of published conditions, not a recommendation. It is not started from here.")
        if (r.type == "protocols") CompletenessPanel(r.rec)
        val t = kb.spec.types.getValue(r.type)
        for (f in t.fields) {
            if (f.name == t.titleField) continue
            val raw = r.rec.o(f.name)
            if (f.type in listOf("quantity", "tquantity", "spd")) {
                if (raw == null) continue
                val st = Kb.fieldState(raw)
                val text = Kb.describeQuantity(raw)
                val stLabel = Kb.FIELD_STATE_LABEL.getValue(st)
                val shown = if (text.startsWith(stLabel)) text.removePrefix(stLabel).removePrefix(" (").removeSuffix(")") else text
                val src = provText(kb, raw)
                val url = (raw as? JSONObject)?.optJSONObject("provenance")?.o("source_url") as? String
                Column(Modifier.testTag("kb-field-${f.name}-$st")) {
                    Text(human(f.name), style = MaterialTheme.typography.bodySmall, color = Muted)
                    Badge(stLabel, stateColor(st))
                    if (shown.isNotEmpty()) Text(shown, style = MaterialTheme.typography.bodyMedium)
                    if (src.isNotEmpty()) Hint(src)
                    if (url != null) TextButton(onClick = { runCatching { act.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) } }) { Text("Source page") }
                }
                continue
            }
            if (f.type == "objects") {
                val items = (raw as? JSONArray)?.let { a -> (0 until a.length()).mapNotNull { a.opt(it) as? JSONObject } } ?: emptyList()
                if (items.isEmpty() || (r.type == "recommendations" && f.name == "hardware_assessment")) continue
                Column(Modifier.testTag("kb-struct-${f.name}")) {
                    Text(human(f.name), style = MaterialTheme.typography.bodySmall, color = Muted)
                    items.forEach { Text("• ${Kb.structText(kb.index, f.struct!!, it)}", style = MaterialTheme.typography.bodyMedium) }
                }
                continue
            }
            if (f.type == "ref" || f.type == "refs") {
                val ids = when (raw) { is JSONArray -> (0 until raw.length()).map { raw.optString(it) }; is String -> listOf(raw); else -> emptyList() }
                if (ids.isEmpty()) continue
                Column {
                    Text(human(f.name), style = MaterialTheme.typography.bodySmall, color = Muted)
                    ids.forEach { x -> Text(label(kb, x), color = Accent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clickable(enabled = kb.index.records.containsKey(x)) { kb.selected = x }.padding(vertical = 2.dp)) }
                }
                continue
            }
            val v = fieldValue(kb, f, raw) ?: continue
            Column { Text(human(f.name), style = MaterialTheme.typography.bodySmall, color = Muted); Text(v, style = MaterialTheme.typography.bodyMedium) }
        }
        if (r.type == "recommendations") HardwarePanel(act, r.rec)
        (r.rec.o("verification") as? JSONObject)?.let { v ->
            val s = v.optString("status")
            Column {
                Text("Verification", style = MaterialTheme.typography.bodySmall, color = Muted)
                Text("${VER_LABEL[s] ?: s}${v.o("reviewed_by")?.let { " by $it" } ?: ""}${v.o("reviewed_at")?.let { ", $it" } ?: ""}${v.o("note")?.let { ". $it" } ?: ""}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        (r.rec.o("provenance") as? JSONObject)?.let { p ->
            Column { Text("Provenance", style = MaterialTheme.typography.bodySmall, color = Muted); Text(listOf("prepared_by", "source", "prepared_at", "note").mapNotNull { p.o(it)?.toString() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium) }
        }
        val rel = Kb.related(kb.index, id)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { kb.graphCenter = id; act.kbSub = "graph" }, modifier = Modifier.testTag("kb-show-graph")) { Text("Show in graph") }
            OutlinedButton(onClick = { val u = Kb.deepLink(id); act.shareText("$id-link.txt", u, "text/plain"); msg = u }, modifier = Modifier.testTag("kb-share-link")) { Text("Share link") }
            OutlinedButton(onClick = { act.shareText("$id.md", Kb.summaryMarkdown(kb.index, id), "text/markdown") }, modifier = Modifier.testTag("kb-export-summary")) { Text("Export summary") }
            val pubs = ((if (r.type == "publications") listOf(id) else emptyList()) + rel.filter { kb.index.records[it.id]?.type == "publications" }.map { it.id }).distinct()
            if (pubs.isNotEmpty()) listOf(Triple("bibtex", "bib", "BibTeX"), Triple("ris", "ris", "RIS"), Triple("csl", "json", "CSL-JSON")).forEach { (fmt, ext, name) ->
                OutlinedButton(onClick = { act.shareText("$id-references.$ext", Kb.exportReferences(kb.index, pubs, fmt), "text/plain") }, modifier = Modifier.testTag("kb-refs-$fmt")) { Text("References ($name)") }
            }
        }
        if (msg.isNotEmpty()) Hint(msg, Modifier.testTag("kb-link"))
        Text("Related records (${rel.size})", style = MaterialTheme.typography.titleMedium)
        rel.forEach { x ->
            val n = Kb.nodeInfo(kb.index, x.id)
            val open = kb.index.records.containsKey(x.id)
            Row(Modifier.fillMaxWidth().clickable(enabled = open) { kb.selected = x.id }.padding(vertical = 4.dp).testTag("kb-rel-${idTag(x.id)}"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(n?.title ?: x.id, style = MaterialTheme.typography.bodyMedium, color = if (open) Accent else MaterialTheme.colorScheme.onSurface)
                    Hint("${if (x.dir == "out") human(x.rel) else "${human(x.rel)} of"} · ${x.id}")
                }
            }
        }
    }
}

/** v0.5.1: completeness of a protocol for its kind of study, with the missing fields and why. */
@Composable
private fun CompletenessPanel(rec: JSONObject) {
    val c = Kb.recordCompleteness(rec)
    Column(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(10.dp)).padding(10.dp).testTag("kb-completeness-${c.kind}"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Completeness for this kind of study", style = MaterialTheme.typography.titleSmall)
        if (c.kind == "legacy") { Hint("No study profile recorded; judged by the earlier rule (wavelength or region, an amount and a duration): ${if (c.complete) "complete" else "incomplete"}."); return@Column }
        val prof = c.profile?.let { Kb.PROFILE_LABEL[it] ?: it } ?: ""
        Text("$prof: ${if (c.kind == "summary") "study-level summary, not a reproducible protocol." else if (c.complete) "complete for this kind of study." else "${c.missing.size} requirement${if (c.missing.size == 1) "" else "s"} missing."}", style = MaterialTheme.typography.bodyMedium)
        if (c.kind == "summary") return@Column
        c.groups.forEach { g ->
            Column(Modifier.testTag("kb-req-${g.key}-${g.satisfied}")) {
                Badge(if (g.satisfied) (if (g.notApplicable) "Not applicable" else "Present") else "Missing", if (g.satisfied) (if (g.notApplicable) Muted else Ok) else Warn)
                Text(g.label, style = MaterialTheme.typography.bodyMedium)
                Hint(g.states.joinToString(" · ") { x -> "${human(x.field)}: ${Kb.FIELD_STATE_LABEL.getValue(x.state)}${((rec.o(x.field) as? JSONObject)?.o("reason_note") as? String)?.let { " ($it)" } ?: ""}" })
            }
        }
    }
}

/** v0.5.1: the study-specific hardware assessment of a recommendation (application). */
@Composable
private fun HardwarePanel(act: MainActivity, rec: JSONObject) {
    val kb = act.kb
    val devs = act.mstate.profiles + kb.extraProfiles.filter { p -> act.mstate.profiles.none { it.id == p.id } }
    val meas = act.mstate.measurements + kb.extraMeasurements
    val judge = { pid: String, r: JSONObject -> devs.firstOrNull { it.id == pid }?.let { p -> Kb.feasibility(VlpCore.feas, kb.spec, r, Kb.deviceCapabilities(p, meas), kb.index).overall } }
    val groups = Kb.hardwareAssessment(kb.index, rec, judge)
    if (groups.isEmpty()) return
    Column(Modifier.fillMaxWidth().testTag("kb-hw-assessment"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(Kb.HW_HEADING, style = MaterialTheme.typography.titleMedium)
        Hint("Compatibility here is about optics only. It is not efficacy, safety or clinical equivalence. A display counts as physically compatible only when validated measurements meet the published requirements.")
        groups.forEach { g ->
            Column(Modifier.testTag("kb-hw-${g.cls}"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(g.label, style = MaterialTheme.typography.titleSmall)
                g.items.forEach {
                    Column(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(10.dp)).padding(10.dp).testTag("kb-hw-${g.cls}-${idTag(it.hardware)}")) {
                        Text(it.name, color = Accent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clickable(enabled = kb.index.records.containsKey(it.hardware)) { kb.selected = it.hardware })
                        if (it.protocols.isNotEmpty()) Hint("Study conditions: ${it.protocols.joinToString("; ") { p -> p.title }}")
                        Hint(it.reason)
                        it.measurement?.let { m -> Hint("Measurement: $m") }
                        it.note?.let { n -> Note(n, Warn) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DisplayCard() {
    VCard("What a display can and cannot do") {
        Text("A display emits visible light only, from three narrow-band primaries. It is mainly suited to retinal stimulation and circadian research. Whether it can deliver a meaningful dose to superficial tissue is an open experimental question. Ordinary displays cannot produce meaningful therapeutic ultraviolet (UVB), near-infrared or far-infrared output; those need dedicated hardware.", style = MaterialTheme.typography.bodyMedium)
        Text("A colour that looks right is not the same as the spectrum a study used, and neither is the same as a biologically effective dose.", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ReferencesCard() {
    VCard("Starting references (checked 2026-12-22)", Modifier.testTag("kb-refs")) {
        listOf(
            "Wood B, Rea MS, Plitnick B, Figueiro MG. Light level and duration of exposure determine the impact of self-luminous tablets on melatonin suppression. Applied Ergonomics. 2013;44(2):237–240. doi:10.1016/j.apergo.2012.07.008",
            "Oh JH, Yoo H, Park HK, Do YR. Analysis of circadian properties and healthy levels of blue light from smartphones at night. Scientific Reports. 2015;5:11325. doi:10.1038/srep11325",
            "Schöllhorn I, Stefani O, Lucas RJ, Spitschan M, Slawik HC, Cajochen C. Melanopic irradiance defines the impact of evening display light on sleep latency, melatonin and alertness. Communications Biology. 2023;6:228. doi:10.1038/s42003-023-04598-4",
            "Brown TM, Brainard GC, Cajochen C, et al. Recommendations for daytime, evening, and nighttime indoor light exposure to best support physiology, sleep, and wakefulness in healthy adults. PLoS Biology. 2022;20(3):e3001571. doi:10.1371/journal.pbio.3001571",
        ).forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodySmall) }
    }
}

// ---------- spectrum ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpectrumView(act: MainActivity) {
    val kb = act.kb
    val perRow = if (LocalConfiguration.current.screenWidthDp >= 600) 5 else 3
    Columns(
        left = {
            BannerNotes(kb)
            VCard("Spectrum navigator") {
                Hint("Tap a region to see the records that refer to it. A display emits only between about 400 and 750 nm.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = perRow) {
                    kb.spec.regions.forEach { reg ->
                        val n = Kb.regionSummary(kb.index, reg.code).values.sumOf { it.size }
                        val cols = REGION_BRUSH[reg.code] ?: listOf(Muted)
                        val brush = if (cols.size > 1) Brush.horizontalGradient(cols) else Brush.horizontalGradient(listOf(cols[0], cols[0]))
                        Column(
                            Modifier.weight(1f).background(brush, RoundedCornerShape(12.dp))
                                .border(if (kb.region == reg.code) 3.dp else 1.dp, if (kb.region == reg.code) Color.White else Line, RoundedCornerShape(12.dp))
                                .clickable { kb.region = reg.code }.padding(10.dp).testTag("kb-region-${reg.code}"),
                        ) {
                            Text(reg.name, style = MaterialTheme.typography.labelLarge, color = Color.White)
                            Text("$n record${if (n == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
            }
        },
        right = {
            val code = kb.region
            val reg = code?.let { kb.spec.regionByCode[it] }
            if (reg == null) Hint("Choose a region.") else VCard(reg.name, Modifier.testTag("kb-region-detail")) {
                Text("${Kb.fmt(reg.minNm)} to ${if (reg.maxNm == 1000000.0) "1 mm" else "${Kb.fmt(reg.maxNm)} nm"}", style = MaterialTheme.typography.bodyMedium)
                Note(if (reg.displayEmits) "A display emits in this region, from its primaries only." else "A display does not emit in this region. Protocols here need dedicated hardware.", if (reg.displayEmits) Accent else Warn)
                val sum = Kb.regionSummary(kb.index, reg.code)
                if (sum.values.all { it.isEmpty() }) Hint("No installed records refer to this region.")
                sum.forEach { (t, ids) ->
                    if (ids.isEmpty()) return@forEach
                    Text("${kb.spec.types.getValue(t).label} (${ids.size})", style = MaterialTheme.typography.titleMedium)
                    ids.forEach { id -> ItemRow(kb, id) { openRecord(act, id) } }
                }
            }
        },
    )
}

// ---------- graph ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GraphView(act: MainActivity) {
    val kb = act.kb
    val centers = kb.index.order
    val center = (kb.graphCenter ?: kb.selected)?.takeIf { Kb.nodeInfo(kb.index, it) != null } ?: centers.firstOrNull()
    Columns(
        left = {
            BannerNotes(kb)
            if (center == null) { Hint("No records to show."); return@Columns }
            val g = Kb.graph(kb.index, center, kb.graphDepth, kb.graphGroups.toList())
            VCard("Knowledge graph") {
                Choice("Centre", centers.map { it to label(kb, it) } + (if (center !in centers) listOf(center to label(kb, center)) else emptyList()), center, "g-center") { kb.graphCenter = it }
                Choice("Depth", listOf("1" to "Direct links", "2" to "Two steps"), kb.graphDepth.toString(), "g-depth") { kb.graphDepth = it.toInt() }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Kb.GRAPH_GROUPS.forEach { (k, _) ->
                        FilterChip(k in kb.graphGroups, { kb.graphGroups = if (k in kb.graphGroups) kb.graphGroups - k else kb.graphGroups + k }, { Text(human(k)) }, modifier = Modifier.testTag("g-group-$k"))
                    }
                }
                GraphCanvas(g) { kb.graphCenter = it }
                Text("${g.nodes.size} nodes, ${g.edges.size} links${if (g.truncated > 0) " (${g.truncated} more not shown; reduce the depth or the groups)" else ""}. Tap a node to centre it.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("g-info"))
            }
        },
        right = {
            if (center == null) return@Columns
            val g = Kb.graph(kb.index, center, kb.graphDepth, kb.graphGroups.toList())
            VCard("Nodes") {
                g.nodes.forEach { n ->
                    Row(Modifier.fillMaxWidth().clickable { kb.graphCenter = n.info.id }.padding(vertical = 4.dp).testTag("g-node-${idTag(n.info.id)}"), verticalAlignment = Alignment.CenterVertically) {
                        Dot(GROUP_COLOR.getValue(Kb.groupOf(n.info.kind)), 12)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(n.info.title + if (n.info.synthetic) " · SYNTHETIC" else "", style = MaterialTheme.typography.bodyMedium)
                            Hint("${human(n.info.kind)} · ${if (n.distance == 0) "centre" else "${n.distance} step${if (n.distance == 1) "" else "s"}"}")
                        }
                        if (kb.index.records.containsKey(n.info.id)) TextButton(onClick = { openRecord(act, n.info.id) }, modifier = Modifier.testTag("g-open-${idTag(n.info.id)}")) { Text("Open") }
                    }
                }
            }
        },
    )
}

@Composable
private fun GraphCanvas(g: Kb.Graph, onTap: (String) -> Unit) {
    val ids = g.nodes.map { it.info.id }
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1.2f).background(Panel2, RoundedCornerShape(12.dp)).testTag("g-view")
            .pointerInput(ids) {
                detectTapGestures { p ->
                    val pos = layout(g, size.width.toFloat(), size.height.toFloat())
                    pos.minByOrNull { (it.value - p).getDistance() }?.takeIf { (it.value - p).getDistance() < 28.dp.toPx() }?.let { onTap(it.key) }
                }
            },
    ) {
        val pos = layout(g, size.width, size.height)
        for (e in g.edges) {
            val a = pos[e.from] ?: continue; val b = pos[e.to] ?: continue
            drawLine(Color(0x55FFFFFF), a, b, strokeWidth = 1.5f)
        }
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 11.dp.toPx(); isAntiAlias = true }
        for (n in g.nodes) {
            val p = pos[n.info.id] ?: continue
            val r = if (n.distance == 0) 11.dp.toPx() else 7.dp.toPx()
            drawCircle(GROUP_COLOR.getValue(Kb.groupOf(n.info.kind)), r, p)
            if (n.info.synthetic) drawCircle(SYNTH_COLOR, r + 2.dp.toPx(), p, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            if (n.distance <= 1 || g.nodes.size <= 20) {
                val t = n.info.title.let { if (it.length > 22) it.take(21) + "…" else it }
                drawContext.canvas.nativeCanvas.drawText(t, p.x + r + 3, p.y + 4, paint)
            }
        }
    }
}

private fun layout(g: Kb.Graph, w: Float, h: Float): Map<String, Offset> {
    val c = Offset(w / 2, h / 2)
    val out = HashMap<String, Offset>()
    val rings = g.nodes.groupBy { it.distance }
    val maxR = minOf(w, h) / 2 * 0.86f
    for ((d, ns) in rings) {
        if (d == 0) { ns.forEach { out[it.info.id] = c }; continue }
        val rad = maxR * d / (rings.keys.maxOrNull() ?: 1).coerceAtLeast(1)
        val sorted = ns.sortedWith(compareBy({ Kb.groupOf(it.info.kind) }, { it.info.id }))
        sorted.forEachIndexed { i, n ->
            val a = 2 * Math.PI * i / sorted.size + d * 0.35
            out[n.info.id] = Offset(c.x + (rad * cos(a)).toFloat(), c.y + (rad * sin(a)).toFloat())
        }
    }
    return out
}

// ---------- data ----------

@Composable
private fun DataView(act: MainActivity) {
    val kb = act.kb
    var confirmRestore by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf<String?>(null) }
    val devices = act.mstate.profiles.map { it.id }
    Columns(
        left = {
            BannerNotes(kb)
            VCard("Installed datasets") {
                val all = kb.bundledDatasets.map { it to true } + kb.imported.map { it to false }
                if (all.isEmpty()) Hint("No datasets installed. The three principal health objectives are built in.", Modifier.testTag("kb-datasets-empty"))
                all.forEach { (d, bundled) ->
                    val h = d.getJSONObject("dataset")
                    val id = h.optString("id")
                    Row(Modifier.fillMaxWidth().testTag("kb-ds-${idTag(id)}"), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${h.optString("title", id)} v${h.optString("version")}", style = MaterialTheme.typography.bodyLarge)
                            Hint("$id${if (h.optBoolean("synthetic")) " · SYNTHETIC" else ""}${if (bundled) " · bundled" else ""} · ${kb.spec.order.sumOf { (d.opt(it) as? JSONArray)?.length() ?: 0 }} records")
                        }
                        TextButton(onClick = { act.shareText("$id-${h.optString("version")}.json", d.toString(2), "application/json") }) { Text("Export") }
                        if (!bundled) TextButton(onClick = { confirmRemove = id }, modifier = Modifier.testTag("kb-ds-remove-${idTag(id)}")) { Text("Remove") }
                    }
                }
            }
            VCard("Import a dataset") {
                Hint("Choose a JSON dataset file (vlp-knowledge/1). It is checked against the schema, for duplicates and for broken references before anything is stored.")
                Button(onClick = { act.openFile { text, name -> kb.check(text, name, devices) } }, modifier = Modifier.testTag("kb-import")) { Text("Choose a file") }
                ImportReport(kb)
            }
        },
        right = {
            VCard("Backup and restore") {
                Hint("A backup holds every imported dataset. Restoring replaces them, after every dataset in the backup passes validation.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { act.shareText("vlp-knowledge-backup-${stamp()}.json", kb.backupText(BuildConfig.VERSION_NAME), "application/json") }, modifier = Modifier.testTag("kb-backup")) { Text("Export backup") }
                    OutlinedButton(onClick = { act.openFile { text, _ -> confirmRestore = text } }, modifier = Modifier.testTag("kb-restore")) { Text("Restore") }
                }
            }
            VCard("Templates") {
                Hint("Blank templates for dataset authors, one per record type. Share one to fill it in elsewhere.")
                kb.templateNames().forEach { n ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("$n.template.json", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { act.shareText("$n.template.json", kb.template(n), "application/json") }, modifier = Modifier.testTag("kb-template-$n")) { Text("Share") }
                    }
                }
            }
            VCard("SYNTHETIC test data") {
                Hint("Invented records for trying the browser, graph, protocol explorer and feasibility check. They are labelled SYNTHETIC everywhere and are not science.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { kb.loadDemo() }, enabled = !kb.syntheticLoaded, modifier = Modifier.testTag("kb-load-demo")) { Text("Load test data") }
                    OutlinedButton(onClick = { kb.removeDemo() }, enabled = kb.syntheticLoaded, modifier = Modifier.testTag("kb-remove-demo")) { Text("Remove test data") }
                }
                if (kb.message.isNotEmpty()) Hint(kb.message, Modifier.testTag("kb-msg"))
            }
        },
    )
    confirmRestore?.let { text ->
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text("Restore this backup?") },
            text = { Text("This replaces all imported datasets with the ones in the backup. Bundled datasets are not affected.") },
            confirmButton = { Button(onClick = { kb.restore(text); confirmRestore = null }, modifier = Modifier.testTag("kb-restore-confirm")) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { confirmRestore = null }) { Text("Cancel") } },
        )
    }
    confirmRemove?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove $id?") },
            text = { Text("The dataset and its records are removed from this device. Export it first if you may need it again.") },
            confirmButton = { Button(onClick = { kb.remove(id); confirmRemove = null }, modifier = Modifier.testTag("kb-remove-confirm")) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ImportReport(kb: KbState) {
    val (head, v) = kb.report ?: return
    Column(Modifier.testTag("kb-report"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Note(head, if (v == null || v.ok) Ok else Warn, Modifier.testTag("kb-report-head"))
        v?.errors?.take(50)?.forEach { e -> Text("Error: ${Kb.describe(kb.messages, e)}", style = MaterialTheme.typography.bodySmall, color = Warn) }
        v?.warnings?.take(50)?.forEach { e -> Text("Warning: ${Kb.describe(kb.messages, e)}", style = MaterialTheme.typography.bodySmall, color = Muted) }
        if (kb.pending != null) Button(onClick = { kb.confirmImport() }, modifier = Modifier.testTag("kb-import-confirm")) { Text("Import ${kb.pendingName}") }
    }
}

// ======================= Protocols =======================

@Composable
fun ProtocolsScreen(act: MainActivity) {
    Column(Modifier.fillMaxSize()) {
        SubTabs(listOf("protocols" to "Published protocols", "recommendations" to "Practical recommendations", "compare" to "Compare", "feasibility" to "Device feasibility"), act.protSub, "p") { act.protSub = it }
        when (act.protSub) {
            "recommendations" -> RecommendationsView(act)
            "compare" -> CompareView(act)
            "feasibility" -> FeasibilityView(act)
            else -> ProtocolsView(act)
        }
    }
}

@Composable
private fun NoStart() = Note("Protocols are records of published conditions, and recommendations are shown only as reviewed text. Nothing here starts a light session, and eye-targeted or ultraviolet protocols are never run from the app.", Accent, Modifier.testTag("p-note"))

@Composable
private fun ProtocolsView(act: MainActivity) {
    val kb = act.kb
    var cat by remember { mutableStateOf("") }
    Columns(
        left = {
            NoStart()
            VCard("Filters") {
                Choice("Kind", listOf("" to "All kinds", "clinical" to CAT_LABEL.getValue("clinical"), "experimental" to CAT_LABEL.getValue("experimental"), "unverified" to CAT_LABEL.getValue("unverified"), "summary" to CAT_LABEL.getValue("summary")), cat, "p-category") { cat = it }
                Filters(kb)
            }
        },
        right = {
            val ids = Kb.search(kb.index, kb.query, kb.filters.copy(types = listOf("protocols"))).filter { cat.isEmpty() || Kb.protocolCategory(kb.index.records.getValue(it).rec) == cat }
            Text(if (ids.isEmpty()) "No published protocols match." else "${ids.size} protocol record${if (ids.size == 1) "" else "s"}.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("p-count"))
            ids.forEach { id ->
                ItemRow(kb, id, trailing = {
                    Checkbox(id in kb.compare, { on -> kb.compare = if (on) kb.compare + id else kb.compare - id }, modifier = Modifier.testTag("p-compare-${idTag(id)}"))
                }) { openRecord(act, id) }
            }
            if (kb.compare.isNotEmpty()) Button(onClick = { act.protSub = "compare" }, modifier = Modifier.testTag("p-compare-go")) { Text("Compare ${kb.compare.size}") }
        },
    )
}

@Composable
private fun RecommendationsView(act: MainActivity) {
    val kb = act.kb
    Columns(
        left = {
            NoStart()
            Hint("Practical recommendations are kept apart from published protocols. A protocol never becomes a recommendation by itself; only records approved for guidance after review are shown as reviewed.")
        },
        right = {
            val ids = Kb.search(kb.index, "", Kb.Filters(types = listOf("recommendations")))
            val reviewed = ids.count { Kb.recommendationCategory(kb.index.records.getValue(it).rec) == "reviewed" }
            val apps = ids.filter { id -> (kb.index.records.getValue(id).rec.optJSONArray("tags")?.let { a -> (0 until a.length()).any { a.optString(it) == "application" } }) == true }
            Text("Real applications", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("ra-head"))
            Hint("Each application sums up what the cited studies and guidelines found, a study-specific hardware assessment (hardware used in the studies, unverified candidates, compatibility established by measurement, partial or incompatible, clinical only) and its limits. The parameters are copied unchanged from one published protocol. Not reviewed by a scientist yet, so none is shown as guidance.")
            if (apps.isEmpty()) Hint("No application records in the installed datasets.")
            apps.forEach { id -> ItemRow(kb, id) { openRecord(act, id) } }
            Text("Other recommendation records", style = MaterialTheme.typography.titleMedium)
            Text(if (ids.isEmpty()) "No practical recommendations in the installed datasets." else "${ids.size} recommendation record${if (ids.size == 1) "" else "s"}; $reviewed reviewed as guidance.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("r-count"))
            ids.filter { it !in apps }.forEach { id -> ItemRow(kb, id) { openRecord(act, id) } }
        },
    )
}

private val COMPARE_COLS = listOf("wavelength" to "Wavelength", "irradiance" to "Irradiance", "duration" to "Duration", "energy_density" to "Energy density",
    "target" to "Biological target", "objective" to "Health objective", "evidence" to "Evidence", "equipment" to "Equipment", "category" to "Kind")

@Composable
private fun CompareView(act: MainActivity) {
    val kb = act.kb
    var sort by remember { mutableStateOf<String?>(null) }
    val ids = kb.compare.filter { kb.index.records.containsKey(it) }
    fun value(id: String, key: String): String {
        val r = kb.index.records.getValue(id).rec
        return when (key) {
            "target", "objective" -> (r.o(key) as? String)?.let { label(kb, it) } ?: ""
            "evidence" -> (r.o("evidence") as? String)?.let { EVI_LABEL[it] } ?: ""
            "equipment" -> (r.o("equipment") as? JSONArray)?.let { a -> (0 until a.length()).joinToString("; ") { label(kb, a.optString(it)) } } ?: ""
            "category" -> CAT_LABEL.getValue(Kb.protocolCategory(r))
            "wavelength" -> (r.o("channels") as? JSONArray)?.takeIf { it.length() > 0 }?.let { a -> (0 until a.length()).mapNotNull { a.opt(it) as? JSONObject }.joinToString(" + ") { c -> "${c.optString("label")} ${Kb.formatQuantity(c.o("wavelength"))}" } } ?: cellText(r.o(key))
            else -> cellText(r.o(key))
        }
    }
    fun num(id: String, key: String): Double? = if (key in listOf("wavelength", "irradiance", "duration", "energy_density")) Kb.canonicalRange(kb.spec, kb.index.records.getValue(id).rec.o(key), key)?.lo else null
    val rows = sort?.let { k ->
        ids.sortedWith { a, b ->
            val x = num(a, k); val y = num(b, k)
            if (x != null || y != null) { if (x == null) 1 else if (y == null) -1 else x.compareTo(y) } else value(a, k).compareTo(value(b, k))
        }
    } ?: ids
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NoStart()
        if (ids.isEmpty()) Hint("No protocols selected. Tick protocols under Published protocols to compare them.", Modifier.testTag("c-empty")) else CompareTable(kb, ids, rows, { sort }, { sort = it }, ::value)
    }
}

@Composable
private fun CompareTable(kb: KbState, ids: List<String>, rows: List<String>, sort: () -> String?, setSort: (String) -> Unit, value: (String, String) -> String) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Hint("Values as reported, with units. A missing value shows why: not reported, source inaccessible, not applicable, or conflicting. Sorting uses each value converted to one unit.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            COMPARE_COLS.forEach { (k, n) -> FilterChip(sort() == k, { setSort(k) }, { Text("Sort: $n") }, modifier = Modifier.testTag("c-sort-$k")) }
        }
        val h = rememberScrollState()
        Column(Modifier.horizontalScroll(h)) {
            Row { Cell("Protocol", 200, true); COMPARE_COLS.forEach { (_, n) -> Cell(n, 150, true) } }
            rows.forEachIndexed { i, id ->
                Row(Modifier.testTag("c-row-$i")) {
                    Cell(kb.index.records.getValue(id).title + if (kb.index.records.getValue(id).synthetic) " · SYNTHETIC" else "", 200, false, Modifier.testTag("c-row-$i-${idTag(id)}"))
                    COMPARE_COLS.forEach { (k, _) -> Cell(value(id, k), 150, false) }
                }
            }
        }
        OutlinedButton(onClick = { kb.compare = emptyList() }, modifier = Modifier.testTag("c-clear")) { Text("Clear the comparison") }
    }
}

@Composable
private fun Cell(text: String, w: Int, head: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.width(w.dp).border(0.5.dp, Line).padding(8.dp)) {
        Text(text, style = if (head) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall, color = if (head) Muted else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun FeasibilityView(act: MainActivity) {
    val kb = act.kb
    val devs = act.mstate.profiles + kb.extraProfiles.filter { p -> act.mstate.profiles.none { it.id == p.id } }
    val protos = Kb.search(kb.index, "", Kb.Filters(types = listOf("protocols", "recommendations")))
    val did = kb.feasDevice?.takeIf { d -> devs.any { it.id == d } } ?: devs.firstOrNull()?.id
    val pid = kb.feasProtocol?.takeIf { it in protos } ?: protos.firstOrNull()
    Columns(
        left = {
            NoStart()
            VCard("Device feasibility") {
                Hint("Compares a protocol's reported parameters with what the selected device has been measured to do. Feasibility is not efficacy: a protocol that a display can reproduce is not shown to work, and a longer session never makes up for too little light.")
                Choice("Device", devs.map { it.id to (it.name + if (it.id.startsWith("synthetic-")) " · SYNTHETIC" else "") }, did ?: "", "f-device") { kb.feasDevice = it }
                Choice("Protocol or recommendation", if (protos.isEmpty()) listOf("" to "No protocols installed") else protos.map { it to label(kb, it) }, pid ?: "", "f-protocol") { kb.feasProtocol = it }
                OutlinedButton(onClick = { kb.loadSyntheticDevices() }, modifier = Modifier.testTag("f-load-devices")) { Text("Add SYNTHETIC test devices") }
            }
        },
        right = {
            val prof = devs.firstOrNull { it.id == did }
            if (pid == null || prof == null) {
                Hint(if (pid == null) "Install a dataset with protocols, or load SYNTHETIC test data, to compare protocols with a device." else "Choose a device.", Modifier.testTag("f-empty"))
                return@Columns
            }
            val rec = kb.index.records.getValue(pid).rec
            val cap = Kb.deviceCapabilities(prof, act.mstate.measurements + kb.extraMeasurements)
            val f = Kb.feasibility(VlpCore.feas, kb.spec, rec, cap, kb.index)
            VCard("Result", Modifier.testTag("f-result")) {
                if (f.synthetic) Note("SYNTHETIC: this comparison uses invented test data (protocol or device). It says nothing about any real device or study.", SYNTH_COLOR)
                Badge(OVERALL_LABEL.getValue(f.overall), when (f.overall) { "achievable" -> Ok; "partial" -> Accent; "not_achievable" -> Warn; else -> Muted }, tag = "f-overall-${f.overall}")
                f.rows.forEach { r ->
                    Column(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(10.dp)).padding(10.dp).testTag("f-row-${r.kind}-${r.outcome}${r.channel?.let { "-ch-${idTag(it)}" } ?: ""}")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(OUTCOME_LABEL[r.outcome], style = MaterialTheme.typography.labelMedium, color = when (r.outcome) { Kb.MET -> Ok; Kb.NOT_REQUIRED -> Muted; Kb.NOT_MET, Kb.NOT_PHYSICAL -> Warn; else -> Accent })
                        }
                        Hint("Protocol requires: ${r.required}${r.tolerance?.let { " (compared at ±${Kb.fmt(it)} nm: a comparison setting, not a published value)" } ?: ""}")
                        Hint("Device: ${r.device}")
                        r.difference?.let { d -> Hint("Difference: ${if (d >= 0) "+" else ""}${Kb.fmt(d)}${r.ratio?.let { " (×${Kb.fmt(it)})" } ?: ""}") }
                    }
                }
                if (f.missing.isNotEmpty()) {
                    Text("Missing calibration data", style = MaterialTheme.typography.titleMedium)
                    f.missing.distinct().forEach { Text("• ${MISSING_TEXT[it] ?: it}", style = MaterialTheme.typography.bodySmall) }
                }
                if (f.hardware.isNotEmpty()) {
                    Text("Additional hardware", style = MaterialTheme.typography.titleMedium)
                    f.hardware.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
                f.notes.forEach { Hint(it, Modifier.testTag("f-note")) }
                if (Kb.highRisk(rec)) Note("High-risk protocol (eye-targeted or ultraviolet). It is never run from this app, whatever the device can do.", Warn)
            }
        },
    )
}

@Composable
fun ModeKnowledgeLink(act: MainActivity, modeCode: String) {
    val kb = act.kb
    val m = Kb.modeLinks(kb.index, modeCode)
    if (m.all.isEmpty()) { Hint("No knowledge records are linked to this mode yet.", Modifier.testTag("mode-kb")); return }
    val synth = m.all.any { kb.index.records.getValue(it).synthetic }
    Column(Modifier.testTag("mode-kb")) {
        Text("${m.all.size} linked knowledge record${if (m.all.size == 1) "" else "s"}", color = Accent, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.clickable { showModeKnowledge(act, modeCode) }.padding(vertical = 4.dp).testTag("mode-kb-open"))
        Hint("${m.reviewedRecommendations.size} reviewed recommendation${if (m.reviewedRecommendations.size == 1) "" else "s"}${if (synth) " · includes SYNTHETIC test records" else ""}. Records are for reading; no protocol is started from them.")
    }
}

const val CIE_CREDIT = "Melanopic and photometric calculations use the CIE S 026 α-opic action spectra and the CIE photopic luminous efficiency function V(λ), © International Commission on Illumination (CIE), licensed CC BY-SA 4.0 (doi:10.25039/CIE.DS.vqqhzp5a, doi:10.25039/CIE.DS.dktna2s3). The tables in the app are an unchanged subset (380 to 780 nm)."
