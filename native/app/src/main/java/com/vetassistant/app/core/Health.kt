package com.vetassistant.app.core

import org.w3c.dom.Element

/** الشهادات الصحية: شهادة لكل مربٍّ في ملف واحد، بتعرّف على أسطر القالب (عربي/فرنسي) أو بخانات {{name}}. */

class HcRule(val id: String, val lang: String, val keys: List<String>, val test: Regex, val apply: (Element, Map<String, String>) -> Boolean)

/** يستبدل رقم AVN في السطر إن وُجد (يُرجع false دائماً ليكمل استبدال المنطقة). */
private fun hcAvn(p: Element, v: Map<String, String>): Boolean {
    if (v["avn"].isNullOrEmpty() || v["avn"]!!.startsWith(".")) return false
    replaceInParagraph(p, rx("(AVN[\\s\\u200e\\u200f]*[:：]?[\\s\\u200e\\u200f]*)(\\d+)")) { it.groupValues[1] + v["avn"] }
    replaceInParagraph(p, rx("(\\d+)(\\s*[:：]\\s*AVN)")) { v["avn"] + it.groupValues[2] }
    return false
}
private infix fun Boolean.or(o: Boolean) = this || o

private val NUM_LAST = rx("((?:رقم|N[°ºo])\\s*[:：]\\s*)(\\S*)\\s*$")

