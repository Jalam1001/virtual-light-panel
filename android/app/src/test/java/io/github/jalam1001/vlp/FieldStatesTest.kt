package io.github.jalam1001.vlp

import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.data.Kb
import io.github.jalam1001.vlp.data.MeasureFiles
import io.github.jalam1001.vlp.V051Parity.checkFeasibility
import io.github.jalam1001.vlp.V051Parity.checkHardware
import io.github.jalam1001.vlp.V051Parity.checkRecord
import io.github.jalam1001.vlp.V051Parity.strs
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.5.1: field states (reported, derived, not reported, source inaccessible,
 * not applicable, conflicting), spectral channels, study arms, completeness by
 * kind of study and the study-specific hardware assessment. The Kotlin model
 * must match the web model on features.synthetic.json (expected.json
 * "features") and give the PRD's acceptance results.
 */
class FieldStatesTest {
    private val fx = File(System.getProperty("vlp.kbfixtures") ?: "../../tests/fixtures/knowledge")
    private val specDir = File(System.getProperty("vlp.spec") ?: "../../data/schemas/knowledge")
    private val spec = Kb.Spec(JSONObject(File(specDir, "spec.json").readText()))
    private val exp = JSONObject(File(fx, "expected.json").readText())
    private val fe = exp.getJSONObject("features")
    private fun read(name: String) = File(fx, name).readText()

    private val demo = Kb.validateText(spec, read("knowledge.synthetic.json"), emptyList())
    private val lib = Kb.storeResult(emptyList(), demo.result!!)
    private val second = Kb.validateText(spec, read("second.synthetic.json"), lib)
    private val features = Kb.validateText(spec, read("features.synthetic.json"), lib)
    private val fi = Kb.buildIndex(spec, Kb.storeResult(lib, features.result!!))
    private val devs = MeasureFiles.import(read("devices.synthetic.json"), "devices.synthetic.json")
    private val fdevs = MeasureFiles.import(read("devices-features.synthetic.json"), "devices-features.synthetic.json")
    private val profiles = devs.profiles + fdevs.profiles
    private val caps = profiles.associate { it.id to Kb.deviceCapabilities(it, devs.measurements + fdevs.measurements) }
    private fun feas(rec: JSONObject, dev: String) = synchronized(VlpCore) { Kb.feasibility(VlpCore.feas, spec, rec, caps.getValue(dev), fi) }

