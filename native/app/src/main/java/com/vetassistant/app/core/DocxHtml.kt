package com.vetassistant.app.core

import org.w3c.dom.Element

/** نتيجة التحويل: صفحة HTML تُطبع عبر نظام أندرويد (فيُرسم العربي بخطوط النظام ووصل الحروف السليم). */
class HtmlDoc(val html: String, val landscape: Boolean, val pageWpt: Double, val pageHpt: Double)

private class Sty(val ppr: Element?, val rpr: Element?, val tblPr: Element?, val basedOn: String?, val isDefault: Boolean, val type: String)

private class RP {
    var bold = false; var italic = false; var under = false; var strike = false
    var sz: Double? = null; var szCs: Double? = null
    var color: String? = null; var fAscii: String? = null; var fCs: String? = null
    var hl: String? = null; var caps = false; var vert: String? = null; var rtl = false
    fun copy(): RP { val r = RP(); r.bold = bold; r.italic = italic; r.under = under; r.strike = strike; r.sz = sz; r.szCs = szCs; r.color = color; r.fAscii = fAscii; r.fCs = fCs; r.hl = hl; r.caps = caps; r.vert = vert; r.rtl = rtl; return r }
}

private class PP {
    var jc: String? = null; var bidi = false
    var indL: Double? = null; var indR: Double? = null; var first: Double? = null; var hang: Double? = null
    var before: Double? = null; var after: Double? = null; var line: Double? = null; var lineRule: String? = null
    var shd: String? = null; var pageBreakBefore = false
    fun copy(): PP { val p = PP(); p.jc = jc; p.bidi = bidi; p.indL = indL; p.indR = indR; p.first = first; p.hang = hang; p.before = before; p.after = after; p.line = line; p.lineRule = lineRule; p.shd = shd; p.pageBreakBefore = pageBreakBefore; return p }
}

private fun Element.c(name: String): Element? = kids().firstOrNull { it.localName == name }
private fun Element.on(name: String): Boolean { val e = c(name) ?: return false; val v = e.attrW("val"); return v == null || (v != "0" && v != "false" && v != "off") }
private fun tw(v: String?): Double? = v?.toDoubleOrNull()?.div(20.0)
private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
private fun isAr(s: String) = s.any { it in '؀'..'ۿ' || it in 'ݐ'..'ݿ' || it in 'ﭐ'..'﻿' }
private const val PBDIV = "<div class=\"pb\" style=\"break-after:page;height:0\"></div>"
private fun anyDeep(e: Element, local: String): List<Element> {
    val l = e.getElementsByTagName("*"); val out = ArrayList<Element>()
    for (i in 0 until l.length) { val x = l.item(i) as Element; if (x.localName == local) out.add(x) }
    return out
}
private fun len(v: String?): Double? {
    if (v == null) return null
    val m = Regex("^(-?[0-9.]+)\\s*(pt|in|cm|mm|px)?").find(v.trim()) ?: return null
    val n = m.groupValues[1].toDoubleOrNull() ?: return null
    return when (m.groupValues[2]) { "in" -> n * 72; "cm" -> n * 28.3465; "mm" -> n * 2.83465; "px" -> n * 0.75; else -> n }
}
private fun fmt(d: Double) = String.format(java.util.Locale.US, "%.2f", d)

private val HL = mapOf("yellow" to "#ffff00", "green" to "#00ff00", "cyan" to "#00ffff", "magenta" to "#ff00ff", "blue" to "#0000ff", "red" to "#ff0000", "lightGray" to "#d3d3d3", "darkGray" to "#a9a9a9")

class DocxHtml(private val d: Docx) {
    private val styles = HashMap<String, Sty>()
    private var defR: Element? = null
    private var defP: Element? = null
    private var defStyle: String? = null

    init {
        d.entries["word/styles.xml"]?.let { b ->
            try {
                val dom = Docx.parse(b)
                val root = dom.documentElement
                root.deep("docDefaults").firstOrNull()?.let { dd ->
                    defR = dd.deep("rPrDefault").firstOrNull()?.c("rPr")
                    defP = dd.deep("pPrDefault").firstOrNull()?.c("pPr")
                }
                root.kids().filter { it.localName == "style" }.forEach { s ->
                    val id = s.attrW("styleId") ?: return@forEach
                    val def = s.attrW("default") == "1"
                    val type = s.attrW("type") ?: ""
                    styles[id] = Sty(s.c("pPr"), s.c("rPr"), s.c("tblPr"), s.c("basedOn")?.attrW("val"), def, type)
                    if (def && type == "paragraph") defStyle = id
                }
            } catch (e: Exception) { }
        }
    }

