package io.github.jalam1001.vlp

import io.github.jalam1001.vlp.data.Kb
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlin.math.abs
import kotlin.math.max

/**
 * v0.5.1 parity checks shared by the knowledge tests: field states,
 * completeness by kind of study, read-only, structured items, feasibility rows
 * (with channel labels and notes) and the study-specific hardware assessment,
 * each against what scripts/knowledge-expectations.mjs wrote from the web model.
 */
object V051Parity {
    fun strs(a: JSONArray) = (0 until a.length()).map { a.getString(it) }

    fun near(what: String, want: Any?, got: Double?) {
        if (want == null || want == JSONObject.NULL) { assertNull(what, got); return }
        val w = (want as Number).toDouble()
        assertNotNull(what, got)
        assertTrue("$what: $got vs $w", abs(got!! - w) <= 1e-9 * max(1.0, abs(w)))
    }

    /** The per-record facts (states, described quantities, completeness, read-only, structured items). */
    fun checkRecord(spec: Kb.Spec, index: Kb.Index, id: String, e: JSONObject) {
        val r = index.records.getValue(id)
        val rec = r.rec
        val qf = spec.types.getValue(r.type).fields.filter { it.type in listOf("quantity", "tquantity", "spd") }.map { it.name }
        val st = e.getJSONObject("states")
        assertEquals("$id states", st.length(), qf.size)
        for (k in qf) assertEquals("$id state $k", st.getString(k), Kb.fieldState(rec.v(k)))
        val ds = e.getJSONObject("described")
        assertEquals("$id described", ds.keys().asSequence().toList().sorted(), qf.filter { rec.has(it) }.sorted())
        for (k in ds.keys()) assertEquals("$id describe $k", ds.getString(k), Kb.describeQuantity(rec.v(k)))
        if (r.type == "protocols") {
            val c = Kb.recordCompleteness(rec)
            val ec = e.getJSONObject("completeness")
            assertEquals("$id profile", if (ec.isNull("profile")) null else ec.getString("profile"), c.profile)
            assertEquals("$id kind", ec.getString("kind"), c.kind)
            assertEquals("$id complete", ec.getBoolean("complete"), c.complete)
            assertEquals("$id missing", strs(ec.getJSONArray("missing")), c.missing.map { it.key })
            val eg = ec.getJSONArray("groups")
            assertEquals("$id groups", eg.length(), c.groups.size)
            for (i in 0 until eg.length()) {
                val g = eg.getJSONObject(i); val got = c.groups[i]
                assertEquals("$id group $i", g.getString("key"), got.key)
                assertEquals("$id group ${got.key} satisfied", g.getBoolean("satisfied"), got.satisfied)
                assertEquals("$id group ${got.key} n/a", g.getBoolean("not_applicable"), got.notApplicable)
                val ss = g.getJSONArray("states")
                assertEquals((0 until ss.length()).map { ss.getJSONArray(it).let { a -> Triple(a.getString(0), a.getString(1), a.getBoolean(2)) } }, got.states.map { Triple(it.field, it.state, it.value) })
            }
            assertEquals("$id legacy", e.getBoolean("legacy_complete"), Kb.legacyComplete(rec))
            assertEquals("$id summary", e.getBoolean("study_summary"), Kb.isStudySummary(rec))
        }
        if (r.type == "protocols" || r.type == "recommendations") assertEquals("$id read-only", e.getBoolean("read_only"), Kb.readOnly(rec))
        for (f in spec.types.getValue(r.type).fields.filter { it.type == "objects" }) {
            val key = "text_${f.name}"
            val arr = rec.v(f.name) as? JSONArray
            if (!e.has(key)) { assertTrue("$id $key", arr == null); continue }
            assertEquals("$id $key", strs(e.getJSONArray(key)), arr!!.objects().map { Kb.structText(index, f.struct!!, it) })
        }
    }

