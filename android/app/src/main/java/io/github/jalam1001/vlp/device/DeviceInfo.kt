package io.github.jalam1001.vlp.device

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display

enum class Availability { AVAILABLE, UNAVAILABLE, UNSUPPORTED }

/** One line of device information, with an explicit availability. */
data class Fact(val label: String, val value: String, val availability: Availability = Availability.AVAILABLE)

data class Section(val title: String, val facts: List<Fact>)

data class Battery(val percent: Int?, val charging: Boolean?, val plugged: String, val temperatureC: Double?)

object DeviceInfo {

    /** Device identification stored with every record. */
    fun identity(activity: Activity?): Map<String, String> {
        val m = linkedMapOf(
            "manufacturer" to Build.MANUFACTURER,
            "brand" to Build.BRAND,
            "model" to Build.MODEL,
            "device" to Build.DEVICE,
            "product" to Build.PRODUCT,
            "android_release" to Build.VERSION.RELEASE,
            "sdk" to Build.VERSION.SDK_INT.toString(),
        )
        if (activity != null) {
            val d = display(activity)
            if (d != null) {
                val mode = d.mode
                m["display_px"] = "${mode.physicalWidth}x${mode.physicalHeight}"
                m["refresh_hz"] = "%.1f".format(d.refreshRate)
            }
        }
        return m
    }

    fun display(activity: Activity): Display? = runCatching { activity.display }.getOrNull()

    fun battery(context: Context): Battery {
        val i: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (i == null) return Battery(null, null, "unknown", null)
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = when (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
            BatteryManager.BATTERY_PLUGGED_DOCK -> "dock"
            else -> "not plugged in"
        }
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        return Battery(
            percent = if (level >= 0 && scale > 0) Math.round(level * 100f / scale) else null,
            charging = when (status) {
                BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_FULL -> true
                -1 -> null
                else -> false
            },
            plugged = plugged,
            temperatureC = if (t == Int.MIN_VALUE) null else t / 10.0,
        )
    }

    fun thermalStatusName(s: Int): String = when (s) {
        PowerManager.THERMAL_STATUS_NONE -> "None"
        PowerManager.THERMAL_STATUS_LIGHT -> "Light"
        PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
        PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
        PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
        else -> "Unknown ($s)"
    }

    fun thermalStatus(context: Context): Int =
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus

    /** Forecast 10 s ahead; NaN when the device does not provide one. */
    fun thermalHeadroom(context: Context): Float =
        runCatching { (context.getSystemService(Context.POWER_SERVICE) as PowerManager).getThermalHeadroom(10) }.getOrDefault(Float.NaN)

    fun lightSensor(context: Context): Sensor? =
        (context.getSystemService(Context.SENSOR_SERVICE) as SensorManager).getDefaultSensor(Sensor.TYPE_LIGHT)

    /** Static facts about the device, grouped for the Calibration section. */
    fun sections(activity: Activity): List<Section> {
        val out = mutableListOf<Section>()
        out += Section("Device", listOf(
            Fact("Manufacturer", Build.MANUFACTURER),
            Fact("Model", Build.MODEL),
            Fact("Device and product", "${Build.DEVICE} · ${Build.PRODUCT}"),
            Fact("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"),
            Fact("Processor ABIs", Build.SUPPORTED_ABIS.joinToString(", ")),
        ))

        val d = display(activity)
        val disp = mutableListOf<Fact>()
        if (d == null) {
            disp += Fact("Display", "Not available", Availability.UNAVAILABLE)
        } else {
            val mode = d.mode
            disp += Fact("Resolution (physical pixels)", "${mode.physicalWidth} × ${mode.physicalHeight}")
            val metrics = activity.resources.displayMetrics
            disp += Fact("Density", "${metrics.densityDpi} dpi (×${"%.2f".format(metrics.density)})")
            disp += Fact("Refresh rate now", "%.1f Hz".format(d.refreshRate))
            val rates = d.supportedModes.map { it.refreshRate }.distinct().sorted()
            disp += Fact("Supported refresh rates", rates.joinToString(", ") { "%.0f Hz".format(it) })
            disp += Fact("Wide colour gamut reported", if (d.isWideColorGamut) "Yes" else "No")
            val hdr = d.hdrCapabilities?.supportedHdrTypes?.map {
                when (it) {
                    Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                    Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                    Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                    else -> "type $it"
                }
            }.orEmpty()
            disp += if (hdr.isEmpty()) Fact("HDR", "None reported", Availability.UNSUPPORTED) else Fact("HDR", hdr.joinToString(", "))
            disp += Fact("Display name", d.name)
        }
        out += Section("Display", disp)

        val br = mutableListOf<Fact>()
        val cr = activity.contentResolver
        val sysB = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) }.getOrNull()
        br += if (sysB != null) Fact("System brightness setting", "$sysB (device-specific scale, not luminance)")
        else Fact("System brightness setting", "Not readable", Availability.UNAVAILABLE)
        val auto = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE) }.getOrNull()
        br += when (auto) {
            null -> Fact("Adaptive brightness", "Not readable", Availability.UNAVAILABLE)
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC -> Fact("Adaptive brightness", "On (a session's own brightness overrides it while it runs)")
            else -> Fact("Adaptive brightness", "Off")
        }
        br += Fact("App window brightness control", "Available (no permission needed; system setting is never changed)")
        out += Section("Brightness", br)

        val sensors = mutableListOf<Fact>()
        val ls = lightSensor(activity)
        sensors += if (ls == null) Fact("Ambient light sensor", "Not present on this device", Availability.UNSUPPORTED)
        else Fact("Ambient light sensor", "${ls.name} (${ls.vendor}), range 0 to ${"%.0f".format(ls.maximumRange)} lux, uncalibrated")
        val pm = activity.getSystemService(Context.POWER_SERVICE) as PowerManager
        sensors += Fact("Thermal status API", "Available")
        val h = thermalHeadroom(activity)
        sensors += if (h.isNaN()) Fact("Thermal headroom forecast", "Not supported on this device", Availability.UNSUPPORTED)
        else Fact("Thermal headroom forecast", "Available")
        sensors += Fact("Power saving mode", if (pm.isPowerSaveMode) "On" else "Off")
        out += Section("Sensors and monitoring", sensors)
        return out
    }
}

/** Listens to the ambient light sensor while started. */
class LightSensorReader(context: Context, private val onLux: (Float) -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_LIGHT)
    var lastLux: Float? = null
        private set

    fun start() {
        sensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    fun stop() = sm.unregisterListener(this)

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values.firstOrNull() ?: return
        lastLux = v
        onLux(v)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