    private fun chain(id: String?): List<Sty> {
        val out = ArrayList<Sty>(); var cur = id; var n = 0
        while (cur != null && n++ < 12) { val s = styles[cur] ?: break; out.add(0, s); cur = s.basedOn }
        return out
    }

    private fun applyR(e: Element?, r: RP) {
        if (e == null) return
        e.c("b")?.let { r.bold = e.on("b") }
        e.c("i")?.let { r.italic = e.on("i") }
        e.c("strike")?.let { r.strike = e.on("strike") }
        e.c("caps")?.let { r.caps = e.on("caps") }
        e.c("u")?.let { r.under = (it.attrW("val") ?: "single") != "none" }
        e.c("sz")?.attrW("val")?.toDoubleOrNull()?.let { r.sz = it / 2 }
        e.c("szCs")?.attrW("val")?.toDoubleOrNull()?.let { r.szCs = it / 2 }
        e.c("color")?.attrW("val")?.let { r.color = if (it == "auto") null else "#$it" }
        e.c("highlight")?.attrW("val")?.let { r.hl = HL[it] }
        e.c("vertAlign")?.attrW("val")?.let { r.vert = it }
        e.c("rtl")?.let { r.rtl = e.on("rtl") }
        e.c("rFonts")?.let { f -> f.attrW("ascii")?.let { r.fAscii = it } ?: f.attrW("hAnsi")?.let { r.fAscii = it }; f.attrW("cs")?.let { r.fCs = it } }
    }

    private fun applyP(e: Element?, p: PP) {
        if (e == null) return
        e.c("jc")?.attrW("val")?.let { p.jc = it }
        if (e.c("bidi") != null) p.bidi = e.on("bidi")
        e.c("ind")?.let { i ->
            (i.attrW("left") ?: i.attrW("start"))?.let { p.indL = tw(it) }
            (i.attrW("right") ?: i.attrW("end"))?.let { p.indR = tw(it) }
            i.attrW("firstLine")?.let { p.first = tw(it); p.hang = null }
            i.attrW("hanging")?.let { p.hang = tw(it); p.first = null }
        }
        e.c("spacing")?.let { s ->
            s.attrW("before")?.let { p.before = tw(it) }; s.attrW("after")?.let { p.after = tw(it) }
            s.attrW("line")?.toDoubleOrNull()?.let { p.line = it }; s.attrW("lineRule")?.let { p.lineRule = it }
        }
        e.c("shd")?.attrW("fill")?.let { if (it != "auto") p.shd = "#$it" }
        if (e.c("pageBreakBefore") != null) p.pageBreakBefore = e.on("pageBreakBefore")
    }

    private fun runProps(pStyle: String?, para: Element?, run: Element?): RP {
        val r = RP()
        applyR(defR, r)
        (chain(defStyle) + chain(pStyle)).forEach { applyR(it.rpr, r) }
        run?.c("rPr")?.let { rp -> rp.c("rStyle")?.attrW("val")?.let { sid -> chain(sid).forEach { applyR(it.rpr, r) } }; applyR(rp, r) }
        return r
    }

    private fun fontCss(r: RP, ar: Boolean): String {
        val f = if (ar) (r.fCs ?: r.fAscii) else r.fAscii
        val q = f?.let { "'" + it.replace("'", "") + "'," } ?: ""
        val sansAr = f != null && listOf("Arial", "Tahoma", "Calibri", "Segoe", "Verdana", "Helvetica").any { f.contains(it, true) }
        return if (ar && sansAr) "$q'VetArabic','Noto Sans Arabic','Droid Sans Arabic','Noto Sans Arabic UI','Roboto',sans-serif"
        else if (ar) "$q'Noto Naskh Arabic','Droid Arabic Naskh','Noto Sans Arabic','Traditional Arabic',serif"
        else when {
            f != null && f.contains("Times", true) -> "$q'Liberation Serif','Noto Serif',serif"
            f != null && (f.contains("Arial", true) || f.contains("Calibri", true) || f.contains("Tahoma", true)) -> "$q'Liberation Sans','Roboto',sans-serif"
            else -> "$q'Liberation Sans','Roboto',sans-serif"
        }
    }

