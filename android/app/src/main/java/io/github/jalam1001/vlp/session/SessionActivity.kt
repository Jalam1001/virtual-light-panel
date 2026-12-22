package io.github.jalam1001.vlp.session

import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.Choreographer
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jalam1001.vlp.BuildConfig
import io.github.jalam1001.vlp.VlpApp
import io.github.jalam1001.vlp.core.MeasureTargets
import io.github.jalam1001.vlp.core.Modes
import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.core.hex
import io.github.jalam1001.vlp.core.unpack
import io.github.jalam1001.vlp.data.LightRecord
import io.github.jalam1001.vlp.data.SessionRequest
import io.github.jalam1001.vlp.device.DeviceInfo
import io.github.jalam1001.vlp.device.LightSensorReader
import io.github.jalam1001.vlp.ui.theme.VlpTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-screen light. The whole window shows one colour computed each frame
 * by the shared core. Tap shows the controls; double tap, Back or STOP ends
 * the session at once. Leaving the screen (Home, another app, screen lock)
 * ends it too, and every display setting is put back.
 */
class SessionActivity : ComponentActivity() {

    lateinit var request: SessionRequest
        private set
    lateinit var display: DisplayController
        private set

    private val store get() = (application as VlpApp).store

    // Live state, read by the UI and by the instrumented tests.
    var color by mutableIntStateOf(0)
        private set
    var state by mutableIntStateOf(VlpCore.STATE_IDLE)
        private set
    var remainingMs by mutableDoubleStateOf(0.0)
        private set
    var hwBrightness by mutableDoubleStateOf(-1.0)
        private set
    var hudVisible by mutableStateOf(true)
    var thermalWarning by mutableStateOf<String?>(null)
        private set
    var thermalStatus = -1
        private set
    var ended = false
        private set

    private var rampFrom = 0.0
    var rampTarget = 0.0
        private set
    private var rampStart = 0.0
    private var liveIntensity = 0.0
    private var resumedAt: Double? = null
    private var plannedMs = 0.0
    private var startedAt = ""
    private var ambientAtStart: Float? = null
    private var lastHudShow = 0.0
    private lateinit var light: LightSensorReader
    private val thermalListener = PowerManager.OnThermalStatusChangedListener { onThermal(it, Float.NaN) }

    // The light is driven by the display's own vsync, independently of
    // Compose, so timing and completion never depend on UI recomposition.
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (ended) return
            frame()
            if (!ended) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun now(): Double = SystemClock.elapsedRealtimeNanos() / 1e6

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        request = SessionRequest.fromJson(intent.getStringExtra(EXTRA_REQUEST) ?: SessionRequest(SessionRequest.KIND_SESSION).toJson())
        display = DisplayController(this)
        light = LightSensorReader(this) {}
        light.start()

        val limit = request.intensityLimit.coerceIn(0.1, 1.0)
        val i = request.intensity.coerceIn(0.0, limit)
        rampFrom = i; rampTarget = i; liveIntensity = i
        hwBrightness = VlpCore.clampHwBrightness(request.hwBrightness)
        display.apply(hwBrightness, request.keepAwake)

        startedAt = Instant.now().toString()
        val t = now()
        plannedMs = VlpCore.sessionStart(request.durationMs, t)
        rampStart = t
        lastHudShow = t
        state = VlpCore.sessionState(t)
        remainingMs = plannedMs
        current = this
        Choreographer.getInstance().postFrameCallback(frameCallback)

