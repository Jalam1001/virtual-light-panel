package io.github.jalam1001.vlp.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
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
import io.github.jalam1001.vlp.data.MeasureModel
import io.github.jalam1001.vlp.data.RecordExport
import io.github.jalam1001.vlp.data.RunPlan
import io.github.jalam1001.vlp.data.SessionRequest
import io.github.jalam1001.vlp.sensor.BleSensor
import io.github.jalam1001.vlp.session.SessionActivity
import io.github.jalam1001.vlp.ui.theme.Bg
import io.github.jalam1001.vlp.ui.theme.Muted
import io.github.jalam1001.vlp.ui.theme.VlpTheme
import io.github.jalam1001.vlp.data.LuxRecordings
import io.github.jalam1001.vlp.data.Instrument
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class Section(val key: String, val label: String, val short: String, val icon: ImageVector) {
    KNOWLEDGE("knowledge", "Knowledge Base", "Knowledge", VIcons.Book),
    PROTOCOLS("protocols", "Protocols", "Protocols", VIcons.ListAlt),
    PANEL("panel", "Light Panel", "Panel", VIcons.Sun),
    CALIBRATION("calibration", "Calibration", "Calibration", VIcons.Gauge),
    LUXMETER("luxmeter", "Lux Meter", "Lux Meter", VIcons.Lux),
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

    lateinit var mstate: MeasureState
        private set
    var calSub by mutableStateOf("measure")
    var luxSub by mutableStateOf("measure")
    /** v0.6.0: a Lux Meter average on its way to Calibration > Estimate (lux, where it came from). */
    var estimateFromLux by mutableStateOf<Pair<Double, String>?>(null)
    val lux: LuxState get() = (application as VlpApp).lux
    var expSub by mutableStateOf("dashboard")
    lateinit var kb: KbState
        private set
    var kbSub by mutableStateOf("browse")
    var protSub by mutableStateOf("protocols")
    var sensorStatus by mutableStateOf("Not connected.")
    private var pendingStep: RunPlan.Step? = null
    private var lastRequest: SessionRequest? = null
    private var onOpened: ((String, String) -> Unit)? = null
    private var onPermitted: (() -> Unit)? = null
    var ble: BleSensor? = null
        private set

    private val sessionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        state.refreshRecords()
        val data = res.data
        val req = lastRequest
        val step = pendingStep
        pendingStep = null
        if (data == null) return@registerForActivityResult
        lastSessionReason = data.getStringExtra(SessionActivity.RESULT_REASON)
        if (data.getStringExtra(SessionActivity.RESULT_KIND) == SessionRequest.KIND_MEASUREMENT && req != null) {
            // v0.3.0: the reading form opens for the instrument readings. The
            // v0.2.0 session record is still saved (Experiments, Records).
            val rec = data.getStringExtra(SessionActivity.RESULT_RECORD)?.let { state.store().record(it) }
            openMeasurementForm(req, step, rec?.exposureS, lastSessionReason ?: "ended", rec?.id, rec?.ambientLux)
        }
    }

    /** Opens the reading form for a measurement light that has just ended (or none, from "Enter readings"). */
    fun openMeasurementForm(req: SessionRequest, step: RunPlan.Step?, exposureS: Double?, ended: String, legacyId: String?, sensorLux: Double?) {
        val t = MeasureModel.TARGETS.firstOrNull { it.id == req.target } ?: MeasureModel.TARGETS[3]
        val hw = if (req.hwBrightness < 0) null else req.hwBrightness
        val plan = mstate.plan
        val instrument = if (step != null && plan != null) plan.instrument else mstate.extras.instrument
        mstate.form = PendingForm(
            stimulus = mstate.stimulusFrom(t.key, req.custom, req.intensity, hw, exposureS?.let { Math.round(it * 10) / 10.0 }),
            geometry = if (step != null) mstate.geometry(step.distanceCm).copy(orientation = plan?.orientation?.ifBlank { null }) else mstate.geometry(),
            instrument = instrument, ended = ended, step = step, legacyRecordId = legacyId,
            sensorLux = if (instrument.type == "android-light-sensor") sensorLux else null,
        )
        section = Section.CALIBRATION
        if (step == null && calSub == "run") calSub = "measure"
    }

    fun startMeasurement(step: RunPlan.Step? = null) {
        var req = state.measurementRequest()
        val plan = mstate.plan
        if (step != null && plan != null) {
            val t = MeasureModel.target(step.target)!!
            req = req.copy(
                target = t.id, durationMs = plan.durationS * 1000.0,
                hwBrightness = if (plan.levelKind == "hardware") step.level else req.hwBrightness,
                intensity = (if (plan.levelKind == "software") step.level else plan.softwareIntensity).coerceIn(0.0, state.limit),
            )
        }
        pendingStep = step
        lastRequest = req
        startSession(req)
    }

    fun openFile(onText: (String, String) -> Unit) {
        onOpened = onText
        openLauncher.launch(arrayOf("*/*"))
    }

    private val openLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val cb = onOpened ?: return@registerForActivityResult
        onOpened = null
        if (uri == null) return@registerForActivityResult
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "file"
        val text = runCatching { contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } }.getOrNull() ?: return@registerForActivityResult
        cb(text, name)
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val cb = onPermitted
        onPermitted = null
        if (res.values.all { it }) cb?.invoke() else sensorStatus = "Bluetooth permission was not granted."
    }

    /** Connects to the optional sensor over Bluetooth, asking for the permissions first. */
    fun connectSensor() {
        val perms = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        val go = {
            val b = ble ?: BleSensor(this, { line -> onSensorLine(line) }, { sensorStatus = it }).also { ble = it }
            if (!b.available) sensorStatus = "This device has no Bluetooth Low Energy." else b.connect()
        }
        if (perms.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) go() else { onPermitted = go; permLauncher.launch(perms) }
    }

    fun onSensorLine(line: String) {
        val (p, _) = io.github.jalam1001.vlp.data.MeasureFiles.parsePackets(line)
        if (p.isNotEmpty()) mstate.sensorPackets = (mstate.sensorPackets + p).takeLast(200)
    }

    fun shareText(name: String, content: String, mime: String) {
        val dir = File(cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, name).apply { writeText(content) }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime; putExtra(Intent.EXTRA_STREAM, uri); putExtra(Intent.EXTRA_SUBJECT, name); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Export"))
    }

    fun saveText(name: String, content: String) {
        pendingSave = name to content
        saveLauncher.launch(name)
    }

    override fun onDestroy() {
        ble?.close()
        super.onDestroy()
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
        mstate = MeasureState((application as VlpApp).measureStore, MeasureState.builtins(this))
        kb = KbState(this)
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

    // ---------- v0.6.0: Lux Meter links ----------

    private fun luxAverage(): Double? = lux.averageLux().takeIf { it.isFinite() }?.let { Math.round(it * 10) / 10.0 }

    /** Puts the Lux Meter average into Calibration > Estimate without an instrument and opens it. */
    fun useLuxInEstimate() {
        val v = luxAverage() ?: return
        estimateFromLux = v to "From Lux Meter: average of ${LuxState.longTime(lux.coveredSeconds())}"
        section = Section.CALIBRATION
        calSub = "estimate"
    }

    /** Opens the existing reading form with the Lux Meter average filled in; nothing is saved until Save. */
    fun saveLuxAsMeasurement() {
        val v = luxAverage() ?: return
        val req = state.measurementRequest()
        val t = MeasureModel.TARGETS.firstOrNull { it.id == req.target } ?: MeasureModel.TARGETS[3]
        val hw = if (req.hwBrightness < 0) null else req.hwBrightness
        val time = LuxState.longTime(lux.coveredSeconds())
        mstate.form = PendingForm(
            stimulus = mstate.stimulusFrom(t.key, req.custom, req.intensity, hw, null),
            geometry = mstate.geometry(),
            instrument = Instrument("android-light-sensor", null, "light sensor (Lux Meter)", null, "uncalibrated", null, null),
            ended = "measured with the Lux Meter",
            sensorLux = v,
            notes = "Lux Meter, average of $time.",
            prefillNote = "Filled in from the Lux Meter: average of $time from this device's light sensor (uncalibrated). Check it and tap Save.",
        )
        section = Section.CALIBRATION
        calSub = "measure"
    }

    fun shareLuxRecording(name: String) {
        val f = lux.recordings.file(name) ?: return
        val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, f.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Share ${f.name}"))
    }

    /** Copies a recording to Download/VirtualLightPanel/LuxMeter; returns a line for the screen. */
    fun saveLuxRecording(name: String): String {
        val f = lux.recordings.file(name) ?: return "That recording is gone."
        return LuxRecordings.saveToDownloads(this, f)?.let { "Saved to $it" } ?: "The file could not be saved to Downloads."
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
                Section.LUXMETER -> LuxMeterScreen(this@MainActivity)
                Section.EXPERIMENTS -> ExperimentsScreen(this@MainActivity, state)
                Section.SETTINGS -> SettingsScreen(this@MainActivity, state)
            }
        }
    }
}