val HC_RULES: List<HcRule> = listOf(
    HcRule("cin_ar", "ar", listOf("cin"), rx("التعريف")) { p, v -> replaceInParagraph(p, rx("(رقم\\s*[:：]?\\s*)(\\S.*)?$")) { it.groupValues[1] + v["cin"] } },
    HcRule("cin_fr", "fr", listOf("cin"), rx("\\bCIN\\b|identit[ée]\\s+nationale")) { p, v ->
        replaceInParagraph(p, rx("(CIN\\s*[:：]?\\s*(?:N[°ºo]\\s*[:：]?\\s*)?)(\\S.*)?$")) { it.groupValues[1] + v["cin"] } ||
            replaceInParagraph(p, rx("(identit[ée]\\s+nationale\\s*(?:N[°ºo]\\s*)?[:：]?\\s*)(\\S.*)?$")) { it.groupValues[1] + v["cin"] }
    },
    HcRule("decl_ar", "ar", listOf("name", "father"), rx("المصرح بها")) { p, v ->
        replaceInParagraph(p, rx("(المصرح بها من طرف(?:\\s+السيد)?\\s*[:：]?\\s*)(.*?)(\\s*ابن\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["name"] + it.groupValues[3] + v["father"] }
    },
    HcRule("decl_fr", "fr", listOf("name", "father"), rx("d[ée]clar[ée]\\s+par")) { p, v ->
        replaceInParagraph(p, rx("(D[ée]clar[ée]\\s+par\\s+(?:M\\.?\\s*)?[:：]?\\s*)(.*?)(\\s+fils\\s+de\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["name"] + it.groupValues[3] + v["father"] }
    },
    HcRule("comm_ar", "ar", listOf("municipality", "daira"), rx("بلدية")) { p, v ->
        replaceInParagraph(p, rx("(بلدية\\s*[:：]?\\s*)(.*?)(\\s*دائرة\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["municipality"] + it.groupValues[3] + v["daira"] } ||
            replaceInParagraph(p, rx("(بلدية\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["municipality"] }
    },
    HcRule("comm_fr", "fr", listOf("municipality", "daira"), rx("\\bCommune\\b")) { p, v ->
        replaceInParagraph(p, rx("(Commune\\s*[:：]?\\s*)(.*?)(\\s+Da[iï]ra\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["municipality"] + it.groupValues[3] + v["daira"] } ||
            replaceInParagraph(p, rx("(Commune\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["municipality"] }
    },
    HcRule("area_ar", "ar", listOf("area"), rx("منطقة\\s*[:：]")) { p, v ->
        hcAvn(p, v) or replaceInParagraph(p, rx("(منطقة\\s*[:：]?\\s*)(.*?)(?=\\s*(?:\\d{3,}\\s*[:：]\\s*AVN|AVN)|$)")) { it.groupValues[1] + v["area"] }
    },
    HcRule("area_fr", "fr", listOf("area"), rx("\\bZone(?:\\s+lieu)?\\s*[:：]")) { p, v ->
        hcAvn(p, v) or replaceInParagraph(p, rx("(Zone(?:\\s+lieu)?\\s*[:：]?\\s*)(.*?)(?=\\s*AVN|$)")) { it.groupValues[1] + v["area"] }
    },
    HcRule("place_ar", "ar", listOf("place", "date"), rx("حرر\\s*في")) { p, v ->
        replaceInParagraph(p, rx("(حرر\\s*في\\s*[:：]?\\s*)(.*?)(\\s*بتاريخ\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["place"] + it.groupValues[3] + v["date"] } ||
            replaceInParagraph(p, rx("(حرر\\s*في\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["place"] }
    },
    HcRule("place_fr", "fr", listOf("place", "date"), rx("Fait\\s*[àa]|[ée]tabli\\s*[àa]")) { p, v ->
        replaceInParagraph(p, rx("((?:Fait|[ée]tabli)\\s*[àa]\\s*[:：]?\\s*)(.*?)(\\s+le\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["place"] + it.groupValues[3] + v["date"] } ||
            replaceInParagraph(p, rx("((?:Fait|[ée]tabli)\\s*[àa]\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["place"] }
    },
    HcRule("wilaya_ar", "ar", listOf("wilaya"), rx("^\\s*ولاية\\s*[:：]")) { p, v -> replaceInParagraph(p, rx("(ولاية\\s*[:：]?\\s*)(.*)$")) { it.groupValues[1] + v["wilaya"] } },
    HcRule("dir_ar", "ar", listOf("wilaya"), rx("^\\s*مدير\\S*\\s+المص\\S*\\s+الفلاح")) { p, v ->
        replaceInParagraph(p, rx("(مدير\\S*\\s+المص\\S*\\s+الفلاح\\S*\\s*(?:للولاي\\S*\\s+|لولاي\\S*\\s+|ولاية\\s+)?)(.*)$")) { it.groupValues[1] + v["wilaya"] }
    },
    HcRule("insp_ar", "ar", listOf("wilaya"), rx("^\\s*المفتشي\\S*\\s+البيطري\\S*\\s+للولاي")) { p, v ->
        replaceInParagraph(p, rx("(المفتشي\\S*\\s+البيطري\\S*\\s+للولاي\\u0640*ة\\s*)(.*)$")) { it.groupValues[1] + v["wilaya"] }
    },
    HcRule("vet_ar", "ar", listOf("vet"), rx("(?:ال|لل)ط\\u0640*ب\\u0640*ي\\u0640*ب\\u0640*\\s+ال\\u0640*ب\\u0640*ي\\u0640*ط\\u0640*ر\\u0640*ي\\u0640*\\s*[:：]")) { p, v ->
        replaceInParagraph(p, rx("((?:ال|لل)ط\\u0640*ب\\u0640*ي\\u0640*ب\\u0640*\\s+ال\\u0640*ب\\u0640*ي\\u0640*ط\\u0640*ر\\u0640*ي\\u0640*\\s*[:：]\\s*)(.*)$")) { it.groupValues[1] + v["vet"] }
    },
    HcRule("vet_fr", "fr", listOf("vet"), rx("V[ée]t[ée]rinaire\\s+(?:Mandat[ée]e?)?\\s*[:：]")) { p, v ->
        replaceInParagraph(p, rx("(V[ée]t[ée]rinaire\\s+(?:Mandat[ée]e?)?\\s*[:：]\\s*)(.*?)(?=\\s+AVN|$)")) { it.groupValues[1] + v["vet"] }
    },
    HcRule("number", "", listOf("number"), rx("^.{0,60}(?:رقم|N[°ºo])\\s*[:：]\\s*\\S*\\s*$")) { p, v -> replaceInParagraph(p, NUM_LAST) { it.groupValues[1] + v["number"] } },
)

fun hasAr(s: String?) = (s ?: "").any { it in '؀'..'ۿ' }

private val PH = rx("\\{\\{\\s*(\\w+)\\s*\\}\\}")
private val NUMCELL = Regex("^[\\d\\s.,…_\\-]*$")

fun hcRuleFor(text: String): HcRule? = HC_RULES.firstOrNull { it.test.containsMatchIn(text) }

/** آخر عنصر في وحدة الشهادة الأولى (قبل فاصل الصفحة الأول أو sectPr). */
fun hcUnitEnd(kids: List<Element>): Int {
    for (i in 1 until kids.size) {
        val n = kids[i]
        if (n.localName == "sectPr") break
        if (n.deep("pageBreakBefore").isNotEmpty()) return i - 1
        if (n.deep("br").any { it.attrW("type") == "page" } || n.deep("sectPr").isNotEmpty()) return i
    }
    val last = kids.lastOrNull()
    return if (last != null && last.localName == "sectPr") kids.size - 2 else kids.size - 1
}

private class Cls(val sp: String, val fem: Boolean)

private fun norm2(l: String) = normalizeHeader(l).replace(Regex("[أإآ]"), "ا").replace("ة", "ه")

private fun hcCls(label: String): Cls {
    val n = norm2(label)
    val fem = Regex("brebis|نعاج|chevre|معزات|معزه|femelle|اناث|انثي|انثى").containsMatchIn(n)
    val sp = when {
        Regex("brebis|نعاج|نعجه|ovin|اغنام|غنم|خراف").containsMatchIn(n) -> "ovin"
        Regex("caprin|chevre|ماعز|معز").containsMatchIn(n) -> "caprin"
        else -> ""
    }
    return Cls(sp, fem)
}

fun hcBov(label: String): String {
    val n = norm2(label)
    return when {
        Regex("velle|عجله صغيره|عجلات صغيره").containsMatchIn(n) -> "velle"
        Regex("veau|عجل صغير|عجول صغيره|رضيع").containsMatchIn(n) -> "veau"
        Regex("genisse|بكيره|بكارى|عجله(?! صغيره)|عجلات").containsMatchIn(n) -> "genisse"
        Regex("taurillon|bouvillon").containsMatchIn(n) -> "taurillon"
        Regex("taureau|ثور|ثيران").containsMatchIn(n) -> "taureau"
        Regex("vache|laiti|حلوب|بقره|بقرات").containsMatchIn(n) -> "vache"
        Regex("(^|[^a-z])عجل($|[^ه])").containsMatchIn(n) -> "taurillon"
        else -> ""
    }
}

fun hcKeyForLabel(label: String, cols: List<Col>?): String {
    val old = keyForLabel(label, cols)
    val L = hcCls(label)
    if (!cols.isNullOrEmpty() && L.sp.isNotEmpty()) {
        val cand = cols.filter { it.field != "number" && isNumCol(it) }.map { x ->
            val c = when (x.field) {
                "sheep" -> Cls("ovin", false)
                "ewes" -> Cls("ovin", true)
                else -> hcCls(x.label)
            }
            x to c
        }.filter { it.second.sp.isNotEmpty() }
        if (cand.isNotEmpty()) {
            val hit = cand.firstOrNull { it.second.sp == L.sp && it.second.fem == L.fem }
            if (hit != null) return when (hit.first.field) { "sheep" -> "sheep"; "ewes" -> "ewes"; else -> "col:${hit.first.i}" }
            if (L.fem || L.sp == "caprin") return "unmatched"
        }
    }
    val B = hcBov(label)
    if (B.isNotEmpty() && !cols.isNullOrEmpty()) {
        val hit = cols.firstOrNull { it.field != "number" && isNumCol(it) && hcBov(it.label) == B }
        return if (hit != null) "col:${hit.i}" else "unmatched"
    }
    if (old.isEmpty() && Regex("بقر|ثور|ثيران|عجل|حلوب|ماشي|اغنام|غنم|نعاج|ماعز|معز|vache|genisse|taureau|taurillon|veau|velle|bovin|ovin|caprin|brebis|chevre|عدد|nbr|nombre|ملقح|vaccin")
            .containsMatchIn(normalizeHeader(label).replace(Regex("[أإآ]"), "ا"))
    ) return "unmatched"
    return old
}

class CountRow(val tbl: Element, val ri: Int, val key: String, val vi: Int, val label: String)

private fun okK(k: String) = k == "sheep" || k == "ewes" || k == "unmatched" || k.startsWith("col:")

/** صفوف/أعمدة الأعداد في جدول الشهادة (عدد الغنم، النعاج، أصناف الأبقار...). */
fun hcCountRows(tbl: Element, cols: List<Col>): List<CountRow> {
    val out = ArrayList<CountRow>()
    val trs = tbl.deep("tr")
    trs.forEachIndexed { ri, tr ->
        val cells = tr.cells()
        val texts = cells.map { clean(it.text()) }
        var key = ""
        var li = -1
        texts.forEachIndexed { i, t ->
            if (key.isNotEmpty() || t.isEmpty() || NUMCELL.matches(t)) return@forEachIndexed
            val k = hcKeyForLabel(t, cols)
            if (okK(k)) { key = k; li = i }
        }
        if (key.isEmpty()) return@forEachIndexed
        val vi = cells.indices.firstOrNull { it != li && NUMCELL.matches(texts[it]) } ?: -1
        if (vi >= 0 && !(key == "unmatched" && !texts[vi].any { it.isDigit() })) out.add(CountRow(tbl, ri, key, vi, texts[li]))
    }
    val grid = trs.map { tr -> tr.cells().let { cs -> cs to cs.map { clean(it.text()) } } }
    for (ri in 0 until grid.size - 1) {
        val h = grid[ri]
        val v = grid[ri + 1]
        if (h.first.size < 2 || h.first.size != v.first.size) continue
        if (!v.second.all { NUMCELL.matches(it) }) continue
        val keys = h.second.map { if (it.isEmpty() || NUMCELL.matches(it)) "" else hcKeyForLabel(it, cols) }
        if (keys.count { okK(it) } < 2) continue
        keys.forEachIndexed { i, k -> if (okK(k) && !(k == "unmatched" && !v.second[i].any { it.isDigit() })) out.add(CountRow(tbl, ri + 1, k, i, h.second[i])) }
    }
    return out
}

class HcAnalysis(val rules: List<Pair<String, String>>, val placeholders: List<String>, val counts: List<String>, val countLabels: List<String>, val warnings: List<String>)

fun hcAnalyze(d: Docx, cols: List<Col>): HcAnalysis {
    val kids = d.body.kids()
    val unit = kids.subList(0, hcUnitEnd(kids) + 1)
    val rules = ArrayList<Pair<String, String>>()
    val seen = HashSet<String>()
    val ph = LinkedHashSet<String>()
    for (n in unit) {
        val ps = if (n.localName == "p") listOf(n) else n.deep("p")
        for (p in ps) {
            val t = clean(p.text())
            if (t.isEmpty()) continue
            PH.findAll(t).forEach { ph.add(it.groupValues[1]) }
            if (PH.containsMatchIn(t)) continue
            val r = hcRuleFor(t)
            if (r != null && seen.add(r.id)) rules.add(r.id to r.lang)
        }
    }
    val counts = ArrayList<String>()
    val labels = ArrayList<String>()
    unit.filter { it.localName == "tbl" }.forEach { t -> hcCountRows(t, cols).forEach { counts.add(it.key); labels.add(it.label) } }
    val w = ArrayList<String>()
    if (rules.isEmpty() && ph.isEmpty()) w.add("لم أتعرف على أي سطر من الشهادة (الاسم، المنطقة، البلدية، بطاقة التعريف…). يمكنك استعمال خانات {{name}} و{{area}} و{{cin}}… داخل النموذج.")
    val keys = HC_RULES.filter { r -> rules.any { it.first == r.id } }.flatMap { it.keys }.toSet() + ph
    if ("name" !in keys) w.add("لم أجد في النموذج: الاسم")
    if ("number" !in keys) w.add("لم أجد في النموذج: رقم الشهادة")
    if ("date" !in keys) w.add("لم أجد في النموذج: التاريخ")
    if (counts.isEmpty() && "sheep" !in ph) w.add("لم أجد جدول أو سطر عدد الحيوانات الملقحة.")
    return HcAnalysis(rules, ph.toList(), counts, labels, w)
}

/** مجموعة: كل صفوف مربٍّ واحد عبر كل الجزئيات (شهادة واحدة). b = بيانات المربي من السجل إن عُرف. */
class HcGroup(
    val key: String,
    val b: Map<String, String>?,
    val rowName: String,
    val nums: MutableList<Int>,
    val sums: MutableMap<Int, Long>,
    val rows: MutableList<RowData>,
) {
    var number: String = ""
    var sheep: Long = 0
    var ewes: Long? = null
    /** تاريخ الشهادة الخاص بهذه المجموعة (نهاية شهر جزئيتها)؛ فارغ = التاريخ العام. */
    var date: String = ""
}

/** يجمع صفوف الجزئيات في شهادات: breederOf(row) تعطي بيانات السجل إن وُجدت. */
fun hcGroups(cols: List<Col>, parts: List<PartData>, breederOf: (RowData) -> Map<String, String>?, startSeq: Int = 0): List<HcGroup> {
    val nc = cols.firstOrNull { it.field in NAME_FIELDS } ?: return emptyList()
    val cc = cols.firstOrNull { it.field == "cin" }
    val sc = cols.firstOrNull { it.field == "sheep" } ?: usedCols(cols).firstOrNull()
    val ec = cols.firstOrNull { it.field == "ewes" }
    val map = LinkedHashMap<String, HcGroup>()
    var seq = startSeq
    for (p in parts) for (r in p.rows) {
        if (!isFilled(cols, r) || !hasCounts(cols, r)) continue
        seq++
        val nm = (r.values[nc.i] ?: "").trim()
        val cin = if (cc != null) (r.values[cc.i] ?: "").trim() else ""
        fun v(f: String) = cols.firstOrNull { it.field == f }?.let { (r.values[it.i] ?: "").trim() } ?: ""
        val father = v("fatherFr").ifEmpty { v("fatherAr") }
        val b = breederOf(r)
        val key = (b?.get("id") ?: normalizeHeader(nm)) + "#" + cin + "#" + normalizeHeader(father)
        val g = map.getOrPut(key) { HcGroup(key, b, nm, ArrayList(), LinkedHashMap(), ArrayList()) }
        g.nums.add(seq)
        g.rows.add(r)
        for (col in cols) if (col.field != "number" && isNumCol(col)) g.sums[col.i] = (g.sums[col.i] ?: 0L) + (num(r.values[col.i]) ?: 0L)
    }
    val order = map.values.toList()
    val all = order.flatMap { it.nums }
    if (all.toSet().size != all.size) { var k = 0; order.forEach { g -> for (i in g.nums.indices) g.nums[i] = ++k } }
    for (g in order) {
        g.number = g.nums.joinToString(" - ")
        g.sheep = if (cols.any { it.field == "sheep" } && sc != null) (g.sums[sc.i] ?: 0L) else usedCols(cols).sumOf { g.sums[it.i] ?: 0L }
        g.ewes = if (ec != null) (g.sums[ec.i] ?: 0L) else null
    }
    return order
}

class HcCfg(
    val municipality: String = "",
    val municipalityAr: String = "",
    val daira: String = "",
    val dairaAr: String = "",
    val vet: String = "",
    val vetAr: String = "",
    val avn: String = "",
    val wilaya: String = "",
    val wilayaAr: String = "",
)

private fun first(vararg xs: String?): String = xs.firstOrNull { !it.isNullOrBlank() }?.trim() ?: ""
private fun pickAr(vararg xs: String?): String = xs.firstOrNull { hasAr(it) }?.trim() ?: ""
private fun pickFr(vararg xs: String?): String = xs.firstOrNull { !it.isNullOrBlank() && !hasAr(it) }?.trim() ?: ""

fun hcVals(cols: List<Col>, cfg: HcCfg, g: HcGroup, date: String, lang: String): Map<String, String> {
    val b = g.b ?: emptyMap()
    val ar = lang == "ar"
    val row = g.rows[0]
    fun rv(f: String) = cols.firstOrNull { it.field == f }?.let { (row.values[it.i] ?: "").trim() } ?: ""
    val name = if (ar) pickAr(b["nameAr"], if (g.b != null) "" else g.rowName) else pickFr(b["nameFr"], b["name"], g.rowName)
    val father = if (ar) pickAr(b["fatherAr"], rv("fatherAr")) else pickFr(b["fatherFr"], b["father"], rv("fatherFr"))
    val area = if (ar) pickAr(b["areaAr"], rv("areaAr")) else pickFr(b["area"], b["areaFr"], rv("area"))
    val municipality = if (ar) first(pickAr(b["municipalityAr"], b["municipality"], rv("municipalityAr")), cfg.municipalityAr, if (hasAr(cfg.municipality)) cfg.municipality else cfg.municipality)
    else first(cfg.municipality, pickFr(b["municipality"], b["municipalityFr"], rv("municipality")))
    val daira = if (ar) first(pickAr(b["dairaAr"], b["daira"], rv("dairaAr")), pickAr(cfg.dairaAr, cfg.daira), first(b["daira"], cfg.daira, rv("daira")))
    else first(b["daira"], cfg.daira, rv("daira"))
    val vet = if (ar) first(cfg.vetAr, cfg.vet) else cfg.vet.trim()
    return mapOf(
        "wilaya" to (if (ar) cfg.wilayaAr else cfg.wilaya).trim(),
        "name" to name, "father" to father, "area" to area, "municipality" to municipality, "daira" to daira,
        "vet" to vet, "avn" to cfg.avn.trim(),
        "cin" to first(b["cin"], rv("cin")),
        "number" to g.number, "date" to fmtDate(date), "place" to first(municipality, cfg.municipalityAr, cfg.municipality),
        "sheep" to g.sheep.toString(), "ewes" to (g.ewes?.toString() ?: ""),
    )
}

/** نقص البيانات لكل مجموعة (يظهر للمستخدم قبل التصدير). */
fun hcCheck(cols: List<Col>, cfg: HcCfg, g: HcGroup, date: String, an: HcAnalysis): List<String> {
    val miss = ArrayList<String>()
    if (g.b == null) miss.add("غير موجود في سجل المربين")
    val um = an.countLabels.filter { hcKeyForLabel(it, cols) == "unmatched" }
    if (um.isNotEmpty()) miss.add("لا يوجد عمود في الجزئية لـ: " + um.joinToString("، "))
    else if ("ewes" in an.counts && g.ewes == null) miss.add("عدد النعاج ناقص (لا يوجد عمود النعاج في الجزئية)")
    val names = mapOf("name" to "الاسم", "father" to "اسم الأب", "area" to "المنطقة", "municipality" to "البلدية", "daira" to "الدائرة", "cin" to "رقم بطاقة التعريف", "wilaya" to "الولاية", "vet" to "اسم الطبيب البيطري")
    for ((id, lang) in an.rules) {
        val r = HC_RULES.first { it.id == id }
        for (k in r.keys) {
            if (k in listOf("number", "date", "place")) continue
            val v = hcVals(cols, cfg, g, date, lang.ifEmpty { "fr" })[k] ?: ""
            if (v.isBlank() && !(k == "daira" && cfg.daira.isEmpty() && cfg.dairaAr.isEmpty())) miss.add((names[k] ?: k) + (if (lang == "ar") " بالعربية" else " بالفرنسية") + " ناقص")
        }
    }
    return miss
}

class HcResult(val bytes: ByteArray, val unmatched: Int)

fun buildHealth(template: ByteArray, cols: List<Col>, cfg: HcCfg, groups: List<HcGroup>, date: String): HcResult {
    val docx = Docx.open(template)
    val dom = docx.dom
    val body = docx.body
    val kids = body.kids()
    val sect = kids.lastOrNull()?.takeIf { it.localName == "sectPr" }
    val unit = kids.subList(0, hcUnitEnd(kids) + 1)
    val out = ArrayList<Element>()
    var unmatched = 0
    groups.forEachIndexed { gi, g ->
        val nodes = unit.map { it.cloneNode(true) as Element }.toMutableList()
        val gd = g.date.ifEmpty { date }
        val vals = mapOf("ar" to hcVals(cols, cfg, g, gd, "ar"), "fr" to hcVals(cols, cfg, g, gd, "fr"))
        val dots = "................"
        for (n in nodes) {
            n.deep("br").filter { it.attrW("type") == "page" }.forEach { it.parentNode.removeChild(it) }
            val ps = if (n.localName == "p") listOf(n) else n.deep("p")
            for (p in ps) {
                val t = clean(p.text())
                if (t.isEmpty()) continue
                if (PH.containsMatchIn(t)) {
                    val lang = if (hasAr(t)) "ar" else "fr"
                    for (k in 0 until 20) {
                        if (!PH.containsMatchIn(clean(p.text()))) break
                        if (!replaceInParagraph(p, PH) { m -> vals[lang]!![m.groupValues[1]].let { v -> if (!v.isNullOrEmpty()) v else dots } }) break
                    }
                    continue
                }
                val r = hcRuleFor(t) ?: continue
                val lang = r.lang.ifEmpty { if (hasAr(t)) "ar" else "fr" }
                val v = vals[lang]!!.mapValues { if (it.value.isEmpty()) dots else it.value }
                if (!r.apply(p, v)) unmatched++
            }
        }
        nodes.filter { it.localName == "tbl" }.forEach { t ->
            for (r in hcCountRows(t, cols)) {
                val tr = r.tbl.deep("tr")[r.ri]
                val cells = tr.cells()
                val value: Long? = when {
                    r.key == "sheep" -> g.sheep
                    r.key == "ewes" -> g.ewes
                    r.key.startsWith("col:") -> g.sums[r.key.substring(4).toInt()]
                    else -> null
                }
                cells.getOrNull(r.vi)?.let { setCellText(it, value?.toString() ?: dots) }
            }
        }
        if (gi < groups.size - 1) {
            fun mkBr(): Element { val run = dom.w("r"); val br = dom.w("br"); br.setW("type", "page"); run.appendChild(br); return run }
            val last = nodes.last()
            if (last.localName == "p") last.appendChild(mkBr()) else { val pp = dom.w("p"); pp.appendChild(mkBr()); nodes.add(pp) }
        }
        out.addAll(nodes)
    }
    body.kids().forEach { body.removeChild(it) }
    out.forEach { body.appendChild(it) }
    if (sect != null) body.appendChild(sect)
    return HcResult(docx.toBytes(), unmatched)
}

/** أسطر أعداد في الشهادة لا يقابلها أي عمود في الجزئية: لا يضيف التطبيق شيئاً من عنده، بل ينبّه المستخدم فقط. */
fun hcMissingColumns(an: HcAnalysis, cols: List<Col>): List<String> =
    an.countLabels.filter { hcKeyForLabel(it, cols) == "unmatched" }.map { clean(it) }.distinct()
