package com.vetassistant.app.core

import org.w3c.dom.Element

/** عنصر في ملخّص الحصيلة الشهرية/النهائية (خانة تُملأ برقم محسوب). layout: v = عمودان (عنوان | قيمة)، h = عناوين أفقية. */
class SummaryItem(
    val label: String,
    val layout: String,
    var key: String = "",
    var keyUser: String? = null,
    val col: Int = 0,
    val hcol: Int = 0,
    val htext: String? = null,
    val dr: Int = 1,
)

private val CAT_RE = Regex("vache|genisse|taureau|taurillon|veau|velle|bovin|ovin|caprin|brebis|عجل|بقر|ثور|اغنام|نعاج|ماعز")

private fun gridOf(r: Element): List<CellPos> = rowLayout(r)

private fun cellAt(r: Element, g: Int): CellPos? = gridOf(r).firstOrNull { g >= it.start && g < it.start + it.span }

private fun base(l: String) = normalizeHeader(l).replace(Regex("[sx]"), "").replace(Regex("[أإآ]"), "ا")

/** يحدد نوع القيمة التي تُكتب في خانة بحسب عنوانها. */
fun keyForLabel(label: String, cols: List<Col>?): String {
    val n = normalizeHeader(label).replace(Regex("[أإآ]"), "ا")
    if (n.isEmpty()) return ""
    if (Regex("chien|كلاب|كلب").containsMatchIn(n)) return "blank"
    if (Regex("eleveur|مربي|المربين|المربيين").containsMatchIn(n)) return "farmers"
    if (Regex("brebis|نعاج|منها|^dont").containsMatchIn(n)) return "ewes"
    if (Regex("recept|recue|recu|مستلم|استلام").containsMatchIn(n))
        return if (rx("\\bSAT\\s*\\+\\s*O\\b").containsMatchIn(label) || Regex("total|مجموع").containsMatchIn(n) || !Regex("(\\bSAT\\b|\\sO\\s*$)", RegexOption.IGNORE_CASE).containsMatchIn(label)) "received" else "receivedEach"
    if (Regex("perdu|perte|detruit|ضائع|مفقود|تالف|ضياع").containsMatchIn(n)) return "lost"
    if (Regex("utilis|مستعمل|مستخدم").containsMatchIn(n)) return "used"
    if (Regex("initial|debut|افتتاح|سابق|اولي").containsMatchIn(n)) return "opening"
    if (Regex("restant|reste|stock|متبقي|رصيد").containsMatchIn(n)) return "remaining"
    if (cols != null && Regex("caprin|ماعز|chevre|معز").containsMatchIn(n)) {
        cols.firstOrNull { it.field != "number" && isNumCol(it) && Regex("caprin|ماعز|chevre|معز").containsMatchIn(normalizeHeader(it.label).replace(Regex("[أإآ]"), "ا")) }?.let { return "col:${it.i}" }
    }
    if (cols != null) {
        cols.firstOrNull { it.field != "number" && isNumCol(it) && it.field != "sheep" && it.field != "ewes" && (n.contains(normalizeHeader(it.label)) || base(label).contains(base(it.label))) }?.let { return "col:${it.i}" }
    }
    if (Regex("dose|جرعه|جرعات|جرعة").containsMatchIn(n)) return ""
    if (Regex("ovin|bovin|caprin|vaccin|ملقح|اغنام|ابقار|ماعز|animaux|حيوان|tete|رؤوس|رووس").containsMatchIn(n)) return "sheep"
    return ""
}

/** عدد اللقاحات: 2 إن كان النموذج يستقبل جرعات SAT وجرعات O كلاً على حدة. */
fun vaccineCount(items: List<SummaryItem>): Int {
    val L = items.map { it.label }
    fun rc(l: String) = Regex("recept|مستلم", RegexOption.IGNORE_CASE).containsMatchIn(normalizeHeader(l))
    return if (L.any { rc(it) && Regex("\\bSAT\\b", RegexOption.IGNORE_CASE).containsMatchIn(it) && !it.contains("+") } &&
        L.any { rc(it) && Regex("\\sO\\s*$", RegexOption.IGNORE_CASE).containsMatchIn(it) }
    ) 2 else 1
}

