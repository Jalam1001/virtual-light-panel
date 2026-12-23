package io.github.jalam1001.vlp.data

import io.github.jalam1001.vlp.core.VlpCore
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/*
 * Measurement and device-profile model (v0.3.0). The same rules as the web
 * app's web/js/model.js, checked against the same fixtures
 * (tests/fixtures/synthetic/expected.json) and computed with the same Rust
 * core. Data levels: raw, processed, calibrated, derived, synthetic.
 * Synthetic records are software test fixtures: they never count towards a
 * device's calibration and are labelled wherever they appear.
 */

data class MTarget(val id: Int, val key: String, val name: String, val rgb: List<Int>?)

object MeasureModel {
    const val MEASUREMENTS_SCHEMA = "vlp-measurements/1"
    const val PROFILE_SCHEMA = "vlp-device-profile/2"
    const val SENSOR_SCHEMA = "vlp-sensor/1"

    val TARGETS = listOf(
        MTarget(1, "red", "Red", listOf(255, 0, 0)), MTarget(2, "green", "Green", listOf(0, 255, 0)),
        MTarget(3, "blue", "Blue", listOf(0, 0, 255)), MTarget(4, "white", "White", listOf(255, 255, 255)),
        MTarget(5, "cyan", "Cyan", listOf(0, 255, 255)), MTarget(6, "amber", "Amber", listOf(255, 110, 0)),
        MTarget(7, "custom", "Custom RGB", null),
    )
    fun target(key: String): MTarget? = TARGETS.firstOrNull { it.key == key }

    /** Quantity key to (name, default unit, allowed units). */
    val QUANTITIES = linkedMapOf(
        "illuminance" to Triple("Illuminance", "lx", listOf("lx")),
        "irradiance" to Triple("Irradiance", "mW/cm2", listOf("mW/cm2", "W/m2", "uW/cm2")),
        "luminance" to Triple("Luminance", "cd/m2", listOf("cd/m2")),
        "radiant_power" to Triple("Radiant power", "mW", listOf("mW", "W")),
        "other" to Triple("Other", "", emptyList()),
    )
    val PROVENANCE = listOf("measured", "manufacturer", "estimated", "unavailable")
    val DATA_LEVELS = listOf("raw", "processed", "calibrated", "derived", "synthetic")
    val INSTRUMENT_TYPES = listOf("lux-meter", "radiometer", "luminance-meter", "spectroradiometer", "as7341", "android-light-sensor", "other")
    val INSTRUMENT_NAMES = mapOf(
        "lux-meter" to "Lux meter", "radiometer" to "Radiometer (irradiance)", "luminance-meter" to "Luminance meter",
        "spectroradiometer" to "Spectroradiometer", "as7341" to "AS7341 sensor", "android-light-sensor" to "This device's light sensor", "other" to "Other",
    )
    val CALIBRATION_STATUS = listOf("traceable", "factory", "uncalibrated", "unknown")
    val DEFAULT_DISTANCES = listOf(5.0, 10.0, 20.0, 30.0, 50.0)
    val AS7341_CHANNELS = listOf("F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "Clear", "NIR")
    val AS7341_CENTRE_NM = listOf(415, 445, 480, 515, 555, 590, 630, 680, null, null)

    // Calculation codes and flag bits, identical to core/src/calc.rs.
    const val C_ENERGY = 1; const val C_BAND = 2; const val C_FRACTION = 3; const val C_BLUE = 4
    const val C_MEDI = 5; const val C_MDER = 6; const val C_REPEAT = 7; const val C_COMPARE = 8
    const val SPD_PRESENT = 1 shl 0; const val SPD_ABSOLUTE = 1 shl 1; const val SPD_CALIBRATED = 1 shl 2
    const val SPD_CIE_RANGE = 1 shl 3; const val BAND_IN_RANGE = 1 shl 4; const val IRR_MEASURED = 1 shl 5
    const val IRR_CALIBRATED = 1 shl 6; const val LUX_MEASURED = 1 shl 7; const val LUX_CALIBRATED = 1 shl 8
    const val CIE_TABLES = 1 shl 9; const val DURATION_OK = 1 shl 10; const val REPEATS_OK = 1 shl 11
    const val CONDITIONS_MATCH = 1 shl 12; const val BOTH_MEASURED = 1 shl 13

    fun uid(prefix: String = "m") = "$prefix-${java.lang.Long.toString(System.currentTimeMillis(), 36)}-${UUID.randomUUID().toString().take(12).replace("-", "")}"
}

private fun JSONObject.strOrNull(k: String, max: Int = 500): String? =
    if (!has(k) || isNull(k)) null else optString(k).take(max).trim().ifEmpty { null }
private fun JSONObject.str(k: String, max: Int = 500): String = if (!has(k) || isNull(k)) "" else optString(k).take(max)
private fun JSONObject.numOrNull(k: String): Double? {
    if (!has(k) || isNull(k)) return null
    val v = opt(k)
    val d = when (v) { is Number -> v.toDouble(); is String -> v.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull(); else -> null }
    return d?.takeIf { it.isFinite() }
}
private fun oneOf(v: String?, list: List<String>, dflt: String) = if (v != null && v in list) v else dflt
private fun nullable(v: Any?): Any = v ?: JSONObject.NULL
private fun Double?.nanToNull(): Double? = this?.takeIf { !it.isNaN() }

/** JavaScript's String(number) for the values used in keys and CSV. */
fun jsNum(d: Double): String {
    if (d.isNaN()) return "NaN"
    if (d == Math.floor(d) && kotlin.math.abs(d) < 1e15) return d.toLong().toString()
    return d.toString()
}

data class MReading(
    val quantity: String, val label: String, val unit: String, val values: List<Double>,
    val provenance: String, val dataLevel: String, val uncertainty: Double?, val uncertaintyBasis: String?,
) {
    fun toJson(): JSONObject = JSONObject().put("quantity", quantity).put("label", label).put("unit", unit)
        .put("values", JSONArray(values)).put("provenance", provenance).put("data_level", dataLevel)
        .put("uncertainty", nullable(uncertainty)).put("uncertainty_basis", nullable(uncertaintyBasis))
}

data class MSpectrum(val kind: String, val unit: String, val wavelengthNm: List<Double>, val values: List<Double>, val provenance: String, val dataLevel: String, val spectrometerCalibrated: Boolean) {
    fun toJson(): JSONObject = JSONObject().put("kind", kind).put("unit", unit).put("wavelength_nm", JSONArray(wavelengthNm))
        .put("values", JSONArray(values)).put("provenance", provenance).put("data_level", dataLevel).put("spectrometer_calibrated", spectrometerCalibrated)
}

data class MAs7341(val again: Int, val atime: Int, val astep: Int, val counts: Map<String, List<Double>>, val dark: Map<String, Double>?) {
    fun toJson(): JSONObject {
        val c = JSONObject(); counts.forEach { (k, v) -> c.put(k, JSONArray(v)) }
        val d = dark?.let { m -> JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, v) } } }
        return JSONObject().put("again", again).put("atime", atime).put("astep", astep).put("counts", c).put("dark", nullable(d))
    }
}

