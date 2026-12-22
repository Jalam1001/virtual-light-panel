package io.github.jalam1001.vlp.data

import org.json.JSONArray
import org.json.JSONObject

/** One external instrument reading the user typed in. */
data class Reading(val quantity: String, val value: String, val unit: String) {
    fun toJson(): JSONObject = JSONObject().put("quantity", quantity).put("value", value).put("unit", unit)
    val isEmpty: Boolean get() = quantity.isBlank() && value.isBlank() && unit.isBlank()
    companion object {
        fun fromJson(o: JSONObject) = Reading(o.optString("quantity"), o.optString("value"), o.optString("unit"))
    }
}

/**
 * A session or measurement record (PRD v0.2.0 section 6). Everything here is
 * a setting or a reading from the device's own sensors, never a derived
 * optical quantity: RGB values are requested pixel values, not wavelengths,
 * and hardware brightness is the window brightness setting, not irradiance.
 */
data class LightRecord(
    val id: String,
    val type: String, // "session" or "measurement"
    val appVersion: String,
    val coreVersion: String,
    val device: Map<String, String>,
    val startedAt: String,
    val endedAt: String,
    val endReason: String,
    val modeCode: String,
    val modeName: String,
    val rgb: List<Int>,
    val displayedHex: String,
    val hardwareBrightness: Double?, // 0..1 window setting, null = system brightness left alone
    val softwareIntensity: Double,
    val plannedS: Double,
    val exposureS: Double,
    val ambientLux: Double?,
    val ambientNote: String,
    val batteryPercent: Int?,
    val charging: Boolean?,
    val thermalStatus: String,
    val instrument: String = "",
    val readings: List<Reading> = emptyList(),
    val distanceCm: String = "",
    val notes: String = "",
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id).put("type", type).put("app_version", appVersion).put("core_version", coreVersion)
        o.put("device", JSONObject(device as Map<*, *>))
        o.put("started_at", startedAt).put("ended_at", endedAt).put("end_reason", endReason)
        o.put("light_mode", JSONObject().put("code", modeCode).put("name", modeName))
        o.put("rgb", JSONObject().put("r", rgb[0]).put("g", rgb[1]).put("b", rgb[2])
            .put("note", "Requested 8-bit pixel values at full software intensity. Not a measured wavelength or spectrum."))
        o.put("displayed_color", displayedHex)
        o.put("hardware_brightness", if (hardwareBrightness == null) JSONObject.NULL else hardwareBrightness)
        o.put("hardware_brightness_note", if (hardwareBrightness == null) "System brightness left unchanged." else "Android window brightness setting 0 to 1. Not a measured luminance or irradiance.")
        o.put("software_intensity", softwareIntensity)
        o.put("planned_duration_s", planned(plannedS)).put("exposure_duration_s", planned(exposureS))
        o.put("ambient_light_lux", if (ambientLux == null) JSONObject.NULL else ambientLux).put("ambient_light_note", ambientNote)
        o.put("battery_percent", batteryPercent ?: JSONObject.NULL).put("charging", charging ?: JSONObject.NULL)
        o.put("thermal_status", thermalStatus)
        o.put("instrument", instrument)
        o.put("instrument_readings", JSONArray(readings.filterNot { it.isEmpty }.map { it.toJson() }))
        o.put("distance_cm", distanceCm).put("notes", notes)
        return o
    }

    companion object {
        private fun planned(v: Double) = Math.round(v * 10.0) / 10.0

        fun fromJson(o: JSONObject): LightRecord {
            val dev = mutableMapOf<String, String>()
            o.optJSONObject("device")?.let { d -> d.keys().forEach { dev[it] = d.optString(it) } }
            val rgb = o.optJSONObject("rgb")
            val lm = o.optJSONObject("light_mode")
            val rd = o.optJSONArray("instrument_readings")
            return LightRecord(
                id = o.optString("id"), type = o.optString("type", "session"),
                appVersion = o.optString("app_version"), coreVersion = o.optString("core_version"),
                device = dev, startedAt = o.optString("started_at"), endedAt = o.optString("ended_at"),
                endReason = o.optString("end_reason"), modeCode = lm?.optString("code") ?: "",
                modeName = lm?.optString("name") ?: "",
                rgb = listOf(rgb?.optInt("r") ?: 0, rgb?.optInt("g") ?: 0, rgb?.optInt("b") ?: 0),
                displayedHex = o.optString("displayed_color"),
                hardwareBrightness = if (o.isNull("hardware_brightness")) null else o.optDouble("hardware_brightness"),
                softwareIntensity = o.optDouble("software_intensity", 0.0),
                plannedS = o.optDouble("planned_duration_s", 0.0), exposureS = o.optDouble("exposure_duration_s", 0.0),
                ambientLux = if (o.isNull("ambient_light_lux")) null else o.optDouble("ambient_light_lux"),
                ambientNote = o.optString("ambient_light_note"),
                batteryPercent = if (o.isNull("battery_percent")) null else o.optInt("battery_percent"),
                charging = if (o.isNull("charging")) null else o.optBoolean("charging"),
                thermalStatus = o.optString("thermal_status"), instrument = o.optString("instrument"),
                readings = if (rd != null) List(rd.length()) { Reading.fromJson(rd.getJSONObject(it)) } else emptyList(),
                distanceCm = o.optString("distance_cm"), notes = o.optString("notes"),
            )
        }
    }
}

