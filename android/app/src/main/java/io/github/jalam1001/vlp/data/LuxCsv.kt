package io.github.jalam1001.vlp.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * v0.6.0 Lux Meter CSV, in Pocket Lux Meter's format (org.pocketlab.record.CsvFormat)
 * with a last column naming the source, as the web app writes it. A dot is
 * the decimal separator and a comma the field separator whatever the phone's
 * language. Lines starting with '#' are metadata (pandas: comment='#').
 */
object LuxCsv {
    const val HEADER = "timestamp_local,unix_time_ms,elapsed_s,lux_raw,calibration_factor,lux_corrected,cumulative_lux_hours,readings_in_interval,source"

    /** File name like LuxMeter_20261230_144105.csv (local time). */
    fun fileName(unixMs: Long, tz: TimeZone = TimeZone.getDefault(), attempt: Int = 1): String {
        val f = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply { timeZone = tz }
        val base = "LuxMeter_" + f.format(Date(unixMs))
        return if (attempt <= 1) "$base.csv" else "${base}_$attempt.csv"
    }

    /** ISO 8601 local time with UTC offset and milliseconds. */
    fun isoLocal(unixMs: Long, tz: TimeZone = TimeZone.getDefault()): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).apply { timeZone = tz }.format(Date(unixMs))

    fun metadata(entries: List<Pair<String, String>>): String = entries.joinToString("") { (k, v) -> "# ${clean(k)}: ${clean(v)}\n" }

    fun comment(text: String): String = "# ${clean(text)}\n"

    fun row(unixMs: Long, elapsedS: Double, luxRaw: Double, factor: Double, cumulativeLuxHours: Double, readings: Long, source: String, tz: TimeZone = TimeZone.getDefault()): String =
        String.format(Locale.US, "%s,%d,%.3f,%s,%s,%s,%.6f,%d,%s\n", isoLocal(unixMs, tz), unixMs, elapsedS, number(luxRaw), number(factor), number(luxRaw * factor), cumulativeLuxHours, readings, source)

    /** Plain decimal with up to 4 decimals, no exponent, dot separator. */
    fun number(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return ""
        var s = String.format(Locale.US, "%.4f", v)
        if (s.indexOf('.') >= 0) s = s.trimEnd('0').trimEnd('.')
        if (s == "-0") s = "0"
        return s
    }

    private fun clean(s: String?): String = (s ?: "").replace('\n', ' ').replace('\r', ' ')
}