    private fun runHtml(run: Element, pStyle: String?, para: Element): String {
        val r = runProps(pStyle, para, run)
        val sb = StringBuilder()
        fun span(text: String, extra: String = "") {
            val ar = isAr(text)
            val sz = if (ar || r.rtl) (r.szCs ?: r.sz) else r.sz
            val st = StringBuilder()
            st.append("font-family:").append(fontCss(r, ar || r.rtl)).append(";")
            if (sz != null) st.append("font-size:").append(fmt(if (r.vert != null) sz * 0.65 else sz)).append("pt;")
            if (r.bold) st.append("font-weight:bold;")
            if (r.italic) st.append("font-style:italic;")
            val td = listOfNotNull(if (r.under) "underline" else null, if (r.strike) "line-through" else null).joinToString(" ")
            if (td.isNotEmpty()) st.append("text-decoration:").append(td).append(";")
            r.color?.let { st.append("color:").append(it).append(";") }
            r.hl?.let { st.append("background:").append(it).append(";") }
            if (r.caps) st.append("text-transform:uppercase;")
            when (r.vert) { "superscript" -> st.append("vertical-align:super;"); "subscript" -> st.append("vertical-align:sub;") }
            sb.append("<span style=\"").append(st).append(extra).append("\">").append(esc(text)).append("</span>")
        }
        var buf = StringBuilder()
        fun flush() { if (buf.isNotEmpty()) { span(buf.toString()); buf = StringBuilder() } }
        for (k in run.kids()) when (k.localName) {
            "t" -> buf.append(k.textContent ?: "")
            "tab" -> { flush(); sb.append("<span style=\"display:inline-block;width:36pt\"></span>") }
            "br" -> { flush(); if (k.attrW("type") == "page") sb.append("\u0001PB\u0001") else sb.append("<br>") }
            "cr" -> { flush(); sb.append("<br>") }
            "noBreakHyphen" -> buf.append("‑")
            "pict", "drawing", "AlternateContent" -> { flush(); pending.append(shapeHtml(k, pStyle, para)) }
        }
        flush()
        return sb.toString()
    }

    private var pending = StringBuilder()

    private fun shapeHtml(k: Element, pStyle: String?, para: Element): String {
        var root = k
        if (k.localName == "AlternateContent") root = k.c("Choice") ?: return ""
        val out = StringBuilder()
        for (tx in anyDeep(root, "txbxContent")) {
            var sh: Element? = tx.parentNode as? Element
            while (sh != null && sh.localName != "rect" && sh.localName != "shape" && sh.localName != "anchor" && sh.localName != "inline" && sh.localName != "wsp") sh = sh.parentNode as? Element
            val css = StringBuilder("position:absolute;box-sizing:border-box;")
            var stroked = true
            if (sh != null && (sh.localName == "rect" || sh.localName == "shape")) {
                val st = (sh.getAttribute("style") ?: "").split(";").mapNotNull { val i = it.indexOf(':'); if (i > 0) it.substring(0, i).trim() to it.substring(i + 1).trim() else null }.toMap()
                len(st["margin-left"])?.let { css.append("left:").append(fmt(it)).append("pt;") }
                len(st["margin-top"])?.let { css.append("top:").append(fmt(it)).append("pt;") }
                len(st["width"])?.let { css.append("width:").append(fmt(it)).append("pt;") }
                len(st["height"])?.let { css.append("min-height:").append(fmt(it)).append("pt;") }
                if (sh.getAttribute("stroked") == "f") stroked = false
            } else if (sh != null) {
                val ext = anyDeep(sh, "extent").firstOrNull()
                val cx = ext?.getAttribute("cx")?.toDoubleOrNull(); val cy = ext?.getAttribute("cy")?.toDoubleOrNull()
                val offs = anyDeep(sh, "posOffset").map { it.textContent?.trim()?.toDoubleOrNull() ?: 0.0 }
                if (offs.size >= 2) css.append("left:").append(fmt(offs[0] / 12700)).append("pt;top:").append(fmt(offs[1] / 12700)).append("pt;")
                if (cx != null) css.append("width:").append(fmt(cx / 12700)).append("pt;")
                if (cy != null) css.append("min-height:").append(fmt(cy / 12700)).append("pt;")
                stroked = false
            }
            if (stroked) css.append("border:1pt solid #000;")
            css.append("background:#fff;display:block;")
            val saved = pending; pending = StringBuilder()
            val inner = blocks(tx)
            pending = saved
            out.append("<div style=\"").append(css).append("\">").append(inner).append("</div>")
        }
        return out.toString()
    }