data class Stimulus(val target: String, val rgb: List<Int>, val softwareIntensity: Double, val hardwareBrightness: Double?, val hardwareBrightnessSource: String, val durationS: Double?, val fullScreen: Boolean = true)
data class Geometry(val distanceCm: Double?, val orientation: String?, val angleDeg: Double?, val position: String?)
data class Instrument(val type: String, val make: String?, val model: String?, val serial: String?, val calibrationStatus: String, val calibrationDate: String?, val calibrationReference: String?) {
    val calibrated: Boolean get() = calibrationStatus == "traceable" || calibrationStatus == "factory"
    val displayName: String get() {
        val n = listOfNotNull(make, model).joinToString(" ").ifEmpty { type }
        return if (serial != null) "$n ($serial)" else n
    }
    fun toJson(): JSONObject = JSONObject().put("type", type).put("make", nullable(make)).put("model", nullable(model)).put("serial", nullable(serial))
        .put("calibration_status", calibrationStatus).put("calibration_date", nullable(calibrationDate)).put("calibration_reference", nullable(calibrationReference))
}
data class Environment(val measuredAt: String, val room: String?, val ambientLux: Double?, val temperatureC: Double?, val humidityPct: Double?)

data class Measurement(
    val id: String, val profileId: String, val createdAt: String, val synthetic: Boolean, val platform: String, val appVersion: String,
    val stimulus: Stimulus, val geometry: Geometry, val instrument: Instrument, val environment: Environment,
    val readings: List<MReading>, val spectrum: MSpectrum?, val as7341: MAs7341?, val notes: String, val entry: String, val sourceFile: String?,
) {
    fun toJson(): JSONObject {
        val s = stimulus; val g = geometry; val e = environment
        return JSONObject().put("id", id).put("profile_id", profileId).put("created_at", createdAt).put("synthetic", synthetic)
            .put("app", JSONObject().put("platform", platform).put("version", appVersion))
            .put("stimulus", JSONObject().put("target", s.target).put("rgb", JSONArray(s.rgb)).put("software_intensity", s.softwareIntensity)
                .put("hardware_brightness", nullable(s.hardwareBrightness)).put("hardware_brightness_source", s.hardwareBrightnessSource)
                .put("duration_s", nullable(s.durationS)).put("full_screen", s.fullScreen))
            .put("geometry", JSONObject().put("distance_cm", nullable(g.distanceCm)).put("orientation", nullable(g.orientation)).put("angle_deg", nullable(g.angleDeg)).put("position", nullable(g.position)))
            .put("instrument", instrument.toJson())
            .put("environment", JSONObject().put("measured_at", e.measuredAt).put("room", nullable(e.room)).put("ambient_lux", nullable(e.ambientLux)).put("temperature_c", nullable(e.temperatureC)).put("humidity_pct", nullable(e.humidityPct)))
            .put("readings", JSONArray(readings.map { it.toJson() })).put("spectrum", nullable(spectrum?.toJson())).put("as7341", nullable(as7341?.toJson()))
            .put("notes", notes).put("entry", entry).put("source_file", nullable(sourceFile))
    }

    companion object {
        /** Cleans a measurement from any source; returns it and the problems found. Never invents a value. */
        fun normalize(x: JSONObject): Pair<Measurement, List<String>> {
            val errors = mutableListOf<String>()
            val synthetic = x.optBoolean("synthetic", false) || x.optString("entry") == "fixture"
            val st = x.optJSONObject("stimulus") ?: JSONObject()
            val t = MeasureModel.target(st.optString("target")) ?: MeasureModel.target("white")!!.also { errors += "unknown target, set to white" }
            val rgb = t.rgb ?: st.optJSONArray("rgb")?.let { a -> List(3) { i -> (a.optDouble(i, 0.0).takeIf { it.isFinite() } ?: 0.0).roundToInt().coerceIn(0, 255) } } ?: listOf(255, 255, 255)
            val g = x.optJSONObject("geometry") ?: JSONObject()
            val inst = x.optJSONObject("instrument") ?: JSONObject()
            val env = x.optJSONObject("environment") ?: JSONObject()
            val levelsNoSyn = MeasureModel.DATA_LEVELS.filter { it != "synthetic" }
            val readings = mutableListOf<MReading>()
            x.optJSONArray("readings")?.let { a ->
                for (i in 0 until a.length()) {
                    val r = a.optJSONObject(i) ?: continue
                    val vals = r.optJSONArray("values")?.let { va -> (0 until va.length()).mapNotNull { k -> numberAt(va, k) } } ?: listOfNotNull(r.numOrNull("value"))
                    if (vals.isEmpty()) continue
                    val q = oneOf(r.optString("quantity"), MeasureModel.QUANTITIES.keys.toList(), "other")
                    readings += MReading(
                        q, r.str("label", 60), r.str("unit", 20).ifEmpty { MeasureModel.QUANTITIES[q]!!.second }, vals.take(1000),
                        oneOf(r.strOrNull("provenance"), MeasureModel.PROVENANCE, "measured"),
                        if (synthetic) "synthetic" else oneOf(r.strOrNull("data_level"), levelsNoSyn, "raw"),
                        r.numOrNull("uncertainty"), r.strOrNull("uncertainty_basis", 120),
                    )
                }
            }
            var spectrum: MSpectrum? = null
            x.optJSONObject("spectrum")?.let { sp ->
                val wa = sp.optJSONArray("wavelength_nm"); val va = sp.optJSONArray("values")
                if (wa != null && va != null) {
                    val wl = (0 until wa.length()).map { wa.optDouble(it) }; val vs = (0 until va.length()).map { va.optDouble(it) }
                    if (wl.size == vs.size && wl.size >= 2 && wl.all { it.isFinite() } && vs.all { it.isFinite() }) {
                        val kind = oneOf(sp.strOrNull("kind"), listOf("absolute", "relative"), "relative")
                        spectrum = MSpectrum(kind, sp.str("unit", 30).ifEmpty { if (sp.optString("kind") == "absolute") "W/(m2 nm)" else "relative" }, wl, vs,
                            oneOf(sp.strOrNull("provenance"), MeasureModel.PROVENANCE, "measured"), if (synthetic) "synthetic" else oneOf(sp.strOrNull("data_level"), levelsNoSyn, "raw"),
                            sp.optBoolean("spectrometer_calibrated", false))
                    } else errors += "spectrum ignored: wavelengths and values must be numbers of equal length"
                }
            }
            var as7341: MAs7341? = null
            x.optJSONObject("as7341")?.let { a ->
                val c = a.optJSONObject("counts") ?: return@let
                val counts = MeasureModel.AS7341_CHANNELS.associateWith { ch ->
                    val arr = c.optJSONArray(ch)
                    if (arr != null) (0 until arr.length()).mapNotNull { numberAt(arr, it) }.filter { it >= 0 } else listOfNotNull(c.numOrNull(ch)).filter { it >= 0 }
                }
                val d = a.optJSONObject("dark")
                val dark = d?.let { o -> MeasureModel.AS7341_CHANNELS.mapNotNull { ch -> o.numOrNull(ch)?.let { ch to it } }.toMap() }
                as7341 = MAs7341(
                    (a.optDouble("again", 0.0).takeIf { it.isFinite() } ?: 0.0).roundToInt().coerceIn(0, 10),
                    (a.optDouble("atime", 0.0).takeIf { it.isFinite() } ?: 0.0).roundToInt().coerceIn(0, 255),
                    (a.optDouble("astep", 0.0).takeIf { it.isFinite() } ?: 0.0).roundToInt().coerceIn(0, 65534),
                    counts, if (dark != null && dark.size == MeasureModel.AS7341_CHANNELS.size) dark else null,
                )
            }
            var type = oneOf(inst.strOrNull("type"), MeasureModel.INSTRUMENT_TYPES, "other")
            var cal = oneOf(inst.strOrNull("calibration_status"), MeasureModel.CALIBRATION_STATUS, "unknown")
            if (type == "as7341" || type == "android-light-sensor") cal = "uncalibrated"
            val hb = if (!st.has("hardware_brightness") || st.isNull("hardware_brightness") || st.optString("hardware_brightness") == "") null
                else (st.numOrNull("hardware_brightness") ?: 0.0).coerceIn(0.0, 1.0)
            val app = x.optJSONObject("app")
            val created = x.str("created_at", 40).ifEmpty { Instant.now().toString() }
            val m = Measurement(
                id = x.str("id", 80).ifEmpty { MeasureModel.uid("m") }, profileId = x.str("profile_id", 80), createdAt = created, synthetic = synthetic,
                platform = oneOf(app?.strOrNull("platform"), listOf("web", "android", "import"), "import"), appVersion = app?.str("version", 20) ?: "",
                stimulus = Stimulus(t.key, rgb, (st.numOrNull("software_intensity") ?: 1.0).coerceIn(0.0, 1.0), hb,
                    oneOf(st.strOrNull("hardware_brightness_source"), listOf("android-window", "user-entered", "unknown"), "unknown"), st.numOrNull("duration_s"), st.optBoolean("full_screen", true)),
                geometry = Geometry(g.numOrNull("distance_cm"), g.strOrNull("orientation", 200), g.numOrNull("angle_deg"), g.strOrNull("position", 200)),
                instrument = Instrument(type, inst.strOrNull("make", 80), inst.strOrNull("model", 80), inst.strOrNull("serial", 80), cal, inst.strOrNull("calibration_date", 40), inst.strOrNull("calibration_reference", 200)),
                environment = Environment(env.str("measured_at", 40).ifEmpty { created }, env.strOrNull("room", 200), env.numOrNull("ambient_lux"), env.numOrNull("temperature_c"), env.numOrNull("humidity_pct")),
                readings = readings, spectrum = spectrum, as7341 = as7341, notes = x.str("notes", 4000),
                entry = oneOf(x.strOrNull("entry"), listOf("manual", "file-import", "sensor-usb", "sensor-ble", "fixture"), if (synthetic) "fixture" else "manual"),
                sourceFile = x.strOrNull("source_file", 200),
            )
            if (m.profileId.isEmpty()) errors += "no device profile"
            if (m.readings.isEmpty() && m.spectrum == null && m.as7341 == null) errors += "no readings"
            return m to errors
        }

        private fun numberAt(a: JSONArray, i: Int): Double? {
            val v = a.opt(i)
            return when (v) { is Number -> v.toDouble(); is String -> v.toDoubleOrNull(); else -> null }?.takeIf { it.isFinite() }
        }
    }
}

