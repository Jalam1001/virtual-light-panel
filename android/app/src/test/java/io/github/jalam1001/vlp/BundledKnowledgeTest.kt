package io.github.jalam1001.vlp

import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.data.DeviceProfile
import io.github.jalam1001.vlp.data.Kb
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
 * v0.5.0: the bundled scientific library (data/knowledge/library.json) in the
 * Kotlin model must give exactly what the web model gives:
 * tests/fixtures/knowledge/bundled-expected.json, written by
 * scripts/knowledge-expectations.mjs from web/js/knowledge.js and the WASM core.
 */
class BundledKnowledgeTest {
    private val fx = File(System.getProperty("vlp.kbfixtures") ?: "../../tests/fixtures/knowledge")
    private val specDir = File(System.getProperty("vlp.spec") ?: "../../data/schemas/knowledge")
    private val root = specDir.parentFile.parentFile.parentFile
    private val spec = Kb.Spec(JSONObject(File(specDir, "spec.json").readText()))
    private val exp = JSONObject(File(fx, "bundled-expected.json").readText())
    private val devIds = listOf("generic-monitor", "oneplus-8-pro", "samsung-galaxy-s26", "samsung-galaxy-tab-a9-plus")

    private fun strs(a: JSONArray) = (0 until a.length()).map { a.getString(it) }
    private fun issues(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }.map { Kb.Issue(it.getString("code"), it.getString("path"), if (it.isNull("id")) null else it.getString("id"), if (it.has("detail")) it.getString("detail") else null) }
    private fun near(what: String, want: Any?, got: Double?) {
        if (want == null || want == JSONObject.NULL) { assertNull(what, got); return }
        val w = (want as Number).toDouble()
        assertNotNull(what, got)
        assertTrue("$what: $got vs $w", abs(got!! - w) <= 1e-9 * max(1.0, abs(w)))
    }

    private val lib: List<JSONObject>
    init {
        var l = emptyList<JSONObject>()
        val files = strs(JSONObject(File(root, "data/knowledge/library.json").readText()).getJSONArray("datasets"))
        val ed = exp.getJSONArray("datasets")
        assertEquals(ed.length(), files.size)
        files.forEachIndexed { i, f ->
            val v = Kb.validateText(spec, File(root, "data/knowledge/datasets/$f").readText(), l, devIds)
            val e = ed.getJSONObject(i)
            assertEquals(f, e.getString("file"))
            assertEquals("$f ok", e.getBoolean("ok"), v.ok)
            assertEquals("$f errors", issues(e.getJSONArray("errors")), v.errors)
            assertEquals("$f warnings", issues(e.getJSONArray("warnings")), v.warnings)
            if (v.ok) l = Kb.storeResult(l, v.result!!)
        }
        lib = l
    }
    private val index = Kb.buildIndex(spec, lib)

    @Test
    fun bundledDatasetsValidateAndAreGenuine() {
        assertTrue(lib.isNotEmpty())
        for (d in lib) assertFalse(d.getJSONObject("dataset").optBoolean("synthetic"))
        for (id in index.order) {
            val r = index.records.getValue(id)
            assertFalse(id, r.synthetic)
            assertFalse(id, id.contains("-SYN-"))
        }
    }

    @Test
    fun searchRelationsGraphAndCategoriesMatchTheWebModel() {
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
            assertEquals(id, (0 until e.length()).map { e.getJSONObject(it).let { o -> Kb.Related(o.getString("rel"), o.getString("dir"), o.getString("id")) } }, Kb.related(index, id))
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
    fun feasibilityOnTheBundledDeviceProfilesMatchesTheWebModel() {
        val ef = exp.getJSONObject("feasibility")
        assertEquals(devIds.size, ef.length())
        for (d in devIds) {
            val p = DeviceProfile.from(JSONObject(File(root, "calibration/devices/$d.json").readText()), builtin = true)
            val cap = Kb.deviceCapabilities(p, emptyList())
            val res = ef.getJSONObject(p.id).getJSONObject("results")
            for (id in res.keys()) {
                val want = res.getJSONObject(id)
                val got = synchronized(VlpCore) { Kb.feasibility(VlpCore.feas, spec, index.records.getValue(id).rec, cap, index) }
                assertEquals("$d $id overall", want.getString("overall"), got.overall)
                assertEquals("$d $id missing", strs(want.getJSONArray("missing")), got.missing)
                assertEquals("$d $id hardware", want.getInt("hardware"), got.hardware.size)
                val rows = want.getJSONArray("rows")
                assertEquals("$d $id rows", rows.length(), got.rows.size)
                for (i in 0 until rows.length()) {
                    val w = rows.getJSONObject(i); val g = got.rows[i]
                    assertEquals("$d $id row $i", w.getString("kind"), g.kind)
                    assertEquals("$d $id ${g.kind} outcome", w.getInt("outcome"), g.outcome)
                    near("$d $id ${g.kind} lo", w.opt("lo"), g.lo)
                    near("$d $id ${g.kind} hi", w.opt("hi"), g.hi)
                }
            }
        }
    }

    @Test
    fun referencesAndSummariesMatchTheWebModel() {
        val e = exp.getJSONObject("exports")
        val pubs = Kb.search(index, "", Kb.Filters(types = listOf("publications")))
        assertEquals(e.getString("bibtex"), Kb.exportReferences(index, pubs, "bibtex"))
        assertEquals(e.getString("ris"), Kb.exportReferences(index, pubs, "ris"))
        assertEquals(e.getString("text"), Kb.exportReferences(index, pubs, "text"))
        assertEquals(Kb.canonical(e.getJSONArray("csl")), Kb.canonical(JSONArray(Kb.exportReferences(index, pubs, "csl"))))
        val sm = exp.getJSONObject("summaries")
        for (id in sm.keys()) assertEquals(id, sm.getString(id), Kb.summaryMarkdown(index, id))
    }
}
