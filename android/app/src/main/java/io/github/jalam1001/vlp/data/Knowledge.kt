package io.github.jalam1001.vlp.data

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.text.Normalizer

/**
 * Scientific knowledge and protocol model (v0.4.0), the Android twin of
 * web/js/knowledge.js: validation, library, search, relationships, graph,
 * protocol categories, feasibility and exports, all driven by
 * data/schemas/knowledge/spec.json. The unit tests check this file against
 * tests/fixtures/knowledge/expected.json, written from the web model, so the
 * two apps accept, reject, find and relate exactly the same records.
 *
 * No scientific content lives here. Records come from datasets supplied
 * separately; the only bundled records are the three principal health
 * objectives the PRD defines.
 */

// ---------- JSON helpers with JavaScript semantics ----------

/** A value as JavaScript sees it: null for missing or JSON null. */
internal fun JSONObject.v(k: String): Any? = if (!has(k)) null else opt(k).takeIf { it != JSONObject.NULL }
internal fun JSONObject.present(k: String): Boolean = has(k) && opt(k) != JSONObject.NULL
internal fun isNum(x: Any?): Boolean = x is Number && x.toDouble().isFinite()
internal fun isInt(x: Any?): Boolean = isNum(x) && (x as Number).toDouble().let { it == Math.floor(it) }
internal fun nonEmpty(x: Any?): Boolean = x is String && x.isNotBlank()
internal fun d(x: Any?): Double = (x as Number).toDouble()
/** JavaScript's String(x) for the values detail texts use. */
internal fun jsStr(x: Any?): String = when (x) {
    null -> "null"
    JSONObject.NULL -> "null"
    is Double -> jsNum(x)
    is Float -> jsNum(x.toDouble())
    is Number -> x.toString()
    is JSONArray -> (0 until x.length()).joinToString(",") { i -> x.opt(i).let { if (it == null || it == JSONObject.NULL) "" else jsStr(it) } }
    is JSONObject -> "[object Object]"
    else -> x.toString()
}
internal fun JSONArray.items(): List<Any?> = (0 until length()).map { opt(it).takeIf { v -> v != JSONObject.NULL } }
internal fun JSONArray.objects(): List<JSONObject> = items().filterIsInstance<JSONObject>()
internal fun JSONArray.strings(): List<String> = items().filterIsInstance<String>()

object Kb {
    const val DATASET_SCHEMA = "vlp-knowledge/1"
    const val BACKUP_SCHEMA = "vlp-knowledge-backup/1"
    const val LIBRARY_SCHEMA = "vlp-knowledge-library/1"
    const val BUILTIN_DATASET = "builtin"
    const val SITE = "https://jalam1001.github.io/virtual-light-panel/"
    const val GRAPH_MAX_NODES = 60
    const val WAVELENGTH_TOL_NM = 10.0

    private val SEMVER = Regex("^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)$")
    private val DOI = Regex("^10\\.\\d{4,9}/\\S+$")
    private val PMID = Regex("^[1-9]\\d{0,8}$")
    private val URL_RE = Regex("^https?://\\S+$")
    private val DATASET_ID = Regex("^[a-z0-9][a-z0-9-]{0,79}$")
    private val DEVICE_ID = Regex("^[a-z0-9][a-z0-9-]*$")

    fun compareVersions(a: Any?, b: Any?): Int? {
        val x = SEMVER.matchEntire(jsStr(a)) ?: return null
        val y = SEMVER.matchEntire(jsStr(b)) ?: return null
        for (i in 1..3) {
            val dd = x.groupValues[i].toBigInteger().compareTo(y.groupValues[i].toBigInteger())
            if (dd != 0) return if (dd < 0) -1 else 1
        }
        return 0
    }

    /** Stable JSON with sorted keys, for content comparison. */
    fun canonical(x: Any?): String = when (x) {
        null, JSONObject.NULL -> "null"
        is JSONArray -> x.items().joinToString(",", "[", "]") { canonical(it) }
        is JSONObject -> x.keys().asSequence().toList().sorted().joinToString(",", "{", "}") { JSONObject.quote(it) + ":" + canonical(x.opt(it)) }
        is List<*> -> x.joinToString(",", "[", "]") { canonical(it) }
        is String -> JSONObject.quote(x)
        is Boolean -> x.toString()
        is Number -> jsNum(x.toDouble())
        else -> JSONObject.quote(x.toString())
    }

    fun deepCopy(o: JSONObject): JSONObject = JSONObject(o.toString())

    // ---------- spec ----------

    data class Field(val name: String, val type: String, val required: Boolean, val enum: String?, val to: String?, val unit: String?, val min: Double?, val max: Double?, val default: Any?, val struct: String? = null)
    data class TypeDef(val key: String, val prefix: String, val label: String, val titleField: String, val description: String, val fields: List<Field>)
    data class Region(val code: String, val name: String, val minNm: Double, val maxNm: Double, val displayEmits: Boolean)
    data class UnitClass(val canonical: String, val units: Map<String, Double>)

    class Spec(json: JSONObject) {
        val order: List<String> = json.getJSONArray("order").strings()
        val common: List<Field> = fields(json.getJSONArray("common_fields"))
        val types: Map<String, TypeDef> = order.associateWith { k ->
            val t = json.getJSONObject("types").getJSONObject(k)
            TypeDef(k, t.getString("prefix"), t.getString("label"), t.getString("title_field"), t.optString("description"), fields(t.getJSONArray("fields")))
        }
        val enums: Map<String, List<String>> = json.getJSONObject("enums").let { e -> e.keys().asSequence().associateWith { e.getJSONArray(it).strings() } }
        val units: Map<String, UnitClass> = json.getJSONObject("units").let { u ->
            u.keys().asSequence().associateWith { k -> val c = u.getJSONObject(k); val us = c.getJSONObject("units"); UnitClass(c.getString("canonical"), us.keys().asSequence().associateWith { us.getDouble(it) }) }
        }
        val regions: List<Region> = json.getJSONArray("regions").objects().map { Region(it.getString("code"), it.getString("name"), it.getDouble("min_nm"), it.getDouble("max_nm"), it.getBoolean("display_emits")) }
        val regionByCode = regions.associateBy { it.code }
        val builtinObjectives: List<JSONObject> = json.getJSONObject("builtin").getJSONArray("objectives").objects()
        val syntheticMarker: String = json.getString("synthetic_marker")
        val syntheticTitlePrefix: String = json.getString("synthetic_title_prefix")
        val syntheticUrlPrefix: String = json.getString("synthetic_url_prefix")
        val byPrefix = types.values.associate { it.prefix to it.key }
        /** v0.5.1 structured list items (channels, study arms, hardware assessment). */
        val structs: Map<String, List<Field>> = (json.opt("structs") as? JSONObject)?.let { st -> st.keys().asSequence().associateWith { fields(st.getJSONObject(it).getJSONArray("fields")) } } ?: emptyMap()
        fun fieldsOf(type: String) = common + types.getValue(type).fields

        private fun fields(a: JSONArray) = a.objects().map {
            Field(it.getString("name"), it.getString("type"), it.optBoolean("required", false), it.v("enum") as String?, it.v("to") as String?, it.v("unit") as String?,
                (it.v("min") as Number?)?.toDouble(), (it.v("max") as Number?)?.toDouble(), it.v("default"), it.v("struct") as String?)
        }
    }

    fun typeOfId(spec: Spec, id: String?): String? {
        val m = Regex("^([A-Z]+)-").find(id ?: return null) ?: return null
        return spec.byPrefix[m.groupValues[1]]
    }

    private fun idPattern(prefix: String) = Regex("^$prefix-[A-Z0-9]+(-[A-Z0-9]+)*$")

    // ---------- validation ----------

    data class Issue(val code: String, val path: String, val id: String?, val detail: String? = null)
    data class Ref(val path: String, val to: String, val target: String)

    private fun MutableList<Issue>.add(code: String, path: String, id: String?, detail: Any? = UNSET) {
        add(Issue(code, path, id, if (detail === UNSET) null else jsStr(detail)))
    }
    private val UNSET = Any()

    private fun maxText(x: Double) = jsNum(x)

    private fun checkQProvenance(q: JSONObject, st: String, path: String, id: String?, errors: MutableList<Issue>, refs: MutableList<Ref>) {
        val p = q.v("provenance") as? JSONObject
        val ok = p != null && (nonEmpty(p.v("publication")) || nonEmpty(p.v("location")) || nonEmpty(p.v("note")))
        if (!ok || (st == "derived" && !(p != null && nonEmpty(p.v("note"))))) { errors.add("E_Q_PROVENANCE", "$path.provenance", id); return }
        val pub = p!!.v("publication")
        if (pub != null) {
            if (pub !is String) errors.add("E_FIELD_TYPE", "$path.provenance.publication", id, "id")
            else refs += Ref("$path.provenance.publication", "publications", pub)
        }
    }

    private fun isPair(v: Any?) = v is JSONArray && v.length() == 2 && isNum(v.opt(0)) && isNum(v.opt(1))

    private fun checkQuantity(spec: Spec, q: Any?, f: Field, path: String, id: String?, errors: MutableList<Issue>, refs: MutableList<Ref>) {
        if (q !is JSONObject) { errors.add("E_FIELD_TYPE", path, id, "quantity object"); return }
        val st = q.v("status")
        if (st !in listOf("reported", "derived", "unavailable")) { errors.add("E_Q_STATUS", "$path.status", id); return }
        val uc = spec.units.getValue(f.unit!!)
        if (st == "unavailable") {
            val value = q.v("value")
            if (value != null) errors.add("E_Q_UNKNOWN_VALUE", "$path.value", id, if (value is Number && value.toDouble() == 0.0) "zero" else "value")
            val unit = q.v("unit")
            if (unit != null && jsStr(unit) !in uc.units) errors.add("E_Q_UNIT", "$path.unit", id, unit)
            checkQExtras(spec, q, "unavailable", path, id, errors, refs)
            return
        }
        val v = q.v("value")
        val pair = isPair(v)
        if (!(isNum(v) || pair)) errors.add("E_Q_VALUE", "$path.value", id)
        else {
            val lo = if (pair) d((v as JSONArray).get(0)) else d(v)
            val hi = if (pair) d((v as JSONArray).get(1)) else d(v)
            if (lo < 0 || hi < 0 || lo > hi) errors.add("E_Q_RANGE", "$path.value", id)
            else if (f.unit == "count" && (lo != Math.floor(lo) || hi != Math.floor(hi))) errors.add("E_Q_VALUE", "$path.value", id, "integer")
        }
        val unit = q.opt("unit")
        if (unit !is String || unit !in uc.units) errors.add("E_Q_UNIT", "$path.unit", id, if (!q.has("unit")) "missing" else jsStr(unit))
        checkQProvenance(q, st as String, path, id, errors, refs)
        checkQExtras(spec, q, st, path, id, errors, refs)
    }

    private val UNAVAILABLE_ONLY = listOf("not_reported", "source_inaccessible", "not_applicable")