data class Stats(val n: Int, val mean: Double?, val sd: Double?, val cv: Double?, val sem: Double?, val min: Double?, val max: Double?, val ci95: Double?)
data class CalcResult(val calc: Int, val status: Int, val value: Double?, val unit: String, val detail: String, val syntheticInput: Boolean)
data class SeriesPoint(val x: Double, val y: Double, val err: Double?, val n: Int, val unit: String, val id: String, val synthetic: Boolean)
data class Series(val name: String, val target: String, var synthetic: Boolean, val points: MutableList<SeriesPoint>)
data class CompareResult(val status: Int, val unit: String = "", val a: Double? = null, val b: Double? = null, val ratio: Double? = null, val uRatio: Double? = null, val percent: Double? = null)
data class ChannelResult(val channel: String, val centreNm: Int?, val rawMean: Double?, val rawSd: Double?, val n: Int, val dark: Double?, val corrected: Double?, val basic: Double?, val saturated: Boolean, val integrationMs: Double?, val gain: Double?)

/** Everything numeric goes through the core; calls are serialised because the core's buffers are shared. */
object Calc {
    private fun <T> core(f: () -> T): T = synchronized(VlpCore) { f() }

    fun irradianceMwCm2(value: Double, unit: String): Double? {
        if (!value.isFinite()) return null
        val u = unit.replace("²", "2").replace("µ", "u").replace(Regex("\\s+"), "").lowercase()
        return when (u) { "mw/cm2" -> value; "w/m2" -> value * 0.1; "uw/cm2" -> value / 1000; else -> null }
    }

    fun stats(values: List<Double>): Stats = core {
        VlpCore.fill(2, values)
        fun g(i: Int) = VlpCore.stats(i).nanToNull()
        Stats(VlpCore.stats(0).toInt(), g(1), g(2), g(3), g(4), g(5), g(6), g(7))
    }

    private fun loadSpd(s: MSpectrum) { VlpCore.fill(0, s.wavelengthNm); VlpCore.fill(1, s.values) }

    fun flags(m: Measurement): Int = core {
        var f = 0
        if (VlpCore.cieTables() == 1) f = f or MeasureModel.CIE_TABLES
        val cal = m.instrument.calibrated
        val irr = m.readings.firstOrNull { it.quantity == "irradiance" && it.provenance == "measured" && irradianceMwCm2(it.values[0], it.unit) != null }
        if (irr != null) { f = f or MeasureModel.IRR_MEASURED; if (cal && m.instrument.type == "radiometer") f = f or MeasureModel.IRR_CALIBRATED }
        val lux = m.readings.firstOrNull { it.quantity == "illuminance" && it.provenance == "measured" }
        if (lux != null) { f = f or MeasureModel.LUX_MEASURED; if (cal && (m.instrument.type == "lux-meter" || m.instrument.type == "spectroradiometer")) f = f or MeasureModel.LUX_CALIBRATED }
        val d = m.stimulus.durationS
        if (d != null && d > 0) f = f or MeasureModel.DURATION_OK
        if (m.readings.any { it.values.size >= 2 }) f = f or MeasureModel.REPEATS_OK
        val sp = m.spectrum
        if (sp != null && sp.provenance == "measured") {
            loadSpd(sp)
            if (VlpCore.spdValidate() == 0) {
                f = f or MeasureModel.SPD_PRESENT
                if (sp.kind == "absolute") f = f or MeasureModel.SPD_ABSOLUTE
                if (sp.spectrometerCalibrated) f = f or MeasureModel.SPD_CALIBRATED
                if (VlpCore.spdCoversCie() == 1) f = f or MeasureModel.SPD_CIE_RANGE
                if (sp.wavelengthNm.first() <= 440 && sp.wavelengthNm.last() >= 495) f = f or MeasureModel.BAND_IN_RANGE
            }
        }
        f
    }

