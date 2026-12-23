package io.github.jalam1001.vlp.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * v0.3.0 persistence, beside the v0.2.0 [Store] (whose records are kept as
 * they were): measurements.json and profiles.json in app-private storage,
 * the current run plan and the measurement settings in SharedPreferences.
 * Nothing leaves the device unless the user exports it.
 */
class MeasureStore(context: Context) {
    private val prefs = context.getSharedPreferences("vlp-measure", Context.MODE_PRIVATE)
    private val mFile = File(context.filesDir, "measurements.json")
    private val pFile = File(context.filesDir, "profiles.json")
    private val lock = Any()

    fun measurements(): List<Measurement> = synchronized(lock) {
        if (!mFile.exists()) return emptyList()
        val a = runCatching { JSONArray(mFile.readText()) }.getOrNull() ?: return emptyList()
        (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { o -> Measurement.normalize(o).first } }
    }

    fun saveMeasurements(list: List<Measurement>) = synchronized(lock) { atomic(mFile, JSONArray(list.map { it.toJson() }).toString()) }

    /** User-added profiles and user edits of the built-in ones. */
    fun profiles(): List<DeviceProfile> = synchronized(lock) {
        if (!pFile.exists()) return emptyList()
        val a = runCatching { JSONArray(pFile.readText()) }.getOrNull() ?: return emptyList()
        (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { o -> DeviceProfile.from(o) } }
    }

    fun saveProfiles(list: List<DeviceProfile>) = synchronized(lock) { atomic(pFile, JSONArray(list.map { it.toJson() }).toString()) }

    fun plan(): RunPlan? = prefs.getString("plan", null)?.let { runCatching { RunPlan.fromJson(JSONObject(it)) }.getOrNull() }
    fun savePlan(p: RunPlan?) { prefs.edit().apply { if (p == null) remove("plan") else putString("plan", p.toJson().toString()) }.commit() }

    fun config(): JSONObject? = prefs.getString("config", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    fun saveConfig(o: JSONObject) { prefs.edit().putString("config", o.toString()).commit() }

    fun clearAll() {
        prefs.edit().clear().commit()
        synchronized(lock) { mFile.delete(); pFile.delete() }
    }

    private fun atomic(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
    }
}
