package io.github.jalam1001.vlp

import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.data.Estimate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * v0.5.0: the estimate without an instrument gives exactly what the web app
 * gives (tests/fixtures/estimate-expected.json, written by
 * scripts/estimate-expectations.mjs), using the real core for the DER range.
 */
class EstimateTest {
    private val fx = JSONObject(File(File(System.getProperty("vlp.fixtures") ?: "../../tests/fixtures/synthetic").parentFile, "estimate-expected.json").readText())

    private fun near(what: String, want: Double, got: Double) =
        assertTrue("$what: $got vs $want", abs(got - want) <= 1e-12 * max(1.0, abs(want)))

    @Test
    fun matchesTheWebApp() {
        val cases = fx.getJSONArray("cases")
        var n = 0
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val src = c.getString("source")
            val rgb = if (c.isNull("rgb")) null else c.getJSONArray("rgb").let { a -> IntArray(3) { a.getInt(it) } }
            val der = Estimate.sourceDer(if (src == "black") "custom" else src, rgb) { r, g, b, w -> VlpCore.estDisplayDer(r, g, b, w) }
            val wantDer = c.getJSONArray("der")
            for (k in 0..2) if (wantDer.isNull(k)) assertTrue(der[k].isNaN()) else near("$src der $k", wantDer.getDouble(k), der[k])
            val lux = if (c.isNull("lux")) null else c.getDouble("lux")
            val r = Estimate.estimate(der, lux)
            val want = c.getJSONObject("result")
            if (want.isNull("edi")) assertNull("$src $lux", r.edi) else {
                val e = want.getJSONObject("edi")
                near("$src $lux edi n", e.getDouble("n"), r.edi!!.n)
                near("$src $lux edi lo", e.getDouble("lo"), r.edi.lo)
                near("$src $lux edi hi", e.getDouble("hi"), r.edi.hi)
            }
            val lv = want.getJSONArray("levels")
            assertEquals("$src $lux", (0 until lv.length()).map { lv.getJSONObject(it).getString("verdict") }, r.verdicts)
            n++
        }
        assertEquals(cases.length(), n)
        val levels = fx.getJSONArray("levels")
        assertEquals(levels.length(), Estimate.LEVELS.size)
        Estimate.LEVELS.forEachIndexed { i, l ->
            val w = levels.getJSONObject(i)
            assertEquals(w.getString("key"), l.key); assertEquals(w.getString("name"), l.name); assertEquals(w.getString("dir"), l.dir)
            near(l.key, w.getDouble("limit"), l.limit)
        }
        assertEquals(listOf("white", "blue", "cyan", "green", "amber", "red", "custom", "daylight"), Estimate.SOURCES.map { it.key })
    }
}