    /** v0.5.1 optional keys of a quantity, text quantity or spectrum (reason, original notation, measurement place, uncertainty, source address). */
    private fun checkQExtras(spec: Spec, q: JSONObject, st: String, path: String, id: String?, errors: MutableList<Issue>, refs: MutableList<Ref>) {
        val reason = q.v("reason")
        if (reason != null) {
            if (reason !is String || reason !in spec.enums.getValue("field_reason")) errors.add("E_ENUM", "$path.reason", id, reason)
            else if (reason in UNAVAILABLE_ONLY && st != "unavailable") errors.add("E_Q_REASON", "$path.reason", id, reason)
        }
        for (k in listOf("reason_note", "original", "measurement_location")) { val x = q.v(k); if (x != null && x !is String) errors.add("E_FIELD_TYPE", "$path.$k", id, "text") }
        val u = q.v("uncertainty")
        if (u != null) {
            val value = (u as? JSONObject)?.v("value")
            val okVal = value == null || (isNum(value) && d(value) >= 0) || (isPair(value) && d((value as JSONArray).get(0)) <= d(value.get(1)))
            val note = (u as? JSONObject)?.v("note")
            if (u !is JSONObject || u.v("kind") !is String || u.v("kind") !in spec.enums.getValue("uncertainty_kind") || !okVal || (note != null && note !is String)) errors.add("E_Q_UNCERTAINTY", "$path.uncertainty", id)
        }
        val p = q.v("provenance") as? JSONObject ?: return
        val su = p.v("source_url")
        if (su != null && !(su is String && URL_RE.matches(su))) errors.add("E_URL", "$path.provenance.source_url", id)
        for (k in listOf("derivation", "checked_at")) { val x = p.v(k); if (x != null && x !is String) errors.add("E_FIELD_TYPE", "$path.provenance.$k", id, "text") }
        if (st == "unavailable") {
            val pub = p.v("publication")
            if (pub != null) { if (pub !is String) errors.add("E_FIELD_TYPE", "$path.provenance.publication", id, "id") else refs += Ref("$path.provenance.publication", "publications", pub) }
        }
    }

    private fun checkTQuantity(spec: Spec, q: Any?, path: String, id: String?, errors: MutableList<Issue>, refs: MutableList<Ref>) {
        if (q !is JSONObject) { errors.add("E_FIELD_TYPE", path, id, "text quantity object"); return }
        val st = q.v("status")
        if (st !in listOf("reported", "unavailable")) { errors.add("E_Q_STATUS", "$path.status", id); return }
        if (st == "unavailable") {
            val value = q.v("value")
            if (value != null) errors.add("E_Q_UNKNOWN_VALUE", "$path.value", id, if (value is Number && value.toDouble() == 0.0) "zero" else "value")
            checkQExtras(spec, q, "unavailable", path, id, errors, refs)
            return
        }
        if (!nonEmpty(q.v("value"))) errors.add("E_Q_VALUE", "$path.value", id)
        checkQProvenance(q, "reported", path, id, errors, refs)
        checkQExtras(spec, q, "reported", path, id, errors, refs)
    }

    private fun checkSpd(spec: Spec, q: Any?, path: String, id: String?, errors: MutableList<Issue>, refs: MutableList<Ref>) {
        if (q !is JSONObject) { errors.add("E_FIELD_TYPE", path, id, "spectrum object"); return }
        val st = q.v("status")
        if (st !in listOf("reported", "unavailable")) { errors.add("E_Q_STATUS", "$path.status", id); return }
        if (st == "unavailable") {
            if (q.v("value") != null) errors.add("E_Q_UNKNOWN_VALUE", "$path.value", id, "value")
            checkQExtras(spec, q, "unavailable", path, id, errors, refs)
            return
        }
        val v = q.v("value")
        if (v != null) {
            val ok = v is JSONArray && v.length() >= 2 &&
                v.items().all { p -> p is JSONArray && p.length() == 2 && isNum(p.opt(0)) && isNum(p.opt(1)) && d(p.opt(1)) >= 0 } &&
                (1 until v.length()).all { i -> d((v.get(i) as JSONArray).get(0)) > d((v.get(i - 1) as JSONArray).get(0)) }
            if (!ok) errors.add("E_Q_VALUE", "$path.value", id, "pairs")
            if (!nonEmpty(q.v("unit"))) errors.add("E_Q_UNIT", "$path.unit", id, "missing")
        } else if (!nonEmpty(q.v("description"))) errors.add("E_Q_VALUE", "$path.value", id, "value or description")
        checkQProvenance(q, "reported", path, id, errors, refs)
        checkQExtras(spec, q, "reported", path, id, errors, refs)
    }

    private fun checkField(spec: Spec, f: Field, v: Any?, path: String, id: String?, errors: MutableList<Issue>, warnings: MutableList<Issue>, refs: MutableList<Ref>, devices: List<String>?) {
        if (v == null) { if (f.required) errors.add("E_REQUIRED", path, id); return }
        val en = { name: String -> spec.enums.getValue(name) }
        when (f.type) {
            "id" -> {}
            "string", "text" -> when {
                v !is String -> errors.add("E_FIELD_TYPE", path, id, "text")
                v.isBlank() -> if (f.required) errors.add("E_EMPTY", path, id)
                f.max != null && v.length > f.max -> errors.add("E_TOO_LONG", path, id, maxText(f.max))
            }
            "strings" -> if (v !is JSONArray || !v.items().all { nonEmpty(it) }) errors.add("E_FIELD_TYPE", path, id, "list of text")
                else if (f.min != null && f.min > 0 && v.length() < f.min) errors.add(if (f.required) "E_EMPTY" else "E_FIELD_TYPE", path, id)
            "int" -> if (!isInt(v)) errors.add("E_FIELD_TYPE", path, id, "whole number")
                else if ((f.min != null && d(v) < f.min) || (f.max != null && d(v) > f.max)) errors.add("E_RANGE", path, id)
            "bool" -> if (v !is Boolean) errors.add("E_FIELD_TYPE", path, id, "true or false")
            "enum" -> if (v !is String || v !in en(f.enum!!)) errors.add("E_ENUM", path, id, v)
            "enums" -> if (v !is JSONArray) errors.add("E_FIELD_TYPE", path, id, "list")
                else {
                    val items = v.items()
                    items.forEachIndexed { i, x -> if (x !is String || x !in en(f.enum!!)) errors.add("E_ENUM", "$path[$i]", id, x) }
                    if (items.map { canonical(it) }.toSet().size != items.size) errors.add("E_REPEATED", path, id)
                    if (f.min != null && f.min > 0 && items.size < f.min) errors.add("E_EMPTY", path, id)
                }
            "ref" -> if (v !is String) errors.add("E_FIELD_TYPE", path, id, "id") else refs += Ref(path, f.to!!, v)
            "refs" -> if (v !is JSONArray || !v.items().all { it is String }) errors.add("E_FIELD_TYPE", path, id, "list of ids")
                else {
                    val items = v.strings()
                    items.forEachIndexed { i, x -> refs += Ref("$path[$i]", f.to!!, x) }
                    if (items.toSet().size != items.size) errors.add("E_REPEATED", path, id)
                    if (f.min != null && f.min > 0 && items.size < f.min) errors.add("E_EMPTY", path, id)
                }
            "url" -> if (v !is String || !URL_RE.matches(v)) errors.add("E_URL", path, id)
            "doi" -> if (v !is String || !DOI.matches(v)) errors.add("E_DOI", path, id)
            "pmid" -> if (v !is String || !PMID.matches(v)) errors.add("E_PMID", path, id)
            "quantity" -> checkQuantity(spec, v, f, path, id, errors, refs)
            "tquantity" -> checkTQuantity(spec, v, path, id, errors, refs)
            "spd" -> checkSpd(spec, v, path, id, errors, refs)
            "objects" -> {
                val st = spec.structs.getValue(f.struct!!)
                if (v !is JSONArray) errors.add("E_FIELD_TYPE", path, id, "list of objects")
                else {
                    if (f.min != null && f.min > 0 && v.length() < f.min) errors.add("E_EMPTY", path, id)
                    val names = st.map { it.name }.toSet()
                    for (i in 0 until v.length()) {
                        val ip = "$path[$i]"
                        val item = v.opt(i).takeIf { x -> x != JSONObject.NULL }
                        if (item !is JSONObject) { errors.add("E_FIELD_TYPE", ip, id, "object"); continue }
                        for (sf in st) checkField(spec, sf, item.v(sf.name), "$ip.${sf.name}", id, errors, warnings, refs, devices)
                        for (k in item.keys().asSequence().toList().sorted()) if (k !in names) warnings.add("W_UNKNOWN_FIELD", "$ip.$k", id)
                        if (f.struct == "hardware_item" && item.opt("class") == "physically_compatible" && !nonEmpty(item.v("measurement"))) errors.add("E_HW_CLAIM", "$ip.measurement", id)
                    }
                }
            }
            "verification" -> if (v !is JSONObject) errors.add("E_FIELD_TYPE", path, id, "object")
                else { val s = v.v("status"); if (s !is String || s !in spec.enums.getValue("verification")) { if (v.has("status")) errors.add("E_ENUM", "$path.status", id, v.opt("status")) else errors.add("E_ENUM", "$path.status", id) } }
            "provenance" -> if (v !is JSONObject) errors.add("E_FIELD_TYPE", path, id, "object")
            "monograph" -> if (v !is JSONArray || !v.items().all { it is JSONObject && nonEmpty(it.v("module")) }) errors.add("E_FIELD_TYPE", path, id, "list of { module, section, anchor, url }")
                else v.objects().forEachIndexed { i, m -> val u = m.v("url"); if (u != null && !(u is String && URL_RE.matches(u))) errors.add("E_URL", "$path[$i].url", id) }
            "device" -> if (v !is String || !DEVICE_ID.matches(v)) errors.add("E_FIELD_TYPE", path, id, "device profile id")
                else if (devices != null && v !in devices) warnings.add("W_DEVICE_UNKNOWN", path, id, v)
            else -> errors.add("E_SPEC", path, id, f.type)
        }
    }

    private val URL_FIELDS = listOf("url", "profile_url")

    private fun checkSynthetic(spec: Spec, type: String, rec: JSONObject, path: String, synthetic: Boolean, errors: MutableList<Issue>) {
        val id = rec.v("id") as? String
        val tf = spec.types.getValue(type).titleField
        val title = rec.v(tf) as? String ?: ""
        val prefix = spec.types.getValue(type).prefix
        val marked = id != null && id.startsWith("$prefix-${spec.syntheticMarker}-")
        val titled = title.startsWith(spec.syntheticTitlePrefix)
        if (synthetic) {
            if (rec.opt("synthetic") != true) errors.add("E_SYN_DATASET", "$path.synthetic", id)
            if (!marked) errors.add("E_SYN_MARK", "$path.id", id)
            if (!titled) errors.add("E_SYN_MARK", "$path.$tf", id)
            for (k in listOf("doi", "pmid")) if (rec.v(k) != null) errors.add("E_SYN_IDENT", "$path.$k", id)
            for (k in URL_FIELDS) { val u = rec.v(k); if (u is String && !u.startsWith(spec.syntheticUrlPrefix)) errors.add("E_SYN_IDENT", "$path.$k", id) }
        } else {
            if (rec.opt("synthetic") == true) errors.add("E_SYN_DATASET", "$path.synthetic", id)
            if (marked) errors.add("E_GENUINE_MARK", "$path.id", id)
            if (titled) errors.add("E_GENUINE_MARK", "$path.$tf", id)
        }
    }

    /** Returns the dataset kind, or null when the header is not an object or its kind is JSON null. */
    private fun checkHeader(dd: Any?, errors: MutableList<Issue>): String? {
        if (dd !is JSONObject) { errors.add("E_DATASET", "dataset", null); return null }
        val id = dd.v("id")
        if (id !is String || !DATASET_ID.matches(id) || id == BUILTIN_DATASET) errors.add("E_DATASET", "dataset.id", null)
        if (!nonEmpty(dd.v("title"))) errors.add("E_DATASET", "dataset.title", null)
        val ver = dd.v("version")
        if (ver !is String || !SEMVER.matches(ver)) errors.add("E_VERSION", "dataset.version", null)
        val kind: Any? = if (!dd.has("kind")) "full" else dd.v("kind")
        if (kind !in listOf("full", "patch")) errors.add("E_DATASET", "dataset.kind", null)
        if (kind == "patch") { val b = dd.v("base_version"); if (b !is String || !SEMVER.matches(b)) errors.add("E_VERSION", "dataset.base_version", null) }
        if (dd.opt("synthetic") !is Boolean) errors.add("E_DATASET", "dataset.synthetic", null)
        if (!nonEmpty(dd.v("created_at"))) errors.add("E_DATASET", "dataset.created_at", null)
        val prov = dd.v("provenance")
        if (prov !is JSONObject || !nonEmpty(prov.v("prepared_by"))) errors.add("E_DATASET", "dataset.provenance.prepared_by", null)
        return when (kind) { null -> null; is String -> kind.ifEmpty { null }; else -> jsStr(kind) }
    }

