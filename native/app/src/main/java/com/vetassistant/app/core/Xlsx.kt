package com.vetassistant.app.core

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** القائمة الاسمية: سطر لكل مربٍّ داخل مصنف Excel للمستخدم دون المساس بتنسيقه. نقي (بلا Android). */
private const val RELNS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

class XSheet(val name: String, val path: String, val dom: Document)

class XBook(val entries: LinkedHashMap<String, ByteArray>, val wb: Document, val rels: Document, val sst: List<String>, val sheets: List<XSheet>)

private fun Document.els(tag: String): List<Element> {
    val l = getElementsByTagName(tag)
    return (0 until l.length).map { l.item(it) as Element }
}

private fun Element.els(tag: String): List<Element> {
    val l = getElementsByTagName(tag)
    return (0 until l.length).map { l.item(it) as Element }
}

fun xlColIdx(ref: String): Int {
    var n = 0
    for (ch in ref) { if (ch !in 'A'..'Z') break; n = n * 26 + (ch - 'A' + 1) }
    return n - 1
}

fun xlColName(i0: Int): String {
    var i = i0 + 1
    val sb = StringBuilder()
    while (i > 0) { val r = (i - 1) % 26; sb.insert(0, 'A' + r); i = (i - 1) / 26 }
    return sb.toString()
}

private fun rowNum(r: Element) = r.getAttribute("r").toIntOrNull() ?: 0

fun xlOpen(bytes: ByteArray): XBook {
    val entries = LinkedHashMap<String, ByteArray>()
    try {
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) { val e = z.nextEntry ?: break; if (!e.isDirectory) entries[e.name] = z.readBytes() }
        }
    } catch (e: Exception) { throw DocxError("الملف ليس مصنف Excel صالحاً") }
    val wbB = entries["xl/workbook.xml"] ?: throw DocxError("الملف ليس مصنف Excel صالحاً")
    val relB = entries["xl/_rels/workbook.xml.rels"] ?: throw DocxError("مصنف Excel ناقص")
    val wb = Docx.parse(wbB)
    val rels = Docx.parse(relB)
    val relMap = rels.els("Relationship").associate { it.getAttribute("Id") to it.getAttribute("Target") }
    val sst = ArrayList<String>()
    entries["xl/sharedStrings.xml"]?.let { b -> Docx.parse(b).els("si").forEach { si -> sst.add(si.els("t").joinToString("") { it.textContent ?: "" }) } }
    val sheets = ArrayList<XSheet>()
    for (s in wb.els("sheet")) {
        val rid = s.getAttributeNS(RELNS, "id").ifEmpty { s.getAttribute("r:id") }
        val t = (relMap[rid] ?: "").removePrefix("/")
        val path = if (t.startsWith("xl/")) t else "xl/$t"
        val b = entries[path] ?: continue
        sheets.add(XSheet(s.getAttribute("name"), path, Docx.parse(b)))
    }
    if (sheets.isEmpty()) throw DocxError("لم أجد ورقة في المصنف")
    return XBook(entries, wb, rels, sst, sheets)
}

fun xlCellText(c: Element, sst: List<String>): String {
    val t = c.getAttribute("t")
    val v = c.els("v").firstOrNull()
    if (t == "s") return sst.getOrNull((v?.textContent ?: "-1").trim().toIntOrNull() ?: -1) ?: ""
    if (t == "inlineStr") return c.els("t").joinToString("") { it.textContent ?: "" }
    return v?.textContent ?: ""
}

class XCol(val i: Int, val label: String, var field: String, val col: String, val num: Boolean)

class XAnalysis(
    val columns: List<XCol>,
    val sheet: String,
    val headerRow: Int,
    val totalRow: Int,
    val n0: Int,
    val warnings: List<String>,
)

private val TOTAL_RE = Regex("^(total|totaux|المجموع|المجموع الكلي|مجموع)$", RegexOption.IGNORE_CASE)

