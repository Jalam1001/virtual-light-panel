package io.github.jalam1001.vlp.data

import org.json.JSONArray
import org.json.JSONObject

/** Sunrise (L.03) settings, the same fields and limits as the web app. */
data class SunriseConfig(
    val riseMin: Int = 20,
    val holdMin: Int = 0,
    val startI: Double = 0.0,
    val endI: Double = 0.5,
    val endCct: Double = 5000.0,
    val profile: Int = 1,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("riseMin", riseMin).put("holdMin", holdMin).put("startI", startI)
        .put("endI", endI).put("endCct", endCct).put("profile", profile)

    fun sanitized(limit: Double, clampCct: (Double) -> Double) = copy(
        riseMin = riseMin.coerceIn(1, 180),
        holdMin = holdMin.coerceIn(0, 120),
        startI = startI.finiteOr(0.0).coerceIn(0.0, limit),
        endI = endI.finiteOr(0.5).coerceIn(0.0, limit),
        endCct = clampCct(endCct.finiteOr(5000.0)),
        profile = if (profile in 0..2) profile else 1,
    )

    companion object {
        fun fromJson(o: JSONObject?): SunriseConfig {
            if (o == null) return SunriseConfig()
            return SunriseConfig(
                o.optInt("riseMin", 20), o.optInt("holdMin", 0), o.optDouble("startI", 0.0),
                o.optDouble("endI", 0.5), o.optDouble("endCct", 5000.0), o.optInt("profile", 1),
            )
        }
    }
}

/** What the Light Panel is set to. Hardware brightness is a separate control. */
data class PanelConfig(
    val mode: Int = 1,
    val params: Map<Int, List<Double>> = emptyMap(),
    val intensity: Double = 0.3,
    val durationMin: Int = 10,
    val sunrise: SunriseConfig = SunriseConfig(),
    val setHwBrightness: Boolean = false,
    val hwBrightness: Double = 0.5,
) {
    fun toJson(): JSONObject {
        val p = JSONObject()
        params.forEach { (k, v) -> p.put(k.toString(), JSONArray(v)) }
        return JSONObject().put("mode", mode).put("params", p).put("intensity", intensity)
            .put("durationMin", durationMin).put("sunrise", sunrise.toJson())
            .put("setHwBrightness", setHwBrightness).put("hwBrightness", hwBrightness)
    }

    companion object {
        fun fromJson(o: JSONObject?): PanelConfig {
            if (o == null) return PanelConfig()
            val params = mutableMapOf<Int, List<Double>>()
            o.optJSONObject("params")?.let { p ->
                p.keys().forEach { k ->
                    val a = p.optJSONArray(k) ?: return@forEach
                    k.toIntOrNull()?.let { id -> params[id] = List(3) { i -> a.optDouble(i, 0.0) } }
                }
            }
            return PanelConfig(
                o.optInt("mode", 1), params, o.optDouble("intensity", 0.3), o.optInt("durationMin", 10),
                SunriseConfig.fromJson(o.optJSONObject("sunrise")),
                o.optBoolean("setHwBrightness", false), o.optDouble("hwBrightness", 0.5),
            )
        }
    }
}

/** Measurement mode settings (Calibration section). */
data class MeasureConfig(
    val target: Int = 4,
    val custom: List<Int> = listOf(255, 255, 255),
    val setHwBrightness: Boolean = true,
    val hwBrightness: Double = 0.5,
    val intensity: Double = 1.0,
    val durationSec: Int = 60,
) {
    fun toJson(): JSONObject = JSONObject().put("target", target).put("custom", JSONArray(custom))
        .put("setHwBrightness", setHwBrightness).put("hwBrightness", hwBrightness)
        .put("intensity", intensity).put("durationSec", durationSec)

    companion object {
        fun fromJson(o: JSONObject?): MeasureConfig {
            if (o == null) return MeasureConfig()
            val c = o.optJSONArray("custom")
            return MeasureConfig(
                o.optInt("target", 4),
                if (c != null) List(3) { c.optInt(it, 255).coerceIn(0, 255) } else listOf(255, 255, 255),
                o.optBoolean("setHwBrightness", true), o.optDouble("hwBrightness", 0.5),
                o.optDouble("intensity", 1.0), o.optInt("durationSec", 60),
            )
        }
    }
}

data class AppSettings(
    val intensityLimit: Double = 0.7,
    val keepAwake: Boolean = true,
) {
    val limit: Double get() = intensityLimit.finiteOr(0.7).coerceIn(0.1, 1.0)
    fun toJson(): JSONObject = JSONObject().put("intensityLimit", intensityLimit).put("keepAwake", keepAwake)

    companion object {
        fun fromJson(o: JSONObject?): AppSettings =
            if (o == null) AppSettings() else AppSettings(o.optDouble("intensityLimit", 0.7), o.optBoolean("keepAwake", true))
    }
}

data class Preset(val name: String, val config: PanelConfig) {
    fun toJson(): JSONObject = JSONObject().put("name", name).put("config", config.toJson())
    companion object {
        fun fromJson(o: JSONObject): Preset = Preset(o.optString("name"), PanelConfig.fromJson(o.optJSONObject("config")))
    }
}

/** Everything a light session needs, handed to the session screen. */
data class SessionRequest(
    val kind: String, // "session" or "measurement"
    val mode: Int = 1,
    val params: List<Double> = listOf(0.0, 0.0, 0.0),
    val intensity: Double = 0.3,
    val durationMs: Double = 600_000.0,
    val sunrise: SunriseConfig = SunriseConfig(),
    val target: Int = 4,
    val custom: List<Int> = listOf(255, 255, 255),
    val hwBrightness: Double = -1.0,
    val keepAwake: Boolean = true,
    val intensityLimit: Double = 0.7,
) {
    val isMeasurement: Boolean get() = kind == KIND_MEASUREMENT

    fun toJson(): String = JSONObject().put("kind", kind).put("mode", mode).put("params", JSONArray(params))
        .put("intensity", intensity).put("durationMs", durationMs).put("sunrise", sunrise.toJson())
        .put("target", target).put("custom", JSONArray(custom)).put("hwBrightness", hwBrightness)
        .put("keepAwake", keepAwake).put("intensityLimit", intensityLimit).toString()

    companion object {
        const val KIND_SESSION = "session"
        const val KIND_MEASUREMENT = "measurement"

        fun fromJson(s: String): SessionRequest {
            val o = JSONObject(s)
            val p = o.optJSONArray("params")
            val c = o.optJSONArray("custom")
            return SessionRequest(
                o.optString("kind", KIND_SESSION), o.optInt("mode", 1),
                if (p != null) List(3) { p.optDouble(it, 0.0) } else listOf(0.0, 0.0, 0.0),
                o.optDouble("intensity", 0.3), o.optDouble("durationMs", 600_000.0),
                SunriseConfig.fromJson(o.optJSONObject("sunrise")), o.optInt("target", 4),
                if (c != null) List(3) { c.optInt(it, 255) } else listOf(255, 255, 255),
                o.optDouble("hwBrightness", -1.0), o.optBoolean("keepAwake", true), o.optDouble("intensityLimit", 0.7),
            )
        }
    }
}

fun Double.finiteOr(d: Double): Double = if (isFinite()) this else d
