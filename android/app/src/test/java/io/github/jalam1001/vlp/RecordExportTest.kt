package io.github.jalam1001.vlp

import io.github.jalam1001.vlp.data.LightRecord
import io.github.jalam1001.vlp.data.MeasureConfig
import io.github.jalam1001.vlp.data.PanelConfig
import io.github.jalam1001.vlp.data.Reading
import io.github.jalam1001.vlp.data.RecordExport
import io.github.jalam1001.vlp.data.SessionRequest
import io.github.jalam1001.vlp.data.SunriseConfig
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordExportTest {
    private fun rec(id: String = "a1", notes: String = "plain", readings: List<Reading> = emptyList(), hw: Double? = 0.4) = LightRecord(
        id = id, type = "measurement", appVersion = "0.2.0", coreVersion = "0.2.0",
        device = mapOf("manufacturer" to "samsung", "model" to "SM-X210", "android_release" to "16"),
        startedAt = "2026-12-22T18:00:00Z", endedAt = "2026-12-22T18:01:00Z", endReason = "completed",
        modeCode = "M", modeName = "Measurement: Red", rgb = listOf(255, 0, 0), displayedHex = "#FF0000",
        hardwareBrightness = hw, softwareIntensity = 1.0, plannedS = 60.0, exposureS = 60.0,
        ambientLux = null, ambientNote = "No ambient light sensor on this device.", batteryPercent = 80, charging = false,
        thermalStatus = "None", instrument = "Meter X", readings = readings, distanceCm = "30", notes = notes,
    )

    @Test fun jsonHasEveryRequiredField() {
        val j = JSONObject(RecordExport.json(listOf(rec(readings = listOf(Reading("Illuminance", "123.4", "lux")))), "2026-12-22T18:02:00Z", "0.2.0"))
        assertEquals("vlp-records/1", j.getString("schema"))
        val r = j.getJSONArray("records").getJSONObject(0)
        for (k in listOf("device", "started_at", "light_mode", "rgb", "hardware_brightness", "software_intensity", "exposure_duration_s",
            "ambient_light_lux", "instrument_readings", "distance_cm", "notes")) assertTrue(k, r.has(k))
        assertEquals("SM-X210", r.getJSONObject("device").getString("model"))
        assertEquals(255, r.getJSONObject("rgb").getInt("r"))
        assertTrue(r.getJSONObject("rgb").getString("note").contains("Not a measured wavelength"))
        assertTrue(r.isNull("ambient_light_lux"))
        assertEquals("123.4", r.getJSONArray("instrument_readings").getJSONObject(0).getString("value"))
        assertEquals(0.4, r.getDouble("hardware_brightness"), 0.0)
    }

    @Test fun jsonRoundTrip() {
        val a = rec(readings = listOf(Reading("Irradiance", "0.12", "mW/cm²")))
        val b = LightRecord.fromJson(a.toJson())
        assertEquals(a, b)
        val c = rec(hw = null)
        assertEquals(c, LightRecord.fromJson(c.toJson()))
    }

    @Test fun csvHeaderAndQuoting() {
        val csv = RecordExport.csv(listOf(rec(notes = "line one, with comma\nand \"quotes\""), rec(id = "b2", notes = "=SUM(A1)")))
        val lines = csv.split("\r\n")
        assertEquals(RecordExport.CSV_COLUMNS.joinToString(","), lines[0])
        assertTrue(csv.contains("\"line one, with comma\nand \"\"quotes\"\"\""))
        assertTrue(csv.contains("\"'=SUM(A1)\""))
        assertFalse(csv.contains(",=SUM"))
        assertTrue(lines[1].startsWith("a1,measurement,"))
    }

    @Test fun csvMarksUnavailableValues() {
        val csv = RecordExport.csv(listOf(rec(hw = null)))
        val row = csv.split("\r\n")[1].split(",")
        val cols = RecordExport.CSV_COLUMNS
        assertEquals("system", row[cols.indexOf("hardware_brightness")])
        assertEquals("unavailable", row[cols.indexOf("ambient_light_lux")])
    }

    @Test fun configsRoundTrip() {
        val p = PanelConfig(mode = 4, params = mapOf(4 to listOf(255.0, 100.0, 0.0)), intensity = 0.25, durationMin = 15,
            sunrise = SunriseConfig(30, 5, 0.0, 0.6, 4000.0, 2), setHwBrightness = true, hwBrightness = 0.35)
        assertEquals(p, PanelConfig.fromJson(p.toJson()))
        val m = MeasureConfig(target = 7, custom = listOf(10, 20, 30), setHwBrightness = false, hwBrightness = 0.2, intensity = 0.5, durationSec = 45)
        assertEquals(m, MeasureConfig.fromJson(m.toJson()))
        val s = SessionRequest(kind = SessionRequest.KIND_MEASUREMENT, target = 5, custom = listOf(1, 2, 3), hwBrightness = 0.7, durationMs = 10_000.0)
        assertEquals(s, SessionRequest.fromJson(s.toJson()))
    }
}
