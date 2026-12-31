package io.github.jalam1001.vlp.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jalam1001.vlp.BuildConfig
import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.data.LuxCsv
import io.github.jalam1001.vlp.data.LuxRecordings
import java.io.File
import java.io.IOException

/** The core's Lux Meter statistics (core/src/lux.rs); the web app calls the same functions. */
interface LuxEngine {
    fun start()
    fun reading(t: Double, v: Double)
    fun stop(t: Double)
    fun reset(t: Double)
    fun clear()
    fun get(which: Int, t: Double): Double
    fun factorValid(f: Double): Boolean
    fun intervalMs(i: Int): Double
}

object CoreLuxEngine : LuxEngine {
    override fun start() { VlpCore.luxStart() }
    override fun reading(t: Double, v: Double) { VlpCore.luxReading(t, v) }
    override fun stop(t: Double) { VlpCore.luxStop(t) }
    override fun reset(t: Double) { VlpCore.luxReset(t) }
    override fun clear() { VlpCore.luxClear() }
    override fun get(which: Int, t: Double): Double = VlpCore.luxGet(which, t)
    override fun factorValid(f: Double): Boolean = VlpCore.luxFactorValid(f) == 1
    override fun intervalMs(i: Int): Double = VlpCore.luxIntervalMs(i)
}

/** Fixed-memory graph history (port of Pocket Lux Meter's SampleBuffer): when full, every second point goes. */
class LuxSamples(capacity: Int = 2048) {
    private val t = DoubleArray(capacity)
    private val v = FloatArray(capacity)
    private val b = BooleanArray(capacity)
    var size = 0
        private set
    private var stride = 1
    private var skip = 0
    private var pendingBreak = false

    fun clear() { size = 0; stride = 1; skip = 0; pendingBreak = false }
    fun markBreak() { pendingBreak = true }
    fun add(seconds: Double, value: Float) {
        if (skip != 0 && !pendingBreak) { skip = (skip + 1) % stride; return }
        if (size == t.size) compact()
        t[size] = seconds; v[size] = value; b[size] = pendingBreak && size > 0
        pendingBreak = false; size++
        skip = if (stride == 1) 0 else 1
    }
    private fun compact() {
        var m = 0; var carry = false
        for (i in 0 until size) {
            if (i % 2 == 0) { t[m] = t[i]; v[m] = v[i]; b[m] = (b[i] || carry) && m > 0; carry = false; m++ } else carry = carry || b[i]
        }
        if (carry) pendingBreak = true
        size = m; stride *= 2
    }
    fun time(i: Int) = t[i]
    fun value(i: Int) = v[i]
    fun breakBefore(i: Int) = b[i]
}

/**
 * v0.6.0: the Lux Meter session, with Pocket Lux Meter's rules. It lives in
 * the application so a rotation does not end a measurement. Main thread only.
 */
class LuxState(private val ctx: Context, private val engine: LuxEngine = CoreLuxEngine, private val clock: () -> Double = { SystemClock.elapsedRealtimeNanos() / 1e9 }) {
    data class SensorInfo(val name: String, val vendor: String, val maxRange: Float, val resolution: Float, val powerMa: Float, val reporting: String, val version: Int)

    private val prefs = ctx.getSharedPreferences("luxmeter", Context.MODE_PRIVATE)
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val handler = Handler(Looper.getMainLooper())
    val recordings = LuxRecordings(File(ctx.filesDir, "luxmeter"))
    val graph = LuxSamples()