fun analyzeXlsx(bytes: ByteArray): XAnalysis {
    val X = xlOpen(bytes)
    class Best(val si: Int, val r: Element, val labels: List<Pair<Element, String>>, val fields: List<String>, val score: Int)
    var best: Best? = null
    X.sheets.forEachIndexed { si, sh ->
        sh.dom.els("row").take(20).forEach { r ->
            val labels = r.els("c").map { it to xlCellText(it, X.sst).replace(Regex("\\s+"), " ").trim() }
            val fields = labels.map { if (it.second.isNotEmpty()) canonicalWordField(it.second) else "" }
            val score = fields.count { it.isNotEmpty() && it != "number" }
            if (score >= 3 && (best == null || score > best!!.score)) best = Best(si, r, labels, fields, score)
        }
    }
    val b = best ?: return XAnalysis(emptyList(), "", 0, 0, 0, listOf("لم أجد صف عناوين بأعمدة معروفة (الاسم، رقم البطاقة…) في أي ورقة."))
    val sh = X.sheets[b.si]
    val hr = rowNum(b.r)
    val cols = b.labels.mapIndexed { k, l -> Triple(l.second, b.fields[k], xlColName(xlColIdx(l.first.getAttribute("r")))) }
        .filter { it.first.isNotEmpty() }
        .mapIndexed { i, t -> XCol(i, t.first, t.second, t.third, t.second == "sheep" || t.second == "ewes" || isNumCol(Col(i, t.first, t.second))) }
    val rows = sh.dom.els("row")
    val byNum = rows.associateBy { rowNum(it) }
    fun blank(r: Element?) = r == null || r.els("c").all { xlCellText(it, X.sst).isBlank() }
    var T = 0
    for (r in rows) { val rn = rowNum(r); if (rn > hr && r.els("c").any { TOTAL_RE.matches(xlCellText(it, X.sst).trim()) }) { T = rn; break } }
    var n0 = 0
    if (T > 0) n0 = T - 1 - hr else { var rn = hr + 1; while (byNum.containsKey(rn) && blank(byNum[rn])) { n0++; rn++ } }
    val w = ArrayList<String>()
    if (n0 < 1) w.add("لا يوجد صف عينة منسّق تحت صف العناوين؛ سأنسخ تنسيق صف العناوين.")
    if (cols.none { it.field == "sheep" }) w.add("لم أتعرف على عمود عدد الملقحين.")
    if (cols.none { it.field in NAME_FIELDS }) w.add("لم أتعرف على عمود اسم المربي.")
    if (T == 0) w.add("لا يوجد سطر «Total/المجموع» تحت الجدول؛ لن تُضاف مجاميع.")
    return XAnalysis(cols, sh.name, hr, T, n0, w)
}

sealed class XVal { class N(val n: Long) : XVal(); class S(val s: String) : XVal() }

private fun setCell(c: Element, v: XVal?, doc: Document) {
    while (c.firstChild != null) c.removeChild(c.firstChild)
    c.removeAttribute("t")
    if (v == null) return
    val ns = c.namespaceURI
    when (v) {
        is XVal.N -> { val e = doc.createElementNS(ns, "v"); e.textContent = v.n.toString(); c.appendChild(e) }
        is XVal.S -> {
            c.setAttribute("t", "inlineStr")
            val isE = doc.createElementNS(ns, "is"); val t = doc.createElementNS(ns, "t")
            t.setAttributeNS(XS, "xml:space", "preserve"); t.textContent = v.s
            isE.appendChild(t); c.appendChild(isE)
        }
    }
}

private fun shiftRow(r: Element, newN: Int) {
    r.setAttribute("r", newN.toString())
    r.els("c").forEach { c -> c.setAttribute("r", c.getAttribute("r").replace(Regex("\\d+$"), newN.toString())) }
}

private fun ensureCell(row: Element, colLetter: String, doc: Document, style: String?): Element {
    val ci = xlColIdx(colLetter)
    val rn = row.getAttribute("r")
    var found: Element? = null
    var before: Element? = null
    row.els("c").forEach { c -> val k = xlColIdx(c.getAttribute("r")); if (k == ci) found = c else if (k > ci && before == null) before = c }
    found?.let { return it }
    val c = doc.createElementNS(row.namespaceURI, "c")
    c.setAttribute("r", colLetter + rn)
    if (!style.isNullOrEmpty()) c.setAttribute("s", style)
    row.insertBefore(c, before)
    return c
}

private fun colLang(c: XCol): String = when {
    c.field.endsWith("Ar") -> "ar"
    c.field.endsWith("Fr") -> "fr"
    c.label.any { it in '؀'..'ۿ' } -> "ar"
    else -> "fr"
}

class NominalCtx(val opName: String, val date: String, val partCols: List<Col>, val cfg: HcCfg)

