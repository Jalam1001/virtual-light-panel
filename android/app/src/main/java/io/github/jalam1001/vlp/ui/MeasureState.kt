package io.github.jalam1001.vlp.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jalam1001.vlp.BuildConfig
import io.github.jalam1001.vlp.data.DeviceProfile
import io.github.jalam1001.vlp.data.Instrument
import io.github.jalam1001.vlp.data.MAs7341
import io.github.jalam1001.vlp.data.MReading
import io.github.jalam1001.vlp.data.MSpectrum
import io.github.jalam1001.vlp.data.MeasureFiles
import io.github.jalam1001.vlp.data.MeasureModel
import io.github.jalam1001.vlp.data.MeasureStore
import io.github.jalam1001.vlp.data.Measurement
import io.github.jalam1001.vlp.data.Environment
import io.github.jalam1001.vlp.data.Geometry
import io.github.jalam1001.vlp.data.Profiles
import io.github.jalam1001.vlp.data.RunPlan
import io.github.jalam1001.vlp.data.Stimulus
import org.json.JSONObject
import java.time.Instant

/** Settings of the v0.3.0 measurement mode that the v0.2.0 MeasureConfig doesn't hold. */
data class MeasureExtras(
    val profileId: String = "samsung-galaxy-tab-a9-plus",
    val distanceCm: Double? = 20.0,
    val orientation: String = "detector facing screen centre, normal incidence",
    val angleDeg: Double? = 0.0,
    val instrument: Instrument = Instrument("lux-meter", null, null, null, "unknown", null, null),
) {
    fun toJson(): JSONObject = JSONObject().put("profile_id", profileId).put("distance_cm", distanceCm ?: JSONObject.NULL)
        .put("orientation", orientation).put("angle_deg", angleDeg ?: JSONObject.NULL).put("instrument", instrument.toJson())

    companion object {
        fun from(o: JSONObject?): MeasureExtras {
            if (o == null) return MeasureExtras()
            val (m, _) = Measurement.normalize(JSONObject().put("instrument", o.optJSONObject("instrument") ?: JSONObject()))
            return MeasureExtras(
                o.optString("profile_id", "samsung-galaxy-tab-a9-plus"),
                if (o.isNull("distance_cm")) null else o.optDouble("distance_cm").takeIf { it.isFinite() },
                o.optString("orientation", "detector facing screen centre, normal incidence"),
                if (o.isNull("angle_deg")) null else o.optDouble("angle_deg").takeIf { it.isFinite() },
                m.instrument,
            )
        }
    }
}

/** A reading form being filled after a measurement light (or opened directly). */
data class PendingForm(
    val stimulus: Stimulus,
    val geometry: Geometry,
    val instrument: Instrument,
    val ended: String,
    val step: RunPlan.Step? = null,
    val as7341: MAs7341? = null,
    val sensorLux: Double? = null,
    val legacyRecordId: String? = null,
    val entry: String = "manual",
    /** v0.6.0: notes and a line shown at the top when the Lux Meter filled the form in. */
    val notes: String = "",
    val prefillNote: String? = null,
)

/** Device profiles, measurements, the run plan and the reading form. */
class MeasureState(private val ms: MeasureStore, private val builtins: List<DeviceProfile>) {
    var measurements by mutableStateOf(ms.measurements())
        private set
    var profiles by mutableStateOf(emptyList<DeviceProfile>())
        private set
    var extras by mutableStateOf(MeasureExtras.from(ms.config()))
        private set
    var plan by mutableStateOf(ms.plan())
        private set
    var form by mutableStateOf<PendingForm?>(null)
    var lastSavedId by mutableStateOf<String?>(null)
        private set
    var sensorPackets by mutableStateOf(emptyList<MeasureFiles.Packet>())
    var message by mutableStateOf("")

    init { reloadProfiles() }

    /** Re-reads everything from storage (after Erase all). */
    fun reload() {
        measurements = ms.measurements(); extras = MeasureExtras.from(ms.config()); plan = ms.plan(); form = null; sensorPackets = emptyList(); message = ""
        reloadProfiles()
    }

    private fun reloadProfiles() {
        val byId = LinkedHashMap<String, DeviceProfile>()
        builtins.forEach { byId[it.id] = it }
        ms.profiles().forEach { p -> byId[p.id] = p.copy(builtin = builtins.any { it.id == p.id }) }
        measurements.forEach { m -> if (m.profileId.isNotEmpty() && m.profileId !in byId) byId[m.profileId] = DeviceProfile.placeholder(m.profileId, m.synthetic) }
        profiles = byId.values.toList()
        if (profiles.none { it.id == extras.profileId } && profiles.isNotEmpty()) extras = extras.copy(profileId = profiles[0].id)
    }

    fun profile(id: String): DeviceProfile? = profiles.firstOrNull { it.id == id }

    fun updateExtras(f: (MeasureExtras) -> MeasureExtras) {
        extras = f(extras).let { e ->
            val t = e.instrument.type
            if (t == "as7341" || t == "android-light-sensor") e.copy(instrument = e.instrument.copy(calibrationStatus = "uncalibrated")) else e
        }
        ms.saveConfig(extras.toJson())
    }

    private fun persistProfiles() {
        ms.saveProfiles(profiles.filter { p -> !p.builtin || builtins.firstOrNull { it.id == p.id } != p.copy(builtin = true) })
    }