/** يقرأ خانات الملخص من القالب ويعيّن لكل واحدة نوع قيمتها المتوقعة. */
fun readSummary(d: Docx, cols: List<Col>?): List<SummaryItem> {
    val items = ArrayList<SummaryItem>()
    for (tbl in d.body.kids().filter { it.localName == "tbl" }) {
        val rows = tbl.rows()
        val two = rows.filter { r -> r.cells().let { it.size == 2 && clean(it[0].text()).isNotEmpty() } }
        if (two.size >= 3) {
            two.forEach { r -> items.add(SummaryItem(clean(r.cells()[0].text()), "v")) }
            continue
        }
        for (i in 0 until rows.size - 1) {
            val hg = gridOf(rows[i])
            val hc = hg.map { clean(it.tc.text()) }
            val score = hc.count { l -> l.isNotEmpty() && (keyForLabel(l, null).isNotEmpty() || CAT_RE.containsMatchIn(normalizeHeader(l))) }
            if (score >= 3) {
                val last = rows.size - 1
                val sg = if (i + 1 < last) gridOf(rows[i + 1]) else emptyList()
                val hasSub = sg.any { clean(it.tc.text()).isNotEmpty() }
                val dr = if (hasSub) last - i else 1
                fun ext(a: List<CellPos>) = if (a.isEmpty()) 0 else a.last().start + a.last().span
                val gn = maxOf(ext(hg), ext(sg), ext(gridOf(rows[last])))
                for (g in 0 until gn) {
                    val h = hg.firstOrNull { g >= it.start && g < it.start + it.span }
                    val ht = if (h != null) clean(h.tc.text()) else ""
                    val sc = if (hasSub) sg.firstOrNull { g >= it.start && g < it.start + it.span } else null
                    val st = if (sc != null) clean(sc.tc.text()) else ""
                    if (st.isNotEmpty()) items.add(SummaryItem((ht + " " + st).trim(), "h", col = g, hcol = h?.start ?: g, htext = ht, dr = dr))
                    else if (ht.isNotEmpty() && h != null && h.start == g) items.add(SummaryItem(ht, "h", col = g, hcol = g, htext = ht, dr = dr))
                }
                break
            }
        }
    }
    items.forEach { it.key = it.keyUser ?: keyForLabel(it.label, cols) }
    return items
}

class MonthlyCtx(
    val final: Boolean,
    val monthFr: String,
    val monthAr: String,
    val from: String,
    val to: String,
    val date: String,
    val values: Map<String, Long>,
    val vc: Int,
)

class MonthlyResult(val bytes: ByteArray, val missing: List<String>, val unmapped: List<String>)

private val DATE_RE = "\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}"