    private fun paraProps(p: Element): PP {
        val pp = PP()
        applyP(defP, pp)
        val sid = p.c("pPr")?.c("pStyle")?.attrW("val")
        (chain(defStyle) + chain(sid)).forEach { applyP(it.ppr, pp) }
        applyP(p.c("pPr"), pp)
        return pp
    }

    private fun paraHtml(p: Element): String {
        val pPr = p.c("pPr")
        val sid = pPr?.c("pStyle")?.attrW("val")
        val pp = paraProps(p)
        val css = StringBuilder("margin:0;white-space:pre-wrap;")
        css.append("margin-top:").append(fmt(pp.before ?: 0.0)).append("pt;margin-bottom:").append(fmt(pp.after ?: 0.0)).append("pt;")
        val align = when (pp.jc) { "center" -> "center"; "both", "distribute" -> "justify"; "right", "end" -> "end"; "left", "start" -> "start"; else -> "start" }
        css.append("text-align:").append(align).append(";")
        if (pp.bidi) css.append("direction:rtl;")
        pp.indL?.let { css.append("margin-inline-start:").append(fmt(it)).append("pt;") }
        pp.indR?.let { css.append("margin-inline-end:").append(fmt(it)).append("pt;") }
        pp.first?.let { css.append("text-indent:").append(fmt(it)).append("pt;") }
        pp.hang?.let { css.append("text-indent:-").append(fmt(it)).append("pt;") }
        val ln = pp.line
        if (ln != null) when (pp.lineRule) {
            "exact" -> css.append("line-height:").append(fmt(ln / 20)).append("pt;")
            "atLeast" -> css.append("line-height:").append(fmt(maxOf(ln / 20, 12.0))).append("pt;")
            else -> css.append("line-height:").append(fmt(ln / 240 * 1.15)).append(";")
        } else css.append("line-height:1.15;")
        pp.shd?.let { css.append("background:").append(it).append(";") }
        // حجم علامة الفقرة للأسطر الفارغة
        val rp = RP(); applyR(defR, rp); (chain(defStyle) + chain(sid)).forEach { applyR(it.rpr, rp) }; applyR(pPr?.c("rPr"), rp)
        (rp.sz ?: rp.szCs)?.let { css.append("font-size:").append(fmt(it)).append("pt;") }
        val savedPending = pending; pending = StringBuilder()
        val inner = StringBuilder()
        for (k in p.kids()) when (k.localName) {
            "r" -> inner.append(runHtml(k, sid, p))
            "hyperlink", "smartTag", "sdt", "ins" -> k.kids().filter { it.localName == "r" }.forEach { inner.append(runHtml(it, sid, p)) }
        }
        val body = inner.toString()
        val shapes = pending.toString(); pending = savedPending
        val parts = body.split("\u0001PB\u0001")
        val out = StringBuilder()
        parts.forEachIndexed { i, part ->
            if (i == 0 && pp.pageBreakBefore) out.append(PBDIV)
            val brk = ""
            val content = if (part.isEmpty() && parts.size == 1) "​" else part
            out.append("<p style=\"").append(css).append(brk).append("\">").append(content.ifEmpty { "​" }).append("</p>")
            if (i < parts.size - 1) out.append(PBDIV)
        }
        return if (shapes.isEmpty()) out.toString() else "<div style=\"position:relative\">" + out + shapes + "</div>"
    }

    private fun border(e: Element?, name: String, fallback: Element?): String? {
        val b = e?.c(name) ?: e?.let { if (name == "left") it.c("start") else if (name == "right") it.c("end") else null } ?: fallback?.c(name)
        b ?: return null
        val v = b.attrW("val") ?: return null
        if (v == "nil" || v == "none") return "none"
        val sz = (b.attrW("sz")?.toDoubleOrNull() ?: 4.0) / 8
        val col = b.attrW("color")?.let { if (it == "auto") "#000" else "#$it" } ?: "#000"
        return "${fmt(maxOf(sz, 0.5))}pt solid $col"
    }