    fun saveProfile(p: DeviceProfile): String? {
        val st = Profiles.status(p, measurements)
        if (p.calStatus == "validated" && (st.genuine == 0 || p.validatedBy.isNullOrBlank() || p.method.isNullOrBlank() || p.validatedAt.isNullOrBlank()))
            return "Validated needs genuine measurements, who validated it, the date and the method."
        val vals = p.display.values + p.optical.values + p.brightnessControl
        if (vals.any { it.provenance != "unavailable" && (it.value == null || it.source.isNullOrBlank()) }) return "A value other than Unavailable needs both the value and its source."
        profiles = profiles.map { if (it.id == p.id) p else it }
        persistProfiles()
        return null
    }

    fun addProfile(make: String, model: String, kind: String): String {
        var id = DeviceProfile.slug("$make $model").ifEmpty { MeasureModel.uid("dev") }
        while (profile(id) != null) id += "-2"
        profiles = profiles + DeviceProfile.from(JSONObject().put("id", id).put("manufacturer", make).put("model", model).put("kind", kind).put("role", "Added by the user"))
        persistProfiles()
        return id
    }

    fun deleteProfile(id: String): String? {
        val p = profile(id) ?: return null
        if (p.builtin) return "Built-in devices can't be deleted."
        if (measurements.any { it.profileId == id }) return "This device has measurements. Delete them first."
        profiles = profiles.filter { it.id != id }
        persistProfiles()
        return null
    }

    fun stimulusFrom(target: String, custom: List<Int>, intensity: Double, hw: Double?, durationS: Double?): Stimulus {
        val t = MeasureModel.target(target) ?: MeasureModel.target("white")!!
        return Stimulus(t.key, t.rgb ?: custom, intensity, hw, if (hw == null) "unknown" else "android-window", durationS)
    }

    fun geometry(distance: Double? = extras.distanceCm) = Geometry(distance, extras.orientation.ifBlank { null }, extras.angleDeg, null)

    /** Saves the form. Returns an error message or null. */
    fun saveForm(readings: List<MReading>, spectrum: MSpectrum?, room: String?, ambient: Double?, temp: Double?, hum: Double?, notes: String, appVersion: String = BuildConfig.VERSION_NAME): String? {
        val f = form ?: return "No form open."
        if (readings.isEmpty() && spectrum == null && f.as7341 == null) return "Enter at least one reading, attach a spectrum or sensor counts."
        val pid = f.step?.let { plan?.profileId } ?: extras.profileId
        if (pid.isBlank()) return "Choose a device first."
        val now = Instant.now().toString()
        val m = Measurement(
            MeasureModel.uid("m"), pid, now, false, "android", appVersion, f.stimulus, f.geometry, f.instrument,
            Environment(now, room?.ifBlank { null }, ambient, temp, hum), readings, spectrum, f.as7341,
            listOf(notes, if (f.ended != "completed") "Light ${f.ended}." else "", f.legacyRecordId?.let { "Session record $it." } ?: "").filter { it.isNotBlank() }.joinToString(" "),
            f.entry, null,
        )
        measurements = listOf(m) + measurements
        ms.saveMeasurements(measurements)
        f.step?.let { s -> plan?.let { p -> plan = p.copy(done = p.done + (s.key to m.id)); ms.savePlan(plan) } }
        lastSavedId = m.id
        form = null
        reloadProfiles()
        return null
    }

    fun deleteMeasurement(id: String) {
        measurements = measurements.filter { it.id != id }
        ms.saveMeasurements(measurements)
    }

    fun createPlan(p: RunPlan) { plan = p; ms.savePlan(p) }
    fun discardPlan() { plan = null; ms.savePlan(null) }

    data class Merge(val added: Int, val skipped: Int)

    fun merge(r: MeasureFiles.ImportResult): Merge {
        var added = 0; var skipped = 0
        val have = measurements.map { it.id }.toMutableSet()
        val fresh = mutableListOf<Measurement>()
        for (m in r.measurements) { if (m.id in have) skipped++ else { fresh += m; have += m.id; added++ } }
        measurements = fresh.reversed() + measurements
        val newProfiles = r.profiles.filter { p -> profile(p.id) == null }
        if (newProfiles.isNotEmpty()) { profiles = profiles + newProfiles; persistProfiles() }
        ms.saveMeasurements(measurements)
        reloadProfiles()
        return Merge(added, skipped)
    }

    fun loadFixtures(ctx: Context): Merge {
        val text = ctx.assets.open("fixtures/measurements.synthetic.json").bufferedReader().readText()
        return merge(MeasureFiles.import(text, "measurements.synthetic.json"))
    }

    fun removeFixtures() {
        measurements = measurements.filter { !it.synthetic }
        ms.saveMeasurements(measurements)
        profiles = profiles.filter { !it.isSynthetic }
        persistProfiles()
        reloadProfiles()
    }

    companion object {
        fun builtins(ctx: Context): List<DeviceProfile> = runCatching {
            ctx.assets.list("devices").orEmpty().sorted().map { f -> DeviceProfile.from(JSONObject(ctx.assets.open("devices/$f").bufferedReader().readText()), builtin = true) }
                .sortedByDescending { it.role.startsWith("Primary") }
        }.getOrDefault(emptyList())

        fun calcTexts(ctx: Context): JSONObject = runCatching { JSONObject(ctx.assets.open("sci/schemas/calc-status.json").bufferedReader().readText()) }.getOrDefault(JSONObject())
    }
}
