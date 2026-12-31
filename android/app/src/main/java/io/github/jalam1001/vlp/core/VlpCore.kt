package io.github.jalam1001.vlp.core

/**
 * The shared Rust core (core/ in the repository), loaded as libvlp_core.so.
 * Every function maps one to one onto the C ABI the web app calls through
 * WebAssembly, so both apps compute the same colours, limits and timings.
 * Colours are packed 0xRRGGBB.
 */
object VlpCore {
    init {
        System.loadLibrary("vlp_core")
    }

    @JvmStatic external fun version(): Int
    @JvmStatic external fun cctToRgb(kelvin: Double, intensity: Double): Int
    @JvmStatic external fun rgb(r: Double, g: Double, b: Double, intensity: Double): Int
    @JvmStatic external fun modeColor(mode: Int, p0: Double, p1: Double, p2: Double, intensity: Double): Int
    @JvmStatic external fun modeDefault(mode: Int, idx: Int): Double
    @JvmStatic external fun modeMin(mode: Int, idx: Int): Double
    @JvmStatic external fun modeMax(mode: Int, idx: Int): Double
    @JvmStatic external fun modeClamp(mode: Int, idx: Int, v: Double): Double
    @JvmStatic external fun modeExperimental(mode: Int): Int
    @JvmStatic external fun defaultIntensity(): Double
    @JvmStatic external fun sunriseColor(progress: Double, startI: Double, endI: Double, endCct: Double, profile: Int): Int
    @JvmStatic external fun sunriseIntensity(progress: Double, startI: Double, endI: Double, profile: Int): Double
    @JvmStatic external fun sunriseCct(progress: Double, endCct: Double): Double
    @JvmStatic external fun mix(a: Int, b: Int, t: Double): Int
    @JvmStatic external fun scale(c: Int, k: Double): Int
    @JvmStatic external fun relativeLuminance(c: Int): Double
    @JvmStatic external fun energyDensity(irradianceMwCm2: Double, seconds: Double): Double
    @JvmStatic external fun sessionStart(durationMs: Double, now: Double): Double
    @JvmStatic external fun sessionPause(now: Double): Int
    @JvmStatic external fun sessionResume(now: Double): Int
    @JvmStatic external fun sessionStop(now: Double): Int
    @JvmStatic external fun sessionState(now: Double): Int
    @JvmStatic external fun sessionElapsed(now: Double): Double
    @JvmStatic external fun sessionRemaining(now: Double): Double
    @JvmStatic external fun sessionProgress(now: Double): Double
    @JvmStatic external fun sessionEnvelope(now: Double): Double
    @JvmStatic external fun durationMinMs(): Double
    @JvmStatic external fun durationMaxMs(): Double
    @JvmStatic external fun measureColor(target: Int, r: Double, g: Double, b: Double, intensity: Double): Int
    @JvmStatic external fun thermalAction(status: Int, headroom: Double): Int
    @JvmStatic external fun clampHwBrightness(v: Double): Double
    @JvmStatic external fun secondsForEnergyDensity(irradianceMwCm2: Double, jPerCm2: Double): Double

    // v0.3.0. Arrays are staged in numbered buffers, one value per call (see
    // core/src/ffi.rs): 0 SPD wavelengths, 1 SPD values, 2 readings or series
    // x, 3 series y.
    @JvmStatic external fun bufClear(id: Int): Int
    @JvmStatic external fun bufPush(id: Int, x: Double): Int
    @JvmStatic external fun bufLen(id: Int): Int
    @JvmStatic external fun spdValidate(): Int
    @JvmStatic external fun spdMaxStep(): Double
    @JvmStatic external fun spdCoversCie(): Int
    @JvmStatic external fun spdInterp(x: Double): Double
    @JvmStatic external fun spdBand(lo: Double, hi: Double): Double
    @JvmStatic external fun spdFraction(lo: Double, hi: Double, tlo: Double, thi: Double): Double
    @JvmStatic external fun spdBlue(): Double
    @JvmStatic external fun cieTables(): Int
    @JvmStatic external fun spdMelanopicIrradiance(): Double
    @JvmStatic external fun spdIlluminance(): Double
    @JvmStatic external fun spdMelDer(): Double
    @JvmStatic external fun spdMelEdi(): Double
    @JvmStatic external fun melEdiFromDer(der: Double, lux: Double): Double
    @JvmStatic external fun estDisplayDer(r: Double, g: Double, b: Double, which: Int): Double
    @JvmStatic external fun wM2ToMwCm2(x: Double): Double
    @JvmStatic external fun stats(which: Int): Double
    @JvmStatic external fun tQuantile(p: Double, nu: Double): Double
    @JvmStatic external fun logLogFit(which: Int): Double
    @JvmStatic external fun compare(which: Int, a: Double, ua: Double, b: Double, ub: Double): Double
    @JvmStatic external fun calcStatus(calc: Int, flags: Int): Int
    @JvmStatic external fun asGain(again: Int): Double
    @JvmStatic external fun asIntegrationMs(atime: Int, astep: Int): Double
    @JvmStatic external fun asFullScale(atime: Int, astep: Int): Double
    @JvmStatic external fun asSaturated(raw: Double, atime: Int, astep: Int): Int
    @JvmStatic external fun asDarkCorrected(raw: Double, dark: Double): Double
    @JvmStatic external fun asBasicCounts(corrected: Double, again: Int, atime: Int, astep: Int): Double