    private val UNITS = mapOf(1 to "J/cm²", 2 to "mW/cm²", 3 to "%", 4 to "mW/cm²", 5 to "lx", 6 to "")

    fun calculations(m: Measurement, lo: Double = 440.0, hi: Double = 495.0): List<CalcResult> {
        val flags = flags(m)
        val out = mutableListOf<CalcResult>()
        fun add(c: Int, st: Int, v: Double?, detail: String) { out += CalcResult(c, st, if (st == 0) v.nanToNull() else null, UNITS[c] ?: "", if (st == 0) detail else "", m.synthetic) }
        core {
            run {
                val st = VlpCore.calcStatus(MeasureModel.C_ENERGY, flags)
                var v: Double? = null; var detail = ""
                if (st == 0) {
                    val irrR = m.readings.firstOrNull { it.quantity == "irradiance" && it.provenance == "measured" }
                    val irr: Double? = if (irrR != null && flags and MeasureModel.IRR_CALIBRATED != 0) {
                        VlpCore.fill(2, irrR.values)
                        detail = "mean of ${irrR.values.size} irradiance reading(s) × ${jsNum(m.stimulus.durationS!!)} s ÷ 1000"
                        irradianceMwCm2(VlpCore.stats(1), irrR.unit)
                    } else {
                        loadSpd(m.spectrum!!); detail = "irradiance integrated over the measured spectrum × duration ÷ 1000"
                        VlpCore.wM2ToMwCm2(VlpCore.spdBand(m.spectrum.wavelengthNm.first(), m.spectrum.wavelengthNm.last()))
                    }
                    v = if (irr == null) null else VlpCore.energyDensity(irr, m.stimulus.durationS!!)
                }
                add(MeasureModel.C_ENERGY, st, v, detail)
            }
            fun bandFlags(a: Double, b: Double): Int {
                var f = flags and MeasureModel.BAND_IN_RANGE.inv()
                val wl = m.spectrum?.wavelengthNm
                if (wl != null && wl.first() <= a && wl.last() >= b) f = f or MeasureModel.BAND_IN_RANGE
                return f
            }
            run {
                val st = VlpCore.calcStatus(MeasureModel.C_BAND, bandFlags(lo, hi))
                var v: Double? = null
                if (st == 0) { loadSpd(m.spectrum!!); v = VlpCore.wM2ToMwCm2(VlpCore.spdBand(lo, hi)) }
                add(MeasureModel.C_BAND, st, v, "${jsNum(lo)} to ${jsNum(hi)} nm")
            }
            run {
                val st = VlpCore.calcStatus(MeasureModel.C_FRACTION, bandFlags(lo, hi))
                var v: Double? = null
                if (st == 0) { loadSpd(m.spectrum!!); val wl = m.spectrum.wavelengthNm; v = 100 * VlpCore.spdFraction(lo, hi, wl.first(), wl.last()) }
                add(MeasureModel.C_FRACTION, st, v, "${jsNum(lo)} to ${jsNum(hi)} nm of the measured range")
            }
            run {
                val st = VlpCore.calcStatus(MeasureModel.C_BLUE, bandFlags(440.0, 495.0))
                var v: Double? = null
                if (st == 0) { loadSpd(m.spectrum!!); v = VlpCore.wM2ToMwCm2(VlpCore.spdBlue()) }
                add(MeasureModel.C_BLUE, st, v, "440 to 495 nm")
            }
            run {
                val st = VlpCore.calcStatus(MeasureModel.C_MDER, flags)
                var der: Double? = null
                if (st == 0) { loadSpd(m.spectrum!!); der = VlpCore.spdMelDer() }
                add(MeasureModel.C_MDER, st, der, "CIE S 026")
                val st2 = VlpCore.calcStatus(MeasureModel.C_MEDI, flags)
                var v: Double? = null; var detail = "CIE S 026"
                if (st2 == 0) {
                    loadSpd(m.spectrum!!)
                    if (m.spectrum.kind == "absolute") v = VlpCore.spdMelEdi()
                    else {
                        val lux = m.readings.first { it.quantity == "illuminance" && it.provenance == "measured" }
                        val d = VlpCore.spdMelDer()
                        VlpCore.fill(2, lux.values)
                        v = VlpCore.melEdiFromDer(d, VlpCore.stats(1)); detail = "mel DER × measured illuminance (CIE S 026)"
                    }
                }
                add(MeasureModel.C_MEDI, st2, v, detail)
            }
        }
        return out
    }

    data class Repeat(val quantity: String, val unit: String, val status: Int, val stats: Stats)

    fun repeatability(m: Measurement): List<Repeat> = m.readings.map { r ->
        val st = core { VlpCore.calcStatus(MeasureModel.C_REPEAT, if (r.values.size >= 2) MeasureModel.REPEATS_OK else 0) }
        Repeat(r.quantity, r.unit, st, stats(r.values))
    }

    data class Mean(val mean: Double, val sd: Double?, val n: Int, val unit: String, val provenance: String, val uncertainty: Double?)

    fun meanReading(m: Measurement, quantity: String): Mean? {
        val r = m.readings.firstOrNull { it.quantity == quantity } ?: return null
        val s = stats(r.values)
        var mean = s.mean ?: return null; var sd = s.sd; var unit = r.unit
        if (quantity == "irradiance") {
            val k = irradianceMwCm2(1.0, r.unit) ?: return null
            mean *= k; sd = sd?.times(k); unit = "mW/cm2"
        }
        return Mean(mean, sd, s.n, unit, r.provenance, r.uncertainty)
    }

    fun compare(a: Measurement, b: Measurement, quantity: String): CompareResult {
        val ra = meanReading(a, quantity); val rb = meanReading(b, quantity)
        var f = 0
        if (ra != null && rb != null && ra.provenance == "measured" && rb.provenance == "measured") f = f or MeasureModel.BOTH_MEASURED
        if (Conditions.match(a, b)) f = f or MeasureModel.CONDITIONS_MATCH
        val st = core { VlpCore.calcStatus(MeasureModel.C_COMPARE, f) }
        if (st != 0) return CompareResult(st)
        fun u(r: Mean): Double = r.uncertainty?.let { it / sqrt(r.n.toDouble()) } ?: (if (r.n >= 2 && r.sd != null) r.sd / sqrt(r.n.toDouble()) else Double.NaN)
        val ua = u(ra!!); val ub = u(rb!!)
        return core {
            CompareResult(0, ra.unit, ra.mean, rb.mean, VlpCore.compare(2, ra.mean, ua, rb.mean, ub).nanToNull(), VlpCore.compare(3, ra.mean, ua, rb.mean, ub).nanToNull(), VlpCore.compare(4, ra.mean, ua, rb.mean, ub).nanToNull())
        }
    }

