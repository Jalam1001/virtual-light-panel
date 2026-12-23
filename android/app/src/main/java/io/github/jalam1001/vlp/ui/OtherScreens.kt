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
import kotlin.math.roundToInt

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
                Text(CIE_CREDIT, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("cie-credit"))
                TextButton(onClick = { runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://creativecommons.org/licenses/by-sa/4.0/"))) } }) { Text("CC BY-SA 4.0 licence") }
                TextButton(onClick = { runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Jalam1001/virtual-light-panel"))) } }) { Text("Source code on GitHub") }
            }
        },
    )
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Erase all stored data?") },
            text = { Text("This erases every preset, record, measurement, device profile edit, imported knowledge dataset and setting stored by this app on this device.") },
            confirmButton = {
                Button(onClick = {
                    st.store().clearAll()
                    (act.application as io.github.jalam1001.vlp.VlpApp).measureStore.clearAll(); act.mstate.reload(); act.kb.clearAll()
                    confirm = false
                    act.recreate()
                }) { Text("Erase", color = Color.White) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}