/** يملأ قالب الحصيلة الشهرية أو النهائية بالقيم المحسوبة، ويعدّل الترويسة. */
fun buildMonthly(template: ByteArray, cols: List<Col>?, cfg: DocCfg, ctx: MonthlyCtx): MonthlyResult {
    val docx = Docx.open(template)
    val dom = docx.dom
    val items = readSummary(docx, cols)
    val body = docx.body
    var trimmed = false
    run {
        val k0 = body.kids().toMutableList()
        if (k0.isNotEmpty() && k0.last().localName == "sectPr") k0.removeAt(k0.size - 1)
        val st = k0.indices.filter { Regex("^REPUBLIQUE ALGERIENNE", RegexOption.IGNORE_CASE).containsMatchIn(clean(k0[it].text())) }
        if (st.size >= 2) {
            val blocks = st.mapIndexed { k, s0 -> k0.subList(s0, if (k + 1 < st.size) st[k + 1] else k0.size) }
            val re = if (ctx.final) rx("BILAN\\s+FINAL|الحصيلة\\s+النهائية") else rx("BILAN\\s+MENSUEL|الحصيلة\\s+الشهرية")
            val want = blocks.firstOrNull { re.containsMatchIn(clean(it.joinToString(" ") { n -> n.text() })) } ?: blocks[0]
            blocks.forEach { b -> if (b !== want) b.toList().forEach { n -> if (n.parentNode === body) body.removeChild(n) } }
            trimmed = true
        }
    }
    val from = fmtDate(ctx.from)
    val to = fmtDate(ctx.to)
    val dt = fmtDate(ctx.date)
    var perDone = false
    for (pp in body.deep("p")) {
        if (cfg.vet.isNotEmpty()) replaceInParagraph(pp, rx("(Mandat[eé]\\s*:\\s*)(.*?)(\\s*AVN)")) { it.groupValues[1] + cfg.vet + " " + it.groupValues[3].trim() }
        if (cfg.avn.isNotEmpty()) replaceInParagraph(pp, rx("(AVN\\s*:\\s*)(.*?)(?=\\s*le\\s*:|\\s*$)")) { it.groupValues[1] + cfg.avn + " " }
        profReplace(pp, cfg)
        if (dt.isNotEmpty()) replaceInParagraph(pp, rx("(le\\s*:\\s*)($DATE_RE)")) { it.groupValues[1] + dt }
        if (from.isNotEmpty() && to.isNotEmpty() &&
            replaceInParagraph(pp, rx("(P[ÉE]RIODE\\s*DU\\s*:?\\s*)($DATE_RE|[.…_]{2,})(\\s*au\\s*)($DATE_RE|[.…_]{2,})")) { it.groupValues[1] + from + it.groupValues[3] + to }
        ) perDone = true
        if (cfg.municipality.isNotEmpty()) {
            replaceInParagraph(pp, rx("(Commune\\s+De\\s+L[’']\\s*[ée]leveur\\s*:\\s*)(.*?)(?=\\s*$)")) { it.groupValues[1] + cfg.municipality }
            replaceInParagraph(pp, rx("(Commune\\s+de\\s*:\\s*)(.*?)(?=\\s*N°|\\s*$)")) { it.groupValues[1] + cfg.municipality }
        }
        if (ctx.final) {
            replaceInParagraph(pp, rx("MENSUEL|PARTIEL")) { "FINAL" }
            replaceInParagraph(pp, Regex("الشهرية")) { "النهائية" }
        } else replaceInParagraph(pp, rx("(BILAN\\s+)PARTIEL")) { it.groupValues[1] + "MENSUEL" }
        if (ctx.monthFr.isNotEmpty()) replaceInParagraph(pp, rx("(MOIS\\s*(?:DE)?\\s*:\\s*)(\\S.*|\\.{2,})$")) { it.groupValues[1] + ctx.monthFr }
        if (ctx.monthAr.isNotEmpty()) replaceInParagraph(pp, rx("(الشهر\\s*:\\s*)(\\S.*|\\.{2,})$")) { it.groupValues[1] + ctx.monthAr }
    }
    val missing = ArrayList<String>()
    val tables = dom.getElementsByTagNameNS(W, "tbl").toList().filterIsInstance<Element>()
    val cellTexts = HashSet<String>()
    tables.forEach { tb -> tb.deep("tc").forEach { cellTexts.add(clean(it.text())) } }
    val seen = HashSet<String>()
    val toFill = items.filter {
        val k = it.layout + "|" + it.label
        if (!seen.add(k)) false else !trimmed || cellTexts.contains(if (it.layout == "h" && it.htext != null) it.htext else it.label)
    }
    for (it in toFill) {
        val key = if (!it.keyUser.isNullOrEmpty()) it.keyUser!! else it.key
        if (key.isEmpty()) continue
        val blank = key == "blank"
        val raw: Long = if (blank) 0L else (ctx.values[key] ?: continue)
        var vv = raw
        if (ctx.vc > 1 && key in listOf("used", "lost", "remaining", "opening") && !Regex("\\bSAT\\b|\\sO\\s*$", RegexOption.IGNORE_CASE).containsMatchIn(it.label)) vv = raw * ctx.vc
        var done = false
        for (tbl in tables) {
            if (done) break
            val rows = tbl.rows()
            for ((ri, r) in rows.withIndex()) {
                if (done) break
                val cs = r.cells()
                if (it.layout == "v" && cs.size == 2 && clean(cs[0].text()) == it.label) {
                    setCellText(cs[1], if (blank) "" else vv.toString()); done = true
                } else if (it.layout == "h") {
                    val hcell = cellAt(r, it.hcol)
                    val tr = rows.getOrNull(ri + it.dr)
                    if (tr != null && hcell != null && hcell.start == it.hcol && clean(hcell.tc.text()) == (it.htext ?: it.label)) {
                        val vcell = cellAt(tr, it.col)
                        if (vcell != null) { setCellText(vcell.tc, if (blank) "" else vv.toString()); done = true }
                    }
                }
            }
        }
        if (!done) missing.add(it.label)
    }
    if (from.isNotEmpty() && to.isNotEmpty() && !perDone) {
        val tbl0 = body.kids().firstOrNull { it.localName == "tbl" }
        if (tbl0 != null) {
            val p = dom.w("p")
            val pPr = dom.w("pPr")
            val sp = dom.w("spacing")
            sp.setW("before", "160"); sp.setW("after", "160")
            pPr.appendChild(sp)
            val jc = dom.w("jc")
            jc.setW("val", "center")
            pPr.appendChild(jc)
            p.appendChild(pPr)
            val r = dom.w("r")
            val rp0 = tbl0.deep("r").firstOrNull()?.deep("rPr")?.firstOrNull()
            val rPr = (rp0?.cloneNode(true) as? Element) ?: dom.w("rPr")
            if (rPr.deep("b").isEmpty()) rPr.appendChild(dom.w("b"))
            r.appendChild(rPr)
            val t = dom.w("t")
            t.textContent = "Période du : $from au $to"
            t.setAttributeNS(XS, "xml:space", "preserve")
            r.appendChild(t)
            p.appendChild(r)
            body.insertBefore(p, tbl0)
        }
    }
    normalizeTables(body, dom)
    mergePeriodLine(dom.documentElement)
    return MonthlyResult(docx.toBytes(), missing, items.filter { it.key.isEmpty() && it.keyUser.isNullOrEmpty() }.map { it.label })
}