    private fun tableHtml(t: Element): String {
        val grid = t.c("tblGrid")?.kids()?.map { (it.attrW("w")?.toDoubleOrNull() ?: 0.0) / 20 } ?: emptyList()
        val pr = t.c("tblPr")
        val sid = pr?.c("tblStyle")?.attrW("val")
        val styleB = chain(sid).mapNotNull { it.tblPr?.c("tblBorders") }.lastOrNull()
        val tb = pr?.c("tblBorders")
        val bidi = pr?.c("bidiVisual")?.let { pr.on("bidiVisual") } ?: false
        val ind = tw(pr?.c("tblInd")?.attrW("w")) ?: 0.0
        val jc = pr?.c("jc")?.attrW("val")
        val total = grid.sum()
        val padL = (pr?.c("tblCellMar")?.c("left") ?: pr?.c("tblCellMar")?.c("start"))?.attrW("w")?.toDoubleOrNull()?.div(20) ?: 5.4
        val padR = (pr?.c("tblCellMar")?.c("right") ?: pr?.c("tblCellMar")?.c("end"))?.attrW("w")?.toDoubleOrNull()?.div(20) ?: 5.4
        val sb = StringBuilder()
        sb.append("<table style=\"border-collapse:collapse;table-layout:fixed;width:").append(fmt(total)).append("pt;")
        if (jc == "center") sb.append("margin-left:auto;margin-right:auto;") else sb.append("margin-inline-start:").append(fmt(ind)).append("pt;")
        if (bidi) sb.append("direction:rtl;")
        sb.append("\"><colgroup>")
        grid.forEach { sb.append("<col style=\"width:").append(fmt(it)).append("pt\">") }
        sb.append("</colgroup>")
        val rows = t.rows()
        // مواضع الخلايا لحساب الدمج العمودي
        class Cell(val tc: Element, val start: Int, val span: Int)
        val layout = rows.map { r -> var s = 0; r.cells().map { tc -> val sp = tc.c("tcPr")?.c("gridSpan")?.attrW("val")?.toIntOrNull() ?: 1; Cell(tc, s, sp).also { s += sp } } }
        fun vm(tc: Element): String? = tc.c("tcPr")?.c("vMerge")?.let { it.attrW("val") ?: "continue" }
        rows.forEachIndexed { ri, row ->
            val h = row.c("trPr")?.c("trHeight")?.attrW("w")?.toDoubleOrNull()?.div(20)
            sb.append("<tr style=\"break-inside:avoid;").append(if (h != null) "height:${fmt(h)}pt;" else "").append("\">")
            layout[ri].forEach { cell ->
                val v = vm(cell.tc)
                if (v == "continue") return@forEach
                var rs = 1
                if (v == "restart") { var k = ri + 1; while (k < rows.size) { val m = layout[k].firstOrNull { it.start == cell.start }; if (m != null && vm(m.tc) == "continue") { rs++; k++ } else break } }
                val tcPr = cell.tc.c("tcPr")
                val tcb = tcPr?.c("tcBorders")
                val last = cell.start + cell.span >= grid.size
                val st = StringBuilder("vertical-align:top;overflow-wrap:anywhere;word-break:break-word;")
                st.append("padding:0 ").append(fmt(padR)).append("pt 0 ").append(fmt(padL)).append("pt;")
                val fb: (String, Boolean) -> String? = { n, edge -> border(tcb, n, null) ?: (if (edge) border(tb ?: styleB, n, null) else (border(tb ?: styleB, if (n == "top" || n == "bottom") "insideH" else "insideV", null))) }
                fb("top", ri == 0)?.let { st.append("border-top:").append(it).append(";") }
                fb("bottom", ri + rs >= rows.size)?.let { st.append("border-bottom:").append(it).append(";") }
                fb("left", cell.start == 0)?.let { st.append("border-left:").append(it).append(";") }
                fb("right", last)?.let { st.append("border-right:").append(it).append(";") }
                tcPr?.c("shd")?.attrW("fill")?.let { if (it != "auto") st.append("background:#").append(it).append(";") }
                when (tcPr?.c("vAlign")?.attrW("val")) { "center" -> st.append("vertical-align:middle;"); "bottom" -> st.append("vertical-align:bottom;") }
                sb.append("<td")
                if (cell.span > 1) sb.append(" colspan=\"").append(cell.span).append("\"")
                if (rs > 1) sb.append(" rowspan=\"").append(rs).append("\"")
                sb.append(" style=\"").append(st).append("\">").append(blocks(cell.tc)).append("</td>")
            }
            sb.append("</tr>")
        }
        sb.append("</table>")
        return sb.toString()
    }