    fun as7341(m: Measurement): List<ChannelResult>? {
        val a = m.as7341 ?: return null
        return core {
            val tint = VlpCore.asIntegrationMs(a.atime, a.astep).nanToNull()
            MeasureModel.AS7341_CHANNELS.mapIndexed { i, ch ->
                val raws = a.counts[ch] ?: emptyList()
                VlpCore.fill(2, raws)
                val mean = VlpCore.stats(1).nanToNull(); val sd = VlpCore.stats(2).nanToNull(); val n = VlpCore.stats(0).toInt()
                val sat = raws.any { VlpCore.asSaturated(it, a.atime, a.astep) == 1 }
                val dark = a.dark?.get(ch)
                val corrected = if (dark == null || mean == null) null else VlpCore.asDarkCorrected(mean, dark).nanToNull()
                val basic = corrected?.let { VlpCore.asBasicCounts(it, a.again, a.atime, a.astep).nanToNull() }
                ChannelResult(ch, MeasureModel.AS7341_CENTRE_NM[i], mean, sd, n, dark, corrected, basic, sat, tint, VlpCore.asGain(a.again).nanToNull())
            }
        }
    }

    /** Points of a response curve: measured means against distance or brightness, one series per light and instrument. */
    fun responseSeries(ms: List<Measurement>, quantity: String, x: String, fixedDistance: Double? = null, fixedBrightness: Double? = null): List<Series> {
        val groups = LinkedHashMap<String, Series>()
        for (m in ms) {
            val r = meanReading(m, quantity) ?: continue
            val xv = (if (x == "distance") m.geometry.distanceCm else m.stimulus.hardwareBrightness) ?: continue
            if (fixedDistance != null && m.geometry.distanceCm != fixedDistance) continue
            if (fixedBrightness != null && m.stimulus.hardwareBrightness != fixedBrightness) continue
            val light = if (m.stimulus.target == "custom") "RGB ${m.stimulus.rgb.joinToString(",")}" else MeasureModel.target(m.stimulus.target)!!.name
            val key = "$light · ${m.instrument.displayName}"
            val s = groups.getOrPut(key) { Series(key, m.stimulus.target, false, mutableListOf()) }
            s.synthetic = s.synthetic || m.synthetic
            s.points += SeriesPoint(if (x == "distance") xv else xv * 100, r.mean, if (r.n >= 2) r.sd else null, r.n, r.unit, m.id, m.synthetic)
        }
        return groups.values.onEach { it.points.sortBy { p -> p.x } }.toList()
    }

    data class Fit(val slope: Double?, val r2: Double?, val n: Int)

    fun distanceExponent(points: List<SeriesPoint>): Fit? = core {
        VlpCore.fill(2, points.map { it.x }); VlpCore.fill(3, points.map { it.y })
        val n = VlpCore.logLogFit(2).toInt()
        if (n >= 3) Fit(VlpCore.logLogFit(0).nanToNull(), VlpCore.logLogFit(1).nanToNull(), n) else null
    }
}

object Conditions {
    private fun r(v: Double?, k: Double = 1000.0) = if (v == null) "na" else jsNum((v * k).let { if (it.isFinite()) Math.round(it).toDouble() else it } / k)
    fun key(m: Measurement): String {
        val s = m.stimulus; val g = m.geometry
        return listOf(s.target, s.rgb.joinToString("."), r(s.softwareIntensity), r(s.hardwareBrightness), r(g.distanceCm, 10.0), (g.orientation ?: "").trim().lowercase(), r(g.angleDeg, 10.0)).joinToString("|")
    }
    fun match(a: Measurement, b: Measurement) = key(a) == key(b)
    fun text(m: Measurement): String = text(m.stimulus, m.geometry)
    fun text(s: Stimulus, g: Geometry): String {
        val t = MeasureModel.target(s.target)!!
        val hw = if (s.hardwareBrightness == null) "brightness not recorded" else "brightness ${(s.hardwareBrightness * 100).roundToInt()} %"
        val light = if (t.key == "custom") "RGB ${s.rgb.joinToString(", ")}" else t.name
        return "$light · intensity ${(s.softwareIntensity * 100).roundToInt()} % · $hw · ${if (g.distanceCm == null) "distance not recorded" else "${jsNum(g.distanceCm)} cm"}" + (g.orientation?.let { " · $it" } ?: "")
    }
}

// ---------- device profiles ----------

data class PValue(val value: Any?, val unit: String, val provenance: String, val source: String?) {
    fun toJson(): JSONObject = JSONObject().put("value", nullable(value)).put("unit", unit).put("provenance", provenance).also { if (source != null) it.put("source", source) }
    val display: String get() = when (value) { null -> "—"; is Double -> jsNum(value); else -> value.toString() }
    companion object {
        fun unavailable(unit: String) = PValue(null, unit, "unavailable", null)
        fun from(o: JSONObject?, unit: String): PValue {
            if (o == null) return unavailable(unit)
            val p = oneOf(o.strOrNull("provenance"), MeasureModel.PROVENANCE, "unavailable")
            val src = o.strOrNull("source")
            if (p != "unavailable" && src == null) return unavailable(o.str("unit", 40).ifEmpty { unit })
            val v = if (p == "unavailable" || o.isNull("value")) null else o.opt("value").let { if (it is Number) it.toDouble() else it?.toString() }
            return PValue(v, o.str("unit", 40).ifEmpty { unit }, p, if (p == "unavailable") null else src)
        }
    }
}

