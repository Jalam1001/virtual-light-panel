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
            "secondsForEnergyDensity" -> VlpCore.secondsForEnergyDensity(a[0], a[1])
            "tQuantile" -> VlpCore.tQuantile(a[0], a[1])
            "compare" -> VlpCore.compare(i(0), a[1], a[2], a[3], a[4])
            "calcStatus" -> VlpCore.calcStatus(i(0), i(1)).toDouble()
            "asGain" -> VlpCore.asGain(i(0))
            "asIntegrationMs" -> VlpCore.asIntegrationMs(i(0), i(1))
            "asFullScale" -> VlpCore.asFullScale(i(0), i(1))
            "asSaturated" -> VlpCore.asSaturated(a[0], i(1), i(2)).toDouble()
            "asDarkCorrected" -> VlpCore.asDarkCorrected(a[0], a[1])
            "asBasicCounts" -> VlpCore.asBasicCounts(a[0], i(1), i(2), i(3))
            "melEdiFromDer" -> VlpCore.melEdiFromDer(a[0], a[1])
            "estDisplayDer" -> VlpCore.estDisplayDer(a[0], a[1], a[2], i(3))
            "wM2ToMwCm2" -> VlpCore.wM2ToMwCm2(a[0])
            "cieTables" -> VlpCore.cieTables().toDouble()
            "spdValidate" -> VlpCore.spdValidate().toDouble()
            "spdMaxStep" -> VlpCore.spdMaxStep()
            "spdCoversCie" -> VlpCore.spdCoversCie().toDouble()
            "spdBand" -> VlpCore.spdBand(a[0], a[1])
            "spdFraction" -> VlpCore.spdFraction(a[0], a[1], a[2], a[3])
            "spdBlue" -> VlpCore.spdBlue()
            "spdInterp" -> VlpCore.spdInterp(a[0])
            "spdMelanopicIrradiance" -> VlpCore.spdMelanopicIrradiance()
            "spdIlluminance" -> VlpCore.spdIlluminance()
            "spdMelDer" -> VlpCore.spdMelDer()
            "spdMelEdi" -> VlpCore.spdMelEdi()
            "stats" -> VlpCore.stats(i(0))
            "logLogFit" -> VlpCore.logLogFit(i(0))
            "feasWavelength" -> VlpCore.feasWavelength(i(0), a[1], a[2], i(3)).toDouble()
            "feasParam" -> VlpCore.feasParam(i(0), i(1), a[2], a[3], i(4), a[5], a[6]).toDouble()
            "feasEnergy" -> VlpCore.feasEnergy(i(0), i(1), i(2)).toDouble()
            "feasOverall" -> VlpCore.feasOverall().toDouble()
            "feasEmitted" -> VlpCore.feasEmitted(a[0], a[1]).toDouble()
            "feasRole" -> VlpCore.feasRole(i(0)).toDouble()
            // v0.6.0 Lux Meter.
            "luxStart" -> VlpCore.luxStart().toDouble()
            "luxReading" -> VlpCore.luxReading(a[0], a[1]).toDouble()
            "luxStop" -> VlpCore.luxStop(a[0]).toDouble()
            "luxReset" -> VlpCore.luxReset(a[0]).toDouble()
            "luxClear" -> VlpCore.luxClear().toDouble()
            "luxGet" -> VlpCore.luxGet(i(0), a[1])
            "luxFactorValid" -> VlpCore.luxFactorValid(a[0]).toDouble()
            "luxApplyFactor" -> VlpCore.luxApplyFactor(a[0], a[1])
            "luxIntervalMs" -> VlpCore.luxIntervalMs(i(0))
            "luxCamera" -> VlpCore.luxCamera(a[0], a[1], a[2], a[3])
            "luxCameraDefault" -> VlpCore.luxCameraDefault()
            "luxCalibrate" -> VlpCore.luxCalibrate(a[0], a[1], a[2])
            else -> throw IllegalArgumentException(f)
        }
    }

    @Test
    fun jniMatchesGoldenValues() {
        val ctx = InstrumentationRegistry.getInstrumentation().context
        val g = JSONObject(ctx.assets.open("core-golden.json").bufferedReader().readText())
        val cases = g.getJSONArray("cases")
        assertTrue(cases.length() > 400)
        var checked = 0
        for (n in 0 until cases.length()) {
            val c = cases.getJSONObject(n)
            val f = c.getString("f")
            val aj = c.getJSONArray("a")
            val a = List(aj.length()) { aj.getDouble(it) }
            val got = call(f, a)
            if (c.isNull("r")) { assertTrue("$f$a = $got, want NaN", got.isNaN()); checked++; continue }
            val want = c.getDouble("r")
            if (f in setOf("modeColor", "cctToRgb", "sunriseColor", "measureColor", "mix", "scale", "version")) {
                assertEquals("$f$a", want.toLong(), got.toLong())
            } else {
                assertTrue("$f$a = $got, want $want", abs(got - want) <= 1e-12 * max(1.0, abs(want)))
            }
            checked++
        }
        assertEquals(cases.length(), checked)
        assertEquals("0.6.0", VlpCore.versionName)
        assertEquals(BuildConfig.VERSION_NAME.removeSuffix("-debug"), VlpCore.versionName)
    }

    @Test
    fun jniMatchesGoldenSequences() {
        val ctx = InstrumentationRegistry.getInstrumentation().context
        val g = JSONObject(ctx.assets.open("core-golden.json").bufferedReader().readText())
        val seqs = g.getJSONArray("sequences")
        assertTrue(seqs.length() >= 8)
        var calls = 0
        synchronized(VlpCore) {
            for (n in 0 until seqs.length()) {
                val s = seqs.getJSONObject(n)
                for (id in 0 until 4) VlpCore.bufClear(id)
                val bufs = s.getJSONObject("bufs")
                bufs.keys().forEach { k ->
                    val arr = bufs.getJSONArray(k)
                    for (j in 0 until arr.length()) assertTrue(VlpCore.bufPush(k.toInt(), arr.getDouble(j)) > 0)
                }
                val cs = s.getJSONArray("calls")
                for (j in 0 until cs.length()) {
                    val c = cs.getJSONObject(j)
                    val aj = c.getJSONArray("a")
                    val a = List(aj.length()) { aj.getDouble(it) }
                    val got = call(c.getString("f"), a)
                    val name = s.getString("name") + ": " + c.getString("f") + a
                    if (c.isNull("r")) assertTrue("$name = $got, want NaN", got.isNaN())
                    else {
                        val want = c.getDouble("r")
                        assertTrue("$name = $got, want $want", abs(got - want) <= 1e-12 * max(1.0, abs(want)))
                    }
                    calls++
                }
            }
        }
        assertTrue(calls > 50)
    }
}