private fun cellValue(ctx: NominalCtx, g: HcGroup, col: XCol): XVal? {
    val lang = colLang(col)
    val v = hcVals(ctx.partCols, ctx.cfg, g, ctx.date, lang)
    fun rv(f: String) = ctx.partCols.firstOrNull { it.field == f }?.let { (g.rows[0].values[it.i] ?: "").trim() } ?: ""
    fun S(x: String?) = XVal.S(x ?: "")
    return when (col.field) {
        "number" -> if (g.nums.size == 1) XVal.N(g.nums[0].toLong()) else S(g.number)
        "lookup", "nameFr", "nameAr" -> S(v["name"])
        "fatherFr", "fatherAr" -> S(v["father"])
        "municipality", "municipalityAr" -> S(v["municipality"])
        "area", "areaAr" -> S(v["area"])
        "card" -> S((g.b?.get("card") ?: "").ifEmpty { rv("card") })
        "cin" -> S(v["cin"])
        "cinDate" -> S(fmtDate((g.b?.get("cinDate") ?: "").ifEmpty { rv("cinDate") }))
        "daira" -> S(v["daira"])
        "sheep" -> XVal.N(g.sheep)
        "ewes" -> g.ewes?.let { XVal.N(it) }
        "notes" -> null
        else -> {
            val k = keyForLabel(col.label, ctx.partCols)
            if (k.startsWith("col:")) g.sums[k.substring(4).toInt()]?.let { XVal.N(it) } else null
        }
    }
}

private fun totals(ctx: NominalCtx, groups: List<HcGroup>, cols: List<XCol>): Map<Int, Long> {
    val t = HashMap<Int, Long>()
    cols.forEach { col ->
        when (col.field) {
            "sheep" -> t[col.i] = groups.sumOf { it.sheep }
            "ewes" -> t[col.i] = groups.sumOf { it.ewes ?: 0L }
            else -> { val k = keyForLabel(col.label, ctx.partCols); if (k.startsWith("col:")) t[col.i] = groups.sumOf { it.sums[k.substring(4).toInt()] ?: 0L } }
        }
    }
    return t
}

