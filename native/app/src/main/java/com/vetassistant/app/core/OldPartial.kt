package com.vetassistant.app.core

/** مصدر شهادات مأخوذ من ملف قديم: أعمدة الجدول وجزئياته. */
class OldSource(val cols: List<Col>, val parts: List<PartData>, val warnings: List<String>)

private val DATE_RE = Regex("(\\d{1,2})\\s*[/.\\-]\\s*(\\d{1,2})\\s*[/.\\-]\\s*(\\d{4})")
private fun isoOf(m: MatchResult) = "%04d-%02d-%02d".format(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt())

/** يقرأ ملف «حصيلة جزئية» (Word) أي كان قالبه: يستخرج أعمدته وكل جزئياته وفتراتها. */
fun readOldPartials(bytes: ByteArray): OldSource {
    val d = Docx.open(bytes)
    val an = analyzeDocx(d)
    if (an.columns.isEmpty()) throw DocxError("لم أجد جدول جزئية في هذا الملف.")
    val cols = an.columns
    val hdr = cols.joinToString("|") { it.label }
    val totalRe = Regex("^(total|totaux|total général|total general|المجموع|المجموع الكلي)$", RegexOption.IGNORE_CASE)
    val partRe = Regex("PARTIEL\\s*N\\s*[°ºo]?\\s*:?\\s*(\\d+)\\s*/\\s*(\\d{4})", RegexOption.IGNORE_CASE)
    val parts = ArrayList<PartData>()
    var number = 0; var year = 0; var from = ""; var to = ""; var auto = 0
    for (k in d.body.kids()) {
        val t = clean(k.text())
        partRe.find(t)?.let { number = it.groupValues[1].toInt(); year = it.groupValues[2].toInt() }
        if (Regex("PERIODE|PÉRIODE|الفترة", RegexOption.IGNORE_CASE).containsMatchIn(t)) {
            val ds = DATE_RE.findAll(t).toList()
            if (ds.size >= 2) { from = isoOf(ds[0]); to = isoOf(ds[1]) }
        }
        if (k.localName != "tbl") continue
        val rows = k.rows()
        val hi = rows.indexOfFirst { r -> r.cells().joinToString("|") { clean(it.text()) } == hdr }
        if (hi < 0) continue
        val rs = ArrayList<RowData>()
        for (r in rows.drop(hi + 1)) {
            val cells = r.cells().map { clean(it.text()) }
            if (cells.any { totalRe.matches(it) }) break
            val vals = HashMap<Int, String>()
            cols.forEach { c -> vals[c.i] = cells.getOrNull(c.i) ?: "" }
            val rd = RowData("", vals)
            if (isNamed(cols, rd)) rs.add(rd)
        }
        auto++
        parts.add(PartData("old$auto", if (number > 0) number else auto, if (year > 0) year else to.take(4).toIntOrNull() ?: 0, from, to, to.ifEmpty { from }, "", "", rs))
        number = 0; from = ""; to = ""
    }
    val w = ArrayList(an.warnings)
    if (parts.isEmpty()) w.add("لم أجد أي جزئية مملوءة.")
    return OldSource(cols, parts, w)
}

/** شهادة لكل مربٍّ في كل جزئية بتاريخ نهاية شهر الجزئية (إن عُرفت فترتها)، والترقيم متصل. */
fun hcGroupsPerPartial(cols: List<Col>, parts: List<PartData>, look: (RowData) -> Map<String, String>?): List<HcGroup> {
    val out = ArrayList<HcGroup>()
    var seq = 0
    for (p in parts.sortedWith(compareBy({ it.year }, { it.number }))) {
        val mk = monthOf(p)
        val end = if (Regex("^\\d{4}-\\d{2}$").matches(mk)) monthEnd(mk) else p.date
        val gs = hcGroups(cols, listOf(p), look, seq)
        seq += p.rows.count { isFilled(cols, it) && hasCounts(cols, it) }
        gs.forEach { it.date = end }
        out.addAll(gs)
    }
    return out
}
