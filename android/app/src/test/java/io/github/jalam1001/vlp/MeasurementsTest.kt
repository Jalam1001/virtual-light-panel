package io.github.jalam1001.vlp

import io.github.jalam1001.vlp.data.Calc
import io.github.jalam1001.vlp.data.Conditions
import io.github.jalam1001.vlp.data.DeviceProfile
import io.github.jalam1001.vlp.data.MeasureFiles
import io.github.jalam1001.vlp.data.MeasureModel
import io.github.jalam1001.vlp.data.Measurement
import io.github.jalam1001.vlp.data.Profiles
import io.github.jalam1001.vlp.data.RunPlan
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * The Kotlin measurement model with the real core (the host build of
 * libvlp_core, loaded through the same JNI entry points the APK uses) must
 * give exactly what the web app's model gives for the SYNTHETIC fixtures:
 * tests/fixtures/synthetic/expected.json, written by
 * scripts/fixture-expectations.mjs from web/js/model.js and the WASM core.
 */
class MeasurementsTest {
    private val dir = File(System.getProperty("vlp.fixtures") ?: "../../tests/fixtures/synthetic")
    private val fx = MeasureFiles.import(File(dir, "measurements.synthetic.json").readText(), "measurements.synthetic.json")
    private val expected = JSONObject(File(dir, "expected.json").readText())

    private fun near(want: Double?, got: Double?, what: String) {
        if (want == null) { assertNull(what, got); return }
        assertNotNull(what, got)
        assertTrue("$what: $got vs $want", abs(got!! - want) <= 1e-9 * max(1.0, abs(want)))
    }
    private fun JSONObject.d(k: String): Double? = if (isNull(k)) null else getDouble(k)

    @Test
    fun fixturesAreSyntheticOnAFictionalDevice() {
        assertEquals("measurements", fx.kind)
        assertEquals(18, fx.measurements.size)
        assertTrue(fx.problems.isEmpty())
        assertTrue(fx.measurements.all { it.synthetic && it.profileId == "synthetic-test-device" && it.readings.all { r -> r.dataLevel == "synthetic" } })
    }

    @Test
    fun flagsCalculationsAndStatisticsMatchTheWebModel() {
        val em = expected.getJSONObject("measurements")
        assertEquals(fx.measurements.size, em.length())
        for (m in fx.measurements) {
            val e = em.getJSONObject(m.id)
            assertEquals("${m.id} flags", e.getInt("flags"), Calc.flags(m))
            assertEquals("${m.id} conditions", e.getString("conditions"), Conditions.key(m))
            val calcs = Calc.calculations(m)
            val ec = e.getJSONArray("calculations")
            assertEquals(ec.length(), calcs.size)
            for (i in 0 until ec.length()) {
                val c = ec.getJSONObject(i)
                assertEquals("${m.id} calc", c.getInt("calc"), calcs[i].calc)
                assertEquals("${m.id} calc ${calcs[i].calc} status", c.getInt("status"), calcs[i].status)
                near(c.d("value"), calcs[i].value, "${m.id} calc ${calcs[i].calc} value")
            }
            val rep = Calc.repeatability(m)
            val er = e.getJSONArray("repeatability")
            assertEquals(er.length(), rep.size)
            for (i in 0 until er.length()) {
                val x = er.getJSONObject(i)
                assertEquals(x.getInt("status"), rep[i].status)
                assertEquals(x.getInt("n"), rep[i].stats.n)
                near(x.d("mean"), rep[i].stats.mean, "${m.id} mean")
                near(x.d("sd"), rep[i].stats.sd, "${m.id} sd")
                near(x.d("cv"), rep[i].stats.cv, "${m.id} cv")
                near(x.d("ci95"), rep[i].stats.ci95, "${m.id} ci95")
            }
            val ea = e.getJSONArray("as7341")
            val ch = Calc.as7341(m) ?: emptyList()
            assertEquals(ea.length(), ch.size)
            for (i in 0 until ea.length()) {
                val x = ea.getJSONObject(i)
                assertEquals(x.getString("channel"), ch[i].channel)
                near(x.d("raw_mean"), ch[i].rawMean, "raw")
                near(x.d("corrected"), ch[i].corrected, "corrected")
                near(x.d("basic"), ch[i].basic, "basic")
                assertEquals(x.getBoolean("saturated"), ch[i].saturated)
            }
        }
    }

