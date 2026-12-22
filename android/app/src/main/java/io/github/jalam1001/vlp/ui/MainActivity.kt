package io.github.jalam1001.vlp.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.jalam1001.vlp.BuildConfig
import io.github.jalam1001.vlp.VlpApp
import io.github.jalam1001.vlp.data.RecordExport
import io.github.jalam1001.vlp.data.SessionRequest
import io.github.jalam1001.vlp.session.SessionActivity
import io.github.jalam1001.vlp.ui.theme.Bg
import io.github.jalam1001.vlp.ui.theme.Muted
import io.github.jalam1001.vlp.ui.theme.VlpTheme
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class Section(val key: String, val label: String, val short: String, val icon: ImageVector) {
    KNOWLEDGE("knowledge", "Knowledge Base", "Knowledge", VIcons.Book),
    PROTOCOLS("protocols", "Protocols", "Protocols", VIcons.ListAlt),
    PANEL("panel", "Light Panel", "Panel", VIcons.Sun),
    CALIBRATION("calibration", "Calibration", "Calibration", VIcons.Gauge),
    EXPERIMENTS("experiments", "Experiments", "Experiments", VIcons.Flask),
    SETTINGS("settings", "Settings", "Settings", VIcons.Gear),
}

class MainActivity : ComponentActivity() {
    lateinit var state: MainState
        private set
    var section by mutableStateOf(Section.PANEL)
    var editRecordId by mutableStateOf<String?>(null)
    var lastSessionReason by mutableStateOf<String?>(null)
        private set

    private var pendingSave: Pair<String, String>? = null

    private val sessionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        state.refreshRecords()
        val data = res.data ?: return@registerForActivityResult
        lastSessionReason = data.getStringExtra(SessionActivity.RESULT_REASON)
        if (data.getStringExtra(SessionActivity.RESULT_KIND) == SessionRequest.KIND_MEASUREMENT) {
            section = Section.EXPERIMENTS
            editRecordId = data.getStringExtra(SessionActivity.RESULT_RECORD)
        }
    }

    private val saveLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val (_, content) = pendingSave ?: return@registerForActivityResult
        pendingSave = null
        if (uri != null) contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray()) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        state = MainState((application as VlpApp).store)
        setContent { VlpTheme { App() } }
    }

    fun startSession(req: SessionRequest) {
        sessionLauncher.launch(Intent(this, SessionActivity::class.java).putExtra(SessionActivity.EXTRA_REQUEST, req.toJson()))
    }

    // ---------- export ----------

    fun exportContent(format: String): Pair<String, String> {
        val now = Instant.now()
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault()).format(now)
        val recs = state.records
        return if (format == "csv") "vlp-records-$stamp.csv" to RecordExport.csv(recs)
        else "vlp-records-$stamp.json" to RecordExport.json(recs, now.toString(), BuildConfig.VERSION_NAME)
    }

    /** Writes the export into the app's cache and returns it (the share sheet reads it from there). */
    fun writeExport(format: String): File {
        val (name, content) = exportContent(format)
        val dir = File(cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        return File(dir, name).apply { writeText(content) }
    }

    fun shareIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = if (file.name.endsWith(".csv")) "text/csv" else "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Export records")
    }

    fun shareExport(format: String) = startActivity(shareIntent(writeExport(format)))

    fun saveExport(format: String) {
        val c = exportContent(format)
        pendingSave = c
        saveLauncher.launch(c.first)
    }

    @Composable
    private fun App() {
        val wide = LocalConfiguration.current.screenWidthDp >= 600
        Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
            if (wide) {
                Row(Modifier.fillMaxSize().safeDrawingPadding()) {
                    NavigationRail(containerColor = Bg, header = { Spacer8() }) {
                        Section.entries.forEach { s ->
                            NavigationRailItem(
                                selected = section == s,
                                onClick = { section = s },
                                icon = { Icon(s.icon, contentDescription = null, modifier = Modifier.size(24.dp)) },
                                label = { Text(s.short, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier.testTag("tab-${s.key}"),
                            )
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Header()
                        Body()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Header()
                    ScrollableTabRow(
                        selectedTabIndex = section.ordinal,
                        containerColor = Bg,
                        edgePadding = 12.dp,
                    ) {
                        Section.entries.forEach { s ->
                            Tab(
                                selected = section == s,
                                onClick = { section = s },
                                text = { Text(s.label, style = MaterialTheme.typography.labelLarge) },
                                modifier = Modifier.testTag("tab-${s.key}"),
                            )
                        }
                    }
                    Body()
                }
            }
        }
    }

    @Composable
    private fun Spacer8() = Box(Modifier.size(8.dp))

    @Composable
    private fun Header() {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp)) {
            Text("Virtual Light Panel", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Software-defined optical instrument · v${BuildConfig.VERSION_NAME} · works offline",
                style = MaterialTheme.typography.bodySmall, color = Muted,
            )
        }
    }

    @Composable
    private fun Body() {
        Box(Modifier.fillMaxSize()) {
            when (section) {
                Section.KNOWLEDGE -> KnowledgeScreen(this@MainActivity)
                Section.PROTOCOLS -> ProtocolsScreen(this@MainActivity)
                Section.PANEL -> PanelScreen(this@MainActivity, state)
                Section.CALIBRATION -> CalibrationScreen(this@MainActivity, state)
                Section.EXPERIMENTS -> ExperimentsScreen(this@MainActivity, state)
                Section.SETTINGS -> SettingsScreen(this@MainActivity, state)
            }
        }
    }
}
