package io.github.jalam1001.vlp.data

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.File

/**
 * v0.6.0: Lux Meter sessions kept in the app's own files (files/luxmeter/), one
 * CSV per session with a small summary beside it. "Save file" copies a CSV to
 * Download/VirtualLightPanel/LuxMeter, which needs no permission on Android 10
 * and later; "Share" hands it to another app.
 */
class LuxRecordings(val dir: File) {
    data class Summary(val name: String, val started: Long, val seconds: Double, val average: Double, val max: Double, val rows: Int, val source: String) {
        fun toJson(): JSONObject = JSONObject().put("name", name).put("started", started).put("seconds", seconds)
            .put("average", if (average.isFinite()) average else JSONObject.NULL).put("max", if (max.isFinite()) max else JSONObject.NULL)
            .put("rows", rows).put("source", source)

        companion object {
            fun from(o: JSONObject): Summary? = runCatching {
                Summary(o.getString("name"), o.getLong("started"), o.optDouble("seconds", 0.0), o.optDouble("average", Double.NaN), o.optDouble("max", Double.NaN), o.optInt("rows", 0), o.optString("source", "light_sensor"))
            }.getOrNull()
        }
    }

    class Writer(val file: File) {
        private val out: BufferedWriter = file.bufferedWriter()
        var rows = 0
            private set
        fun write(s: String) { out.write(s); out.flush() }
        fun writeRow(s: String) { write(s); rows++ }
        fun close() { runCatching { out.close() } }
    }

    init { dir.mkdirs() }

    /** A new CSV for a session starting at [unixMs] (never overwrites one). */
    fun create(unixMs: Long): Writer {
        dir.mkdirs()
        var attempt = 1
        var f: File
        do { f = File(dir, LuxCsv.fileName(unixMs, attempt = attempt)); attempt++ } while (f.exists())
        return Writer(f)
    }

    fun saveSummary(s: Summary) { File(dir, "${s.name}.json").writeText(s.toJson().toString()) }

    /** Sessions newest first. A CSV without a summary (the app stopped while recording) still shows. */
    fun list(): List<Summary> {
        val files = dir.listFiles { f -> f.name.endsWith(".csv") }?.toList() ?: emptyList()
        return files.map { f ->
            val j = File(dir, "${f.name}.json")
            (if (j.exists()) runCatching { Summary.from(JSONObject(j.readText())) }.getOrNull() else null)
                ?: Summary(f.name, f.lastModified(), Double.NaN, Double.NaN, Double.NaN, f.readLines().count { it.isNotEmpty() && !it.startsWith("#") } - 1, "light_sensor")
        }.sortedByDescending { it.started }
    }

    fun file(name: String): File? = File(dir, name).takeIf { it.exists() && it.parentFile == dir && name.endsWith(".csv") }

    fun delete(name: String) {
        file(name)?.delete()
        File(dir, "$name.json").delete()
    }

    fun deleteAll() { dir.listFiles()?.forEach { it.delete() } }

    companion object {
        const val FOLDER = "Download/VirtualLightPanel/LuxMeter"

        /** Copies a CSV to Download/VirtualLightPanel/LuxMeter; returns the path shown to the user, or null. */
        fun saveToDownloads(ctx: Context, file: File): String? = runCatching {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$FOLDER/")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            ctx.contentResolver.openOutputStream(uri)?.use { o -> file.inputStream().use { it.copyTo(o) } } ?: return null
            "$FOLDER/${file.name}"
        }.getOrNull()
    }
}