    fun normTitle(s: String?): String =
        Normalizer.normalize(s ?: "", Normalizer.Form.NFKD).replace(Regex("[\\u0300-\\u036f]"), "").lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private class Structure(val errors: MutableList<Issue>, val warnings: MutableList<Issue>, val refs: MutableList<Ref>, val kind: String?, val synthetic: Boolean)

    private fun checkStructure(spec: Spec, obj: Any?, devices: List<String>?): Structure {
        val errors = mutableListOf<Issue>(); val warnings = mutableListOf<Issue>(); val refs = mutableListOf<Ref>()
        if (obj !is JSONObject) { errors.add("E_NOT_OBJECT", "", null); return Structure(errors, warnings, refs, null, false) }
        if (obj.opt("schema") != DATASET_SCHEMA) { errors.add("E_SCHEMA", "schema", null, if (obj.has("schema")) obj.opt("schema") else UNSET); return Structure(errors, warnings, refs, null, false) }
        val kind = checkHeader(obj.opt("dataset"), errors)
        val ds = obj.opt("dataset") as? JSONObject
        val synthetic = ds != null && ds.opt("synthetic") == true
        val allowed = setOf("schema", "dataset", "delete") + spec.order
        for (k in obj.keys().asSequence().toList().sorted()) if (k !in allowed) warnings.add("W_UNKNOWN_FIELD", k, null)
        if (obj.has("delete")) {
            if (kind != "patch") errors.add("E_PATCH", "delete", null)
            else { val dl = obj.opt("delete"); if (dl !is JSONArray || !dl.items().all { it is String }) errors.add("E_FIELD_TYPE", "delete", null, "list of ids") }
        }
        val seen = HashMap<String, String>()
        for (type in spec.order) {
            if (!obj.has(type)) continue
            val arr = obj.opt(type)
            if (arr !is JSONArray) { errors.add("E_FIELD_TYPE", type, null, "list"); continue }
            val fields = spec.fieldsOf(type)
            val names = fields.map { it.name }.toSet()
            val pat = idPattern(spec.types.getValue(type).prefix)
            for (i in 0 until arr.length()) {
                val path = "$type[$i]"
                val rec = arr.opt(i)
                if (rec !is JSONObject) { errors.add("E_NOT_OBJECT", path, null); continue }
                val id = (rec.v("id") as? String)?.ifEmpty { null }
                if (id == null) errors.add("E_REQUIRED", "$path.id", null)
                else if (!pat.matches(id)) errors.add("E_ID_PATTERN", "$path.id", id, spec.types.getValue(type).prefix)
                else if (seen.containsKey(id)) errors.add("E_DUP_ID", "$path.id", id, seen[id])
                else seen[id] = path
                for (f in fields) checkField(spec, f, rec.v(f.name), "$path.${f.name}", id, errors, warnings, refs, devices)
                for (k in rec.keys().asSequence().toList().sorted()) {
                    if (k in names) continue
                    if (type == "protocols" && k == "recommended") errors.add("E_PROTOCOL_RECOMMENDED", "$path.recommended", id)
                    else warnings.add("W_UNKNOWN_FIELD", "$path.$k", id)
                }
                checkSynthetic(spec, type, rec, path, synthetic, errors)
                if (type == "recommendations" && rec.opt("status") == "approved" && (rec.v("verification") as? JSONObject)?.opt("status") != "approved_for_guidance") {
                    errors.add("E_REC_APPROVAL", "$path.status", id)
                }
            }
        }
        return Structure(errors, warnings, refs, kind, synthetic)
    }

    // ---------- library ----------

    fun builtinDataset(spec: Spec): JSONObject = JSONObject()
        .put("schema", DATASET_SCHEMA)
        .put("dataset", JSONObject().put("id", BUILTIN_DATASET).put("title", "Built in: principal health objectives").put("version", "1.0.0").put("kind", "full").put("synthetic", false).put("created_at", "2026-12-23")
            .put("provenance", JSONObject().put("prepared_by", "Virtual Light Panel").put("source", "v0.4.0 PRD section 2")))
        .put("objectives", JSONArray(spec.builtinObjectives.map { o ->
            JSONObject().put("id", o.getString("id")).put("name", o.getString("name")).put("kind", o.getString("kind")).put("verification", JSONObject().put("status", "source_verified").put("note", "Defined in the v0.4.0 PRD."))
        }))

    fun dsId(ds: JSONObject): String = ds.getJSONObject("dataset").optString("id")
    fun dsVersion(ds: JSONObject): String = ds.getJSONObject("dataset").optString("version")

    fun applyPatch(spec: Spec, base: JSONObject, patch: JSONObject): JSONObject {
        val out = deepCopy(base)
        val del = (patch.opt("delete") as? JSONArray)?.strings()?.toSet() ?: emptySet()
        for (type in spec.order) {
            val cur = ((out.opt(type) as? JSONArray)?.items() ?: emptyList()).filter { !((it as? JSONObject)?.v("id") in del) }.toMutableList()
            for (r in (patch.opt(type) as? JSONArray)?.items() ?: emptyList()) {
                val rid = (r as? JSONObject)?.v("id")
                val i = cur.indexOfFirst { (it as? JSONObject)?.v("id") == rid }
                if (i >= 0) cur[i] = r else cur += r
            }
            if (cur.isNotEmpty() || out.present(type)) out.put(type, JSONArray(cur))
        }
        val pd = patch.getJSONObject("dataset")
        val nd = deepCopy(base.getJSONObject("dataset")).put("version", pd.opt("version")).put("created_at", pd.opt("created_at")).put("kind", "full")
        nd.remove("base_version")
        val hist = JSONArray((base.getJSONObject("dataset").opt("history") as? JSONArray)?.items() ?: emptyList<Any?>())
        hist.put(JSONObject().put("version", pd.opt("version")).put("from", base.getJSONObject("dataset").opt("version")).put("created_at", pd.opt("created_at")).put("provenance", pd.opt("provenance") ?: JSONObject.NULL))
        nd.put("history", hist)
        out.put("dataset", nd)
        out.remove("delete")
        return out
    }

    data class TypedRec(val type: String, val rec: JSONObject)

    fun recordsOf(spec: Spec, ds: JSONObject): List<TypedRec> {
        val out = mutableListOf<TypedRec>()
        for (type in spec.order) for (r in (ds.opt(type) as? JSONArray)?.items() ?: emptyList()) if (r is JSONObject && r.v("id") is String) out += TypedRec(type, r)
        return out
    }

    data class Validation(val ok: Boolean, val action: String, val errors: List<Issue>, val warnings: List<Issue>, val result: JSONObject?)

    fun validateIn(spec: Spec, obj: Any?, library: List<JSONObject>, devices: List<String>? = null): Validation {
        val s = checkStructure(spec, obj, devices)
        val errors = s.errors; val warnings = s.warnings
        if (s.kind == null) return Validation(false, "rejected", errors, warnings, null)
        obj as JSONObject
        val dd = obj.getJSONObject("dataset")
        val did = dd.opt("id")
        val others = library.filter { dsId(it) != did }
        val existing = library.firstOrNull { dsId(it) == did }
        var result: JSONObject = obj
        var action = "added"
        if (s.kind == "patch") {
            if (existing == null) errors.add("E_PATCH_BASE", "dataset.id", null, did)
            else if (compareVersions(existing.getJSONObject("dataset").opt("version"), dd.opt("base_version")) != 0) errors.add("E_PATCH_BASE", "dataset.base_version", null, dsVersion(existing))
            else if (compareVersions(dd.opt("version"), existing.getJSONObject("dataset").opt("version")) != 1) errors.add("E_VERSION_ORDER", "dataset.version", null, dsVersion(existing))
            else if (existing.getJSONObject("dataset").opt("synthetic") != dd.opt("synthetic")) errors.add("E_PATCH", "dataset.synthetic", null)
            else {
                val have = recordsOf(spec, existing).map { it.rec.getString("id") }.toSet()
                ((obj.opt("delete") as? JSONArray)?.items() ?: emptyList()).forEachIndexed { i, x -> if (x is String && x !in have) errors.add("E_PATCH_DELETE", "delete[$i]", x) }
                result = applyPatch(spec, existing, obj)
                action = "patched"
            }
        } else if (existing != null) {
            val c = compareVersions(dd.opt("version"), existing.getJSONObject("dataset").opt("version"))
            action = when (c) { 1 -> "updated"; 0 -> if (canonical(existing) == canonical(obj)) "unchanged" else "conflict"; else -> "older" }
            if (action == "conflict") errors.add("E_VERSION_CONFLICT", "dataset.version", null, dsVersion(existing))
            if (action == "older") errors.add("E_VERSION_ORDER", "dataset.version", null, dsVersion(existing))
        }
        if (s.kind == "patch" && action != "patched") return Validation(false, "rejected", errors, warnings, null)

        val all = listOf(builtinDataset(spec)) + others + listOf(result)
        val byId = LinkedHashMap<String, Pair<TypedRec, JSONObject>>()
        for (ds in all) for (r in recordsOf(spec, ds)) { val id = r.rec.getString("id"); if (!byId.containsKey(id)) byId[id] = r to ds.getJSONObject("dataset") }
        val mineIds = recordsOf(spec, result).map { it.rec.getString("id") }.toSet()
        for (ds in listOf(builtinDataset(spec)) + others) for (r in recordsOf(spec, ds)) { val id = r.rec.getString("id"); if (id in mineIds) errors.add("E_DUP_ID_LIBRARY", "id", id, dsId(ds)) }
        val pubs = mutableListOf<JSONObject>()
        for (ds in all) for (p in (ds.opt("publications") as? JSONArray)?.items() ?: emptyList()) if (p is JSONObject) pubs += p
        val minePubs = ((result.opt("publications") as? JSONArray)?.items() ?: emptyList()).mapNotNull { (it as? JSONObject)?.v("id") }.toSet()
        fun dupBy(key: (JSONObject) -> String?, code: String, isError: Boolean) {
            val m = HashMap<String, Any?>()
            for (p in pubs) {
                val k = key(p) ?: continue
                if (m.containsKey(k)) {
                    val first = m[k]
                    if (p.v("id") in minePubs || first in minePubs) (if (isError) errors else warnings).add(code, "publications", p.v("id") as? String, first)
                } else m[k] = p.v("id")
            }
        }
        dupBy({ p -> (p.v("doi") as? String)?.lowercase() }, "E_DUP_DOI", true)
        dupBy({ p -> p.v("pmid") as? String }, "E_DUP_PMID", true)
        dupBy({ p -> if (nonEmpty(p.v("title")) && isInt(p.v("year"))) "${normTitle(p.v("title") as String)}|${jsNum(d(p.v("year")))}" else null }, "W_DUP_TITLE", false)
        val resultRefs = if (s.kind == "patch") checkStructure(spec, result, devices).refs else s.refs
        val resultSynthetic = result.getJSONObject("dataset").opt("synthetic") == true
        for (ref in resultRefs) {
            val hit = byId[ref.target]
            if (hit == null) errors.add("E_REF_MISSING", ref.path, null, ref.target)
            else if (hit.first.type != ref.to) errors.add("E_REF_TYPE", ref.path, null, ref.target)
            else if (!resultSynthetic && hit.first.rec.opt("synthetic") == true) errors.add("E_SYN_REF", ref.path, null, ref.target)
        }
        if (s.kind == "patch") {
            for (ds in others) for (r in recordsOf(spec, ds)) {
                val single = JSONObject().put("schema", DATASET_SCHEMA).put("dataset", ds.getJSONObject("dataset")).put(r.type, JSONArray().put(r.rec))
                for (ref in checkStructure(spec, single, devices).refs) {
                    if (!byId.containsKey(ref.target)) errors.add("E_REF_MISSING", "${dsId(ds)}:${ref.path.replaceFirst(Regex("^\\w+\\[0\\]"), r.rec.getString("id"))}", null, ref.target)
                }
            }
        }
        val ok = errors.isEmpty()
        return Validation(ok, if (ok) action else "rejected", errors, warnings, if (ok) result else null)
    }