    @Test
    fun featureRecordsMatchTheWebModel() {
        val v = fe.getJSONObject("validation")
        assertTrue(features.ok)
        assertEquals(v.getBoolean("ok"), features.ok)
        assertEquals(0, v.getJSONArray("errors").length()); assertEquals(0, features.errors.size)
        assertEquals(v.getJSONArray("warnings").length(), features.warnings.size)
        assertEquals(strs(fe.getJSONObject("index").getJSONArray("order")), fi.order)
        val ee = fe.getJSONObject("index").getJSONArray("edges")
        assertEquals((0 until ee.length()).map { ee.getJSONArray(it).let { a -> Kb.Edge(a.getString(0), a.getString(1), a.getString(2)) } }, fi.edges)
        val recs = fe.getJSONObject("records")
        for (id in recs.keys()) { checkRecord(spec, fi, id, recs.getJSONObject(id)); V051Parity.checkV052(spec, fi, id, recs.getJSONObject(id)) }
        val cats = fe.getJSONObject("categories")
        for (id in cats.keys()) assertEquals(id, cats.getString(id), Kb.protocolCategory(fi.records.getValue(id).rec))
        val rel = fe.getJSONObject("related")
        for (id in rel.keys()) {
            val e = rel.getJSONArray(id)
            assertEquals(id, (0 until e.length()).map { e.getJSONObject(it).let { o -> Kb.Related(o.getString("rel"), o.getString("dir"), o.getString("id")) } }, Kb.related(fi, id))
        }
        val s = fe.getJSONArray("search")
        for (i in 0 until s.length()) {
            val c = s.getJSONObject(i); val f = c.getJSONObject("f")
            assertEquals(c.getString("q"), strs(c.getJSONArray("ids")), Kb.search(fi, c.getString("q"), Kb.Filters(types = f.optJSONArray("types")?.let { strs(it) })))
        }
        val sm = fe.getJSONObject("summaries")
        for (id in sm.keys()) assertEquals(id, sm.getString(id), Kb.summaryMarkdown(fi, id))
        val labels = fe.getJSONObject("labels")
        val st = labels.getJSONObject("states")
        assertEquals(st.keys().asSequence().toList().sorted(), Kb.FIELD_STATE_LABEL.keys.sorted())
        for (k in st.keys()) assertEquals(st.getString(k), Kb.FIELD_STATE_LABEL[k])
        val pr = labels.getJSONObject("profiles"); for (k in pr.keys()) assertEquals(pr.getString(k), Kb.PROFILE_LABEL[k])
        val hw = labels.getJSONObject("hardware"); for (k in hw.keys()) assertEquals(hw.getString(k), Kb.HW_CLASS_LABEL[k])
        assertEquals(labels.getString("heading"), Kb.HW_HEADING)
        // v0.5.2 labels and mechanism status
        val es = labels.getJSONObject("exposure_sources")
        assertEquals(es.keys().asSequence().toList().sorted(), Kb.EXPOSURE_SOURCE_LABEL.keys.sorted())
        for (k in es.keys()) assertEquals(es.getString(k), Kb.EXPOSURE_SOURCE_LABEL[k])
        val ap = labels.getJSONObject("applicability")
        assertEquals(ap.keys().asSequence().toList().sorted(), Kb.SOURCE_APPLICABILITY_LABEL.keys.sorted())
        for (k in ap.keys()) assertEquals(ap.getString(k), Kb.SOURCE_APPLICABILITY_LABEL[k])
        val ms = labels.getJSONObject("mechanism_status")
        assertEquals(ms.keys().asSequence().toList().sorted(), Kb.MECHANISM_STATUS_LABEL.keys.sorted())
        for (k in ms.keys()) assertEquals(ms.getString(k), Kb.MECHANISM_STATUS_LABEL[k])
        val ifl = labels.getJSONArray("interaction_fields")
        assertEquals((0 until ifl.length()).map { ifl.getJSONArray(it).let { a -> a.getString(0) to a.getString(1) } }, Kb.INTERACTION_FIELDS)
        val mech = fe.getJSONObject("mechanisms")
        for (id in mech.keys()) {
            val w = mech.getJSONObject(id)
            assertEquals(id, if (w.isNull("status")) null else w.getString("status"), fi.records.getValue(id).rec.opt("status"))
            assertEquals(id, w.getString("text"), Kb.summaryMarkdown(fi, id))
        }
    }

    @Test
    fun feasibilityAndHardwareAssessmentMatchTheWebModel() {
        val ef = fe.getJSONObject("feasibility")
        assertEquals(ef.length(), profiles.size)
        for (p in profiles) {
            val res = ef.getJSONObject(p.id).getJSONObject("results")
            for (id in res.keys()) checkFeasibility("${p.id} $id", res.getJSONObject(id), feas(fi.records.getValue(id).rec, p.id))
        }
        val judge = { dev: String, rec: JSONObject -> if (caps.containsKey(dev)) feas(rec, dev).overall else null }
        val h = fe.getJSONObject("hardware")
        for (id in h.keys()) {
            checkHardware("$id judged", h.getJSONObject(id).getJSONArray("with_judge"), Kb.hardwareAssessment(fi, fi.records.getValue(id).rec, judge))
            checkHardware("$id unjudged", h.getJSONObject(id).getJSONArray("without_judge"), Kb.hardwareAssessment(fi, fi.records.getValue(id).rec))
        }
    }

    @Test
    fun demoRecordsKeepTheirMeaning() {
        // v0.5.0 data without a profile keeps the v0.5.0 completeness rule.
        val v = exp.getJSONObject("v051")
        val index = Kb.buildIndex(spec, Kb.storeResult(lib, second.result!!))
        for (id in v.keys()) checkRecord(spec, index, id, v.getJSONObject(id))
        for (id in index.order.filter { index.records.getValue(it).type == "protocols" }) {
            val c = Kb.recordCompleteness(index.records.getValue(id).rec)
            assertEquals(id, "legacy", c.kind)
        }
    }

