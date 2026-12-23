package io.github.jalam1001.vlp.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import io.github.jalam1001.vlp.BuildConfig
import io.github.jalam1001.vlp.core.VlpCore
import org.json.JSONObject
import kotlin.math.roundToInt

private fun count(act: MainActivity, path: String): Int? =
    runCatching { JSONObject(act.assets.open(path).bufferedReader().readText()).getJSONArray("entries").length() }.getOrNull()

@Composable
fun KnowledgeScreen(act: MainActivity) {
    val n = remember { count(act, "sci/knowledge/index.json") }
    Columns(
        left = {
            Note("In development: the Light Biology Knowledge Base with evidence classification arrives in v0.4.0. Its entries will come from a separate, verified literature review." +
                (n?.let { " Loaded $it knowledge entries from the shared data files." } ?: ""), modifier = Modifier.testTag("kb-count"))
            VCard("What a display can and cannot do") {
                Text("A display emits visible light only, from three narrow-band primaries. It is mainly suited to retinal stimulation and circadian research. Whether it can deliver a meaningful dose to superficial tissue is an open experimental question. Ordinary displays cannot produce meaningful therapeutic ultraviolet (UVB), near-infrared or far-infrared output; those need dedicated hardware.", style = MaterialTheme.typography.bodyMedium)
                Text("A colour that looks right is not the same as the spectrum a study used, and neither is the same as a biologically effective dose.", style = MaterialTheme.typography.bodyMedium)
            }
        },
        right = {
            VCard("Starting references (checked 2026-12-22)") {
                listOf(
                    "Wood B, Rea MS, Plitnick B, Figueiro MG. Light level and duration of exposure determine the impact of self-luminous tablets on melatonin suppression. Applied Ergonomics. 2013;44(2):237–240. doi:10.1016/j.apergo.2012.07.008",
                    "Oh JH, Yoo H, Park HK, Do YR. Analysis of circadian properties and healthy levels of blue light from smartphones at night. Scientific Reports. 2015;5:11325. doi:10.1038/srep11325",
                    "Schöllhorn I, Stefani O, Lucas RJ, Spitschan M, Slawik HC, Cajochen C. Melanopic irradiance defines the impact of evening display light on sleep latency, melatonin and alertness. Communications Biology. 2023;6:228. doi:10.1038/s42003-023-04598-4",
                    "Brown TM, Brainard GC, Cajochen C, et al. Recommendations for daytime, evening, and nighttime indoor light exposure to best support physiology, sleep, and wakefulness in healthy adults. PLoS Biology. 2022;20(3):e3001571. doi:10.1371/journal.pbio.3001571",
                ).forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodySmall) }
            }
        },
    )
}

@Composable
fun ProtocolsScreen(act: MainActivity) {
    val n = remember { count(act, "sci/protocols/index.json") }
    Columns(
        left = {
            Note("In development: the Light Exposure Protocol Database arrives in v0.4.0. Records will come from a separate, verified literature review." +
                (n?.let { " Loaded $it protocol records from the shared data files." } ?: ""), modifier = Modifier.testTag("proto-count"))
        },
        right = {
            VCard("How protocol records will work") {
                Text("Each record will describe a published protocol as reported: objective, target, wavelength and bandwidth, irradiance, duration, energy density, distance, timing, population, outcomes, evidence class, safety restrictions, source and whether a consumer display could deliver it. Any parameter a paper does not report stays marked as unknown.", style = MaterialTheme.typography.bodyMedium)
                Text("A published protocol is not a recommendation. Experimental protocols will not become recommended treatments, and eye-targeted photobiomodulation will never be offered as a self-treatment mode.", style = MaterialTheme.typography.bodyMedium)
            }
        },
    )
}

@Composable
fun SettingsScreen(act: MainActivity, st: MainState) {
    var confirm by remember { mutableStateOf(false) }
    Columns(
        left = {
            VCard("Safety") {
                SliderRow("Intensity limit", st.settings.limit.toFloat(), 0.1f..1f, pct(st.settings.limit), "limit", steps = 17) { v ->
                    st.updateSettings { it.copy(intensityLimit = (v * 20).roundToInt() / 20.0) }
                }
                Hint("No slider, preset, sunrise or measurement can go above this. Sessions always start with a 3 second fade-in, and there are no flashing modes. A session ends at once if the device reports a severe thermal status.")
                SwitchRow("Keep the screen awake during a session", st.settings.keepAwake, "keep-awake") { v -> st.updateSettings { it.copy(keepAwake = v) } }
            }
            VCard("Stored data") {
                Hint("Presets, records and settings are kept only in this app on this device. Nothing is sent anywhere; the app has no internet permission.")
                Button(onClick = { confirm = true }, modifier = Modifier.testTag("reset-all")) { Text("Erase all stored data") }
            }
        },
        right = {
            VCard("About") {
                Text("Virtual Light Panel v${BuildConfig.VERSION_NAME} for Android. Core v${VlpCore.versionName} (Rust, the same code as the web app). MIT License.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("about"))
                Text("This is a research instrument, not a medical device. It makes no therapeutic claim and does not replace prescribed treatment. Green and red modes are experimental and are not established clinical applications.", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Jalam1001/virtual-light-panel"))) } }) { Text("Source code on GitHub") }
            }
        },
    )
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Erase all stored data?") },
            text = { Text("This erases every preset, record, measurement, device profile edit and setting stored by this app on this device.") },
            confirmButton = {
                Button(onClick = {
                    st.store().clearAll()
                    (act.application as io.github.jalam1001.vlp.VlpApp).measureStore.clearAll(); act.mstate.reload()
                    confirm = false
                    act.recreate()
                }) { Text("Erase", color = Color.White) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}