    /** Bumped on every change, so screens that read it redraw. */
    var version by mutableIntStateOf(0)
        private set
    var measuring by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    private var origin = -1.0
    private var fileStart = 0.0
    private var fileWall = 0L
    private var readingsSinceRow = 0L
    private var writer: LuxRecordings.Writer? = null
    private var nextTickAt = 0L
    private var registered = false
    /** Tests can switch the hardware sensor off and push readings themselves. */
    var useHardware = true

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) { e.values.firstOrNull()?.let { onReading(it.toDouble()) } }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }
    private val tick = Runnable { onTick() }

    init { engine.clear() }

    private fun changed() { version++ }

    /** Redraws screens that show the run time (called twice a second while measuring). */
    fun touch() = changed()

    // ---------- settings ----------
    val intervals: List<Long> by lazy { generateSequence(0) { it + 1 }.map { engine.intervalMs(it) }.takeWhile { !it.isNaN() }.map { it.toLong() }.toList() }
    val intervalMs: Long get() = prefs.getLong("interval_ms", 1000L).takeIf { it in intervals } ?: 1000L
    val saveSessions: Boolean get() = prefs.getBoolean("save", true)
    val keepScreenOn: Boolean get() = prefs.getBoolean("wake", true)
    val factor: Double get() = java.lang.Double.longBitsToDouble(prefs.getLong("factor", java.lang.Double.doubleToLongBits(1.0))).takeIf { engine.factorValid(it) } ?: 1.0

    fun setInterval(ms: Long) { if (!measuring && ms in intervals) { prefs.edit().putLong("interval_ms", ms).apply(); changed() } }
    fun setSave(on: Boolean) { if (!measuring) { prefs.edit().putBoolean("save", on).apply(); changed() } }
    fun setKeepScreenOn(on: Boolean) { if (!measuring) { prefs.edit().putBoolean("wake", on).apply(); changed() } }
    /** Changes the factor; refused while measuring so each file has one factor. */
    fun setFactor(f: Double): Boolean {
        if (measuring || !engine.factorValid(f)) return false
        prefs.edit().putLong("factor", java.lang.Double.doubleToLongBits(f)).apply(); changed(); return true
    }

    // ---------- sensor ----------
    val hasSensor: Boolean get() = sensor != null || !useHardware
    fun sensorInfo(): SensorInfo? = sensor?.let {
        SensorInfo(it.name, it.vendor, it.maximumRange, it.resolution, it.power, when (it.reportingMode) {
            Sensor.REPORTING_MODE_ON_CHANGE -> "when the light changes"
            Sensor.REPORTING_MODE_CONTINUOUS -> "continuously"
            else -> "other (${it.reportingMode})"
        }, it.version)
    }

    // ---------- control ----------
    /** Starts or resumes measuring; returns null, or a message for the user. */
    fun start(): String? {
        if (measuring) return null
        if (!hasSensor) return "This device has no light sensor.".also { message = it; changed() }
        val now = clock()
        val wall = System.currentTimeMillis()
        var w: LuxRecordings.Writer? = null
        if (saveSessions) {
            try {
                w = recordings.create(wall)
                w.write(LuxCsv.metadata(metadata(wall)))
                w.write(LuxCsv.HEADER + "\n")
            } catch (e: IOException) {
                w?.close()
                return "The session file could not be created: ${e.message}".also { message = it; changed() }
            }
        }
        engine.start()
        if (useHardware) {
            val ok = sm?.registerListener(listener, sensor, if (intervalMs <= 500) SensorManager.SENSOR_DELAY_UI else SensorManager.SENSOR_DELAY_NORMAL) ?: false
            if (!ok) {
                engine.stop(now); w?.close(); w?.file?.delete()
                return "The light sensor would not start.".also { message = it; changed() }
            }
            registered = true
        }
        measuring = true
        if (origin < 0) origin = now
        graph.markBreak()
        writer = w
        fileStart = now
        fileWall = wall
        readingsSinceRow = 0
        message = null
        nextTickAt = SystemClock.uptimeMillis() + intervalMs
        handler.postAtTime(tick, nextTickAt)
        changed()
        return null
    }

    fun stop(reason: String? = null) {
        if (!measuring) return
        val now = clock()
        handler.removeCallbacks(tick)
        if (registered) { sm?.unregisterListener(listener); registered = false }
        engine.stop(now)
        graph.markBreak()
        measuring = false
        writer?.let { w ->
            runCatching { w.write(LuxCsv.comment("stopped: ${LuxCsv.isoLocal(System.currentTimeMillis())}${reason?.let { " ($it)" } ?: ""}")) }
            w.close()
            if (w.rows == 0) { w.file.delete() } else recordings.saveSummary(
                LuxRecordings.Summary(w.file.name, fileWall, engine.get(6, now), engine.get(7, now) * factor, engine.get(4, now) * factor, w.rows, "light_sensor"),
            )
        }
        writer = null
        if (reason != null) message = reason
        changed()
    }

    /** Clears minimum, maximum, average, lux-hours and the graph; measuring carries on if running. */
    fun reset() {
        val now = clock()
        engine.reset(now)
        graph.clear()
        origin = if (measuring) now else -1.0
        if (measuring && hasValue) graph.add(0.0, (last * factor).toFloat())
        writer?.let { runCatching { it.write(LuxCsv.comment("statistics reset: ${LuxCsv.isoLocal(System.currentTimeMillis())}")) } }
        message = null
        changed()
    }

    /** A reading in lux (from the sensor, or pushed by a test). */
    fun onReading(lux: Double) {
        if (!measuring) return
        engine.reading(clock(), lux)
        readingsSinceRow++
        changed()
    }

    /** One recording interval (also run by tests). */
    fun onTick() {
        if (!measuring) return
        val now = clock()
        if (hasValue) {
            graph.add(now - origin, (last * factor).toFloat())
            writer?.let { w ->
                try {
                    w.writeRow(LuxCsv.row(System.currentTimeMillis(), now - fileStart, last, factor, engine.get(8, now) * factor, readingsSinceRow, "light_sensor"))
                } catch (e: IOException) { stop("The session file could not be written: ${e.message}"); return }
            }
            readingsSinceRow = 0
        }
        val up = SystemClock.uptimeMillis()
        nextTickAt += intervalMs
        if (nextTickAt <= up) nextTickAt = up + intervalMs
        handler.postAtTime(tick, nextTickAt)
        changed()
    }

    private fun metadata(wall: Long): List<Pair<String, String>> {
        val i = sensorInfo()
        val m = mutableListOf(
            "app" to "Virtual Light Panel ${BuildConfig.VERSION_NAME}, Lux Meter",
            "started" to LuxCsv.isoLocal(wall),
            "device" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "source" to "light_sensor",
        )
        if (i != null) {
            m += "sensor_name" to i.name; m += "sensor_vendor" to i.vendor; m += "sensor_version" to i.version.toString()
            m += "sensor_resolution_lx" to i.resolution.toString(); m += "sensor_max_range_lx" to i.maxRange.toString(); m += "sensor_reporting_mode" to i.reporting
        }
        m += "recording_interval_s" to (intervalMs / 1000.0).toString()
        m += "calibration_factor" to factor.toString()
        m += "note" to if (factor == 1.0) "uncalibrated sensor output; not a certified measurement" else "lux_corrected = lux_raw x user calibration factor; accuracy depends on that calibration"
        m += "method" to "each row is the latest sensor value at that moment; the sensor reports on change, so a value holds until the next reading. cumulative_lux_hours is the time integral of corrected lux since the last Reset"
        return m
    }

    // ---------- read-out ----------
    fun now(): Double = clock()
    val hasValue: Boolean get() = engine.get(1, 0.0) == 1.0
    val last: Double get() = engine.get(2, 0.0)
    val count: Long get() = engine.get(5, 0.0).toLong()
    fun lux(): Double = last * factor
    fun minLux(): Double = engine.get(3, 0.0) * factor
    fun maxLux(): Double = engine.get(4, 0.0) * factor
    fun averageLux(): Double = engine.get(7, clock()) * factor
    fun luxHours(): Double = engine.get(8, clock()) * factor
    fun coveredSeconds(): Double = engine.get(6, clock())
    /** Right edge of the graph: now while measuring, the last point when stopped. */
    fun graphEnd(): Double = if (measuring && origin >= 0) clock() - origin else if (graph.size > 0) graph.time(graph.size - 1) else 0.0
    val recordingRows: Int get() = writer?.rows ?: 0

    /** For tests: back to a fresh meter with default settings. */
    fun resetForTests() {
        stop()
        engine.clear(); graph.clear(); origin = -1.0; message = null
        prefs.edit().clear().apply()
        recordings.deleteAll()
        changed()
    }

    companion object {
        fun fmtLux(v: Double): String {
            if (!v.isFinite()) return "–"
            val a = kotlin.math.abs(v)
            return when { a < 10 -> String.format(java.util.Locale.US, "%.2f", v); a < 1000 -> String.format(java.util.Locale.US, "%.1f", v); else -> String.format(java.util.Locale.US, "%.0f", v) }
        }

        fun fmtFactor(f: Double): String = io.github.jalam1001.vlp.data.LuxCsv.number(f)

        fun fmtInterval(ms: Long): String = "${io.github.jalam1001.vlp.data.LuxCsv.number(ms / 1000.0)} s"

        fun longTime(seconds: Double): String {
            if (!seconds.isFinite()) return "–"
            val s = Math.round(seconds).coerceAtLeast(0)
            val h = s / 3600; val m = (s / 60) % 60; val r = s % 60
            return if (h > 0) "$h h $m min" else if (m > 0) "$m min $r s" else "$r s"
        }
    }
}