    fun parse(text: String): Any? = runCatching {
        val t = JSONTokener(text.removePrefix("\uFEFF"))
        val v = t.nextValue()
        if (t.nextClean() != 0.toChar()) throw IllegalArgumentException("trailing text")
        v
    }.getOrElse { throw IllegalArgumentException("not JSON") }

    fun validateText(spec: Spec, text: String, library: List<JSONObject>, devices: List<String>? = null): Validation {
        val obj = runCatching { parse(text) }.getOrElse { return Validation(false, "rejected", listOf(Issue("E_JSON", "", null)), emptyList(), null) }
        return validateIn(spec, obj, library, devices)
    }

    fun storeResult(library: List<JSONObject>, result: JSONObject): List<JSONObject> =
        (library.filter { dsId(it) != dsId(result) } + result).sortedBy { dsId(it) }

    data class Removal(val ok: Boolean, val errors: List<Issue>, val library: List<JSONObject>)

    fun removeDataset(spec: Spec, library: List<JSONObject>, datasetId: String): Removal {
        val target = library.firstOrNull { dsId(it) == datasetId } ?: return Removal(false, listOf(Issue("E_PATCH_BASE", "dataset.id", null, datasetId)), library)
        val rest = library.filter { dsId(it) != datasetId }
        val gone = recordsOf(spec, target).map { it.rec.getString("id") }.toSet()
        val errors = mutableListOf<Issue>()
        for (ds in rest) for (r in recordsOf(spec, ds)) {
            val single = JSONObject().put("schema", DATASET_SCHEMA).put("dataset", ds.getJSONObject("dataset")).put(r.type, JSONArray().put(r.rec))
            for (ref in checkStructure(spec, single, null).refs) if (ref.target in gone) errors.add("E_REF_MISSING", "${dsId(ds)}:${r.rec.getString("id")}", null, ref.target)
        }
        return if (errors.isNotEmpty()) Removal(false, errors, library) else Removal(true, emptyList(), rest)
    }

    fun backup(library: List<JSONObject>, appVersion: String, platform: String): JSONObject = JSONObject()
        .put("schema", BACKUP_SCHEMA).put("created_at", java.time.Instant.now().toString())
        .put("app", JSONObject().put("platform", platform).put("version", appVersion)).put("datasets", JSONArray(library))

    data class RestoreReport(val dataset: String?, val errors: List<Issue>, val warnings: List<Issue>)
    data class Restore(val ok: Boolean, val library: List<JSONObject>?, val reports: List<RestoreReport>)

    fun restore(spec: Spec, text: String, devices: List<String>? = null): Restore {
        val obj = runCatching { parse(text) }.getOrElse { return Restore(false, null, listOf(RestoreReport(null, listOf(Issue("E_JSON", "", null)), emptyList()))) }
        if (obj !is JSONObject || obj.opt("schema") != BACKUP_SCHEMA || obj.opt("datasets") !is JSONArray) return Restore(false, null, listOf(RestoreReport(null, listOf(Issue("E_SCHEMA", "schema", null)), emptyList())))
        var lib = listOf<JSONObject>()
        val reports = mutableListOf<RestoreReport>()
        for (ds in obj.getJSONArray("datasets").items()) {
            val v = validateIn(spec, ds, lib, devices)
            reports += RestoreReport(((ds as? JSONObject)?.opt("dataset") as? JSONObject)?.v("id") as? String, v.errors, v.warnings)
            if (!v.ok) return Restore(false, null, reports)
            lib = storeResult(lib, v.result!!)
        }
        return Restore(true, lib, reports)
    }

    // ---------- index, search and relationships ----------

    fun fold(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKD).replace(Regex("[\\u0300-\\u036f]"), "").lowercase()
    fun tokens(s: String): List<String> = fold(s).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    data class Rec(val id: String, val type: String, val rec: JSONObject, val dataset: String, val synthetic: Boolean, val title: String, val tokens: List<String>)
    data class Edge(val from: String, val rel: String, val to: String)
    data class Related(val rel: String, val dir: String, val id: String)
    data class NodeInfo(val id: String, val kind: String, val title: String, val synthetic: Boolean)

    class Index(val spec: Spec, val records: LinkedHashMap<String, Rec>, val order: List<String>, val edges: List<Edge>) {
        val allEdges: List<Edge> by lazy {
            val out = edges.toMutableList()
            for (wl in edges.filter { it.rel == "wavelength" }.map { it.to }.toSet().sorted()) for (reg in wavelengthRegions(this, wl)) out += Edge(wl, "in_region", reg)
            out
        }
    }

    private fun textOf(spec: Spec, type: String, rec: JSONObject): String {
        val parts = mutableListOf(rec.getString("id"))
        for (f in spec.fieldsOf(type)) {
            val v = rec.v(f.name) ?: continue
            when {
                f.type in listOf("string", "text", "doi", "pmid") && v is String -> parts += v
                f.type == "strings" && v is JSONArray -> parts += v.strings()
                f.type == "int" && isInt(v) -> parts += jsNum(d(v))
                f.type == "tquantity" && v is JSONObject && v.v("value") is String -> parts += v.v("value") as String
                f.type == "objects" && v is JSONArray -> for (it in v.objects()) for (sf in spec.structs.getValue(f.struct!!)) if (sf.type in listOf("string", "text") && it.v(sf.name) is String) parts += it.v(sf.name) as String
            }
        }
        return parts.joinToString(" ")
    }

    fun buildIndex(spec: Spec, library: List<JSONObject>): Index {
        val records = LinkedHashMap<String, Rec>()
        val order = mutableListOf<String>()
        for (ds in listOf(builtinDataset(spec)) + library) {
            for ((type, rec) in recordsOf(spec, ds)) {
                val id = rec.getString("id")
                if (records.containsKey(id)) continue
                val tv = rec.v(spec.types.getValue(type).titleField)
                val title = if (tv == null || tv == "" || tv == false || (tv is Number && tv.toDouble() == 0.0)) id else jsStr(tv)
                records[id] = Rec(id, type, rec, dsId(ds), rec.opt("synthetic") == true, title, tokens(textOf(spec, type, rec)).distinct())
                order += id
            }
        }
        val edges = mutableListOf<Edge>()
        for (id in order) {
            val r = records.getValue(id)
            for (f in spec.fieldsOf(r.type)) {
                val v = r.rec.v(f.name)
                when {
                    f.type == "ref" && v is String && records.containsKey(v) -> edges += Edge(id, f.name, v)
                    f.type == "refs" && v is JSONArray -> v.items().forEach { x -> if (x is String && records.containsKey(x)) edges += Edge(id, f.name, x) }
                    f.type == "enums" && f.enum == "region" && v is JSONArray -> v.items().forEach { x -> if (x is String && spec.regionByCode.containsKey(x)) edges += Edge(id, "regions", "REG-$x") }
                    f.type == "quantity" && f.unit == "wavelength" && v is JSONObject && v.opt("status") != "unavailable" -> wavelengthNode(v)?.let { edges += Edge(id, "wavelength", it) }
                    f.type == "device" && v is String -> edges += Edge(id, "device_profile", "DEV-$v")
                    f.type == "objects" && v is JSONArray -> for (item in v.objects()) for (sf in spec.structs.getValue(f.struct!!)) {
                        val x = item.v(sf.name)
                        val rel = "${f.name}_${sf.name}"
                        fun once(to: String) { if (edges.none { it.from == id && it.rel == rel && it.to == to }) edges += Edge(id, rel, to) }
                        when {
                            sf.type == "ref" && x is String && records.containsKey(x) -> once(x)
                            sf.type == "refs" && x is JSONArray -> x.items().forEach { y -> if (y is String && records.containsKey(y)) once(y) }
                            sf.type == "quantity" && sf.unit == "wavelength" && x is JSONObject && x.opt("status") != "unavailable" ->
                                wavelengthNode(x)?.let { n -> if (edges.none { it.from == id && it.rel == "wavelength" && it.to == n }) edges += Edge(id, "wavelength", n) }
                        }
                    }
                }
            }
        }
        return Index(spec, records, order, edges)
    }

    fun fmt(x: Double): String = if (x == Math.floor(x) && kotlin.math.abs(x) < 1e15) x.toLong().toString() else jsNum(Math.round(x * 1000) / 1000.0)

    fun wavelengthNode(q: JSONObject): String? {
        val v = q.v("value")
        if (isNum(v)) return "WL-${fmt(d(v))}"
        if (isPair(v)) { val a = d((v as JSONArray).get(0)); val b = d(v.get(1)); return if (a == b) "WL-${fmt(a)}" else "WL-${fmt(a)}-${fmt(b)}" }
        return null
    }

    private val NODE_KIND = mapOf("REG" to "region", "WL" to "wavelength", "DEV" to "device")

    fun nodeInfo(index: Index, id: String): NodeInfo? {
        index.records[id]?.let { return NodeInfo(id, it.type, it.title, it.synthetic) }
        val pre = id.split("-")[0]
        val kind = NODE_KIND[pre] ?: return null
        val rest = id.substring(minOf(id.length, pre.length + 1))
        return when (kind) {
            "region" -> index.spec.regionByCode[rest]?.let { NodeInfo(id, kind, "${it.name} (${fmt(it.minNm)}–${if (it.maxNm == 1000000.0) "1 mm" else "${fmt(it.maxNm)} nm"})", false) }
            "wavelength" -> NodeInfo(id, kind, "${rest.replaceFirst("-", "–")} nm", false)
            else -> NodeInfo(id, kind, "Device profile $rest", false)
        }
    }

    private fun wavelengthRegions(index: Index, wl: String): List<String> {
        val parts = wl.substring(3).split("-").map { it.toDouble() }
        val lo = parts[0]; val hi = if (parts.size > 1) parts[1] else parts[0]
        return index.spec.regions.filter { hi >= it.minNm && lo < it.maxNm }.map { "REG-${it.code}" }
    }

    fun related(index: Index, id: String): List<Related> {
        val out = mutableListOf<Related>()
        for (e in index.allEdges) {
            if (e.from == id) out += Related(e.rel, "out", e.to)
            else if (e.to == id) out += Related(e.rel, "in", e.from)
        }
        return out.sortedBy { "${if (it.dir == "out") 0 else 1}|${it.rel}|${it.id}" }
    }

    data class Filters(val types: List<String>? = null, val region: String? = null, val evidence: String? = null, val verification: String? = null,
                       val objective: String? = null, val mode: String? = null, val system: String? = null, val synthetic: Boolean? = null)

