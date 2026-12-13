package com.vetassistant.app.core

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/** بيانات العملية التي تُكتب في ترويسة الوثيقة. كلها اختيارية وتأتي من إعدادات المستخدم نفسه. */
class DocCfg(
    val vet: String = "",
    val avn: String = "",
    val municipality: String = "",
    val docTitle: String = "",
    val wilaya: String = "",
    val place: String = "",
)

/** جزئية واحدة جاهزة للكتابة: صفوفها المملوءة فقط ومجاميعها. */
class PartInput(
    val number: Int,
    val year: Int,
    val from: String,
    val to: String,
    val date: String,
    val rowOffset: Int,
    val rows: List<Map<Int, String>>,
    val sums: Map<Int, Long>,
)

fun pad2(n: Int) = n.toString().padStart(2, '0')

private val IC = RegexOption.IGNORE_CASE
private val DATE = "\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}"

/** يطبق اسم الولاية ومكان التحرير إن وُجدا. */
private fun profReplace(pp: Element, cfg: DocCfg) {
    if (cfg.wilaya.isNotEmpty()) replaceInParagraph(pp, Regex("(Wilaya\\s+De\\s+)(\\S.*?)(?=\\s{2,}|\\s+Inspection|\\s*$)", IC)) { it.groupValues[1] + cfg.wilaya }
    if (cfg.place.isNotEmpty()) replaceInParagraph(pp, Regex("(Fait\\s+[àa]\\s*:?\\s*)(\\S.*?)(?=\\s+le\\s*:|\\s*$)", IC)) { it.groupValues[1] + cfg.place + " " }
}

/** يدمج سطر «PERIODE DU ... au ...» داخل صندوق النص مع سطر BILAN السابق له. */
private fun mergePeriodLine(root: Element) {
    for (pp in root.deep("p")) {
        val par = pp.parentNode as? Element ?: continue
        if (par.localName != "txbxContent") continue
        if (!Regex("^\\s*P[ÉE]RIODE\\s*DU", IC).containsMatchIn(pp.text())) continue
        var prev: Node? = pp.previousSibling
        while (prev != null && prev.nodeType != Node.ELEMENT_NODE) prev = prev.previousSibling
        val pe = prev as? Element ?: continue
        if (pe.localName != "p" || !Regex("BILAN", IC).containsMatchIn(pe.text())) continue
        val d = pp.ownerDocument
        val sp = d.w("r")
        val st = d.w("t")
        st.textContent = "   "
        st.setAttributeNS(XS, "xml:space", "preserve")
        sp.appendChild(st)
        pe.appendChild(sp)
        pp.childNodes.toList().filterIsInstance<Element>().filter { it.localName == "r" }.forEach { r ->
            r.deep("t").forEach { t ->
                if (!t.textContent.isNullOrEmpty()) {
                    t.textContent = t.textContent.replace(' ', '\u00a0')
                    t.setAttributeNS(XS, "xml:space", "preserve")
                }
            }
            pe.appendChild(r)
        }
        var nx: Node? = pp.nextSibling
        while (nx != null && nx.nodeType != Node.ELEMENT_NODE) nx = nx.nextSibling
        par.removeChild(pp)
        val nxe = nx as? Element
        if (nxe != null && nxe.localName == "p" && nxe.text().isBlank() && nxe.deep("drawing").isEmpty()) par.removeChild(nxe)
        // تكبير ارتفاع الشكل الحاوي إن كان صغيراً
        var a: Node? = par
        while (a != null && a.nodeName.substringAfter(':') !in listOf("roundrect", "rect", "shape")) a = a.parentNode
        val ae = a as? Element
        if (ae != null) {
            val stl = ae.getAttribute("style")
            val m = Regex("height:\\s*([\\d.]+)pt", IC).find(stl)
            if (m != null && (m.groupValues[1].toDoubleOrNull() ?: 99.0) < 68) ae.setAttribute("style", stl.replace(m.value, "height:68pt"))
        }
    }
}

/**
 * يكوّن ملف Word للجزئيات: لكل جزئية نسخة من وحدة القالب (من أول الوثيقة حتى سطر التوقيع)
 * يُملأ جدولها بالصفوف ويُحدَّث المجموع ورقم الجزئية والفترة والتاريخ.
 */
