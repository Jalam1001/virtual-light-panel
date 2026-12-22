package io.github.jalam1001.vlp.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jalam1001.vlp.core.Modes
import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.data.AppSettings
import io.github.jalam1001.vlp.data.MeasureConfig
import io.github.jalam1001.vlp.data.PanelConfig
import io.github.jalam1001.vlp.data.Preset
import io.github.jalam1001.vlp.data.SessionRequest
import io.github.jalam1001.vlp.data.Store
import io.github.jalam1001.vlp.data.finiteOr

/** UI state for the main screen, persisted to [Store] on every change. */
class MainState(private val store: Store) {
    var settings by mutableStateOf(store.settings())
        private set
    var panel by mutableStateOf(PanelConfig())
        private set
    var measure by mutableStateOf(store.measure())
        private set
    var presets by mutableStateOf(store.presets())
        private set
    var records by mutableStateOf(store.records())
        private set

    init {
        panel = sanitize(store.panel() ?: PanelConfig(intensity = VlpCore.defaultIntensity()))
        measure = sanitizeMeasure(measure)
    }

    val limit: Double get() = settings.limit

    fun params(mode: Int = panel.mode): List<Double> {
        val p = panel.params[mode] ?: List(3) { VlpCore.modeDefault(mode, it) }
        return List(3) { VlpCore.modeClamp(mode, it, p.getOrElse(it) { 0.0 }) }
    }

    fun sanitize(c: PanelConfig): PanelConfig {
        val lim = settings.limit
        val mode = if (Modes.ALL.any { it.id == c.mode }) c.mode else 1
        val params = Modes.ALL.associate { m ->
            val p = c.params[m.id] ?: List(3) { VlpCore.modeDefault(m.id, it) }
            m.id to List(3) { VlpCore.modeClamp(m.id, it, p.getOrElse(it) { 0.0 }) }
        }
        return c.copy(
            mode = mode,
            params = params,
            intensity = c.intensity.finiteOr(0.3).coerceIn(0.0, lim),
            durationMin = c.durationMin.coerceIn(1, 180),
            sunrise = c.sunrise.sanitized(lim) { VlpCore.modeClamp(3, 0, it) },
            hwBrightness = c.hwBrightness.finiteOr(0.5).coerceIn(0.01, 1.0),
        )
    }

    fun sanitizeMeasure(c: MeasureConfig): MeasureConfig = c.copy(
        target = c.target.coerceIn(1, 7),
        custom = c.custom.map { it.coerceIn(0, 255) },
        hwBrightness = c.hwBrightness.finiteOr(0.5).coerceIn(0.0, 1.0),
        intensity = c.intensity.finiteOr(1.0).coerceIn(0.0, settings.limit),
        durationSec = c.durationSec.coerceIn(10, 3600),
    )

    fun updatePanel(f: (PanelConfig) -> PanelConfig) {
        panel = sanitize(f(panel))
        store.savePanel(panel)
    }

    fun setParam(i: Int, v: Double) = updatePanel { c ->
        val p = params(c.mode).toMutableList()
        p[i] = VlpCore.modeClamp(c.mode, i, v)
        c.copy(params = c.params + (c.mode to p))
    }

    fun updateMeasure(f: (MeasureConfig) -> MeasureConfig) {
        measure = sanitizeMeasure(f(measure))
        store.saveMeasure(measure)
    }

    fun updateSettings(f: (AppSettings) -> AppSettings) {
        settings = f(settings)
        store.saveSettings(settings)
        updatePanel { it }
        updateMeasure { it }
    }

    fun totalMs(c: PanelConfig = panel): Double =
        if (c.mode == 3) (c.sunrise.riseMin + c.sunrise.holdMin) * 60_000.0 else c.durationMin * 60_000.0

    fun previewColor(): Int = if (panel.mode == 3) {
        val s = panel.sunrise
        VlpCore.sunriseColor(1.0, s.startI, s.endI, s.endCct, s.profile)
    } else {
        val p = params()
        VlpCore.modeColor(panel.mode, p[0], p[1], p[2], panel.intensity)
    }

    fun swatch(mode: Int): Int = if (mode == 3) {
        VlpCore.sunriseColor(1.0, 0.0, 1.0, panel.sunrise.endCct, panel.sunrise.profile)
    } else {
        val p = params(mode)
        VlpCore.modeColor(mode, p[0], p[1], p[2], 1.0)
    }

    fun measureColor(c: MeasureConfig = measure, intensity: Double = c.intensity): Int =
        VlpCore.measureColor(c.target, c.custom[0].toDouble(), c.custom[1].toDouble(), c.custom[2].toDouble(), intensity)

    fun sessionRequest(): SessionRequest {
        val c = panel
        return SessionRequest(
            kind = SessionRequest.KIND_SESSION, mode = c.mode, params = params(c.mode), intensity = c.intensity,
            durationMs = totalMs(c), sunrise = c.sunrise,
            hwBrightness = if (c.setHwBrightness) c.hwBrightness else -1.0,
            keepAwake = settings.keepAwake, intensityLimit = settings.limit,
        )
    }

    fun measurementRequest(): SessionRequest {
        val c = measure
        return SessionRequest(
            kind = SessionRequest.KIND_MEASUREMENT, target = c.target, custom = c.custom, intensity = c.intensity,
            durationMs = c.durationSec * 1000.0,
            hwBrightness = if (c.setHwBrightness) c.hwBrightness else -1.0,
            keepAwake = settings.keepAwake, intensityLimit = settings.limit,
        )
    }

    fun savePreset(name: String) {
        if (name.isBlank()) return
        store.savePreset(Preset(name.trim().take(40), panel))
        presets = store.presets()
    }

    fun loadPreset(p: Preset) = updatePanel { p.config }

    fun deletePreset(p: Preset) {
        store.deletePreset(p.name)
        presets = store.presets()
    }

    fun refreshRecords() {
        records = store.records()
    }

    fun store(): Store = store
}