    @Test
    fun referenceValuesWorkedOutByHand() {
        val byId = fx.measurements.associateBy { it.id }
        // 0.505 W/m² = 0.0505 mW/cm², × 600 s ÷ 1000 = 0.0303 J/cm².
        near(0.0303, Calc.calculations(byId["fx-radiometer"]!!).first { it.calc == 1 }.value, "energy density")
        // Flat 0.002 W m⁻² nm⁻¹: 440 to 495 nm = 0.011 mW/cm².
        near(0.011, Calc.calculations(byId["fx-absolute-spectrum"]!!).first { it.calc == 4 }.value, "blue")
        // v0.4.0, CIE S 026 tables on: mEDI = 0.002 × Σ s_mel / 1.3262e-3, summed from CIE's own file (380 to 780 nm, 1 nm).
        val root = dir.parentFile.parentFile.parentFile
        val sMel = File(root, "data/reference/cie/CIE_a-opic_action_spectra.csv").readLines().map { it.split(",") }.filter { it[0].trim().toDouble() in 380.0..780.0 }.sumOf { it[5].trim().toDouble() }
        val edi = Calc.calculations(byId["fx-absolute-spectrum"]!!).first { it.calc == 5 }
        assertEquals(0, edi.status)
        near(0.002 * sMel / 1.3262e-3, edi.value, "melanopic EDI")
        assertEquals(2, Calc.calculations(byId["fx-uncalibrated-irradiance"]!!).first { it.calc == 1 }.status)
        // RGB and lux alone never enable a spectral or irradiance result.
        assertTrue(Calc.calculations(byId["fx-white-5cm"]!!).none { it.status == 0 })
    }

    @Test
    fun profileStatusAndMissingMatch() {
        val p = fx.profiles[0]
        val s = Profiles.status(p.copy(calStatus = "validated"), fx.measurements)
        val es = expected.getJSONObject("profile_status")
        assertEquals("pending", s.status)
        assertEquals(es.getInt("genuine"), s.genuine)
        assertEquals(es.getInt("synthetic"), s.synthetic)
        val em = expected.getJSONArray("missing")
        assertEquals(List(em.length()) { em.getString(it) }, Profiles.missing(p, fx.measurements))
    }

    @Test
    fun seriesAndFitsMatch() {
        val ser = Calc.responseSeries(fx.measurements.filter { it.stimulus.hardwareBrightness == 1.0 }, "illuminance", "distance")
        val es = expected.getJSONArray("distance_series")
        assertEquals(es.length(), ser.size)
        for (i in 0 until es.length()) {
            val e = es.getJSONObject(i)
            assertEquals(e.getString("name"), ser[i].name)
            val pts = e.getJSONArray("points")
            assertEquals(pts.length(), ser[i].points.size)
            for (k in 0 until pts.length()) {
                val p = pts.getJSONArray(k)
                near(p.getDouble(0), ser[i].points[k].x, "x")
                near(p.getDouble(1), ser[i].points[k].y, "y")
                near(if (p.isNull(2)) null else p.getDouble(2), ser[i].points[k].err, "err")
            }
            val fit = Calc.distanceExponent(ser[i].points)
            if (e.isNull("fit")) assertNull(fit) else {
                near(e.getJSONObject("fit").getDouble("slope"), fit!!.slope, "slope")
                near(e.getJSONObject("fit").getDouble("r2"), fit.r2, "r2")
            }
        }
        val bri = Calc.responseSeries(fx.measurements, "illuminance", "brightness", fixedDistance = 20.0)
        val eb = expected.getJSONArray("brightness_series")
        assertEquals(eb.length(), bri.size)
        for (i in 0 until eb.length()) assertEquals(eb.getJSONObject(i).getJSONArray("points").length(), bri[i].points.size)
    }