data class DeviceProfile(
    val id: String, val manufacturer: String, val model: String, val modelNumber: String?, val kind: String, val role: String,
    val display: Map<String, PValue>, val brightnessControl: PValue, val optical: Map<String, PValue>,
    val calStatus: String, val validatedBy: String?, val validatedAt: String?, val method: String?, val calNote: String?, val notes: String, val builtin: Boolean = false,
) {
    val name: String get() = "$manufacturer $model" + (modelNumber?.let { " ($it)" } ?: "")
    val isSynthetic: Boolean get() = manufacturer == "SYNTHETIC"

    fun toJson(): JSONObject {
        val d = JSONObject(); display.forEach { (k, v) -> d.put(k, v.toJson()) }
        val o = JSONObject(); optical.forEach { (k, v) -> o.put(k, v.toJson()) }
        return JSONObject().put("schema", MeasureModel.PROFILE_SCHEMA).put("id", id).put("manufacturer", manufacturer).put("model", model)
            .put("model_number", nullable(modelNumber)).put("kind", kind).put("role", role).put("display", d).put("brightness_control", brightnessControl.toJson())
            .put("optical", o).put("calibration", JSONObject().put("status", calStatus).put("validated_by", nullable(validatedBy)).put("validated_at", nullable(validatedAt)).put("method", nullable(method)).put("note", nullable(calNote)))
            .put("measurements", JSONArray()).put("notes", notes)
    }

    companion object {
        val DISPLAY_FIELDS = listOf(Triple("technology", "Display technology", "text"), Triple("diagonal", "Diagonal", "in"), Triple("active_area_width", "Active area width", "mm"),
            Triple("active_area_height", "Active area height", "mm"), Triple("resolution", "Resolution", "px"), Triple("refresh_rate", "Refresh rate", "Hz"))
        val OPTICAL_FIELDS = listOf(Triple("max_luminance", "Maximum luminance", "cd/m2"), Triple("max_illuminance", "Maximum illuminance at a stated distance", "lx"),
            Triple("irradiance", "Irradiance at a stated distance", "mW/cm2"), Triple("spectral_power_distribution", "Spectral power distribution", "W/(m2 nm), relative"),
            Triple("peak_wavelengths", "Peak wavelengths", "nm"), Triple("illuminance_vs_distance", "Illuminance against distance", "lux at cm"), Triple("melanopic_edi", "Melanopic EDI", "lux"))

        fun slug(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFKD).replace(Regex("[^a-z0-9]+"), "-").trim('-').take(60)

        fun from(p: JSONObject, builtin: Boolean = false): DeviceProfile {
            val disp = p.optJSONObject("display"); val opt = p.optJSONObject("optical"); val cal = p.optJSONObject("calibration") ?: JSONObject()
            return DeviceProfile(
                id = p.str("id", 80).ifEmpty { slug("${p.optString("manufacturer")} ${p.optString("model")}").ifEmpty { MeasureModel.uid("dev") } },
                manufacturer = p.str("manufacturer", 80), model = p.str("model", 80), modelNumber = p.strOrNull("model_number", 40),
                kind = oneOf(p.strOrNull("kind"), listOf("phone", "tablet", "monitor", "lighting", "other"), "other"), role = p.str("role", 120),
                display = DISPLAY_FIELDS.associate { (k, _, u) -> k to PValue.from(disp?.optJSONObject(k), u) },
                brightnessControl = PValue.from(p.optJSONObject("brightness_control"), "text"),
                optical = OPTICAL_FIELDS.associate { (k, _, u) -> k to PValue.from(opt?.optJSONObject(k), u) },
                calStatus = oneOf(cal.strOrNull("status"), listOf("pending", "collected", "validated"), "pending"),
                validatedBy = cal.strOrNull("validated_by", 80), validatedAt = cal.strOrNull("validated_at", 40), method = cal.strOrNull("method", 300), calNote = cal.strOrNull("note", 300),
                notes = p.str("notes", 2000), builtin = builtin,
            )
        }

        fun placeholder(id: String, synthetic: Boolean) = from(JSONObject().put("id", id).put("manufacturer", if (synthetic) "SYNTHETIC" else "Imported").put("model", id).put("role", if (synthetic) "Software test fixture only" else "Imported device"))
    }
}

data class ProfileStatus(val status: String, val genuine: Int, val synthetic: Int, val total: Int)

object Profiles {
    val STATUS_NAMES = mapOf("pending" to "Calibration pending", "collected" to "Measured, not validated", "validated" to "Validated")

    /** Pending without genuine measurements; "validated" only if the person recorded it. */
    fun status(p: DeviceProfile, ms: List<Measurement>): ProfileStatus {
        val mine = ms.filter { it.profileId == p.id }
        val genuine = mine.filter { !it.synthetic && it.readings.any { r -> r.provenance == "measured" } }
        val st = if (genuine.isEmpty()) "pending" else if (p.calStatus == "validated") "validated" else "collected"
        return ProfileStatus(st, genuine.size, mine.count { it.synthetic }, mine.size)
    }

    fun missing(p: DeviceProfile, ms: List<Measurement>): List<String> {
        val genuine = ms.filter { it.profileId == p.id && !it.synthetic }
        val out = mutableListOf<String>()
        for ((k, label, _) in DeviceProfile.DISPLAY_FIELDS) if (p.display[k]!!.provenance == "unavailable") out += label
        if (p.brightnessControl.provenance == "unavailable") out += "Brightness control"
        fun has(q: String, cal: Boolean) = genuine.any { m -> m.readings.any { it.quantity == q && it.provenance == "measured" } && (!cal || m.instrument.calibrated) }
        if (!has("illuminance", false)) out += "Measured illuminance" else if (!has("illuminance", true)) out += "Illuminance from a calibrated lux meter"
        if (!has("irradiance", true)) out += "Irradiance from a calibrated radiometer"
        if (!has("luminance", false)) out += "Measured luminance"
        if (genuine.none { it.spectrum?.spectrometerCalibrated == true }) out += "Spectrum from a calibrated spectrometer"
        if (genuine.filter { it.readings.isNotEmpty() }.map { it.geometry.distanceCm }.toSet().size < 3) out += "Readings at three or more distances"
        if (genuine.none { m -> m.readings.any { it.values.size >= 2 } }) out += "Repeated readings"
        if (p.calStatus != "validated") out += "Validation against a reference"
        return out
    }
}

// ---------- files ----------

object MeasureFiles {
    fun exportJson(ms: List<Measurement>, profiles: List<DeviceProfile>, appVersion: String, exportedAt: String = Instant.now().toString()): String =
        JSONObject().put("schema", MeasureModel.MEASUREMENTS_SCHEMA).put("exported_at", exportedAt).put("app", JSONObject().put("platform", "android").put("version", appVersion))
            .put("note", "Readings carry provenance and data level. Records with synthetic: true are software test fixtures, not device measurements. Device calibration stays pending until real measurements are collected and validated.")
            .put("profiles", JSONArray(profiles.filter { p -> !p.builtin || ms.any { it.profileId == p.id } }.map { it.toJson() }))
            .put("measurements", JSONArray(ms.map { it.toJson() })).toString(2)

    val CSV_COLUMNS = listOf(
        "measurement_id", "profile_id", "synthetic", "created_at", "target", "rgb_r", "rgb_g", "rgb_b", "software_intensity",
        "hardware_brightness", "hardware_brightness_source", "duration_s", "distance_cm", "orientation", "angle_deg", "position",
        "instrument_type", "instrument_make", "instrument_model", "instrument_serial", "calibration_status", "calibration_date", "calibration_reference",
        "measured_at", "room", "ambient_lux", "temperature_c", "humidity_pct", "quantity", "label", "unit", "repeat", "value", "provenance", "data_level",
        "uncertainty", "uncertainty_basis", "entry", "notes",
    )

    fun field(v: Any?): String {
        var s = when (v) { null -> ""; is Double -> jsNum(v); else -> v.toString() }
        if (s.isNotEmpty() && s[0] in "=+@") s = "'$s"
        return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' } || s.startsWith("'")) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    fun exportCsv(ms: List<Measurement>): String {
        val sb = StringBuilder(CSV_COLUMNS.joinToString(",")).append("\r\n")
        for (m in ms) {
            val s = m.stimulus; val g = m.geometry; val i = m.instrument; val e = m.environment
            val base = listOf<Any?>(m.id, m.profileId, m.synthetic, m.createdAt, s.target, s.rgb[0], s.rgb[1], s.rgb[2], s.softwareIntensity, s.hardwareBrightness, s.hardwareBrightnessSource, s.durationS,
                g.distanceCm, g.orientation, g.angleDeg, g.position, i.type, i.make, i.model, i.serial, i.calibrationStatus, i.calibrationDate, i.calibrationReference,
                e.measuredAt, e.room, e.ambientLux, e.temperatureC, e.humidityPct)
            for (r in m.readings) r.values.forEachIndexed { k, v ->
                sb.append((base + listOf(r.quantity, r.label, r.unit, k + 1, v, r.provenance, r.dataLevel, r.uncertainty, r.uncertaintyBasis, m.entry, m.notes)).joinToString(",") { field(it) }).append("\r\n")
            }
        }
        return sb.toString()
    }

    fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>(); val f = StringBuilder(); var q = false; var i = 0
        while (i < text.length) {
            val c = text[i]
            if (q) {
                if (c == '"') { if (i + 1 < text.length && text[i + 1] == '"') { f.append('"'); i++ } else q = false } else f.append(c)
            } else when (c) {
                '"' -> q = true
                ',' -> { row.add(f.toString()); f.clear() }
                '\n', '\r' -> { if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++; row.add(f.toString()); f.clear(); rows.add(row); row = mutableListOf() }
                else -> f.append(c)
            }
            i++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) { row.add(f.toString()); rows.add(row) }
        return rows.filter { it.size > 1 || it[0] != "" }
    }

    private fun unq(s: String) = if (s.startsWith("'") && s.length > 1 && s[1] in "=+@") s.substring(1) else s

    private fun fromCsv(rows: List<List<String>>, file: String): List<JSONObject>? {
        val head = rows[0].map { it.trim() }
        val ix = head.withIndex().associate { it.value to it.index }
        if ("measurement_id" !in ix || "value" !in ix) return null
        val by = LinkedHashMap<String, Pair<JSONObject, LinkedHashMap<String, JSONObject>>>()
        for (r in rows.drop(1)) {
            fun g(k: String) = ix[k]?.let { unq(r.getOrElse(it) { "" }) } ?: ""
            fun n(k: String): Any = g(k).toDoubleOrNull()?.takeIf { it.isFinite() } ?: JSONObject.NULL
            val id = g("measurement_id")
            val entry = by.getOrPut(id) {
                JSONObject().put("id", id).put("profile_id", g("profile_id")).put("synthetic", g("synthetic") == "true").put("created_at", g("created_at"))
                    .put("stimulus", JSONObject().put("target", g("target")).put("rgb", JSONArray(listOf(g("rgb_r"), g("rgb_g"), g("rgb_b")).map { it.toDoubleOrNull() ?: 0.0 }))
                        .put("software_intensity", g("software_intensity").toDoubleOrNull() ?: 0.0).put("hardware_brightness", if (g("hardware_brightness") == "") JSONObject.NULL else n("hardware_brightness"))
                        .put("hardware_brightness_source", g("hardware_brightness_source")).put("duration_s", n("duration_s")))
                    .put("geometry", JSONObject().put("distance_cm", n("distance_cm")).put("orientation", g("orientation")).put("angle_deg", n("angle_deg")).put("position", g("position")))
                    .put("instrument", JSONObject().put("type", g("instrument_type")).put("make", g("instrument_make")).put("model", g("instrument_model")).put("serial", g("instrument_serial"))
                        .put("calibration_status", g("calibration_status")).put("calibration_date", g("calibration_date")).put("calibration_reference", g("calibration_reference")))
                    .put("environment", JSONObject().put("measured_at", g("measured_at")).put("room", g("room")).put("ambient_lux", n("ambient_lux")).put("temperature_c", n("temperature_c")).put("humidity_pct", n("humidity_pct")))
                    .put("readings", JSONArray()).put("entry", "file-import").put("source_file", file).put("notes", g("notes")) to LinkedHashMap()
            }
            val rk = listOf("quantity", "label", "unit", "provenance", "data_level").joinToString("|") { g(it) }
            val rd = entry.second.getOrPut(rk) {
                JSONObject().put("quantity", g("quantity")).put("label", g("label")).put("unit", g("unit")).put("values", JSONArray()).put("provenance", g("provenance"))
                    .put("data_level", g("data_level")).put("uncertainty", n("uncertainty")).put("uncertainty_basis", g("uncertainty_basis")).also { entry.first.getJSONArray("readings").put(it) }
            }
            rd.getJSONArray("values").put(g("value").toDoubleOrNull() ?: Double.NaN)
        }
        return by.values.map { it.first }
    }

    data class SpectrumData(val wavelengthNm: List<Double>, val values: List<Double>)

    fun parseSpectrumCsv(text: String): SpectrumData? {
        val rows = parseCsv(text).filter { it.size >= 2 }
        val num = rows.filter { it[0].trim().toDoubleOrNull()?.isFinite() == true && it[1].trim().toDoubleOrNull()?.isFinite() == true }
        if (num.size < 2 || rows.size - num.size > 2) return null
        return SpectrumData(num.map { it[0].trim().toDouble() }, num.map { it[1].trim().toDouble() })
    }

    data class Packet(val seq: Int, val again: Int, val atime: Int, val astep: Int, val dark: Boolean, val counts: Map<String, Int>)

    fun parsePackets(text: String): Pair<List<Packet>, Int> {
        val t = text.trim()
        val objs = mutableListOf<JSONObject>()
        if (t.startsWith("[")) runCatching { val a = JSONArray(t); for (i in 0 until a.length()) a.optJSONObject(i)?.let { objs += it } }
        else t.lines().forEach { line -> runCatching { objs += JSONObject(line) } }
        val cand = objs.filter { it.optString("schema") == MeasureModel.SENSOR_SCHEMA && it.has("counts") }
        val good = mutableListOf<Packet>(); var bad = 0
        for (o in cand) {
            val c = o.optJSONObject("counts")
            val ok = c != null && MeasureModel.AS7341_CHANNELS.all { ch -> c.opt(ch).let { it is Number && it.toDouble() == Math.floor(it.toDouble()) && it.toDouble() in 0.0..65535.0 } }
            if (!ok) { bad++; continue }
            good += Packet(o.optInt("seq"), o.optInt("again"), o.optInt("atime"), o.optInt("astep"), o.optBoolean("dark"), MeasureModel.AS7341_CHANNELS.associateWith { c!!.getInt(it) })
        }
        return good to bad
    }

    data class PacketBlock(val block: MAs7341, val packets: Int, val skipped: Int)

    fun as7341FromPackets(ps: List<Packet>): PacketBlock? {
        val light = ps.filter { !it.dark }
        if (light.isEmpty()) return null
        val f = light[0]
        fun same(p: Packet) = p.again == f.again && p.atime == f.atime && p.astep == f.astep
        val counts = MeasureModel.AS7341_CHANNELS.associateWith { ch -> light.filter(::same).map { it.counts[ch]!!.toDouble() } }
        val darkP = ps.lastOrNull { it.dark && same(it) }
        return PacketBlock(MAs7341(f.again, f.atime, f.astep, counts, darkP?.let { d -> MeasureModel.AS7341_CHANNELS.associateWith { d.counts[it]!!.toDouble() } }), light.count(::same), light.count { !same(it) })
    }

    data class ImportResult(val kind: String, val measurements: List<Measurement>, val profiles: List<DeviceProfile>, val problems: List<String>, val packets: List<Packet> = emptyList(), val rejected: Int = 0, val spectrum: SpectrumData? = null)

    fun import(text0: String, file: String = ""): ImportResult {
        val text = text0.removePrefix("\uFEFF"); val t = text.trim()
        if (t.contains(MeasureModel.SENSOR_SCHEMA) && !t.contains(MeasureModel.MEASUREMENTS_SCHEMA)) {
            val (p, bad) = parsePackets(t)
            if (p.isNotEmpty()) return ImportResult("sensor", emptyList(), emptyList(), if (bad > 0) listOf("$bad packet(s) rejected") else emptyList(), p, bad)
        }
        if (t.startsWith("{") || t.startsWith("[")) {
            val o = runCatching { JSONObject(t) }.getOrNull()
            if (o != null && o.optString("schema") == MeasureModel.MEASUREMENTS_SCHEMA && o.optJSONArray("measurements") != null) {
                val a = o.getJSONArray("measurements"); val probs = mutableListOf<String>(); val ms = mutableListOf<Measurement>()
                for (i in 0 until a.length()) {
                    val (m, e) = Measurement.normalize(a.optJSONObject(i) ?: continue)
                    ms += if (m.sourceFile == null) m.copy(sourceFile = file) else m
                    e.forEach { probs += "measurement ${i + 1}: $it" }
                }
                val ps = o.optJSONArray("profiles")?.let { pa -> (0 until pa.length()).mapNotNull { pa.optJSONObject(it)?.let { p -> DeviceProfile.from(p) } } } ?: emptyList()
                return ImportResult("measurements", ms, ps, probs)
            }
            if (o != null && o.optString("schema") == MeasureModel.PROFILE_SCHEMA) return ImportResult("profile", emptyList(), listOf(DeviceProfile.from(o)), emptyList())
            val (p, bad) = parsePackets(t)
            if (p.isNotEmpty()) return ImportResult("sensor", emptyList(), emptyList(), emptyList(), p, bad)
            return ImportResult("unknown", emptyList(), emptyList(), listOf("Not a Virtual Light Panel file."))
        }
        val rows = parseCsv(text)
        if (rows.size > 1) {
            fromCsv(rows, file)?.let { list ->
                val probs = mutableListOf<String>()
                val ms = list.mapIndexed { i, o -> val (m, e) = Measurement.normalize(o); e.forEach { probs += "measurement ${i + 1}: $it" }; m }
                return ImportResult("measurements", ms, emptyList(), probs)
            }
            parseSpectrumCsv(text)?.let { return ImportResult("spectrum", emptyList(), emptyList(), emptyList(), spectrum = it) }
        }
        return ImportResult("unknown", emptyList(), emptyList(), listOf("Not a Virtual Light Panel file."))
    }
}