        (getSystemService(POWER_SERVICE) as PowerManager).addThermalStatusListener(mainExecutor, thermalListener)
        onThermal(DeviceInfo.thermalStatus(this), DeviceInfo.thermalHeadroom(this))

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                android.util.Log.i("VLP", "session: Back callback")
                end("stopped (Back)")
            }
        })

        setContent {
            VlpTheme(dark = true) {
                LaunchedEffect(Unit) {
                    // Thermal headroom forecast, where the device has one.
                    while (!ended) {
                        delay(10_000)
                        val h = DeviceInfo.thermalHeadroom(this@SessionActivity)
                        if (!h.isNaN()) onThermal(DeviceInfo.thermalStatus(this@SessionActivity), h)
                    }
                }
                LightSurface()
            }
        }
    }

    // ---------- light ----------

    private fun targetColor(intensity: Double): Int = if (request.isMeasurement) {
        VlpCore.measureColor(request.target, request.custom[0].toDouble(), request.custom[1].toDouble(), request.custom[2].toDouble(), intensity)
    } else {
        val p = request.params
        VlpCore.modeColor(request.mode, p[0], p[1], p[2], intensity)
    }

    private fun currentColor(t: Double): Int {
        val c = if (!request.isMeasurement && request.mode == 3) {
            val s = request.sunrise
            val p = min(1.0, VlpCore.sessionElapsed(t) / (s.riseMin * 60_000.0))
            VlpCore.sunriseColor(p, s.startI, s.endI, s.endCct, s.profile)
        } else {
            val k = min(1.0, (t - rampStart) / 1000.0)
            liveIntensity = rampFrom + (rampTarget - rampFrom) * k
            targetColor(liveIntensity)
        }
        var env = VlpCore.sessionEnvelope(t)
        if (VlpCore.sessionState(t) == VlpCore.STATE_PAUSED) env = 0.0
        else resumedAt?.let { env *= min(1.0, (t - it) / 1000.0) }
        return VlpCore.scale(c, env)
    }

    /** One animation frame. Public so tests can drive it. */
    fun frame() {
        if (ended) return
        val t = now()
        val st = VlpCore.sessionState(t)
        state = st
        if (st == VlpCore.STATE_COMPLETED) {
            end("completed")
            return
        }
        color = currentColor(t)
        remainingMs = VlpCore.sessionRemaining(t)
        if (hudVisible && st == VlpCore.STATE_RUNNING && thermalWarning == null && t - lastHudShow > (if (request.isMeasurement) 3000 else 5000)) {
            hudVisible = false
        }
    }

    fun showHud() {
        hudVisible = true
        lastHudShow = now()
    }

    fun togglePause() {
        val t = now()
        if (VlpCore.sessionState(t) == VlpCore.STATE_PAUSED) {
            if (VlpCore.sessionResume(t) == 1) resumedAt = t
        } else {
            VlpCore.sessionPause(t)
        }
        state = VlpCore.sessionState(t)
        showHud()
    }

    /** Software intensity, ramped over one second, capped by the user's limit. */
    fun nudgeIntensity(delta: Double) {
        if (request.isMeasurement || request.mode == 3) return
        val t = now()
        rampFrom = liveIntensity
        val limit = request.intensityLimit.coerceIn(0.1, 1.0)
        rampTarget = ((rampTarget + delta) * 100).roundToInt() / 100.0
        rampTarget = rampTarget.coerceIn(0.0, limit)
        rampStart = t
        showHud()
    }

    /** Hardware (window) brightness, independent of software intensity. */
    fun nudgeBrightness(delta: Double) {
        if (request.isMeasurement) return
        val base = if (hwBrightness < 0) display.currentBrightness().toDouble().takeIf { it >= 0 } ?: 0.5 else hwBrightness
        hwBrightness = (((base + delta) * 10).roundToInt() / 10.0).coerceIn(0.0, 1.0)
        display.setBrightness(hwBrightness)
        showHud()
    }

    fun onThermal(status: Int, headroom: Float) {
        thermalStatus = status
        when (VlpCore.thermalAction(status, headroom.toDouble())) {
            VlpCore.THERMAL_STOP -> end("stopped: device too warm (thermal status ${DeviceInfo.thermalStatusName(status)})")
            VlpCore.THERMAL_WARN -> {
                thermalWarning = "The device is getting warm (thermal status ${DeviceInfo.thermalStatusName(status)}). The session will stop if it gets hotter."
                showHud()
            }
            else -> thermalWarning = null
        }
    }

    // ---------- ending ----------

    fun end(how: String) {
        if (ended) return
        ended = true
        val t = now()
        if (how != "completed") VlpCore.sessionStop(t)
        val elapsed = VlpCore.sessionElapsed(t)
        color = 0
        state = VlpCore.sessionState(t)
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        display.restore()
        light.stop()
        runCatching { (getSystemService(POWER_SERVICE) as PowerManager).removeThermalStatusListener(thermalListener) }

        val full = if (!request.isMeasurement && request.mode == 3) {
            val s = request.sunrise
            VlpCore.sunriseColor(1.0, 0.0, 1.0, s.endCct, s.profile)
        } else targetColor(1.0)
        val shown = if (!request.isMeasurement && request.mode == 3) {
            val s = request.sunrise
            VlpCore.sunriseColor(1.0, s.startI, s.endI, s.endCct, s.profile)
        } else targetColor(rampTarget)
        val battery = DeviceInfo.battery(this)
        val mode = Modes.byId(request.mode)
        val lux = ambientAtStart ?: light.lastLux
        val rec = LightRecord(
            id = UUID.randomUUID().toString(),
            type = request.kind,
            appVersion = BuildConfig.VERSION_NAME,
            coreVersion = VlpCore.versionName,
            device = DeviceInfo.identity(this),
            startedAt = startedAt,
            endedAt = Instant.now().toString(),
            endReason = how,
            modeCode = if (request.isMeasurement) "M" else mode.code,
            modeName = if (request.isMeasurement) "Measurement: ${MeasureTargets.byId(request.target).name}" else mode.name,
            rgb = unpack(full).toList(),
            displayedHex = hex(shown),
            hardwareBrightness = if (hwBrightness < 0) null else hwBrightness,
            softwareIntensity = if (!request.isMeasurement && request.mode == 3) request.sunrise.endI else rampTarget,
            plannedS = plannedMs / 1000.0,
            exposureS = elapsed / 1000.0,
            ambientLux = lux?.toDouble(),
            ambientNote = when {
                light.sensor == null -> "No ambient light sensor on this device."
                lux == null -> "The sensor gave no reading during the session."
                else -> "Device ambient light sensor, uncalibrated; includes light from this screen."
            },
            batteryPercent = battery.percent,
            charging = battery.charging,
            thermalStatus = if (thermalStatus < 0) "unavailable" else DeviceInfo.thermalStatusName(thermalStatus),
        )
        store.saveRecord(rec)
        lastRecordId = rec.id
        setResult(RESULT_OK, Intent().putExtra(RESULT_RECORD, rec.id).putExtra(RESULT_KIND, request.kind).putExtra(RESULT_REASON, how))
        finish()
    }

    /** Catches Back before any view can consume it (for example to clear focus). */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN) {
            android.util.Log.i("VLP", "session: Back key")
            end("stopped (Back)")
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /** Back, Escape and the S key end the session at once, on key down. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE || keyCode == KeyEvent.KEYCODE_S) {
            end(if (keyCode == KeyEvent.KEYCODE_BACK) "stopped (Back)" else "stopped (key)")
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_SPACE) { togglePause(); return true }
        return super.onKeyDown(keyCode, event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        android.util.Log.i("VLP", "session: window focus $hasFocus")
    }

    override fun onResume() {
        super.onResume()
        // First ambient reading once the light has settled for a moment is
        // taken at the first resume; later readings are kept by the reader.
        if (ambientAtStart == null) {
            window.decorView.postDelayed({ if (!ended) ambientAtStart = light.lastLux }, 1500)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !ended) end("interrupted: app left the screen or the device locked")
    }

    override fun onDestroy() {
        if (!ended && !isChangingConfigurations) end("interrupted: closed")
        display.restore()
        if (current === this) current = null
        super.onDestroy()
    }

    // ---------- UI ----------

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    private fun LightSurface() {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF000000.toInt() or color))
                .semantics { testTagsAsResourceId = true }
                .testTag("light")
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { showHud() }, onDoubleTap = { end("stopped (double tap)") })
                },
        ) {
            AnimatedVisibility(
                visible = hudVisible,
                enter = fadeIn(), exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp),
            ) { Hud() }
        }
    }

    @Composable
    private fun Hud() {
        val paused = state == VlpCore.STATE_PAUSED
        val title = if (request.isMeasurement) "Measurement · ${MeasureTargets.byId(request.target).name}"
        else Modes.byId(request.mode).let { "${it.code} ${it.name}" }
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .background(Color(0xE6101114), RoundedCornerShape(20.dp))
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .testTag("hud"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, color = Color(0xFFB8BCC6), style = MaterialTheme.typography.labelLarge)
            Text(
                (if (paused) "Paused · " else "") + fmtTime(remainingMs) + " left",
                color = Color.White, style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                modifier = Modifier.testTag("hud-time"),
            )
            val parts = mutableListOf<String>()
            DeviceInfo.battery(this@SessionActivity).percent?.let { parts += "Battery $it %" }
            parts += "Thermal " + (if (thermalStatus < 0) "unavailable" else DeviceInfo.thermalStatusName(thermalStatus))
            Text(parts.joinToString("  ·  "), color = Color(0xFFD9DCE3), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("hud-status"))
            if (request.isMeasurement) {
                Text(
                    "Screen " + (if (hwBrightness < 0) "system brightness" else "${(hwBrightness * 100).roundToInt()} %") + "  ·  Intensity ${(rampTarget * 100).roundToInt()} %",
                    color = Color(0xFFD9DCE3), style = MaterialTheme.typography.bodyMedium,
                )
            }
            thermalWarning?.let { Text(it, color = Color(0xFFFFB74D), style = MaterialTheme.typography.bodyMedium) }
            if (!request.isMeasurement) {
                if (request.mode != 3) {
                    AdjustRow("Light", "${(rampTarget * 100).roundToInt()} %", "hud-dim", "hud-bright", { nudgeIntensity(-0.05) }, { nudgeIntensity(0.05) })
                }
                AdjustRow("Screen", if (hwBrightness < 0) "system" else "${(hwBrightness * 100).roundToInt()} %", "hud-hw-down", "hud-hw-up", { nudgeBrightness(-0.1) }, { nudgeBrightness(0.1) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { togglePause() }, modifier = Modifier.weight(1f).height(52.dp).testTag("hud-pause")) {
                    Text(if (paused) "Resume" else "Pause", color = Color.White, fontSize = 17.sp)
                }
                Button(
                    onClick = { end("stopped") },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F), contentColor = Color.White),
                    modifier = Modifier.weight(1f).height(52.dp).testTag("hud-stop"),
                ) { Text("STOP", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            }
            Text("Double tap or Back stops at once.", color = Color(0xFF8A8F9A), style = MaterialTheme.typography.bodySmall)
        }
    }

    @Composable
    private fun AdjustRow(label: String, value: String, downTag: String, upTag: String, down: () -> Unit, up: () -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Text(label, color = Color(0xFFB8BCC6), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            SmallButton("−", downTag, down)
            Text(value, color = Color.White, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), modifier = Modifier.widthIn(min = 64.dp))
            SmallButton("+", upTag, up)
        }
    }

    @Composable
    private fun SmallButton(label: String, tag: String, onClick: () -> Unit) {
        FilledTonalButton(onClick = onClick, modifier = Modifier.size(width = 56.dp, height = 44.dp).testTag(tag), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Text(label, fontSize = 22.sp)
        }
    }

    companion object {
        const val EXTRA_REQUEST = "request"
        const val RESULT_RECORD = "record"
        const val RESULT_KIND = "kind"
        const val RESULT_REASON = "reason"

        /** The running session, if any (for tests). */
        @Volatile
        var current: SessionActivity? = null
            private set

        @Volatile
        var lastRecordId: String? = null

        fun fmtTime(ms: Double): String {
            val s = max(0, kotlin.math.ceil(ms / 1000.0).toInt())
            val h = s / 3600
            val m = (s % 3600) / 60
            val r = s % 60
            return (if (h > 0) "$h:%02d".format(m) else "$m") + ":%02d".format(r)
        }
    }
}