    // v0.4.0: protocol feasibility (core/src/feasibility.rs).
    @JvmStatic external fun feasWavelength(req: Int, lo: Double, hi: Double, dev: Int): Int
    @JvmStatic external fun feasParam(kind: Int, req: Int, lo: Double, hi: Double, dev: Int, dlo: Double, dhi: Double): Int
    @JvmStatic external fun feasEnergy(req: Int, irr: Int, dur: Int): Int
    @JvmStatic external fun feasOverall(): Int
    @JvmStatic external fun feasEmitted(lo: Double, hi: Double): Int
    @JvmStatic external fun feasRole(kind: Int): Int

    /** The core as the knowledge model's feasibility check uses it. */
    val feas = object : io.github.jalam1001.vlp.data.Kb.FeasCore {
        override fun fill(id: Int, values: List<Double>) = VlpCore.fill(id, values)
        override fun feasWavelength(req: Int, lo: Double, hi: Double, dev: Int) = VlpCore.feasWavelength(req, lo, hi, dev)
        override fun feasParam(kind: Int, req: Int, lo: Double, hi: Double, dev: Int, dlo: Double, dhi: Double) = VlpCore.feasParam(kind, req, lo, hi, dev, dlo, dhi)
        override fun feasEnergy(req: Int, irr: Int, dur: Int) = VlpCore.feasEnergy(req, irr, dur)
        override fun feasOverall() = VlpCore.feasOverall()
        override fun feasEmitted(lo: Double, hi: Double) = VlpCore.feasEmitted(lo, hi)
    }

    /** Replaces buffer [id] with [values]. The core is single-threaded per call; callers synchronise on [VlpCore]. */
    fun fill(id: Int, values: List<Double>) {
        bufClear(id)
        values.forEach { bufPush(id, it) }
    }

    val versionName: String
        get() {
            val v = version()
            return "${(v shr 16) and 255}.${(v shr 8) and 255}.${v and 255}"
        }

    const val STATE_IDLE = 0
    const val STATE_RUNNING = 1
    const val STATE_PAUSED = 2
    const val STATE_COMPLETED = 3
    const val STATE_STOPPED = 4

    const val THERMAL_CONTINUE = 0
    const val THERMAL_WARN = 1
    const val THERMAL_STOP = 2

    // v0.6.0: Lux Meter (core/src/lux.rs). One meter at a time; the state calls return 1.
    @JvmStatic external fun luxStart(): Int
    @JvmStatic external fun luxReading(t: Double, v: Double): Int
    @JvmStatic external fun luxStop(t: Double): Int
    @JvmStatic external fun luxReset(t: Double): Int
    @JvmStatic external fun luxClear(): Int
    /** which: 0 running, 1 has a value, 2 latest, 3 min, 4 max, 5 readings, 6 covered s, 7 average, 8 lux-hours. */
    @JvmStatic external fun luxGet(which: Int, t: Double): Double
    @JvmStatic external fun luxFactorValid(f: Double): Int
    @JvmStatic external fun luxApplyFactor(lux: Double, f: Double): Double
    @JvmStatic external fun luxIntervalMs(idx: Int): Double
    @JvmStatic external fun luxCamera(y: Double, exposureS: Double, iso: Double, c: Double): Double
    @JvmStatic external fun luxCameraDefault(): Double
    @JvmStatic external fun luxCalibrate(c: Double, estimate: Double, reference: Double): Double
}
