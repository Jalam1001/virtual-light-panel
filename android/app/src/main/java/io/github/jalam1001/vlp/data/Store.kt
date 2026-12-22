package io.github.jalam1001.vlp.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local persistence. Settings, the last configuration and presets live in
 * SharedPreferences; records live in records.json in the app's private
 * storage. Nothing leaves the device unless the user exports it.
 */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("vlp", Context.MODE_PRIVATE)
    private val recordsFile = File(context.filesDir, "records.json")
    private val lock = Any()

    fun settings(): AppSettings = AppSettings.fromJson(obj("settings"))
    fun saveSettings(s: AppSettings) = put("settings", s.toJson().toString())

    fun panel(): PanelConfig? = obj("panel")?.let { PanelConfig.fromJson(it) }
    fun savePanel(c: PanelConfig) = put("panel", c.toJson().toString())

    fun measure(): MeasureConfig = MeasureConfig.fromJson(obj("measure"))
    fun saveMeasure(c: MeasureConfig) = put("measure", c.toJson().toString())

    fun presets(): List<Preset> {
        val a = prefs.getString("presets", null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return List(a.length()) { Preset.fromJson(a.getJSONObject(it)) }.filter { it.name.isNotBlank() }
    }

    fun savePreset(p: Preset) {
        val list = (presets().filter { it.name != p.name } + p).sortedBy { it.name.lowercase() }
        put("presets", JSONArray(list.map { it.toJson() }).toString())
    }

    fun deletePreset(name: String) = put("presets", JSONArray(presets().filter { it.name != name }.map { it.toJson() }).toString())

    fun records(): List<LightRecord> = synchronized(lock) {
        if (!recordsFile.exists()) return emptyList()
        val a = runCatching { JSONArray(recordsFile.readText()) }.getOrNull() ?: return emptyList()
        List(a.length()) { LightRecord.fromJson(a.getJSONObject(it)) }
    }

    fun record(id: String): LightRecord? = records().firstOrNull { it.id == id }

    /** Adds or replaces a record (newest first). Keeps at most [MAX_RECORDS]. */
    fun saveRecord(r: LightRecord) = synchronized(lock) {
        val list = listOf(r) + records().filter { it.id != r.id }
        writeRecords(list.take(MAX_RECORDS))
    }

    fun updateRecord(r: LightRecord) = synchronized(lock) {
        val list = records().map { if (it.id == r.id) r else it }
        writeRecords(list)
    }

    fun deleteRecord(id: String) = synchronized(lock) { writeRecords(records().filter { it.id != id }) }

    fun clearRecords() = synchronized(lock) { writeRecords(emptyList()) }

    fun clearAll() {
        prefs.edit().clear().commit()
        synchronized(lock) { recordsFile.delete() }
    }

    private fun writeRecords(list: List<LightRecord>) {
        val tmp = File(recordsFile.parentFile, "records.json.tmp")
        tmp.writeText(JSONArray(list.map { it.toJson() }).toString())
        if (!tmp.renameTo(recordsFile)) {
            recordsFile.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun obj(key: String): JSONObject? = prefs.getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    private fun put(key: String, v: String) { prefs.edit().putString(key, v).commit() }

    companion object {
        const val MAX_RECORDS = 2000
    }
}