fun buildPartials(template: ByteArray, columns: List<Col>, cfg: DocCfg, parts: List<PartInput>): ByteArray {
    val docx = Docx.open(template)
    val dom = docx.dom
    val body = docx.body
    val kids = body.kids()
    val sect = kids.lastOrNull()?.takeIf { it.localName == "sectPr" }
    val hdr = columns.joinToString("|") { it.label }
    fun isHdrRow(r: Element) = r.cells().joinToString("|") { clean(it.text()) } == hdr
    val mainIdx = kids.indexOfFirst { it.localName == "tbl" && it.rows().any { r -> isHdrRow(r) } }
    if (mainIdx < 0) throw DocxError("لم أجد جدول النموذج المطابق لأعمدة العملية. أعد إدراج النموذج.")
    var endIdx = kids.indexOfFirst { n -> kids.indexOf(n) > mainIdx && Regex("Visa|Griffe|signature|توقيع", IC).containsMatchIn(n.text()) }
    if (endIdx < 0) endIdx = (if (sect != null) kids.size - 1 else kids.size) - 1
    val unit = kids.subList(0, endIdx + 1)
    val out = ArrayList<Node>()
    val totalRe = Regex("^(total|totaux|المجموع)$", IC)

    parts.forEachIndexed { pi, p ->
        val nodes: MutableList<Node> = unit.map { it.cloneNode(true) }.toMutableList()
        var perDone = false
        val ps = ArrayList<Element>()
        for (n in nodes) {
            val e = n as Element
            val cand = listOf(e) + e.deep("p")
            for (x in cand) if (x.localName == "p" && x.deep("p").isEmpty()) ps.add(x)
        }
        val from = fmtDate(p.from)
        val to = fmtDate(p.to)
        val dt = fmtDate(p.date.ifEmpty { p.to })
        val num = pad2(p.number) + "/" + p.year
        for (pp in ps) {
            if (cfg.vet.isNotEmpty()) replaceInParagraph(pp, Regex("(Mandat[eé]\\s*:\\s*)(.*?)(\\s*AVN)", IC)) { it.groupValues[1] + cfg.vet + " " + it.groupValues[3].trim() }
            if (cfg.avn.isNotEmpty()) replaceInParagraph(pp, Regex("(AVN\\s*:\\s*)(.*?)(?=\\s*le\\s*:|\\s*$)", IC)) { it.groupValues[1] + cfg.avn + " " }
            profReplace(pp, cfg)
            if (dt.isNotEmpty()) replaceInParagraph(pp, Regex("(le\\s*:\\s*)($DATE)", IC)) { it.groupValues[1] + dt }
            if (from.isNotEmpty() && to.isNotEmpty() &&
                replaceInParagraph(pp, Regex("(P[ÉE]RIODE\\s*DU\\s*:?\\s*)($DATE|[.…_]{2,})(\\s*au\\s*)($DATE|[.…_]{2,})", IC)) { it.groupValues[1] + from + it.groupValues[3] + to }
            ) perDone = true
            if (!(from.isNotEmpty() && to.isNotEmpty())) {
                replaceInParagraph(pp, Regex("(P[ÉE]RIODE\\s*DU\\s*:?\\s*)($DATE)(\\s*au\\s*)($DATE)", IC)) { it.groupValues[1] + "..../..../........" + it.groupValues[3] + "..../..../........" }
            }
            replaceInParagraph(pp, Regex("(PARTIEL\\s*N°\\s*:\\s*)(\\d+\\s*[/\\-.]\\s*\\d{2,4})", IC)) { it.groupValues[1] + num + " " }
            if (cfg.municipality.isNotEmpty()) {
                replaceInParagraph(pp, Regex("(Commune\\s+De\\s+L[’']\\s*[ée]leveur\\s*:\\s*)(.*?)(?=\\s*$)", IC)) { it.groupValues[1] + cfg.municipality }
                replaceInParagraph(pp, Regex("(Commune\\s+de\\s*:\\s*)(.*?)(?=\\s*N°|\\s*$)", IC)) { it.groupValues[1] + cfg.municipality }
            }
            if (cfg.docTitle.isNotEmpty()) replaceInParagraph(pp, Regex("(BILAN\\s+PARTIEL\\s+)(\\S.*)$", IC)) { it.groupValues[1] + cfg.docTitle }
        }
        val tbl = nodes.map { it as Element }.first { it.localName == "tbl" && it.rows().any { r -> isHdrRow(r) } }

        val pf = from.ifEmpty { to }
        val pt = to.ifEmpty { from }
        if (pf.isNotEmpty() && pt.isNotEmpty() && !perDone) {
            val tp = ps.firstOrNull { Regex("BILAN\\s+PARTIEL", IC).containsMatchIn(it.text()) }
            if (tp?.parentNode != null) {
                val np = tp.cloneNode(true) as Element
                np.deep("t").forEachIndexed { k, t ->
                    t.textContent = if (k == 0) "PERIODE DU $pf au $pt" else ""
                    t.setAttributeNS(XS, "xml:space", "preserve")
                }
                np.deep("r").forEach { r ->
                    val rp = r.deep("rPr").firstOrNull()
                    if (rp != null && rp.deep("b").isEmpty()) {
                        val b = dom.w("b")
                        val rf = rp.kids().firstOrNull { it.localName == "rFonts" || it.localName == "rStyle" }
                        if (rf != null) rp.insertBefore(b, rf.nextSibling) else rp.insertBefore(b, rp.firstChild)
                    }
                }
                tp.parentNode.insertBefore(np, tp.nextSibling)
                perDone = true
            }
        }
        if (pf.isNotEmpty() && pt.isNotEmpty() && !perDone) {
            val pEl = dom.w("p")
            val pPr = dom.w("pPr")
            val sp = dom.w("spacing")
            sp.setW("before", "120"); sp.setW("after", "120")
            pPr.appendChild(sp)
            val jc = dom.w("jc")
            jc.setW("val", "center")
            pPr.appendChild(jc)
            pEl.appendChild(pPr)
            val r0 = tbl.deep("r").firstOrNull()
            val rp0 = r0?.deep("rPr")?.firstOrNull()
            val rPr = (rp0?.cloneNode(true) as? Element) ?: dom.w("rPr")
            if (rPr.deep("b").isEmpty()) rPr.appendChild(dom.w("b"))
            val rr = dom.w("r")
            rr.appendChild(rPr)
            val tt = dom.w("t")
            tt.textContent = "Période du : $pf au $pt"
            tt.setAttributeNS(XS, "xml:space", "preserve")
            rr.appendChild(tt)
            pEl.appendChild(rr)
            nodes.add(nodes.indexOf(tbl), pEl)
        }

        val rows = tbl.rows()
        val hi = rows.indexOfFirst { isHdrRow(it) }
        val ti = rows.indexOfFirst { r -> rows.indexOf(r) > hi && r.cells().any { totalRe.matches(clean(it.text())) } }
        if (ti < 0) throw DocxError("لا يوجد سطر المجموع في النموذج")
        val sample = rows[hi + 1]
        val total = rows[ti]
        for (k in hi + 1 until ti) tbl.removeChild(rows[k])
        p.rows.forEachIndexed { k, row ->
            val tr = sample.cloneNode(true) as Element
            val cs = tr.cells()
            columns.forEachIndexed { ci, col ->
                val tc = cs.getOrNull(ci) ?: return@forEachIndexed
                var v = if (col.field == "number") (p.rowOffset + k + 1).toString() else (row[col.i] ?: "")
                if (col.field == "cinDate") v = fmtDate(v).ifEmpty { v }
                setCellText(tc, v)
            }
            tbl.insertBefore(tr, total)
        }
        val starts = rowLayout(total)
        columns.forEachIndexed { ci, col ->
            val s = p.sums[col.i] ?: return@forEachIndexed
            starts.firstOrNull { it.start == ci }?.let { setCellText(it.tc, s.toString()) }
        }
        val gi = rows.indexOfFirst { r -> rows.indexOf(r) > ti && r.cells().any { Regex("g[ée]n[ée]ral|العام", IC).containsMatchIn(clean(it.text())) } }
        if (gi >= 0) {
            var grand = 0L
            val nums = ArrayList<Int>()
            columns.forEachIndexed { ci, col ->
                val s = p.sums[col.i]
                if (col.field != "ewes" && s != null) {
                    grand += s
                    nums.add(ci)
                }
            }
            mergeGrand(rows[gi], nums, dom)
            val gs = rowLayout(rows[gi])
            val mid = if (nums.isNotEmpty()) nums[nums.size / 2] else -1
            var tgt = if (nums.isNotEmpty()) gs.firstOrNull { it.start <= nums.min() && it.start + it.span > nums.max() } else null
            if (tgt == null) tgt = gs.firstOrNull { clean(it.tc.text()).replace(" ", "").let { s -> s.isNotEmpty() && s.all { c -> c.isDigit() } } }
            if (tgt == null && nums.isNotEmpty()) tgt = gs.firstOrNull { it.start <= mid && mid < it.start + it.span }
            if (tgt != null) setCellText(tgt.tc, grand.toString())
            trimRow(rows[gi], nums, dom)
            trimRow(total, nums, dom)
        }
        if (pi > 0) {
            val br = dom.w("p")
            val r = dom.w("r")
            val b = dom.w("br")
            b.setW("type", "page")
            r.appendChild(b)
            br.appendChild(r)
            out.add(br)
        }
        nodes.forEach { mergePeriodLine(it as Element) }
        out.addAll(nodes)
    }
    body.kids().forEach { body.removeChild(it) }
    out.forEach { body.appendChild(it) }
    if (sect != null) body.appendChild(sect)
    return docx.toBytes()
}
