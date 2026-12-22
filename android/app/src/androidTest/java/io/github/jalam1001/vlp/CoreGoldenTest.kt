package io.github.jalam1001.vlp

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jalam1001.vlp.core.VlpCore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.max

/**
 * The JNI build of the core must return the same values as the Rust core on
 * the build machine and the WebAssembly build in the web app
 * (tests/golden/core-golden.json, also checked by tests/wasm/golden.test.mjs).
 */
@RunWith(AndroidJUnit4::class)
class CoreGoldenTest {
    private fun call(f: String, a: List<Double>): Double {
        fun i(k: Int) = a[k].toInt()
        return when (f) {
            "modeColor" -> VlpCore.modeColor(i(0), a[1], a[2], a[3], a[4]).toDouble()
            "modeDefault" -> VlpCore.modeDefault(i(0), i(1))
            "modeMin" -> VlpCore.modeMin(i(0), i(1))
            "modeMax" -> VlpCore.modeMax(i(0), i(1))
            "modeClamp" -> VlpCore.modeClamp(i(0), i(1), a[2])
            "modeExperimental" -> VlpCore.modeExperimental(i(0)).toDouble()
            "cctToRgb" -> VlpCore.cctToRgb(a[0], a[1]).toDouble()
            "sunriseColor" -> VlpCore.sunriseColor(a[0], a[1], a[2], a[3], i(4)).toDouble()
            "sunriseIntensity" -> VlpCore.sunriseIntensity(a[0], a[1], a[2], i(3))
            "sunriseCct" -> VlpCore.sunriseCct(a[0], a[1])
            "measureColor" -> VlpCore.measureColor(i(0), a[1], a[2], a[3], a[4]).toDouble()
            "mix" -> VlpCore.mix(a[0].toLong().toInt(), a[1].toLong().toInt(), a[2]).toDouble()
            "scale" -> VlpCore.scale(a[0].toLong().toInt(), a[1]).toDouble()
            "relativeLuminance" -> VlpCore.relativeLuminance(a[0].toLong().toInt())
            "energyDensity" -> VlpCore.energyDensity(a[0], a[1])
            "thermalAction" -> VlpCore.thermalAction(i(0), a[1]).toDouble()
            "clampHwBrightness" -> VlpCore.clampHwBrightness(a[0])
            "defaultIntensity" -> VlpCore.defaultIntensity()
            "durationMinMs" -> VlpCore.durationMinMs()
            "durationMaxMs" -> VlpCore.durationMaxMs()
            "version" -> VlpCore.version().toDouble()
            else -> throw IllegalArgumentException(f)
        }
    }

    @Test
    fun jniMatchesGoldenValues() {
        val ctx = InstrumentationRegistry.getInstrumentation().context
        val g = JSONObject(ctx.assets.open("core-golden.json").bufferedReader().readText())
        val cases = g.getJSONArray("cases")
        assertTrue(cases.length() > 200)
        var checked = 0
        for (n in 0 until cases.length()) {
            val c = cases.getJSONObject(n)
            val f = c.getString("f")
            val aj = c.getJSONArray("a")
            val a = List(aj.length()) { aj.getDouble(it) }
            val want = c.getDouble("r")
            val got = call(f, a)
            if (f in setOf("modeColor", "cctToRgb", "sunriseColor", "measureColor", "mix", "scale", "version")) {
                assertEquals("$f$a", want.toLong(), got.toLong())
            } else {
                assertTrue("$f$a = $got, want $want", abs(got - want) <= 1e-12 * max(1.0, abs(want)))
            }
            checked++
        }
        assertEquals(cases.length(), checked)
        assertEquals("0.2.0", VlpCore.versionName)
        assertEquals(BuildConfig.VERSION_NAME.removeSuffix("-debug"), VlpCore.versionName)
    }
}
