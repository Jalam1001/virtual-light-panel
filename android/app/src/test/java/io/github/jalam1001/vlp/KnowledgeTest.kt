package io.github.jalam1001.vlp

import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.data.DeviceProfile
import io.github.jalam1001.vlp.data.Kb
import io.github.jalam1001.vlp.data.MeasureFiles
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * The Kotlin knowledge model with the real core (host build of libvlp_core,
 * through the same JNI entry points as the APK) must give exactly what the web
 * model gives on the SYNTHETIC knowledge fixtures:
 * tests/fixtures/knowledge/expected.json, written by
 * scripts/knowledge-expectations.mjs from web/js/knowledge.js.
 */
class KnowledgeTest {
    private val fx = File(System.getProperty("vlp.kbfixtures") ?: "../../tests/fixtures/knowledge")
    private val specDir = File(System.getProperty("vlp.spec") ?: "../../data/schemas/knowledge")
    private val root = specDir.parentFile.parentFile.parentFile
    private val spec = Kb.Spec(JSONObject(File(specDir, "spec.json").readText()))
    private val exp = JSONObject(File(fx, "expected.json").readText())
    private fun read(name: String) = File(fx, name).readText()

    private fun issues(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }.map { Kb.Issue(it.getString("code"), it.getString("path"), if (it.isNull("id")) null else it.getString("id"), if (it.has("detail")) it.getString("detail") else null) }
    private fun checkBrief(what: String, e: JSONObject, v: Kb.Validation) {
        assertEquals("$what ok", e.getBoolean("ok"), v.ok)
        assertEquals("$what action", e.getString("action"), v.action)
        assertEquals("$what errors", issues(e.getJSONArray("errors")), v.errors)
        assertEquals("$what warnings", issues(e.getJSONArray("warnings")), v.warnings)
    }
    private fun strs(a: JSONArray) = (0 until a.length()).map { a.getString(it) }
    private fun near(what: String, want: Any?, got: Double?) {
        if (want == null || want == JSONObject.NULL) { assertNull(what, got); return }
        val w = (want as Number).toDouble()
        assertNotNull(what, got)
        assertTrue("$what: $got vs $w", abs(got!! - w) <= 1e-9 * max(1.0, abs(w)))
    }

    private val demo = Kb.validateText(spec, read("knowledge.synthetic.json"), emptyList())
    private val lib = Kb.storeResult(emptyList(), demo.result!!)
    private val second = Kb.validateText(spec, read("second.synthetic.json"), lib)
    private val libTwo = Kb.storeResult(lib, second.result!!)
    private val index = Kb.buildIndex(spec, libTwo)