/** توحيد حجم خانات الجداول البسيطة: أعمدة متساوية وارتفاع صفوف متساو وتوسيط عمودي. */
private fun normalizeTables(body: Element, dom: org.w3c.dom.Document) {
    fun kid(n: Element, nm: String) = n.kids().firstOrNull { it.localName == nm }
    for (tbl in body.kids().filter { it.localName == "tbl" }) {
        val rows = tbl.rows()
        if (rows.isEmpty()) continue
        val n0 = rows[0].cells().size
        if (n0 < 2) continue
        if (rows.any { r -> r.cells().size != n0 || r.cells().any { c -> kid(c, "tcPr")?.let { pr -> kid(pr, "gridSpan") != null || kid(pr, "vMerge") != null } == true } }) continue
        val grid = kid(tbl, "tblGrid")
        var total = if (grid != null) grid.kids().sumOf { it.attrW("w")?.toIntOrNull() ?: 0 } else 0
        if (total == 0) total = 9000
        val w = total / n0
        if (grid != null) {
            while (grid.firstChild != null) grid.removeChild(grid.firstChild)
            repeat(n0) { val g = dom.w("gridCol"); g.setW("w", w.toString()); grid.appendChild(g) }
        }
        var tp = kid(tbl, "tblPr")
        if (tp == null) { tp = dom.w("tblPr"); tbl.insertBefore(tp, tbl.firstChild) }
        var tw = kid(tp, "tblW")
        if (tw == null) { tw = dom.w("tblW"); tp.appendChild(tw) }
        tw.setW("w", (w * n0).toString()); tw.setW("type", "dxa")
        if (kid(tp, "tblLayout") == null) {
            val tl = dom.w("tblLayout")
            tl.setW("type", "fixed")
            val nx = kid(tp, "tblCellMar") ?: kid(tp, "tblLook")
            if (nx != null) tp.insertBefore(tl, nx) else tp.appendChild(tl)
        }
        for (r in rows) {
            var trp = kid(r, "trPr")
            if (trp == null) {
                trp = dom.w("trPr")
                val first = kid(r, "tblPrEx")
                if (first != null) r.insertBefore(trp, first.nextSibling) else r.insertBefore(trp, r.firstChild)
            }
            var h = kid(trp, "trHeight")
            if (h == null) { h = dom.w("trHeight"); trp.appendChild(h) }
            h.setW("val", "560"); h.setW("hRule", "atLeast")
            for (c in r.cells()) {
                var pr = kid(c, "tcPr")
                if (pr == null) { pr = dom.w("tcPr"); c.insertBefore(pr, c.firstChild) }
                var cw = kid(pr, "tcW")
                if (cw == null) { cw = dom.w("tcW"); pr.insertBefore(cw, pr.firstChild) }
                cw.setW("w", w.toString()); cw.setW("type", "dxa")
                var va = kid(pr, "vAlign")
                if (va == null) { va = dom.w("vAlign"); pr.appendChild(va) }
                va.setW("val", "center")
            }
        }
    }
}
