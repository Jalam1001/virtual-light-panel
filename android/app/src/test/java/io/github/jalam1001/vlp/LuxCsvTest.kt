package io.github.jalam1001.vlp

import io.github.jalam1001.vlp.data.LuxCsv
import io.github.jalam1001.vlp.ui.LuxSamples
import io.github.jalam1001.vlp.ui.LuxState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** v0.6.0 Lux Meter: CSV in Pocket Lux Meter's format (plus a source column), graph history and number formats. */
class LuxCsvTest {
    private val ny = TimeZone.getTimeZone("America/New_York")

    @Test fun headerMatchesTheWebApp() {
        assertEquals("timestamp_local,unix_time_ms,elapsed_s,lux_raw,calibration_factor,lux_corrected,cumulative_lux_hours,readings_in_interval,source", LuxCsv.HEADER)
    }

    @Test fun rowAndNames() {
        val t = 1798661465123L // 2026-12-30T15:11:05.123-05:00
        assertEquals("2026-12-30T15:11:05.123-05:00", LuxCsv.isoLocal(t, ny))
        assertEquals("LuxMeter_20261230_151105.csv", LuxCsv.fileName(t, ny))
        assertEquals("LuxMeter_20261230_151105_2.csv", LuxCsv.fileName(t, ny, 2))
        assertEquals("2026-12-30T15:11:05.123-05:00,1798661465123,12.346,120.5,2,241,0.066944,3,light_sensor\n",
            LuxCsv.row(t, 12.3456, 120.5, 2.0, 0.0669444, 3, "light_sensor", ny))
    }

    @Test fun numbersHaveNoExponentAndADot() {
        assertEquals("0", LuxCsv.number(-0.00001))
        assertEquals("1234567.25", LuxCsv.number(1234567.25))
        assertEquals("0.0001", LuxCsv.number(0.0001))
        assertEquals("", LuxCsv.number(Double.NaN))
        assertEquals("# a: b c\n", LuxCsv.metadata(listOf("a" to "b\nc")))
    }

    @Test fun graphHistoryKeepsFixedMemory() {
        val g = LuxSamples(8)
        for (i in 0 until 100) g.add(i.toDouble(), i.toFloat())
        assertTrue(g.size <= 8)
        assertEquals(0.0, g.time(0), 0.0)
        g.clear(); g.add(0.0, 1f); g.markBreak(); g.add(1.0, 2f)
        assertTrue(g.breakBefore(1))
    }

    @Test fun shownFormats() {
        assertEquals("–", LuxState.fmtLux(Double.NaN))
        assertEquals("5.25", LuxState.fmtLux(5.25))
        assertEquals("341.0", LuxState.fmtLux(341.0))
        assertEquals("2040", LuxState.fmtLux(2040.4))
        assertEquals("4 min 12 s", LuxState.longTime(252.0))
        assertEquals("1 h 2 min", LuxState.longTime(3720.0))
        assertEquals("0.25 s", LuxState.fmtInterval(250))
        assertEquals("2", LuxState.fmtFactor(2.0))
    }
}