    private fun JSONObject.strList(k: String): List<String> = (v(k) as? JSONArray)?.items()?.map { jsStr(it) } ?: emptyList()
    private fun typeRank(spec: Spec, t: String) = spec.order.indexOf(t).let { if (it < 0) 99 else it }

    fun search(index: Index, query: String, f: Filters = Filters()): List<String> {
        val q = tokens(query)
        val out = mutableListOf<Rec>()
        for (id in index.order) {
            val r = index.records.getValue(id)
            val rec = r.rec
            if (!f.types.isNullOrEmpty() && r.type !in f.types) continue
            if (f.synthetic == false && r.synthetic) continue
            if (f.synthetic == true && !r.synthetic) continue
            if (f.region != null && !(rec.v("regions") is JSONArray && f.region in rec.strList("regions"))) continue
            if (f.evidence != null && rec.opt("evidence") != f.evidence) continue
            if (f.verification != null && (rec.v("verification") as? JSONObject)?.opt("status") != f.verification) continue
            if (f.mode != null && !(rec.v("related_modes") is JSONArray && f.mode in rec.strList("related_modes"))) continue
            if (f.objective != null) {
                val objs = listOf(rec.v("objective")) + ((rec.v("objectives") as? JSONArray)?.items() ?: emptyList())
                if (f.objective !in objs && id != f.objective) continue
            }
            if (f.system != null) {
                val ok = if (r.type == "targets") rec.opt("system") == f.system else (rec.v("target") as? String)?.let { index.records[it]?.rec?.opt("system") } == f.system
                if (!ok) continue
            }
            if (q.isNotEmpty() && !q.all { w -> r.tokens.any { it.startsWith(w) } }) continue
            out += r
        }
        return out.sortedWith(compareBy<Rec> { typeRank(index.spec, it.type) }.thenBy { it.title.lowercase() }.thenBy { it.id }).map { it.id }
    }

    fun regionSummary(index: Index, code: String): Map<String, List<String>> {
        val rel = related(index, "REG-$code")
        val ids = rel.filter { it.dir == "in" && index.records.containsKey(it.id) }.map { it.id }.toMutableList()
        for (w in rel.filter { it.dir == "in" && it.id.startsWith("WL-") }.map { it.id }) for (x in related(index, w)) if (x.dir == "in" && index.records.containsKey(x.id)) ids += x.id
        val uniq = ids.distinct()
        return index.spec.order.associateWith { t -> uniq.filter { index.records.getValue(it).type == t }.sorted() }
    }

    val GRAPH_GROUPS = listOf(
        "light" to listOf("region", "wavelength"), "targets" to listOf("targets"), "mechanisms" to listOf("mechanisms"),
        "outcomes" to listOf("effects", "objectives", "conditions"), "researchers" to listOf("researchers"), "publications" to listOf("publications"),
        "protocols" to listOf("protocols", "recommendations", "contraindications"), "hardware" to listOf("hardware", "device"),
    )
    fun groupOf(kind: String) = GRAPH_GROUPS.firstOrNull { kind in it.second }?.first ?: "other"

    data class GraphNode(val info: NodeInfo, val distance: Int)
    data class Graph(val center: String, val nodes: List<GraphNode>, val edges: List<Edge>, val truncated: Int)

    fun graph(index: Index, center: String, depth: Int = 1, groups: List<String>? = null): Graph {
        fun keep(id: String): Boolean { val n = nodeInfo(index, id) ?: return false; return groups == null || groupOf(n.kind) in groups }
        val dist = LinkedHashMap<String, Int>(); dist[center] = 0
        var frontier = listOf(center)
        for (dd in 1..depth) {
            val next = mutableListOf<String>()
            for (id in frontier) for (r in related(index, id)) {
                if (dist.containsKey(r.id) || !keep(r.id)) continue
                dist[r.id] = dd; next += r.id
            }
            frontier = next.sorted()
        }
        val ranked = dist.entries.mapNotNull { (id, dd) -> nodeInfo(index, id)?.let { GraphNode(it, dd) } }
            .sortedWith(compareBy<GraphNode> { it.distance }.thenBy { groupOf(it.info.kind) }.thenBy { it.info.id })
        val kept = ranked.take(GRAPH_MAX_NODES)
        val ids = kept.map { it.info.id }.toSet()
        return Graph(center, kept, index.allEdges.filter { it.from in ids && it.to in ids }, ranked.size - kept.size)
    }

    // ---------- categories ----------

    private fun verif(rec: JSONObject) = (rec.v("verification") as? JSONObject)?.opt("status") as? String ?: "unreviewed"
    private val AMOUNT = listOf("irradiance", "illuminance", "energy_density")
    fun reported(q: Any?) = q is JSONObject && (q.opt("status") == "reported" || q.opt("status") == "derived")

    fun protocolCategory(rec: JSONObject): String {
        val v = verif(rec)
        if (v == "unreviewed" || v == "superseded_or_withdrawn") return "unverified"
        val c = recordCompleteness(rec)
        if (c.kind == "summary") return "summary"
        if (!c.complete) return "unverified"
        if (rec.opt("protocol_type") == "clinical" && rec.opt("evidence") == "established_clinical_or_guideline" && (v == "scientifically_reviewed" || v == "approved_for_guidance")) return "clinical"
        return "experimental"
    }

    /** The v0.5.0 rule (kept for before/after reports): a wavelength or region, an amount and a duration. */
    fun legacyComplete(rec: JSONObject): Boolean {
        val complete = reported(rec.v("wavelength")) || ((rec.v("regions") as? JSONArray)?.length() ?: 0) > 0
        return complete && AMOUNT.any { reported(rec.v(it)) } && reported(rec.v("duration"))
    }

    // ---------- field states and completeness (v0.5.1) ----------

    val FIELD_STATE_LABEL = linkedMapOf("reported" to "Reported", "derived" to "Derived", "conflicting" to "Conflicting or unresolved", "not_applicable" to "Not applicable",
        "not_reported" to "Not reported", "source_inaccessible" to "Source inaccessible", "unclassified" to "Not reported (unclassified)", "absent" to "Not recorded")

    fun fieldState(q: Any?): String {
        if (q !is JSONObject || q.v("status") !is String) return "absent"
        if (q.opt("reason") == "conflicting") return "conflicting"
        val st = q.getString("status")
        if (st == "reported" || st == "derived") return st
        if (st == "unavailable") { val r = q.v("reason"); return if (r is String && r in UNAVAILABLE_ONLY) r else "unclassified" }
        return "absent"
    }
    private fun hasValue(q: Any?) = q is JSONObject && (q.opt("status") == "reported" || q.opt("status") == "derived")
    private fun channelsState(rec: JSONObject) = if ((rec.v("channels") as? JSONArray)?.objects()?.any { hasValue(it.v("wavelength")) } == true) "reported" else "absent"

    val PROFILE_LABEL = mapOf("broadband_circadian" to "Broadband white light or daylight (circadian)", "narrowband_visible" to "Narrowband visible light",
        "tissue_pbm" to "Red or near-infrared on tissue (photobiomodulation)", "uv" to "Ultraviolet", "thermal_ir" to "Far infrared or heat",
        "observational_or_review" to "Observational study or review (study-level summary)")
    data class Req(val key: String, val label: String, val fields: List<String>)
    val REQUIREMENTS: Map<String, List<Req>> = mapOf(
        "broadband_circadian" to listOf(Req("spectrum", "Spectrum or spectral metric", listOf("spd", "melanopic_edi")), Req("amount", "Light at the eye (illuminance or melanopic EDI)", listOf("illuminance", "melanopic_edi")),
            Req("timing", "Timing relative to sleep or wake", listOf("time_of_day")), Req("duration", "Exposure duration", listOf("duration")), Req("schedule", "Frequency or study period", listOf("frequency", "period"))),
        "narrowband_visible" to listOf(Req("wavelength", "Peak wavelength or channels", listOf("wavelength", "channels")), Req("amount", "Measured optical amount", listOf("irradiance", "illuminance", "energy_density", "spectral_irradiance")),
            Req("geometry", "Geometry (distance, area or measurement plane)", listOf("distance", "area", "measurement_location")), Req("duration", "Exposure duration", listOf("duration")), Req("timing", "Timing (time of day or frequency)", listOf("time_of_day", "frequency"))),
        "tissue_pbm" to listOf(Req("wavelength", "Optical bands", listOf("wavelength", "channels")), Req("dose", "Irradiance or fluence", listOf("irradiance", "energy_density")), Req("duration", "Exposure duration", listOf("duration")),
            Req("geometry", "Area, spot or distance", listOf("area", "distance", "source_dimensions")), Req("site", "Anatomical site", listOf("anatomical_location")), Req("schedule", "Frequency or treatment period", listOf("frequency", "period"))),
        "uv" to listOf(Req("spectrum", "Waveband or spectrum", listOf("wavelength", "spd", "channels")), Req("dose", "Stated exposure quantity", listOf("energy_density", "irradiance", "weighted_dose", "spectral_irradiance")),
            Req("duration", "Exposure duration or dose schedule", listOf("duration", "weighted_dose")), Req("site", "Exposed site", listOf("anatomical_location")), Req("schedule", "Frequency or treatment period", listOf("frequency", "period"))),
        "thermal_ir" to listOf(Req("thermal", "Thermal condition", listOf("thermal_condition")), Req("duration", "Exposure duration", listOf("duration")), Req("schedule", "Frequency or treatment period", listOf("frequency", "period"))),
    )
    private fun satisfies(st: String) = st in listOf("reported", "derived", "not_applicable")

    data class FieldState(val field: String, val state: String, val value: Boolean)
    data class ReqGroup(val key: String, val label: String, val fields: List<String>, val states: List<FieldState>, val satisfied: Boolean, val notApplicable: Boolean)
    data class Missing(val key: String, val label: String, val states: List<FieldState>)
    data class Completeness(val profile: String?, val kind: String, val complete: Boolean, val groups: List<ReqGroup>, val missing: List<Missing>)

    fun recordCompleteness(rec: JSONObject): Completeness {
        val pp = rec.v("parameter_profile")
        val profile = if (pp is String && (REQUIREMENTS.containsKey(pp) || pp == "observational_or_review")) pp else null
        if (profile == null) return Completeness(null, "legacy", legacyComplete(rec), emptyList(), emptyList())
        if (profile == "observational_or_review") return Completeness(profile, "summary", false, emptyList(), emptyList())
        val groups = REQUIREMENTS.getValue(profile).map { g ->
            val states = g.fields.map { f ->
                val st = if (f == "channels") channelsState(rec) else fieldState(rec.v(f))
                FieldState(f, st, if (f != "channels" && st == "conflicting") hasValue(rec.v(f)) else satisfies(st) && st != "not_applicable")
            }
            // A value satisfies the group; not applicable satisfies it only when every field of the group is not applicable.
            val ok = states.any { it.value } || states.all { it.state == "not_applicable" }
            ReqGroup(g.key, g.label, g.fields, states, ok, ok && states.none { it.value })
        }
        val missing = groups.filter { !it.satisfied }.map { Missing(it.key, it.label, it.states) }
        return Completeness(profile, if (missing.isEmpty()) "complete" else "insufficient", missing.isEmpty(), groups, missing)
    }

    fun readOnly(rec: JSONObject) = highRisk(rec) || rec.opt("protocol_type") == "clinical"
    private val SUMMARY_BASIS = listOf("evidence_synthesis", "observational_association", "exposure_limit")
    fun isStudySummary(rec: JSONObject) = rec.opt("parameter_profile") == "observational_or_review" || rec.opt("exposure_basis") in SUMMARY_BASIS

    fun recommendationCategory(rec: JSONObject) = if (rec.opt("status") == "approved" && verif(rec) == "approved_for_guidance") "reviewed" else "not_approved"