/** JSON and CSV export, kept free of Android classes so it is unit-tested on the JVM. */
object RecordExport {
    const val SCHEMA = "vlp-records/1"

    fun json(records: List<LightRecord>, exportedAt: String, appVersion: String): String =
        JSONObject()
            .put("schema", SCHEMA)
            .put("exported_at", exportedAt)
            .put("app_version", appVersion)
            .put("disclaimer", "Settings and device sensor readings only. RGB values are not wavelengths; brightness settings are not irradiance; no optical calibration has been applied.")
            .put("records", JSONArray(records.map { it.toJson() }))
            .toString(2)

    val CSV_COLUMNS = listOf(
        "id", "type", "started_at", "ended_at", "end_reason", "device_manufacturer", "device_model",
        "android_release", "light_mode_code", "light_mode_name", "rgb_r", "rgb_g", "rgb_b", "displayed_color",
        "hardware_brightness", "software_intensity", "planned_duration_s", "exposure_duration_s",
        "ambient_light_lux", "battery_percent", "charging", "thermal_status", "instrument",
        "instrument_readings", "distance_cm", "notes", "app_version", "core_version",
    )

    fun csv(records: List<LightRecord>): String {
        val sb = StringBuilder()
        sb.append(CSV_COLUMNS.joinToString(",")).append("\r\n")
        for (r in records) {
            val readings = r.readings.filterNot { it.isEmpty }.joinToString("; ") {
                listOf(it.quantity, it.value, it.unit).filter { s -> s.isNotBlank() }.joinToString(" ")
            }
            val row = listOf(
                r.id, r.type, r.startedAt, r.endedAt, r.endReason, r.device["manufacturer"] ?: "",
                r.device["model"] ?: "", r.device["android_release"] ?: "", r.modeCode, r.modeName,
                r.rgb[0].toString(), r.rgb[1].toString(), r.rgb[2].toString(), r.displayedHex,
                r.hardwareBrightness?.toString() ?: "system", r.softwareIntensity.toString(),
                r.plannedS.toString(), r.exposureS.toString(), r.ambientLux?.toString() ?: "unavailable",
                r.batteryPercent?.toString() ?: "", r.charging?.toString() ?: "", r.thermalStatus,
                r.instrument, readings, r.distanceCm, r.notes, r.appVersion, r.coreVersion,
            )
            sb.append(row.joinToString(",") { field(it) }).append("\r\n")
        }
        return sb.toString()
    }

    /** RFC 4180 quoting; a leading = + or @ is prefixed so spreadsheets do not run it as a formula. */
    fun field(s: String): String {
        val safe = if (s.isNotEmpty() && s[0] in "=+@" ) "'$s" else s
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' } || safe != s) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