/** يبني القائمة الاسمية على نسخة من مصنف المستخدم. */
fun buildNominal(template: ByteArray, an: XAnalysis, groups: List<HcGroup>, ctx: NominalCtx): ByteArray {
    val X = xlOpen(template)
    val sh = X.sheets.firstOrNull { it.name == an.sheet } ?: X.sheets[0]
    val dom = sh.dom
    val sd = dom.els("sheetData")[0]
    var rows = sd.els("row")
    val hr = an.headerRow
    val T = an.totalRow
    val start = hr + 1
    val endOld = if (T > 0) T else start + an.n0
    val n = groups.size
    val delta = n - (endOld - start)
    val byNum = rows.associateBy { rowNum(it) }
    val sample = byNum[start] ?: byNum[hr]
    val sampleClone = sample?.cloneNode(true) as Element?
    val styleOfCol = HashMap<String, String>()
    sampleClone?.els("c")?.forEach { styleOfCol[xlColName(xlColIdx(it.getAttribute("r")))] = it.getAttribute("s") }
    rows.forEach { r -> val rn = rowNum(r); if (rn in start until endOld) sd.removeChild(r) }
    rows = sd.els("row")
    if (delta != 0) {
        val sorted = if (delta > 0) rows.sortedByDescending { rowNum(it) } else rows.sortedBy { rowNum(it) }
        sorted.forEach { r -> val rn = rowNum(r); if (rn >= endOld) shiftRow(r, rn + delta) }
    }
    val after = sd.els("row").firstOrNull { rowNum(it) >= start + n }
    groups.forEachIndexed { k, g ->
        val row = (sampleClone?.cloneNode(true) as Element?) ?: dom.createElementNS(sd.namespaceURI, "row") as Element
        row.setAttribute("r", (start + k).toString())
        row.els("c").forEach { cc -> cc.setAttribute("r", cc.getAttribute("r").replace(Regex("\\d+$"), (start + k).toString())); setCell(cc, null, dom) }
        an.columns.forEach { col ->
            val cell = ensureCell(row, col.col, dom, styleOfCol[col.col])
            setCell(cell, cellValue(ctx, g, col), dom)
        }
        sd.insertBefore(row, after)
    }
    if (T > 0) {
        val tr = sd.els("row").firstOrNull { rowNum(it) == T + delta }
        if (tr != null) {
            val tot = totals(ctx, groups, an.columns)
            an.columns.forEach { col ->
                val value = tot[col.i] ?: return@forEach
                val cell = tr.els("c").firstOrNull { it.getAttribute("r").replace(Regex("\\d+$"), "") == col.col } ?: return@forEach
                val f = cell.els("f").firstOrNull()
                if (f != null && n > 0) {
                    f.textContent = f.textContent.replace(Regex("(\\$?[A-Z]+\\$?)(\\d+):(\\$?[A-Z]+\\$?)(\\d+)")) { m -> m.groupValues[1] + start + ":" + m.groupValues[3] + (start + n - 1) }
                    cell.els("v").forEach { cell.removeChild(it) }
                    val ve = dom.createElementNS(cell.namespaceURI, "v"); ve.textContent = value.toString(); cell.appendChild(ve)
                } else if (f == null) setCell(cell, XVal.N(value), dom)
            }
        }
    }
    // الدمج والأبعاد
    dom.els("mergeCell").forEach { m ->
        val mm = Regex("^([A-Z]+)(\\d+)(?::([A-Z]+)(\\d+))?$").find(m.getAttribute("ref")) ?: return@forEach
        val r1 = mm.groupValues[2].toInt()
        val r2 = mm.groupValues[4].ifEmpty { mm.groupValues[2] }.toInt()
        if (r1 >= endOld && delta != 0) m.setAttribute("ref", mm.groupValues[1] + (r1 + delta) + (if (mm.groupValues[3].isNotEmpty()) ":" + mm.groupValues[3] + (r2 + delta) else ""))
        else if (r1 in start until endOld) m.parentNode.removeChild(m)
    }
    dom.els("mergeCells").firstOrNull()?.let { mc ->
        val k = mc.els("mergeCell").size
        if (k == 0) mc.parentNode.removeChild(mc) else mc.setAttribute("count", k.toString())
    }
    dom.els("dimension").firstOrNull()?.let { d ->
        val last = sd.els("row").maxOfOrNull { rowNum(it) } ?: 1
        d.setAttribute("ref", d.getAttribute("ref").replace(Regex("(\\d+)$"), last.toString()))
    }
    // خانات {{...}}
    val vals = mapOf(
        "operation" to ctx.opName, "vet" to ctx.cfg.vet, "avn" to ctx.cfg.avn, "municipality" to ctx.cfg.municipality, "date" to fmtDate(ctx.date),
        "count" to n.toString(), "sheep" to groups.sumOf { it.sheep }.toString(), "ewes" to groups.sumOf { it.ewes ?: 0L }.toString(),
    )
    val ph = Regex("\\{\\{\\s*(\\w+)\\s*\\}\\}")
    dom.els("c").forEach { cc ->
        val t = xlCellText(cc, X.sst)
        if (ph.containsMatchIn(t)) setCell(cc, XVal.S(ph.replace(t) { m -> vals[m.groupValues[1]] ?: m.value }), dom)
    }
    X.entries[sh.path] = Docx.serialize(dom).toByteArray(Charsets.UTF_8)
    // إعادة حساب الصيغ
    val cp = X.wb.els("calcPr").firstOrNull()
    if (cp != null) cp.setAttribute("fullCalcOnLoad", "1") else {
        val e = X.wb.createElementNS(X.wb.documentElement.namespaceURI, "calcPr"); e.setAttribute("fullCalcOnLoad", "1")
        val ext = X.wb.els("extLst").firstOrNull()
        if (ext != null) X.wb.documentElement.insertBefore(e, ext) else X.wb.documentElement.appendChild(e)
    }
    X.entries["xl/workbook.xml"] = Docx.serialize(X.wb).toByteArray(Charsets.UTF_8)
    if (X.entries.remove("xl/calcChain.xml") != null) {
        X.entries["[Content_Types].xml"]?.let { b -> X.entries["[Content_Types].xml"] = String(b, Charsets.UTF_8).replace(Regex("<Override[^>]*calcChain[^>]*/>"), "").toByteArray(Charsets.UTF_8) }
        X.rels.els("Relationship").forEach { r -> if (r.getAttribute("Target").contains("calcChain")) r.parentNode.removeChild(r) }
        X.entries["xl/_rels/workbook.xml.rels"] = Docx.serialize(X.rels).toByteArray(Charsets.UTF_8)
    }
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { z -> X.entries.forEach { (name, data) -> z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() } }
    return out.toByteArray()
}