    fun highRisk(rec: JSONObject): Boolean {
        val uv = (rec.v("regions") as? JSONArray)?.items()?.any { it in listOf("UVC", "UVB", "UVA") } ?: false
        return rec.opt("ocular") == true || uv
    }

    data class ModeLinks(val all: List<String>, val reviewedRecommendations: List<String>)
    fun modeLinks(index: Index, mode: String): ModeLinks {
        val ids = search(index, "", Filters(mode = mode))
        return ModeLinks(ids, ids.filter { index.records.getValue(it).type == "recommendations" && recommendationCategory(index.records.getValue(it).rec) == "reviewed" })
    }

    // ---------- quantities ----------

    data class Range(val lo: Double, val hi: Double)

    fun canonicalRange(spec: Spec, q: Any?, unitClass: String): Range? {
        if (!reported(q)) return null
        q as JSONObject
        val f = spec.units.getValue(unitClass).units[q.opt("unit") as? String ?: return null] ?: return null
        val v = q.v("value")
        if (isNum(v)) return Range(d(v) * f, d(v) * f)
        if (isPair(v)) return Range(d((v as JSONArray).get(0)) * f, d(v.get(1)) * f)
        return null
    }

    /** A quantity with its state, original notation, measurement place, uncertainty and reason (record details and summaries). */
    fun describeQuantity(q: Any?): String {
        val st = fieldState(q)
        if (st == "absent") return "Not recorded"
        q as JSONObject
        val bits = mutableListOf<String>()
        val base = if (hasValue(q)) formatQuantity(q) else FIELD_STATE_LABEL.getValue(st)
        if (st == "conflicting" && hasValue(q)) bits += "conflicting or unresolved"
        (q.v("original") as? String)?.takeIf { it.isNotBlank() }?.let { bits += "as printed: $it" }
        (q.v("measurement_location") as? String)?.takeIf { it.isNotBlank() }?.let { bits += "measured at $it" }
        val u = q.v("uncertainty") as? JSONObject
        if (u != null && u.v("kind") is String) {
            val v = u.v("value")
            val uv = if (isNum(v)) fmt(d(v)) else if (v is JSONArray && v.length() == 2) "${fmt(d(v.get(0)))}–${fmt(d(v.get(1)))}" else ""
            val note = (u.v("note") as? String)?.ifEmpty { null }
            bits += "${u.getString("kind")}${if (uv.isNotEmpty()) " $uv" else ""}${if (note != null) " ($note)" else ""}"
        }
        (q.v("reason_note") as? String)?.takeIf { it.isNotBlank() }?.let { bits += it }
        return if (bits.isNotEmpty()) "$base (${bits.joinToString("; ")})" else base
    }

    fun formatQuantity(q: Any?): String {
        if (q !is JSONObject || !q.has("status") || q.opt("status") == "unavailable") return "Unavailable"
        val v = q.v("value")
        val pair = isPair(v)
        val value = when {
            isNum(v) -> fmt(d(v))
            pair -> "${fmt(d((v as JSONArray).get(0)))}–${fmt(d(v.get(1)))}"
            v is String -> v
            v is JSONArray -> "${v.length()} points"
            else -> (q.v("description") as? String)?.ifEmpty { null } ?: "Reported"
        }
        val unit = if ((isNum(v) || pair) && q.opt("unit") is String) " ${q.getString("unit")}" else ""
        return "$value$unit${if (q.opt("status") == "derived") " (derived)" else ""}"
    }

    // ---------- feasibility (PRD section 9) ----------

    val FEAS_KIND = mapOf("wavelength" to 1, "bandwidth" to 2, "spd" to 3, "irradiance" to 4, "illuminance" to 5, "luminance" to 6, "duration" to 7, "energy_density" to 8, "area" to 9, "distance" to 10)
    const val MET = 0; const val NOT_MET = 1; const val NOT_PHYSICAL = 2; const val DEVICE_UNAVAILABLE = 3; const val DEVICE_NOT_VALIDATED = 4
    const val NOT_REQUIRED = 5; const val PROTOCOL_INCOMPLETE = 6; const val NEEDS_REVIEW = 7
    val OVERALL = mapOf(1 to "achievable", 2 to "partial", 3 to "not_achievable", 4 to "insufficient")
    const val DEV_UNAVAILABLE = 0; const val DEV_VALIDATED = 1; const val DEV_NOT_VALIDATED = 2; const val DEV_UNMEASURED = 3

    /** The core functions feasibility() needs; VlpCore on the device, the host build in tests. */
    interface FeasCore {
        fun fill(id: Int, values: List<Double>)
        fun feasWavelength(req: Int, lo: Double, hi: Double, dev: Int): Int
        fun feasParam(kind: Int, req: Int, lo: Double, hi: Double, dev: Int, dlo: Double, dhi: Double): Int
        fun feasEnergy(req: Int, irr: Int, dur: Int): Int
        fun feasOverall(): Int
        fun feasEmitted(lo: Double, hi: Double): Int
    }

    data class Cap(val status: Int, val max: Double? = null)
    data class Capabilities(
        val wavelengthStatus: Int, val peaks: List<Double>, val irradiance: Cap, val illuminance: Cap, val luminance: Cap, val area: Cap,
        val distanceStatus: Int, val distances: List<Double>, val spdStatus: Int, val bandwidthStatus: Int, val synthetic: Boolean, val validated: Boolean,
    )

    private fun toMwCm2(v: Double, unit: String): Double? {
        val u = unit.replace("²", "2").replace("µ", "u").replace(Regex("\\s+"), "").lowercase()
        return when (u) { "mw/cm2" -> v; "w/m2" -> v * 0.1; "uw/cm2" -> v / 1000; else -> null }
    }

    private fun pvNumbers(v: Any?): List<Double> = when (v) {
        is Double -> if (v.isFinite()) listOf(v) else emptyList()
        is Number -> listOf(v.toDouble())
        is String -> runCatching { JSONArray(v).items().filter { isNum(it) }.map { d(it) } }.getOrDefault(emptyList())
        is JSONArray -> v.items().filter { isNum(it) }.map { d(it) }
        is List<*> -> v.filter { isNum(it) }.map { d(it) }
        else -> emptyList()
    }

    fun deviceCapabilities(profile: DeviceProfile, measurements: List<Measurement>): Capabilities {
        val synthDevice = profile.id.startsWith("synthetic-")
        val mine = measurements.filter { it.profileId == profile.id && (synthDevice || !it.synthetic) }
        val validated = profile.calStatus == "validated"
        val measuredStatus = if (validated) DEV_VALIDATED else DEV_NOT_VALIDATED
        fun fromProfile(p: PValue?): Pair<Int, Any?> {
            if (p == null || p.provenance == "unavailable" || p.value == null) return DEV_UNAVAILABLE to null
            return (if (p.provenance == "measured") measuredStatus else DEV_UNMEASURED) to p.value
        }
        fun best(quantity: String, conv: (Double, String) -> Double?): Pair<Double?, List<Double>> {
            var top: Double? = null; val distances = mutableListOf<Double>()
            for (m in mine) {
                if (!m.instrument.calibrated) continue
                for (r in m.readings) {
                    if (r.quantity != quantity || r.values.isEmpty()) continue
                    if (!synthDevice && r.provenance != "measured") continue
                    val x = conv(r.values.sum() / r.values.size, r.unit) ?: continue
                    if (!x.isFinite()) continue
                    if (top == null || x > top) top = x
                    m.geometry.distanceCm?.let { if (it.isFinite()) distances += it }
                }
            }
            return top to distances
        }
        fun capOf(b: Pair<Double?, List<Double>>, p: PValue?): Cap {
            if (b.first != null) return Cap(measuredStatus, b.first)
            val (st, v) = fromProfile(p)
            val n = pvNumbers(v)
            return if (v is Number && n.isNotEmpty()) Cap(st, n[0]) else Cap(DEV_UNAVAILABLE, null)
        }
        val (pst, pv) = fromProfile(profile.optical["peak_wavelengths"])
        val peaks = pvNumbers(pv)
        val irr = best("irradiance") { v, u -> toMwCm2(v, u) }
        val lux = best("illuminance") { v, u -> if (Regex("^(lx|lux)$", RegexOption.IGNORE_CASE).matches(u.trim())) v else null }
        val lum = best("luminance") { v, u -> if (Regex("^cd/m2$|^cd/m²$|^nits?$", RegexOption.IGNORE_CASE).matches(u.trim())) v else null }
        val (ws, wv) = fromProfile(profile.display["active_area_width"])
        val (hs, hv) = fromProfile(profile.display["active_area_height"])
        val area = if (wv is Number && hv is Number) {
            val st = if (maxOf(ws, hs) == DEV_VALIDATED) DEV_VALIDATED else if (ws == DEV_UNMEASURED || hs == DEV_UNMEASURED) DEV_UNMEASURED else DEV_NOT_VALIDATED
            Cap(st, d(wv) * d(hv) / 100)
        } else Cap(DEV_UNAVAILABLE, null)
        val ds = (irr.second + lux.second).distinct().sorted()
        val spd = mine.any { m -> m.spectrum?.let { it.spectrometerCalibrated && it.kind == "absolute" && it.values.isNotEmpty() } == true }
        return Capabilities(
            wavelengthStatus = if (peaks.isNotEmpty()) pst else DEV_UNAVAILABLE, peaks = peaks,
            irradiance = capOf(irr, profile.optical["irradiance"]), illuminance = capOf(lux, profile.optical["max_illuminance"]), luminance = capOf(lum, profile.optical["max_luminance"]),
            area = area, distanceStatus = if (ds.isNotEmpty()) measuredStatus else DEV_UNAVAILABLE, distances = ds,
            spdStatus = if (spd) measuredStatus else DEV_UNAVAILABLE, bandwidthStatus = DEV_UNAVAILABLE, synthetic = synthDevice, validated = validated,
        )
    }

    val KIND_LABEL = mapOf("wavelength" to "Wavelength", "bandwidth" to "Bandwidth", "spd" to "Spectral power distribution", "irradiance" to "Irradiance", "illuminance" to "Illuminance",
        "luminance" to "Luminance", "duration" to "Exposure duration", "energy_density" to "Energy density", "area" to "Illuminated area", "distance" to "Exposure distance")

    data class Row(val kind: String, val label: String, val required: String, val lo: Double?, val hi: Double?, val outcome: Int, val device: String,
                   val difference: Double? = null, val ratio: Double? = null, val derived: Boolean = false, val dark: List<String> = emptyList(), val tolerance: Double? = null, val channel: String? = null)
    data class Feasibility(val overall: String, val rows: List<Row>, val missing: List<String>, val hardware: List<String>, val synthetic: Boolean, val notes: List<String> = emptyList())