    @Test
    fun csvAndJsonRoundTripAndMatchTheWebRowCount() {
        val csv = MeasureFiles.exportCsv(fx.measurements)
        assertEquals(expected.getInt("csv_rows"), csv.trim().split("\r\n").size - 1)
        val back = MeasureFiles.import(csv, "x.csv")
        val orig = fx.measurements.filter { it.readings.isNotEmpty() }
        assertEquals(orig.size, back.measurements.size)
        for (m in orig) {
            val b = back.measurements.first { it.id == m.id }
            assertEquals(m.readings.map { Triple(it.quantity, it.unit, it.values) }, b.readings.map { Triple(it.quantity, it.unit, it.values) })
            assertEquals(Conditions.key(m), Conditions.key(b))
            assertTrue(b.synthetic)
        }
        val json = MeasureFiles.exportJson(fx.measurements, fx.profiles, "0.3.0")
        val again = MeasureFiles.import(json, "x.json")
        assertEquals(fx.measurements.map { it.toJson().toString() }, again.measurements.map { it.toJson().toString() })
        assertEquals("\"'=SUM(A1)\"", MeasureFiles.field("=SUM(A1)"))
    }

    @Test
    fun webCsvImportsIntoAndroid() {
        // A CSV written by the web model (same columns) is read the same way.
        val header = MeasureFiles.CSV_COLUMNS.joinToString(",")
        val row = listOf("w1", "samsung-galaxy-tab-a9-plus", "false", "2026-12-23T00:00:00Z", "white", "255", "255", "255", "1", "0.5", "user-entered", "30", "20", "front", "0", "", "lux-meter", "X", "Y", "", "factory", "", "", "", "", "", "", "", "illuminance", "", "lx", "1", "301.5", "measured", "calibrated", "", "", "manual", "").joinToString(",")
        val r = MeasureFiles.import("$header\r\n$row\r\n", "w.csv")
        assertEquals(1, r.measurements.size)
        val m = r.measurements[0]
        assertEquals(0.5, m.stimulus.hardwareBrightness!!, 0.0)
        assertEquals(listOf(301.5), m.readings[0].values)
        assertEquals("factory", m.instrument.calibrationStatus)
    }

    @Test
    fun sensorPacketsAndSpectrumFiles() {
        val r = MeasureFiles.import(File(dir, "sensor-packets.synthetic.jsonl").readText(), "log.jsonl")
        assertEquals("sensor", r.kind)
        assertEquals(4, r.packets.size)
        assertEquals(1, r.rejected)
        val b = MeasureFiles.as7341FromPackets(r.packets)!!
        assertEquals(3, b.packets)
        assertEquals(listOf(1830.0, 1842.0, 1821.0), b.block.counts["F2"])
        assertEquals(13.0, b.block.dark!!["F2"]!!, 0.0)
        val s = MeasureFiles.import(File(dir, "spectrum.synthetic.csv").readText(), "s.csv")
        assertEquals("spectrum", s.kind)
        assertEquals(81, s.spectrum!!.wavelengthNm.size)
    }

    @Test
    fun importNeverInventsValues() {
        val (m, errors) = Measurement.normalize(JSONObject("""{"id":"x","profile_id":"p","stimulus":{"target":"nope"},"instrument":{"type":"android-light-sensor","calibration_status":"traceable"},"readings":[{"quantity":"illuminance","values":[12,"x"]}]}"""))
        assertTrue(errors.isNotEmpty())
        assertEquals("uncalibrated", m.instrument.calibrationStatus)
        assertEquals(listOf(12.0), m.readings[0].values)
        assertNull(m.geometry.distanceCm)
        assertNull(m.stimulus.hardwareBrightness)
    }

    @Test
    fun runPlanUsesTheDefaultDistances() {
        val inst = fx.measurements[0].instrument
        val p = RunPlan.create("d", listOf("white", "red"), listOf(0.5, 1.0), "hardware", MeasureModel.DEFAULT_DISTANCES + listOf(75.0, 7.5, -1.0), 3, 30, "illuminance", "lx", "front", inst, 1.0)
        assertEquals(listOf(5.0, 7.5, 10.0, 20.0, 30.0, 50.0, 75.0), p.distances)
        assertEquals(2 * 2 * 7, p.steps().size)
        val back = RunPlan.fromJson(p.toJson())!!
        assertEquals(p.steps(), back.steps())
    }

    @Test
    fun deviceFilesStayPendingWithNothingInvented() {
        val devs = File(dir, "../../../calibration/devices").listFiles { f -> f.name.endsWith(".json") }!!
        assertEquals(4, devs.size)
        for (f in devs) {
            val p = DeviceProfile.from(JSONObject(f.readText()), builtin = true)
            assertEquals("pending", p.calStatus)
            assertTrue((p.display.values + p.optical.values + p.brightnessControl).all { it.provenance == "unavailable" })
        }
    }
}