    @Test
    fun prdAcceptanceCases() {
        val rec = { id: String -> fi.records.getValue(id).rec }
        // A broadband source with no single wavelength is not automatically incomplete.
        assertEquals("complete", Kb.recordCompleteness(rec("PRO-SYN-BROADBAND")).kind)
        assertEquals("not_applicable", Kb.fieldState(rec("PRO-SYN-BROADBAND").v("wavelength")))
        // A narrowband protocol without its amount stays insufficient.
        assertEquals(listOf("amount"), Kb.recordCompleteness(rec("PRO-SYN-NARROW")).missing.map { it.key })
        assertEquals("unverified", Kb.protocolCategory(rec("PRO-SYN-NARROW")))
        // A review is not one experimental arm.
        assertEquals("summary", Kb.protocolCategory(rec("PRO-SYN-REVIEW")))
        for (p in profiles) assertEquals("insufficient", feas(rec("PRO-SYN-REVIEW"), p.id).overall)
        // A red-only device cannot match a blue-plus-red protocol; an 850 nm source cannot match 670 nm.
        assertEquals("achievable", feas(rec("PRO-SYN-BLUERED"), "synthetic-validated-panel").overall)
        assertEquals("not_achievable", feas(rec("PRO-SYN-BLUERED"), "synthetic-red-only-panel").overall)
        assertEquals(Kb.NOT_MET, feas(rec("PRO-SYN-670"), "synthetic-850-panel").rows.first { it.kind == "wavelength" }.outcome)
        // An uncalibrated display is never achievable and never shown as physically compatible.
        for (id in fi.order.filter { fi.records.getValue(it).type == "protocols" }) assertFalse(id, feas(rec(id), "synthetic-unvalidated-panel").overall == "achievable")
        val judge = { dev: String, r: JSONObject -> if (caps.containsKey(dev)) feas(r, dev).overall else null }
        val groups = Kb.hardwareAssessment(fi, rec("REC-SYN-APP"), judge)
        val compatible = groups.firstOrNull { it.cls == "physically_compatible" }?.items?.map { it.hardware } ?: emptyList()
        assertEquals(listOf("HW-SYN-DISPLAY"), compatible)
        assertTrue(groups.first { it.cls == "candidate_unverified" }.items.any { it.hardware == "HW-SYN-UNCAL" && it.note != null })
        assertTrue(groups.first { it.cls == "candidate_unverified" }.items.any { it.hardware == "HW-SYN-RED-ONLY" && it.note != null })
        // Without measurements nothing is shown as physically compatible.
        assertTrue(Kb.hardwareAssessment(fi, rec("REC-SYN-APP")).none { it.cls == "physically_compatible" })
        // Clinical or high-risk records stay read-only even when complete.
        assertEquals("complete", Kb.recordCompleteness(rec("PRO-SYN-UVDOSE")).kind)
        assertTrue(Kb.readOnly(rec("PRO-SYN-UVDOSE")) && Kb.highRisk(rec("PRO-SYN-UVDOSE")))
        assertTrue(Kb.readOnly(rec("PRO-SYN-HEAT")))
        // Melanopic EDI reported: never achievable.
        for (p in profiles) assertFalse(feas(rec("PRO-SYN-BROADBAND"), p.id).overall == "achievable")
        // A conflicting reported value keeps its value and says so.
        assertEquals("conflicting", Kb.fieldState(rec("PRO-SYN-670").v("energy_density")))
        assertTrue(Kb.describeQuantity(rec("PRO-SYN-670").v("energy_density")).contains("conflicting or unresolved"))
        // Spectral irradiance is its own quantity, apart from broadband irradiance.
        assertEquals("reported", Kb.fieldState(rec("PRO-SYN-UVDOSE").v("spectral_irradiance")))
        assertEquals("absent", Kb.fieldState(rec("PRO-SYN-UVDOSE").v("melanopic_edi")))
    }

    private fun JSONObject.v(k: String): Any? = if (!has(k)) null else opt(k).takeIf { it != JSONObject.NULL }
    @Suppress("unused") private fun JSONArray.size() = length()
}