    fun feasibility(core: FeasCore, spec: Spec, rec: JSONObject, cap: Capabilities, index: Index? = null): Feasibility {
        val rows = mutableListOf<Row>()
        val regions = (rec.v("regions") as? JSONArray)?.items()?.filterIsInstance<String>()?.filter { spec.regionByCode.containsKey(it) } ?: emptyList()
        val dark = regions.filter { core.feasEmitted(spec.regionByCode.getValue(it).minNm, minOf(spec.regionByCode.getValue(it).maxNm, 1e6)) == 0 }
        val wl = canonicalRange(spec, rec.v("wavelength"), "wavelength")
        val bw = canonicalRange(spec, rec.v("bandwidth"), "bandwidth")
        var wlo: Double? = null; var whi: Double? = null
        if (wl != null) {
            if (wl.lo == wl.hi) { val half = if (bw != null) bw.hi / 2 else WAVELENGTH_TOL_NM; wlo = wl.lo - half; whi = wl.hi + half } else { wlo = wl.lo; whi = wl.hi }
        }
        core.fill(2, cap.peaks)
        val devPeaks = if (cap.peaks.isNotEmpty()) "${cap.peaks.joinToString(", ") { jsNum(it) }} nm" else "Unavailable"
        // v0.5.1: discrete channels are judged one by one, so every channel must be met.
        val chans = (rec.v("channels") as? JSONArray)?.objects()?.filter { canonicalRange(spec, it.v("wavelength"), "wavelength") != null } ?: emptyList()
        if (chans.isNotEmpty()) {
            var anyDark = false
            for (c in chans) {
                val cw = canonicalRange(spec, c.v("wavelength"), "wavelength")!!
                val cb = canonicalRange(spec, c.v("bandwidth"), "bandwidth")
                var lo = cw.lo; var hi = cw.hi
                if (cw.lo == cw.hi) { val half = if (cb != null) cb.hi / 2 else WAVELENGTH_TOL_NM; lo = cw.lo - half; hi = cw.hi + half }
                val cDark = core.feasEmitted(lo, hi) == 0
                if (cDark) anyDark = true
                val o = if (cDark) NOT_PHYSICAL else core.feasWavelength(1, lo, hi, cap.wavelengthStatus)
                val lab = jsStr(c.v("label"))
                rows += Row("wavelength", "${KIND_LABEL.getValue("wavelength")} ($lab)", formatQuantity(c.v("wavelength")), lo, hi, o, devPeaks,
                    tolerance = if (cw.lo == cw.hi && cb == null) WAVELENGTH_TOL_NM else null, channel = lab)
            }
            if (dark.isNotEmpty() && !anyDark) rows += Row("wavelength", KIND_LABEL.getValue("wavelength"), regions.joinToString(", ") { spec.regionByCode.getValue(it).name }, null, null, NOT_PHYSICAL, devPeaks, dark = dark)
        } else {
            val wOut = when {
                dark.isNotEmpty() -> NOT_PHYSICAL
                wl != null -> core.feasWavelength(1, wlo!!, whi!!, cap.wavelengthStatus)
                regions.isNotEmpty() -> NOT_REQUIRED
                else -> PROTOCOL_INCOMPLETE
            }
            rows += Row("wavelength", KIND_LABEL.getValue("wavelength"),
                if (wl != null) formatQuantity(rec.v("wavelength")) else if (regions.isNotEmpty()) regions.joinToString(", ") { spec.regionByCode.getValue(it).name } else "Unavailable",
                wlo, whi, wOut, devPeaks, dark = dark, tolerance = if (wl != null && wl.lo == wl.hi && bw == null) WAVELENGTH_TOL_NM else null)
        }
        if (rec.has("bandwidth")) rows += Row("bandwidth", KIND_LABEL.getValue("bandwidth"), formatQuantity(rec.v("bandwidth")), if (bw != null) 0.0 else null, bw?.hi,
            core.feasParam(2, if (bw != null) 1 else 0, 0.0, bw?.hi ?: 0.0, cap.bandwidthStatus, 0.0, 0.0), "Unavailable")
        if (rec.has("spd")) {
            val spd = rec.v("spd") as? JSONObject
            val r = if (spd != null && spd.opt("status") == "reported") 1 else 0
            rows += Row("spd", KIND_LABEL.getValue("spd"), if (r == 1) ((spd!!.v("description") as? String)?.ifEmpty { null } ?: "Reported") else "Unavailable", null, null,
                core.feasParam(3, r, 0.0, 0.0, cap.spdStatus, 0.0, 0.0), if (cap.spdStatus != 0) "Measured spectrum" else "Unavailable")
        }
        fun amount(k: String, c: Cap): Int? {
            if (!rec.has(k)) return null
            val r = canonicalRange(spec, rec.v(k), k)
            val o = core.feasParam(FEAS_KIND.getValue(k), if (r != null) 1 else 0, r?.lo ?: 0.0, r?.hi ?: 0.0, c.status, 0.0, c.max ?: 0.0)
            val withDiff = r != null && c.max != null && r.lo > 0
            rows += Row(k, KIND_LABEL.getValue(k), formatQuantity(rec.v(k)), r?.lo, r?.hi, o,
                if (c.max != null) "${fmt(c.max)} ${spec.units.getValue(k).canonical} (most measured)" else "Unavailable",
                difference = if (withDiff) c.max!! - r!!.lo else null, ratio = if (withDiff) c.max!! / r!!.lo else null)
            return o
        }
        val ed = canonicalRange(spec, rec.v("energy_density"), "energy_density")
        val dur = canonicalRange(spec, rec.v("duration"), "duration")
        val irrOut: Int? = if (rec.has("irradiance") && !reported(rec.v("irradiance")) && ed != null && dur != null && ed.lo == ed.hi && dur.lo == dur.hi && dur.lo > 0) {
            val need = ed.lo * 1000 / dur.lo
            val o = core.feasParam(4, 2, need, need, cap.irradiance.status, 0.0, cap.irradiance.max ?: 0.0)
            rows += Row("irradiance", KIND_LABEL.getValue("irradiance"), "${fmt(need)} mW/cm2 (derived from energy density and duration)", need, need, o,
                if (cap.irradiance.max != null) "${fmt(cap.irradiance.max)} mW/cm2 (most measured)" else "Unavailable",
                difference = cap.irradiance.max?.let { it - need }, ratio = cap.irradiance.max?.let { it / need }, derived = true)
            o
        } else amount("irradiance", cap.irradiance)
        amount("illuminance", cap.illuminance)
        amount("luminance", cap.luminance)
        var durOut: Int? = null
        if (rec.has("duration")) {
            durOut = core.feasParam(7, if (dur != null) 1 else 0, dur?.lo ?: 0.0, dur?.hi ?: 0.0, DEV_VALIDATED, 0.0, 0.0)
            rows += Row("duration", KIND_LABEL.getValue("duration"), formatQuantity(rec.v("duration")), dur?.lo, dur?.hi, durOut, "App sessions: 10 s to 180 min")
        }
        if (rec.has("energy_density")) {
            val o = core.feasEnergy(if (ed != null) 1 else 0, irrOut ?: NOT_REQUIRED, durOut ?: NOT_REQUIRED)
            rows += Row("energy_density", KIND_LABEL.getValue("energy_density"), formatQuantity(rec.v("energy_density")), ed?.lo, ed?.hi, o, "Follows irradiance and duration")
        }
        amount("area", cap.area)
        if (rec.has("distance")) {
            val r = canonicalRange(spec, rec.v("distance"), "distance")
            val near = if (r != null && cap.distances.isNotEmpty()) cap.distances.reduce { a, b -> if (kotlin.math.abs(b - r.lo) < kotlin.math.abs(a - r.lo)) b else a } else null
            val o = core.feasParam(10, if (r != null) 1 else 0, r?.lo ?: 0.0, r?.hi ?: 0.0, if (near == null) DEV_UNAVAILABLE else cap.distanceStatus, near ?: 0.0, near ?: 0.0)
            rows += Row("distance", KIND_LABEL.getValue("distance"), formatQuantity(rec.v("distance")), r?.lo, r?.hi, o,
                if (cap.distances.isNotEmpty()) "Measured at ${cap.distances.joinToString(", ") { jsNum(it) }} cm" else "Unavailable")
        }
        core.fill(2, rows.map { FEAS_KIND.getValue(it.kind).toDouble() })
        core.fill(3, rows.map { it.outcome.toDouble() })
        var overall = OVERALL[core.feasOverall()] ?: "insufficient"
        val notes = mutableListOf<String>()
        if (isStudySummary(rec)) { if (rows.none { it.outcome == NOT_PHYSICAL }) overall = "insufficient"; notes += "Study-level summary, not a reproducible protocol: nothing to reproduce on a device." }
        if (hasValue(rec.v("melanopic_edi"))) {
            notes += "Melanopic EDI is reported; no device profile holds a measured melanopic EDI, so this cannot be judged. Photopic illuminance alone does not establish melanopic equivalence."
            if (overall == "achievable") overall = "insufficient"
        }
        if (readOnly(rec)) notes += "Read-only: clinical or high-risk record. The app never runs it, whatever the device can do."
        val missing = rows.filter { it.outcome == DEVICE_UNAVAILABLE || it.outcome == DEVICE_NOT_VALIDATED }.map { it.kind }
        val hardware = mutableListOf<String>()
        for (r in dark) hardware += "A dedicated ${spec.regionByCode.getValue(r).name} source: consumer displays emit visible light (400 to 750 nm) only."
        if (index != null) for (h in (rec.v("equipment") as? JSONArray)?.items() ?: emptyList()) {
            val n = (h as? String)?.let { index.records[it] } ?: continue
            if (n.rec.opt("kind") != "consumer_display") hardware += "${n.title} (${jsStr(n.rec.opt("kind")).replace("_", " ")}), named by the protocol."
        }
        return Feasibility(overall, rows, missing, hardware, cap.synthetic || rec.opt("synthetic") == true, notes)
    }

    // ---------- study-specific hardware assessment (v0.5.1) ----------

    val HW_CLASS_ORDER = listOf("used_in_study", "candidate_unverified", "physically_compatible", "partial_or_incompatible", "clinical_only")
    val HW_CLASS_LABEL = mapOf("used_in_study" to "Hardware used in the cited study", "candidate_unverified" to "Candidate hardware, unverified",
        "physically_compatible" to "Physical compatibility established by measurement", "partial_or_incompatible" to "Partial or incompatible", "clinical_only" to "Clinical-only or high-risk")
    const val HW_HEADING = "Study-specific hardware assessment"

    // ---------- spectral interactions, exposure sources and mechanism status (v0.5.2) ----------

    val INTERACTION_FIELDS = listOf("complementary_with" to "Complementary with", "antagonistic_to" to "Antagonistic to", "additive_with" to "Additive with")
    val EXPOSURE_SOURCE_LABEL = mapOf("electronic_display" to "Electronic display (phone, tablet, monitor)", "dedicated_red_device" to "Dedicated red-light device",
        "dedicated_nir_device" to "Dedicated near-infrared device", "natural_daylight" to "Natural daylight", "specialized_equipment" to "Other specialised optical equipment")
    val SOURCE_APPLICABILITY_LABEL = mapOf("used_in_study" to "Used in the cited study", "emits_the_band" to "Emits this spectral region (output not verified)",
        "partial" to "Covers part of this exposure only", "cannot_emit_the_band" to "Cannot emit this spectral region", "not_assessed" to "Not assessed")
    val MECHANISM_STATUS_LABEL = mapOf("established" to "Established", "proposed" to "Proposed", "contested" to "Contested: competing interpretations", "hypothesis" to "Hypothesis, untested")

    data class StructGroup(val field: String, val label: String, val items: List<JSONObject>)

    /** Interactions of one effect, empty groups dropped. */
    fun interactionGroups(rec: JSONObject): List<StructGroup> = INTERACTION_FIELDS
        .map { (f, label) -> StructGroup(f, label, (rec.v(f) as? JSONArray)?.objects() ?: emptyList()) }
        .filter { it.items.isNotEmpty() }

    /** Exposure-source rows of a record, in the spec's order. */
    fun exposureSources(spec: Spec, rec: JSONObject): List<JSONObject> {
        val order = spec.enums.getValue("exposure_source")
        return ((rec.v("exposure_sources") as? JSONArray)?.objects() ?: emptyList()).sortedBy { order.indexOf(it.v("source") as? String ?: "") }
    }

