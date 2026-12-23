package io.github.jalam1001.vlp.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jalam1001.vlp.data.DeviceProfile
import io.github.jalam1001.vlp.data.Kb
import io.github.jalam1001.vlp.data.MeasureFiles
import io.github.jalam1001.vlp.data.Measurement
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Knowledge Base state on Android (v0.4.0): the bundled datasets from the
 * shared data files, the imported ones kept in app-private storage
 * (knowledge.json), the index the screens read, and the pending import. The
 * rules are in [Kb]; nothing here starts a light session.
 */
class KbState(private val ctx: Context) {
    val spec: Kb.Spec = Kb.Spec(JSONObject(asset("sci/schemas/knowledge/spec.json")))
    val messages: JSONObject = runCatching { JSONObject(asset("sci/schemas/knowledge/messages.json")) }.getOrDefault(JSONObject())
    private val file = File(ctx.filesDir, "knowledge.json")
    private var bundled: List<JSONObject> = emptyList()

    var imported by mutableStateOf(emptyList<JSONObject>()); private set
    var index by mutableStateOf(Kb.buildIndex(spec, emptyList())); private set
    var pending by mutableStateOf<Kb.Validation?>(null)
    var pendingName by mutableStateOf("")
    var report by mutableStateOf<Pair<String, Kb.Validation?>?>(null)
    var message by mutableStateOf("")
    /** SYNTHETIC test devices for the feasibility screen only (not stored). */
    var extraProfiles by mutableStateOf(emptyList<DeviceProfile>()); private set
    var extraMeasurements by mutableStateOf(emptyList<Measurement>()); private set

    // Screen state that survives section changes.
    var query by mutableStateOf("")
    var typeFilter by mutableStateOf<String?>(null)
    var filters by mutableStateOf(Kb.Filters())
    var selected by mutableStateOf<String?>(null)
    var region by mutableStateOf<String?>(null)
    var graphCenter by mutableStateOf<String?>(null)
    var graphDepth by mutableStateOf(2)
    var graphGroups by mutableStateOf(Kb.GRAPH_GROUPS.map { it.first }.toSet())
    var compare by mutableStateOf(emptyList<String>())
    var category by mutableStateOf("")
    var feasDevice by mutableStateOf<String?>(null)
    var feasProtocol by mutableStateOf<String?>(null)

    private fun asset(p: String) = ctx.assets.open(p).bufferedReader().readText()

    init { load() }

    fun load() {
        bundled = emptyList()
        runCatching {
            val lib = JSONObject(asset("sci/knowledge/library.json")).getJSONArray("datasets")
            for (i in 0 until lib.length()) {
                val v = Kb.validateText(spec, asset("sci/knowledge/datasets/${lib.getString(i)}"), bundled)
                if (v.ok) bundled = Kb.storeResult(bundled, v.result!!)
            }
        }
        var lib = emptyList<JSONObject>()
        val saved = runCatching { JSONArray(file.readText()) }.getOrNull()
        if (saved != null) for (i in 0 until saved.length()) {
            val v = Kb.validateIn(spec, saved.opt(i), bundled + lib)
            if (v.ok) lib = Kb.storeResult(lib, v.result!!)
        }
        imported = lib
        rebuild()
    }

    private fun rebuild() { index = Kb.buildIndex(spec, bundled + imported) }

    private fun save() {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(JSONArray(imported).toString())
        if (!tmp.renameTo(file)) { file.writeText(JSONArray(imported).toString()); tmp.delete() }
    }

    val bundledDatasets: List<JSONObject> get() = bundled
    val syntheticLoaded: Boolean get() = imported.any { it.getJSONObject("dataset").optBoolean("synthetic") }
    val genuineDatasets: Int get() = (bundled + imported).count { !it.getJSONObject("dataset").optBoolean("synthetic") }

    /** Validates a file; a valid one waits in [pending] until [confirmImport]. */
    fun check(text: String, name: String, devices: List<String>) {
        val v = Kb.validateText(spec, text, bundled + imported, devices)
        pendingName = name
        if (v.ok && bundled.any { Kb.dsId(it) == Kb.dsId(v.result!!) }) {
            pending = null; report = "$name: a bundled dataset has this id; use a different dataset id." to v.copy(ok = false); return
        }
        pending = if (v.ok && v.action != "unchanged") v else null
        val n = v.result?.let { r -> spec.order.sumOf { (r.opt(it) as? JSONArray)?.length() ?: 0 } } ?: 0
        report = (if (v.ok) "$name: valid. ${ACTION_TEXT[v.action]}. $n records${if (v.result!!.getJSONObject("dataset").optBoolean("synthetic")) ", all SYNTHETIC" else ""}."
            else "$name: not imported. ${v.errors.size} error(s).") to v
    }

    fun confirmImport() {
        val p = pending ?: return
        imported = Kb.storeResult(imported, p.result!!)
        pending = null
        save(); rebuild()
        message = "Imported."
    }

    fun remove(id: String): Boolean {
        val r = Kb.removeDataset(spec, imported, id)
        if (!r.ok) { report = "Cannot remove $id: other datasets refer to its records." to Kb.Validation(false, "rejected", r.errors, emptyList(), null); return false }
        imported = r.library; save(); rebuild(); return true
    }

    fun backupText(version: String): String = Kb.backup(imported, version, "android").toString(2)

    fun restore(text: String): Boolean {
        val r = Kb.restore(spec, text, null)
        if (!r.ok) {
            val last = r.reports.last()
            report = "Backup not restored${last.dataset?.let { ": dataset $it failed" } ?: ""}." to Kb.Validation(false, "rejected", last.errors, last.warnings, null)
            return false
        }
        imported = r.library!!; save(); rebuild()
        report = "Restored ${imported.size} dataset(s)." to null
        return true
    }

    fun loadDemo(): Int {
        val v = Kb.validateText(spec, asset("fixtures/knowledge.synthetic.json"), bundled + imported)
        if (!v.ok) { report = "SYNTHETIC test data could not be loaded." to v; return 0 }
        imported = Kb.storeResult(imported, v.result!!); save(); rebuild()
        val n = spec.order.sumOf { (v.result.opt(it) as? JSONArray)?.length() ?: 0 }
        message = "Loaded $n SYNTHETIC test records."
        return n
    }

    fun removeDemo() {
        var lib = imported
        for (id in imported.filter { it.getJSONObject("dataset").optBoolean("synthetic") }.map { Kb.dsId(it) }.reversed()) {
            val r = Kb.removeDataset(spec, lib, id); if (r.ok) lib = r.library
        }
        imported = lib.filter { !it.getJSONObject("dataset").optBoolean("synthetic") }
        extraProfiles = emptyList(); extraMeasurements = emptyList()
        save(); rebuild()
        message = "SYNTHETIC test data removed."
    }

    fun loadSyntheticDevices() {
        val r = MeasureFiles.import(asset("fixtures/devices.synthetic.json"), "devices.synthetic.json")
        extraProfiles = r.profiles; extraMeasurements = r.measurements
    }

    fun clearAll() { file.delete(); imported = emptyList(); extraProfiles = emptyList(); extraMeasurements = emptyList(); rebuild() }

    fun templateNames(): List<String> = listOf("dataset", "patch") + spec.order
    fun template(name: String) = asset("sci/templates/$name.template.json")

    companion object {
        val ACTION_TEXT = mapOf("added" to "New dataset", "updated" to "Newer version: replaces the installed one", "patched" to "Update applied to the installed dataset", "unchanged" to "Already installed, identical")
    }
}