// ---------- distance and brightness run ----------

data class RunPlan(
    val id: String, val profileId: String, val targets: List<String>, val levels: List<Double>, val levelKind: String, val distances: List<Double>,
    val repeats: Int, val durationS: Int, val quantity: String, val unit: String, val orientation: String, val instrument: Instrument,
    val softwareIntensity: Double, val done: Map<String, String>, val createdAt: String,
) {
    data class Step(val target: String, val level: Double, val distanceCm: Double, val index: Int, val total: Int) {
        val key: String get() = "$target|${jsNum(level)}|${jsNum(distanceCm)}"
    }

    fun steps(): List<Step> {
        val total = targets.size * levels.size * distances.size
        var i = 0
        return targets.flatMap { t -> levels.flatMap { l -> distances.map { d -> Step(t, l, d, i++, total) } } }
    }
    fun next(): Step? = steps().firstOrNull { it.key !in done }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("profile_id", profileId).put("targets", JSONArray(targets)).put("levels", JSONArray(levels)).put("level_kind", levelKind)
        .put("distances", JSONArray(distances)).put("repeats", repeats).put("duration_s", durationS).put("quantity", quantity).put("unit", unit).put("orientation", orientation)
        .put("instrument", instrument.toJson()).put("software_intensity", softwareIntensity).put("done", JSONObject(done as Map<*, *>)).put("created_at", createdAt)

    companion object {
        fun create(profileId: String, targets: List<String>, levels: List<Double>, levelKind: String, distances: List<Double>, repeats: Int, durationS: Int, quantity: String, unit: String, orientation: String, instrument: Instrument, softwareIntensity: Double): RunPlan {
            val d = distances.filter { it.isFinite() && it > 0 && it <= 1000 }.distinct().sorted()
            val l = levels.filter { it.isFinite() && it in 0.0..1.0 }.distinct().sorted()
            val t = targets.filter { MeasureModel.target(it) != null && it != "custom" }
            return RunPlan(MeasureModel.uid("plan"), profileId, t.ifEmpty { listOf("white") }, l.ifEmpty { listOf(1.0) }, if (levelKind == "hardware") "hardware" else "software",
                d.ifEmpty { MeasureModel.DEFAULT_DISTANCES }, repeats.coerceIn(1, 20), durationS.coerceIn(5, 3600), quantity, unit, orientation, instrument, softwareIntensity.coerceIn(0.0, 1.0), emptyMap(), Instant.now().toString())
        }

        fun fromJson(o: JSONObject): RunPlan? = runCatching {
            fun dl(k: String) = o.getJSONArray(k).let { a -> (0 until a.length()).map { a.getDouble(it) } }
            val done = mutableMapOf<String, String>(); o.optJSONObject("done")?.let { d -> d.keys().forEach { done[it] = d.getString(it) } }
            val (m, _) = Measurement.normalize(JSONObject().put("instrument", o.getJSONObject("instrument")))
            RunPlan(o.getString("id"), o.getString("profile_id"), o.getJSONArray("targets").let { a -> (0 until a.length()).map { a.getString(it) } }, dl("levels"), o.optString("level_kind", "hardware"),
                dl("distances"), o.optInt("repeats", 3), o.optInt("duration_s", 30), o.optString("quantity", "illuminance"), o.optString("unit", "lx"), o.optString("orientation"), m.instrument,
                o.optDouble("software_intensity", 1.0), done, o.optString("created_at"))
        }.getOrNull()
    }
}

/** Rounds for display: n significant digits, like the web app's fmt(). */
fun fmtNum(v: Double?, digits: Int = 3): String {
    if (v == null || v.isNaN()) return "—"
    val a = kotlin.math.abs(v)
    if (a != 0.0 && (a < 0.001 || a >= 1e6)) return String.format(java.util.Locale.US, "%.${digits - 1}e", v)
    val bd = java.math.BigDecimal(v).round(java.math.MathContext(digits + 1)).stripTrailingZeros()
    val s = bd.toPlainString()
    return if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s
}

@Suppress("unused")
private fun roundLong(d: Double) = d.roundToLong()