    /** True when a screen cannot give this exposure at all. */
    fun displayCannotReproduce(rec: JSONObject): Boolean =
        ((rec.v("exposure_sources") as? JSONArray)?.objects() ?: emptyList()).any { it.v("source") == "electronic_display" && it.v("applicability") == "cannot_emit_the_band" }

    data class HwProto(val id: String, val title: String)
    data class HwItem(val hardware: String, val name: String, val kind: String?, val storedClass: String?, val shownClass: String, val protocols: List<HwProto>, val reason: String, val measurement: String?, val note: String?)
    data class HwGroup(val cls: String, val label: String, val items: List<HwItem>)

    /** See web/js/knowledge.js hardwareAssessment: displays are shown as physically compatible only with validated, achievable feasibility for every linked protocol. */
    fun hardwareAssessment(index: Index, rec: JSONObject, judge: ((String, JSONObject) -> String?)? = null): List<HwGroup> {
        val list = rec.v("hardware_assessment") as? JSONArray ?: return emptyList()
        val items = list.objects().map { it ->
            val hid = jsStr(it.v("hardware"))
            val h = index.records[hid]
            val hw = h?.rec
            val protos = ((it.v("protocols") as? JSONArray)?.items() ?: emptyList()).filterIsInstance<String>().filter { p -> index.records.containsKey(p) }
            val stored = it.v("class") as? String
            var shown = if (stored != null && stored in HW_CLASS_ORDER) stored else "candidate_unverified"
            var note: String? = null
            if (shown == "physically_compatible" && hw != null && hw.opt("kind") == "consumer_display") {
                val dev = hw.v("device_profile") as? String
                val ok = dev != null && judge != null && protos.isNotEmpty() && protos.all { p -> judge(dev, index.records.getValue(p).rec) == "achievable" }
                if (!ok) { shown = "candidate_unverified"; note = "Measurement pending: the device's validated calibration does not show the published requirements met." }
            }
            HwItem(hid, h?.title ?: hid, hw?.v("kind") as? String, stored, shown, protos.map { p -> HwProto(p, index.records.getValue(p).title) },
                it.v("reason") as? String ?: "", it.v("measurement") as? String, note)
        }
        return HW_CLASS_ORDER.map { c -> HwGroup(c, HW_CLASS_LABEL.getValue(c), items.filter { it.shownClass == c }) }.filter { it.items.isNotEmpty() }
    }

    /** One channel, arm or hardware item as one line of text. */
    fun structText(index: Index, struct: String, it: JSONObject): String {
        fun t(x: String) = index.records[x]?.title ?: x
        return when (struct) {
            "channel" -> {
                val extra = listOf("bandwidth", "irradiance", "spectral_irradiance", "energy_density", "optical_power").filter { k -> it.v(k) is JSONObject }.map { k -> "${k.replace("_", " ")} ${describeQuantity(it.v(k))}" }
                "${jsStr(it.v("label"))}: ${describeQuantity(it.v("wavelength"))}${if (extra.isNotEmpty()) ", ${extra.joinToString(", ")}" else ""}"
            }
            "arm" -> {
                val n = it.v("n")
                val desc = (it.v("description") as? String)?.ifEmpty { null }
                "${jsStr(it.v("label"))} (${(it.v("role") as? String ?: "").replace("_", " ")}${if (isInt(n)) ", n = ${jsNum(d(n))}" else ""})${if (desc != null) ": $desc" else ""}${(it.v("protocol") as? String)?.let { p -> " [$p]" } ?: ""}"
            }
            "interaction" -> {
                val finding = (it.v("finding") as? String)?.ifEmpty { null }
                val ctx = (it.v("context") as? String)?.ifEmpty { null }
                "${t(jsStr(it.v("effect")))} (${(it.v("evidence") as? String ?: "").replace("_", " ")})${if (finding != null) ": $finding" else ""}${if (ctx != null) " [$ctx]" else ""}"
            }
            "source_item" -> {
                val reason = (it.v("reason") as? String)?.ifEmpty { null }
                val cal = (it.v("calibration") as? String)?.ifEmpty { null }
                val src = it.v("source") as? String
                val ap = it.v("applicability") as? String
                "${EXPOSURE_SOURCE_LABEL[src] ?: jsStr(src)}: ${SOURCE_APPLICABILITY_LABEL[ap] ?: jsStr(ap)}${if (reason != null) " ($reason)" else ""}${if (cal != null) " Calibration: $cal" else ""}"
            }
            "hardware_item" -> {
                val reason = (it.v("reason") as? String)?.ifEmpty { null }
                val c = it.v("class")
                "${t(jsStr(it.v("hardware")))}: ${HW_CLASS_LABEL[c as? String] ?: jsStr(c)}${if (reason != null) " ($reason)" else ""}"
            }
            else -> ""
        }
    }

    // ---------- exports ----------

    private fun esc(s: String) = s.replace(Regex("[{}\\\\]"), "")
    private fun JSONObject.s(k: String): String? = (v(k) as? String)?.ifEmpty { null }

    fun exportReferences(index: Index, ids: List<String>, format: String): String {
        val pubs = ids.mapNotNull { index.records[it] }.filter { it.type == "publications" }
        fun authors(p: JSONObject) = (p.v("authors") as? JSONArray)?.items()?.map { jsStr(it) } ?: emptyList()
        return when (format) {
            "csl" -> JSONArray(pubs.map { r ->
                val p = r.rec
                val o = JSONObject().put("id", p.getString("id")).put("type", "article-journal").put("title", p.opt("title")).put("author", JSONArray(authors(p).map { JSONObject().put("literal", it) }))
                if (isInt(p.v("year"))) o.put("issued", JSONObject().put("date-parts", JSONArray().put(JSONArray().put(d(p.v("year")).toLong()))))
                p.s("journal")?.let { o.put("container-title", it) }
                p.s("doi")?.let { o.put("DOI", it) }
                p.s("pmid")?.let { o.put("PMID", it) }
                p.s("url")?.let { o.put("URL", it) }
                if (r.synthetic) o.put("note", "SYNTHETIC test record, not a real publication")
                o
            }).toString(2)
            "bibtex" -> pubs.joinToString("\n\n") { r ->
                val p = r.rec
                val f = listOf("title" to p.s("title"), "author" to authors(p).joinToString(" and ").ifEmpty { null }, "journal" to p.s("journal"),
                    "year" to (if (isInt(p.v("year"))) jsNum(d(p.v("year"))) else null), "doi" to p.s("doi"), "pmid" to p.s("pmid"), "url" to p.s("url"),
                    "note" to (if (r.synthetic) "SYNTHETIC test record, not a real publication" else null))
                    .filter { it.second != null }.map { "  ${it.first} = {${esc(it.second!!)}}" }
                "@article{${p.getString("id")},\n${f.joinToString(",\n")}\n}"
            }
            "ris" -> pubs.joinToString("\n") { r ->
                val p = r.rec
                val l = mutableListOf("TY  - JOUR", "ID  - ${p.getString("id")}", "TI  - ${jsStr(p.v("title"))}") + authors(p).map { "AU  - $it" }
                val m = l.toMutableList()
                p.s("journal")?.let { m += "JO  - $it" }
                if (isInt(p.v("year"))) m += "PY  - ${jsNum(d(p.v("year")))}"
                p.s("doi")?.let { m += "DO  - $it" }
                p.s("url")?.let { m += "UR  - $it" }
                if (r.synthetic) m += "N1  - SYNTHETIC test record, not a real publication"
                m += "ER  - "
                m.joinToString("\n")
            }
            else -> pubs.joinToString("\n") { citation(it.rec) + if (it.synthetic) " [SYNTHETIC test record]" else "" }
        }
    }

    fun citation(p: JSONObject): String {
        val a = (p.v("authors") as? JSONArray)?.items()?.map { jsStr(it) } ?: emptyList()
        val who = if (a.size > 3) "${a.take(3).joinToString(", ")}, et al." else a.joinToString(", ")
        val year = if (isInt(p.v("year"))) "${jsNum(d(p.v("year")))}." else ""
        return "$who. ${jsStr(p.v("title"))}. ${p.s("journal")?.let { "$it. " } ?: ""}$year${p.s("doi")?.let { " doi:$it" } ?: ""}".replace(Regex("\\s+"), " ").trim()
    }

    data class Link(val label: String, val url: String)
    fun publicationLinks(p: JSONObject): List<Link> {
        val out = mutableListOf<Link>()
        (p.v("doi") as? String)?.let { out += Link("doi:$it", "https://doi.org/$it") }
        (p.v("pmid") as? String)?.let { out += Link("PubMed $it", "https://pubmed.ncbi.nlm.nih.gov/$it/") }
        (p.v("url") as? String)?.let { out += Link("Source", it) }
        return out
    }

    fun deepLink(id: String) = "$SITE#kb/${java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")}"

    fun summaryMarkdown(index: Index, id: String): String {
        val r = index.records[id] ?: return ""
        val spec = index.spec
        val t = spec.types.getValue(r.type)
        val lines = mutableListOf("## ${r.title}", "", "Record $id (${t.label}) · dataset ${r.dataset} · ${deepLink(id)}")
        if (r.synthetic) { lines += ""; lines += "**SYNTHETIC test record. Not scientific evidence.**" }
        lines += ""
        for (f in t.fields) {
            val v = r.rec.v(f.name)
            if (v == null || f.name == t.titleField) continue
            val s: String? = when {
                f.type in listOf("quantity", "tquantity", "spd") -> if (v is JSONObject && listOf("reason", "original", "measurement_location", "uncertainty", "reason_note").any { k -> v.v(k).let { x -> x != null && x != "" && x != false && !(x is Number && x.toDouble() == 0.0) } }) describeQuantity(v) else formatQuantity(v)
                f.type == "objects" -> if (v is JSONArray && v.length() > 0) v.objects().joinToString("; ") { structText(index, f.struct!!, it) } else null
                v is JSONArray -> if (v.length() > 0) v.items().joinToString("; ") { jsStr(it) } else null
                v is JSONObject -> null
                else -> jsStr(v)
            }
            if (!s.isNullOrEmpty()) lines += "- ${f.name.replace("_", " ")}: $s"
        }
        lines += "- verification: ${verif(r.rec)}"
        if (r.type == "protocols") {
            val c = recordCompleteness(r.rec)
            if (c.kind == "summary") lines += "- completeness: ${PROFILE_LABEL.getValue(c.profile!!)}: study-level summary, not a reproducible protocol"
            else if (c.kind != "legacy") lines += "- completeness: ${PROFILE_LABEL.getValue(c.profile!!)}: ${if (c.complete) "complete for this kind of study" else "missing ${c.missing.joinToString("; ") { m -> "${m.label} (${m.states.joinToString(", ") { x -> "${x.field.replace("_", " ")}: ${FIELD_STATE_LABEL.getValue(x.state)}" }})" }}"}"
        }
        val rel = related(index, id).filter { index.records.containsKey(it.id) }
        if (rel.isNotEmpty()) {
            lines += ""; lines += "Related records:"
            for (x in rel) lines += "- ${if (x.dir == "out") x.rel else "${x.rel} of"}: ${index.records.getValue(x.id).title} (${x.id})"
        }
        val pubs = rel.filter { index.records.getValue(it.id).type == "publications" }.map { it.id }.toMutableList()
        if (r.type == "publications") pubs.add(0, id)
        if (pubs.isNotEmpty()) { lines += ""; lines += "References:"; lines += exportReferences(index, pubs.distinct(), "text").split("\n").map { "- $it" } }
        return lines.joinToString("\n")
    }

    fun describe(messages: JSONObject, e: Issue): String =
        "${if (e.path.isNotEmpty()) "${e.path}: " else ""}${messages.optString(e.code, e.code)}${e.detail?.let { " ($it)" } ?: ""}"
}