    /** v0.5.2: interaction groups and exposure-source rows of one record. */
    fun checkV052(spec: Kb.Spec, index: Kb.Index, id: String, e: JSONObject) {
        val rec = index.records.getValue(id).rec
        if (e.has("interactions")) {
            val want = e.getJSONArray("interactions")
            val got = Kb.interactionGroups(rec)
            assertEquals("$id interaction groups", want.length(), got.size)
            for (i in 0 until want.length()) {
                val w = want.getJSONObject(i); val g = got[i]
                assertEquals("$id interaction $i field", w.getString("field"), g.field)
                assertEquals("$id interaction $i label", w.getString("label"), g.label)
                assertEquals("$id interaction ${g.field} items", strs(w.getJSONArray("items")), g.items.map { Kb.structText(index, "interaction", it) })
            }
        }
        val src = e.getJSONArray("exposure_sources")
        val gotSrc = Kb.exposureSources(spec, rec)
        assertEquals("$id exposure sources", src.length(), gotSrc.size)
        for (i in 0 until src.length()) {
            val w = src.getJSONArray(i)
            assertEquals("$id exposure source $i", w.getString(0), gotSrc[i].v("source"))
            assertEquals("$id exposure source $i applicability", w.getString(1), gotSrc[i].v("applicability"))
        }
        assertEquals("$id display cannot reproduce", e.getBoolean("display_cannot_reproduce"), Kb.displayCannotReproduce(rec))
    }

    fun checkFeasibility(what: String, want: JSONObject, got: Kb.Feasibility) {
        assertEquals("$what overall", want.getString("overall"), got.overall)
        assertEquals("$what missing", strs(want.getJSONArray("missing")), got.missing)
        assertEquals("$what hardware", want.getInt("hardware"), got.hardware.size)
        assertEquals("$what notes", strs(want.getJSONArray("notes")), got.notes)
        assertEquals("$what synthetic", want.getBoolean("synthetic"), got.synthetic)
        val rows = want.getJSONArray("rows")
        assertEquals("$what rows", rows.length(), got.rows.size)
        for (i in 0 until rows.length()) {
            val w = rows.getJSONObject(i); val g = got.rows[i]
            assertEquals("$what row $i", w.getString("kind"), g.kind)
            assertEquals("$what row $i label", w.getString("label"), g.label)
            assertEquals("$what ${g.label} outcome", w.getInt("outcome"), g.outcome)
            near("$what ${g.label} lo", w.opt("lo"), g.lo)
            near("$what ${g.label} hi", w.opt("hi"), g.hi)
        }
    }

    fun checkHardware(what: String, want: JSONArray, got: List<Kb.HwGroup>) {
        assertEquals("$what groups", want.length(), got.size)
        for (i in 0 until want.length()) {
            val w = want.getJSONObject(i); val g = got[i]
            assertEquals("$what group $i", w.getString("class"), g.cls)
            assertEquals("$what group $i label", w.getString("label"), g.label)
            val items = w.getJSONArray("items")
            assertEquals("$what ${g.cls} items", items.length(), g.items.size)
            for (j in 0 until items.length()) {
                val wi = items.getJSONObject(j); val gi = g.items[j]
                assertEquals(wi.getString("hardware"), gi.hardware)
                assertEquals(wi.getString("name"), gi.name)
                assertEquals(if (wi.isNull("kind")) null else wi.getString("kind"), gi.kind)
                assertEquals(if (wi.isNull("stored_class")) null else wi.getString("stored_class"), gi.storedClass)
                assertEquals(wi.getString("shown_class"), gi.shownClass)
                val ps = wi.getJSONArray("protocols")
                assertEquals((0 until ps.length()).map { ps.getJSONObject(it).let { p -> Kb.HwProto(p.getString("id"), p.getString("title")) } }, gi.protocols)
                assertEquals(wi.getString("reason"), gi.reason)
                assertEquals(if (wi.isNull("measurement")) null else wi.getString("measurement"), gi.measurement)
                assertEquals(if (wi.isNull("note")) null else wi.getString("note"), gi.note)
            }
        }
    }
}

private fun JSONObject.v(k: String): Any? = if (!has(k)) null else opt(k).takeIf { it != JSONObject.NULL }
private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { opt(it) as? JSONObject }