    @Test
    fun validationMatchesTheWebModel() {
        val v = exp.getJSONObject("validation")
        checkBrief("demo", v.getJSONObject("demo"), demo)
        val patch = Kb.validateText(spec, read("patch.synthetic.json"), lib)
        checkBrief("patch", v.getJSONObject("patch"), patch)
        checkBrief("second", v.getJSONObject("second"), second)
        checkBrief("reimport", v.getJSONObject("reimport"), Kb.validateText(spec, read("knowledge.synthetic.json"), lib))
        checkBrief("patch twice", v.getJSONObject("patch_twice"), Kb.validateText(spec, read("patch.synthetic.json"), Kb.storeResult(lib, patch.result!!)))
        checkBrief("not json", v.getJSONObject("not_json"), Kb.validateText(spec, "{ not json", lib))
        val counts = v.getJSONObject("patched_counts")
        for (t in spec.order) assertEquals(t, counts.getInt(t), (patch.result!!.opt(t) as? JSONArray)?.length() ?: 0)
        assertEquals(v.getString("patched_version"), Kb.dsVersion(patch.result!!))
        val tpl = v.getJSONObject("templates")
        for (t in tpl.keys()) {
            val got = Kb.validateText(spec, File(root, "data/templates/$t.template.json").readText(), emptyList()).errors.map { it.code }.distinct()
            assertEquals("template $t", strs(tpl.getJSONArray(t)), got)
        }
        val cases = JSONObject(read("invalid-cases.json")).getJSONArray("cases")
        val ei = v.getJSONArray("invalid")
        assertEquals(ei.length(), cases.length())
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            checkBrief(c.getString("name"), ei.getJSONObject(i), Kb.validateIn(spec, c.get("dataset"), lib))
        }
        assertEquals(issues(v.getJSONArray("remove_refused")), Kb.removeDataset(spec, libTwo, "synthetic-demo").errors)
        assertEquals(v.getBoolean("remove_ok"), Kb.removeDataset(spec, libTwo, "synthetic-second").ok)
        val r = Kb.restore(spec, Kb.backup(libTwo, "0.4.0", "test").toString())
        val er = v.getJSONObject("restore")
        assertEquals(er.getBoolean("ok"), r.ok)
        assertEquals(strs(er.getJSONArray("datasets")), r.library!!.map { "${Kb.dsId(it)}@${Kb.dsVersion(it)}" })
        assertEquals(Kb.canonical(libTwo), Kb.canonical(r.library))
    }

    @Test
    fun searchRelationsAndGraphMatchTheWebModel() {
        assertEquals(strs(exp.getJSONObject("index").getJSONArray("order")), index.order)
        assertEquals(exp.getJSONObject("index").getInt("edges"), index.edges.size)
        val s = exp.getJSONArray("search")
        for (i in 0 until s.length()) {
            val c = s.getJSONObject(i)
            val f = c.getJSONObject("f")
            val filters = Kb.Filters(
                types = f.optJSONArray("types")?.let { strs(it) }, region = f.optString("region").ifEmpty { null }, evidence = f.optString("evidence").ifEmpty { null },
                verification = f.optString("verification").ifEmpty { null }, objective = f.optString("objective").ifEmpty { null }, mode = f.optString("mode").ifEmpty { null },
                system = f.optString("system").ifEmpty { null }, synthetic = if (f.has("synthetic")) f.getBoolean("synthetic") else null,
            )
            assertEquals("search '${c.getString("q")}' $f", strs(c.getJSONArray("ids")), Kb.search(index, c.getString("q"), filters))
        }
        val rel = exp.getJSONObject("related")
        for (id in rel.keys()) {
            val e = rel.getJSONArray(id)
            val got = Kb.related(index, id)
            assertEquals(id, (0 until e.length()).map { e.getJSONObject(it).let { o -> Kb.Related(o.getString("rel"), o.getString("dir"), o.getString("id")) } }, got)
            val n = exp.getJSONObject("nodes").getJSONObject(id)
            assertEquals(Kb.NodeInfo(n.getString("id"), n.getString("kind"), n.getString("title"), n.getBoolean("synthetic")), Kb.nodeInfo(index, id))
        }
        val g = exp.getJSONArray("graph")
        for (i in 0 until g.length()) {
            val c = g.getJSONObject(i)
            val got = Kb.graph(index, c.getString("center"), c.getInt("depth"), c.optJSONArray("groups")?.let { strs(it) })
            val en = c.getJSONArray("nodes"); val ee = c.getJSONArray("edges")
            assertEquals("graph $i nodes", (0 until en.length()).map { en.getJSONArray(it).let { a -> a.getString(0) to a.getInt(1) } }, got.nodes.map { it.info.id to it.distance })
            assertEquals("graph $i edges", (0 until ee.length()).map { ee.getJSONArray(it).let { a -> Kb.Edge(a.getString(0), a.getString(1), a.getString(2)) } }, got.edges)
            assertEquals(c.getInt("truncated"), got.truncated)
        }
        val regions = exp.getJSONObject("regions")
        for (code in regions.keys()) {
            val e = regions.getJSONObject(code)
            val got = Kb.regionSummary(index, code)
            for (t in spec.order) assertEquals("$code $t", strs(e.getJSONArray(t)), got[t])
        }
        val modes = exp.getJSONObject("modes")
        for (m in modes.keys()) {
            val got = Kb.modeLinks(index, m)
            assertEquals(m, strs(modes.getJSONObject(m).getJSONArray("all")), got.all)
            assertEquals(m, strs(modes.getJSONObject(m).getJSONArray("reviewedRecommendations")), got.reviewedRecommendations)
        }
        val cats = exp.getJSONObject("categories")
        for (id in cats.keys()) {
            val r = index.records.getValue(id)
            val e = cats.getJSONObject(id)
            assertEquals(id, e.getString("category"), if (r.type == "protocols") Kb.protocolCategory(r.rec) else Kb.recommendationCategory(r.rec))
            assertEquals(id, e.getBoolean("high_risk"), Kb.highRisk(r.rec))
        }
    }

    @Test
    fun feasibilityMatchesTheWebModel() {
        val devs = MeasureFiles.import(read("devices.synthetic.json"), "devices.synthetic.json")
        val real = listOf("oneplus-8-pro", "samsung-galaxy-tab-a9-plus").map { DeviceProfile.from(JSONObject(File(root, "calibration/devices/$it.json").readText()), builtin = true) }
        val ef = exp.getJSONObject("feasibility")
        val profiles = devs.profiles + real
        assertEquals(ef.length(), profiles.size)
        for (p in profiles) {
            val e = ef.getJSONObject(p.id)
            val cap = Kb.deviceCapabilities(p, devs.measurements)
            val ec = e.getJSONObject("capabilities")
            assertEquals("${p.id} peaks", ec.getJSONObject("wavelength").getInt("status"), cap.wavelengthStatus)
            assertEquals(ec.getJSONObject("wavelength").getJSONArray("peaks").let { a -> (0 until a.length()).map { a.getDouble(it) } }, cap.peaks)
            for ((k, c) in listOf("irradiance" to cap.irradiance, "illuminance" to cap.illuminance, "luminance" to cap.luminance, "area" to cap.area)) {
                assertEquals("${p.id} $k status", ec.getJSONObject(k).getInt("status"), c.status)
                near("${p.id} $k max", ec.getJSONObject(k).opt("max"), c.max)
            }
            assertEquals(ec.getJSONObject("distance").getInt("status"), cap.distanceStatus)
            assertEquals(ec.getJSONObject("distance").getJSONArray("distances").let { a -> (0 until a.length()).map { a.getDouble(it) } }, cap.distances)
            assertEquals(ec.getJSONObject("spd").getInt("status"), cap.spdStatus)
            assertEquals(ec.getBoolean("synthetic"), cap.synthetic)
            val res = e.getJSONObject("results")
            for (id in res.keys()) {
                val want = res.getJSONObject(id)
                val got = synchronized(VlpCore) { Kb.feasibility(VlpCore.feas, spec, index.records.getValue(id).rec, cap, index) }
                assertEquals("${p.id} $id overall", want.getString("overall"), got.overall)
                assertEquals("${p.id} $id missing", strs(want.getJSONArray("missing")), got.missing)
                assertEquals("${p.id} $id hardware", want.getInt("hardware"), got.hardware.size)
                assertEquals(want.getBoolean("synthetic"), got.synthetic)
                val rows = want.getJSONArray("rows")
                assertEquals("${p.id} $id rows", rows.length(), got.rows.size)
                for (i in 0 until rows.length()) {
                    val w = rows.getJSONObject(i); val g = got.rows[i]
                    assertEquals("${p.id} $id row $i", w.getString("kind"), g.kind)
                    assertEquals("${p.id} $id ${g.kind} outcome", w.getInt("outcome"), g.outcome)
                    near("${p.id} $id ${g.kind} lo", w.opt("lo"), g.lo)
                    near("${p.id} $id ${g.kind} hi", w.opt("hi"), g.hi)
                }
            }
        }
    }

    @Test
    fun exportsMatchTheWebModel() {
        val e = exp.getJSONObject("exports")
        val pubs = Kb.search(index, "", Kb.Filters(types = listOf("publications")))
        assertEquals(e.getString("bibtex"), Kb.exportReferences(index, pubs, "bibtex"))
        assertEquals(e.getString("ris"), Kb.exportReferences(index, pubs, "ris"))
        assertEquals(e.getString("text"), Kb.exportReferences(index, pubs, "text"))
        assertEquals(Kb.canonical(e.getJSONArray("csl")), Kb.canonical(JSONArray(Kb.exportReferences(index, pubs, "csl"))))
        val sm = exp.getJSONObject("summaries")
        for (id in sm.keys()) assertEquals(id, sm.getString(id), Kb.summaryMarkdown(index, id))
        assertEquals(exp.getJSONObject("links").getString("deep"), Kb.deepLink("PUB-SYN-A"))
    }

    @Test
    fun bundledLibraryIsListedAndSyntheticRecordsAreLabelled() {
        val l = JSONObject(File(root, "data/knowledge/library.json").readText())
        assertEquals(Kb.LIBRARY_SCHEMA, l.getString("schema"))
        assertEquals(listOf("light-biology.json"), strs(l.getJSONArray("datasets")))
        for (id in index.order) {
            val r = index.records.getValue(id)
            if (r.dataset == Kb.BUILTIN_DATASET) { assertFalse(r.synthetic); continue }
            assertTrue(id, r.synthetic && id.contains("-SYN-") && r.title.startsWith("SYNTHETIC"))
        }
    }
}
