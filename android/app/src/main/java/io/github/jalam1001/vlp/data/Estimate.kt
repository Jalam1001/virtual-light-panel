package io.github.jalam1001.vlp.data

/**
 * v0.5.0: estimated (not calibrated) melanopic EDI, mirroring web/js/estimate.js.
 * The DER range of a display colour comes from the core (core/src/estimate.rs,
 * VlpCore.estDisplayDer); daylight uses the D65 reference (DER 1 by
 * definition). Melanopic EDI = DER × illuminance (CIE S 026). Nothing here is
 * saved as a measurement or used by the feasibility check.
 * EstimateTest checks this against tests/fixtures/estimate-expected.json.
 */
object Estimate {
    data class Source(val key: String, val name: String, val rgb: IntArray?)
    data class Level(val key: String, val name: String, val limit: Double, val dir: String)
    data class Range(val n: Double, val lo: Double, val hi: Double)
    data class Result(val der: Range?, val lux: Double?, val edi: Range?, val verdicts: List<String>)

    val SOURCES = listOf(
        Source("white", "White on a screen", intArrayOf(255, 255, 255)),
        Source("blue", "Blue on a screen", intArrayOf(0, 0, 255)),
        Source("cyan", "Cyan on a screen", intArrayOf(0, 255, 255)),
        Source("green", "Green on a screen", intArrayOf(0, 255, 0)),
        Source("amber", "Amber on a screen", intArrayOf(255, 110, 0)),
        Source("red", "Red on a screen", intArrayOf(255, 0, 0)),
        Source("custom", "Custom colour on a screen", null),
        Source("daylight", "Daylight (D65 reference)", null),
    )

    /** Brown et al. 2022 (PUB-BROWN2022; REC-MEL-DAYTIME, REC-MEL-EVENING, REC-MEL-SLEEP). */
    val LEVELS = listOf(
        Level("day", "Daytime: at least 250 lx", 250.0, "min"),
        Level("evening", "Evening, 3 h before bed: at most 10 lx", 10.0, "max"),
        Level("sleep", "Sleep: at most 1 lx", 1.0, "max"),
    )

    val VERDICT_TEXT = mapOf(
        "met" to "Meets it (estimate)", "not_met" to "Does not meet it (estimate)",
        "unclear" to "Cannot tell: the estimated range spans the limit", "unknown" to "Enter the illuminance first",
    )

    /** der: nominal, low, high. */
    fun estimate(der: DoubleArray, lux: Double?): Result {
        val d = if (der.size == 3 && der.all { it.isFinite() }) Range(der[0], der[1], der[2]) else null
        val okLux = lux != null && lux.isFinite() && lux >= 0.0
        val edi = if (d != null && okLux) Range(d.n * lux!!, d.lo * lux, d.hi * lux) else null
        val verdicts = LEVELS.map { l ->
            when {
                edi == null -> "unknown"
                l.dir == "min" -> if (edi.lo >= l.limit) "met" else if (edi.hi < l.limit) "not_met" else "unclear"
                else -> if (edi.hi <= l.limit) "met" else if (edi.lo > l.limit) "not_met" else "unclear"
            }
        }
        return Result(d, if (okLux) lux else null, edi, verdicts)
    }

    /** DER triple for a source; [derOf] calls the core (VlpCore.estDisplayDer). */
    fun sourceDer(key: String, rgb: IntArray?, derOf: (Double, Double, Double, Int) -> Double): DoubleArray {
        if (key == "daylight") return doubleArrayOf(1.0, 1.0, 1.0)
        val c = (rgb ?: intArrayOf(0, 0, 0)).map { it.coerceIn(0, 255) / 255.0 }
        return DoubleArray(3) { derOf(c[0], c[1], c[2], it) }
    }

    fun fmt(x: Double): String {
        if (!x.isFinite()) return "unavailable"
        if (x == 0.0) return "0"
        val p = (2 - kotlin.math.floor(kotlin.math.log10(kotlin.math.abs(x)))).toInt().coerceIn(0, 2)
        return String.format(java.util.Locale.ROOT, "%.${p}f", x)
    }
}