    private fun blocks(parent: Element): String {
        val sb = StringBuilder()
        for (k in parent.kids()) when (k.localName) {
            "p" -> sb.append(paraHtml(k))
            "tbl" -> sb.append(tableHtml(k)).append("<div style=\"height:0\"></div>")
        }
        return sb.toString()
    }

    private fun headerHtml(sect: Element?, minH: Double): String {
        try {
            val rid = sect?.kids()?.firstOrNull { it.localName == "headerReference" && (it.attrW("type") ?: "default") == "default" }
                ?.let { it.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id") }
            if (rid.isNullOrEmpty()) return ""
            val rels = Docx.parse(d.entries["word/_rels/document.xml.rels"] ?: return "").documentElement
            val target = anyDeep(rels, "Relationship").firstOrNull { it.getAttribute("Id") == rid }?.getAttribute("Target") ?: return ""
            val hb = d.entries["word/" + target.removePrefix("/word/").removePrefix("word/")] ?: return ""
            val root = Docx.parse(hb).documentElement
            return "<div style=\"min-height:" + fmt(minH) + "pt;overflow:hidden\">" + blocks(root) + "</div>"
        } catch (e: Exception) { return "" }
    }

    fun render(): HtmlDoc {
        try { d.fitTablesToPage() } catch (e: Exception) { }
        val body = d.body
        val sect = body.kids().lastOrNull { it.localName == "sectPr" }
        val pgSz = sect?.c("pgSz")
        var w = (pgSz?.attrW("w")?.toDoubleOrNull() ?: 11906.0) / 20
        var h = (pgSz?.attrW("h")?.toDoubleOrNull() ?: 16838.0) / 20
        val land = pgSz?.attrW("orient") == "landscape" || w > h
        if (land && w < h) { val t = w; w = h; h = t }
        val mar = sect?.c("pgMar")
        fun m(n: String, def: Double) = (mar?.attrW(n)?.toDoubleOrNull() ?: def) / 20
        val mt = m("top", 1134.0); val mr = m("right", 1134.0); val mb = m("bottom", 1134.0); val ml = m("left", 1134.0)
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>")
        sb.append("@page{size:").append(fmt(w)).append("pt ").append(fmt(h)).append("pt;margin:0}")
        sb.append("@font-face{font-family:'VetArabic';src:url('fonts/NotoSansArabic-Regular.ttf');font-weight:normal}")
        sb.append("html,body{margin:0;padding:0;background:#fff;color:#000}")
        val hd = m("header", 708.0)
        val hdr = headerHtml(sect, maxOf(mt - hd, 0.0))
        val padTop = if (hdr.isNotEmpty()) hd else mt
        sb.append("#doc{box-sizing:border-box;width:").append(fmt(w)).append("pt;padding:").append(fmt(padTop)).append("pt ").append(fmt(mr)).append("pt ").append(fmt(mb)).append("pt ").append(fmt(ml)).append("pt}")
        sb.append("table{page-break-inside:auto}tr{page-break-inside:avoid}")
        sb.append("</style></head><body><div id=\"doc\">")
        var content = blocks(body)
        if (hdr.isNotEmpty()) {
            content = hdr + content.replace(PBDIV, PBDIV + "<div class=\"pb\" style=\"padding-top:" + fmt(hd) + "pt\">" + hdr + "</div>")
            // لا ترويسة بعد فاصل أخير فارغ
            content = content.replace(Regex(Regex.escape(PBDIV) + "<div class=\"pb\" style=\"padding-top:[^>]*>" + Regex.escape(hdr) + "</div>$"), "")
        }
        sb.append(content)
        sb.append("<script>window.onload=function(){var d=document.getElementById('doc');var H=").append(fmt(h * 96 / 72)).append(";var pb=document.querySelectorAll('.pb');var i;for(i=0;i<pb.length;i++)pb[i].style.display='none';var x=d.offsetHeight;if(pb.length&&x>H*0.985){for(i=0;i<pb.length;i++)pb[i].style.display='';}else if(x>H){d.style.zoom=(H/x*0.985);}};</script>")
        sb.append("</div></body></html>")
        return HtmlDoc(sb.toString(), land, w, h)
    }
}
