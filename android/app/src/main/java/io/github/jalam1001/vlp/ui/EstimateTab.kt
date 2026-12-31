package io.github.jalam1001.vlp.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.data.Estimate
import kotlinx.coroutines.delay

/** v0.5.0: Calibration > Estimate without an instrument (mirrors the web app). */
@Composable
fun EstimateTab(act: MainActivity) {
    var source by remember { mutableStateOf("white") }
    var r by remember { mutableStateOf(255) }
    var g by remember { mutableStateOf(255) }
    var b by remember { mutableStateOf(255) }
    var lux by remember { mutableStateOf<Double?>(null) }
    var reading by remember { mutableStateOf(false) }
    var sensorMsg by remember { mutableStateOf("") }
    var fromLux by remember { mutableStateOf("") }
    // v0.6.0: an average sent from the Lux Meter.
    LaunchedEffect(act.estimateFromLux) {
        act.estimateFromLux?.let { (v, text) -> lux = v; fromLux = text; sensorMsg = ""; act.estimateFromLux = null }
    }
    val sm = remember { act.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val light = remember { sm?.getDefaultSensor(Sensor.TYPE_LIGHT) }

    // While reading: collect the light sensor for two seconds, then average.
    // TYPE_LIGHT reports on change, so a steady light may give a single value.
    if (reading && sm != null && light != null) {
        val vals = remember { mutableListOf<Float>() }
        DisposableEffect(Unit) {
            vals.clear()
            val l = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) { synchronized(vals) { vals.add(e.values[0]) } }
                override fun onAccuracyChanged(s: Sensor, a: Int) {}
            }
            sm.registerListener(l, light, SensorManager.SENSOR_DELAY_UI)
            onDispose { sm.unregisterListener(l) }
        }
        LaunchedEffect(Unit) {
            delay(2000)
            val got = synchronized(vals) { vals.toList() }
            if (got.isEmpty()) sensorMsg = "No reading came from the light sensor in 2 s. Type a lux value instead."
            else {
                val mean = got.average()
                lux = Math.round(mean * 10) / 10.0
                fromLux = ""
                sensorMsg = "Read ${got.size} value${if (got.size == 1) "" else "s"} in 2 s from ${light.name}; average ${Estimate.fmt(mean)} lx. The sensor is not calibrated."
            }
            reading = false
        }
    }

    val src = Estimate.SOURCES.first { it.key == source }
    val rgb = if (source == "custom") intArrayOf(r, g, b) else src.rgb
    val res = Estimate.estimate(Estimate.sourceDer(source, rgb) { x, y, z, w -> VlpCore.estDisplayDer(x, y, z, w) }, lux)
    val uri = LocalUriHandler.current

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Note("Estimate, not calibrated. These numbers come from a model and an uncalibrated light reading. They are not saved as measurements, they do not change any device profile, and the feasibility check does not use them.", modifier = Modifier.testTag("e-label"))
        VCard("Estimated melanopic EDI") {
            Choice("Light", Estimate.SOURCES.map { it.key to it.name }, source, "e-source") { source = it }
            if (source == "custom") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { NumberField("R", r, 0, 255, "e-r") { r = it } }
                Box(Modifier.weight(1f)) { NumberField("G", g, 0, 255, "e-g") { g = it } }
                Box(Modifier.weight(1f)) { NumberField("B", b, 0, 255, "e-b") { b = it } }
            }
            DecimalField("Illuminance at your eye (lux)", lux, "e-lux") { lux = it?.takeIf { v -> v >= 0 }; fromLux = "" }
            if (fromLux.isNotEmpty()) Text(fromLux, color = io.github.jalam1001.vlp.ui.theme.Ok, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.border(1.dp, io.github.jalam1001.vlp.ui.theme.Ok, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp).testTag("e-from-lux"))
            if (light != null) {
                Button(onClick = { sensorMsg = "Reading…"; reading = true }, enabled = !reading, modifier = Modifier.testTag("e-sensor")) { Text("Read the light sensor") }
                Hint("Hold this phone where your eyes would be, screen facing the light (the sensor is at the top front of most phones), then tap. If this phone is also showing the light, use a second phone or type a reading.")
            } else Hint("This device has no light sensor. Type a lux reading from another phone or a light meter.")
            OutlinedButton(onClick = { act.section = Section.LUXMETER }, modifier = Modifier.testTag("e-open-lux")) { Text("Open the lux meter") }
            if (sensorMsg.isNotEmpty()) Text(sensorMsg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("e-sensor-msg"))
            ValueRow("Melanopic DER (factor)", res.der?.let { "${Estimate.fmt(it.n)} (range ${Estimate.fmt(it.lo)} to ${Estimate.fmt(it.hi)})${if (source == "daylight") ", D65 by definition; real daylight varies" else ", modelled"}" } ?: "unavailable (black)", valueTag = "e-der")
            ValueRow("Illuminance you entered", res.lux?.let { "${Estimate.fmt(it)} lx (not calibrated)" } ?: "not entered")
            ValueRow("Estimated melanopic EDI", res.edi?.let { "${Estimate.fmt(it.n)} lx (range ${Estimate.fmt(it.lo)} to ${Estimate.fmt(it.hi)} lx)" } ?: "unavailable", valueTag = "e-edi")
            Estimate.LEVELS.forEachIndexed { i, l ->
                Text("${l.name}: ${Estimate.VERDICT_TEXT[res.verdicts[i]]}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("e-level-${l.key}"))
            }
        }
        VCard("What this is") {
            Text("Melanopic EDI (equivalent daylight illuminance, CIE S 026) says how strongly a light acts on the eye's melanopsin cells, which set the body clock and suppress melatonin. It is given in lux of daylight that would have the same effect. Brown et al. 2022 recommend at least 250 lx in the day, at most 10 lx in the 3 hours before bed and at most 1 lx for sleep.", style = MaterialTheme.typography.bodyMedium)
            Text("How the estimate is made. Melanopic EDI is ordinary illuminance (lux) times a factor, the melanopic DER, that depends on the light's mix of wavelengths. Daylight has a factor of 1. For a screen, the app models the red, green and blue light of the panel as three bands and works out the factor for the colour shown. The lux comes from you: a phone's light sensor held where your eyes would be, facing the screen.", style = MaterialTheme.typography.bodyMedium)
            Text("Why it is uncertain. No spectrum of these screens has been measured, so the app shows a range covering typical LCD and OLED panels, not one device's true value; a real screen can still fall outside it. Phone light sensors are not calibrated and read coloured light worst of all; that error is not in the range shown. Treat the result as a rough guide, for example to see whether an evening screen is far above or far below 10 lx.", style = MaterialTheme.typography.bodyMedium)
        }
        VCard("What would calibrate it") {
            Text("A spectrometer: an instrument that measures how much light arrives at each wavelength. Melanopic EDI is calculated from that full spectrum, so a plain lux meter or a colour sensor cannot do it exactly. It goes where your eyes would be, facing the panel. You show each colour on the tablet or phone and record the spectrum (Calibration, Measure, attach the spectrum file); the app then works out each device's real factor and brightness at that distance, and those replace the estimates.", style = MaterialTheme.typography.bodyMedium)
            Text("1. Proper tool: a handheld lighting spectrometer. The UPRtek MK350S Premium covers 380 to 780 nm and reports melanopic lux. A Sekonic C-7000 SpectroMaster was used in a worked example of melanopic EDI readings. These are professional meters.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { uri.openUri("https://www.uprtek.com/en/product/spectrometers/mk350s-premium") }, modifier = Modifier.testTag("e-link-uprtek")) { Text("UPRtek MK350S Premium") }
            TextButton(onClick = { uri.openUri("https://tigoe.github.io/LightProjects/spectrometers/melanopic-edi-readings.html") }) { Text("Worked example with the Sekonic C-7000") }
            Text("2. Hobby option: the Adafruit AS7341 10-Channel Light / Color Sensor Breakout on an ESP32, which this app's firmware supports (Calibration, Sensor). It has 10 broad colour channels rather than a full spectrum, so it gives a better estimate than a phone, not a true calibration.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { uri.openUri("https://www.adafruit.com/products/4698") }) { Text("Adafruit AS7341 breakout (product 4698)") }
            Text("3. Free option: a phone's light sensor with this estimate.", style = MaterialTheme.typography.bodyMedium)
            Hint("Prices were not checked; look them up before buying anything. Full reference: docs/CALIBRATION-EQUIPMENT.md in the repository.")
        }
    }
}
