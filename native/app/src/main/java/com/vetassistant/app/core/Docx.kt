package com.vetassistant.app.core

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringWriter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/** محرّك Word بلا مكتبات خارجية: فتح docx، تعديل XML بواسطة DOM، إعادة التجميع. نقي (بلا Android) ليُختبر على JVM. */
const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
const val XS = "http://www.w3.org/XML/1998/namespace"

class DocxError(msg: String) : Exception(msg)

class Docx(val entries: LinkedHashMap<String, ByteArray>, val dom: Document) {
    val body: Element get() = dom.getElementsByTagNameNS(W, "body").item(0) as Element

    /** يعيد حزمة الملف بعد تحويل الأرقام الهندية إلى غربية في النصوص. */
    /**
     * جدول أعرض من مساحة الصفحة يُقصّ عند الطباعة (يحدث في بعض النماذج). نُزيحه أفقياً فقط ليتوسط الصفحة
     * دون تغيير أعمدته أو محتواه، ولا نمسّ الجداول التي تتسع أصلاً.
     */
    fun fitTablesToPage() {
        val sect = body.deep("sectPr").lastOrNull() ?: return
        val pageW = sect.deep("pgSz").firstOrNull()?.attrW("w")?.toIntOrNull() ?: return
        val left = sect.deep("pgMar").firstOrNull()?.attrW("left")?.toIntOrNull() ?: return
        val margin = 300
        for (tbl in body.kids().filter { it.localName == "tbl" }) {
            val pr = tbl.kids().firstOrNull { it.localName == "tblPr" } ?: continue
            val grid = tbl.kids().firstOrNull { it.localName == "tblGrid" } ?: continue
            val tw = grid.kids().sumOf { it.attrW("w")?.toIntOrNull() ?: 0 }
            if (tw <= 0 || tw > pageW - 2 * margin) continue
            var ind = pr.kids().firstOrNull { it.localName == "tblInd" }
            val start = left + (ind?.attrW("w")?.toIntOrNull() ?: 0)
            if (start >= margin && start + tw <= pageW - margin) continue
            val newInd = (pageW - tw) / 2 - left
            if (ind == null) {
                ind = dom.w("tblInd")
                val after = pr.kids().lastOrNull { it.localName in setOf("tblW", "jc", "tblCellSpacing") }
                if (after != null) pr.insertBefore(ind, after.nextSibling) else pr.appendChild(ind)
            }
            ind!!.setW("w", newInd.toString()); ind.setW("type", "dxa")
        }
    }

    fun toBytes(): ByteArray {
        try { fitTablesToPage() } catch (e: Exception) { }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, data) in entries) {
                z.putNextEntry(ZipEntry(name))
                val bytes = when {
                    name == "word/document.xml" -> westernizeXml(serialize(dom)).toByteArray(Charsets.UTF_8)
                    Regex("^word/(header|footer)\\d*\\.xml$").matches(name) -> westernizeXml(String(data, Charsets.UTF_8)).toByteArray(Charsets.UTF_8)
                    else -> data
                }
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    companion object {
        fun open(bytes: ByteArray): Docx {
            val entries = LinkedHashMap<String, ByteArray>()
            try {
                ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                    while (true) {
                        val e = z.nextEntry ?: break
                        if (!e.isDirectory) entries[e.name] = z.readBytes()
                    }
                }
            } catch (e: Exception) {
                throw DocxError("الملف ليس مستند Word صالحاً")
            }
            val xml = entries["word/document.xml"] ?: throw DocxError("الملف ليس مستند Word صالحاً (لا يوجد word/document.xml)")
            val dom = try {
                parse(xml)
            } catch (e: Exception) {
                throw DocxError("محتوى الملف تالف ولا يمكن قراءته")
            }
            if (dom.getElementsByTagNameNS(W, "body").length == 0) throw DocxError("لا يوجد محتوى في المستند")
            return Docx(entries, dom)
        }

        fun parse(xml: ByteArray): Document {
            val f = DocumentBuilderFactory.newInstance()
            f.isNamespaceAware = true
            return f.newDocumentBuilder().parse(ByteArrayInputStream(xml))
        }

        fun serialize(d: Document): String {
            val t = TransformerFactory.newInstance().newTransformer()
            t.setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            t.setOutputProperty(OutputKeys.STANDALONE, "yes")
            val w = StringWriter()
            t.transform(DOMSource(d), StreamResult(w))
            return w.toString()
        }
    }
}

// ---------- أدوات DOM ----------

fun NodeList.toList(): List<Node> = (0 until length).map { item(it) }

/** العناصر الأبناء المباشرون فقط. */
fun Element.kids(): List<Element> = childNodes.toList().filterIsInstance<Element>()

fun Element.deep(local: String): List<Element> = getElementsByTagNameNS(W, local).toList().filterIsInstance<Element>()

fun Element.text(): String = deep("t").joinToString("") { it.textContent ?: "" }

/** تعبير نمطي يعامل المسافة الصلبة (nbsp) كمسافة عادية كما في جافاسكربت، مع تجاهل حالة الأحرف. */
fun rx(p: String): Regex = Regex(p.replace("\\s", "[\\s\\u00a0]"), RegexOption.IGNORE_CASE)

fun clean(s: String?): String = (s ?: "").replace(Regex("[\\s\\u00a0]+"), " ").trim()

fun Element.rows(): List<Element> = kids().filter { it.localName == "tr" }
fun Element.cells(): List<Element> = kids().filter { it.localName == "tc" }

fun Element.attrW(name: String): String? =
    if (hasAttributeNS(W, name)) getAttributeNS(W, name) else if (hasAttribute("w:$name")) getAttribute("w:$name") else null

fun Element.setW(name: String, v: String) = setAttributeNS(W, "w:$name", v)

fun Document.w(name: String): Element = createElementNS(W, "w:$name")

// ---------- الأرقام ----------

fun westernDigits(s: String): String {
    val sb = StringBuilder(s.length)
    for (c in s) {
        when (c) {
            in '٠'..'٩' -> sb.append('0' + (c - '٠'))
            in '۰'..'۹' -> sb.append('0' + (c - '۰'))
            else -> sb.append(c)
        }
    }
    return sb.toString()
}

fun westernizeXml(x: String): String =
    Regex("(<w:t(?:\\s[^>]*)?>)([^<]*)(</w:t>)").replace(x) { m -> m.groupValues[1] + westernDigits(m.groupValues[2]) + m.groupValues[3] }

// ---------- تعديل النص ----------

/**
 * يستبدل أول تطابق للنمط داخل فقرة حتى لو تمزّق النص بين عدة runs، ويحافظ على تنسيق أول run مشارك.
 * fn تستلم نتيجة التطابق وتعيد النص البديل.
 */
fun replaceInParagraph(p: Element, re: Regex, fn: (MatchResult) -> String): Boolean {
    val ts = p.deep("t")
    if (ts.isEmpty()) return false
    val texts = ts.map { it.textContent ?: "" }
    val full = texts.joinToString("")
    val m = re.find(full) ?: return false
    val s = m.range.first
    val e = m.range.last + 1
    val rep = fn(m)
    var pos = 0
    var placed = false
    ts.forEachIndexed { k, t ->
        val a = pos
        val b = pos + texts[k].length
        pos = b
        if (b <= s || a >= e) return@forEachIndexed
        val before = texts[k].substring(0, maxOf(0, s - a))
        val after = texts[k].substring(minOf(texts[k].length, e - a))
        t.textContent = before + (if (placed) "" else rep) + after
        placed = true
        t.setAttributeNS(XS, "xml:space", "preserve")
    }
    return placed
}

/** يضع نصاً في خلية جدول: أول run في أول فقرة، ويفرغ الباقي. */
fun setCellText(tc: Element, text: String) {
    val ps = tc.deep("p")
    if (ps.isEmpty()) return
    ps.forEachIndexed { k, pp -> if (k > 0) pp.deep("t").forEach { it.textContent = "" } }
    val p = ps[0]
    var runs = p.deep("r")
    if (runs.isEmpty()) {
        val r = tc.ownerDocument.w("r")
        p.appendChild(r)
        runs = listOf(r)
    }
    val ts = runs[0].deep("t")
    var t = ts.firstOrNull()
    if (t == null) {
        t = tc.ownerDocument.w("t")
        runs[0].appendChild(t)
    }
    t.textContent = text
    t.setAttributeNS(XS, "xml:space", "preserve")
    runs.drop(1).forEach { r -> r.deep("t").forEach { it.textContent = "" } }
    ts.drop(1).forEach { it.textContent = "" }
}

class CellPos(val tc: Element, val start: Int, val span: Int, val w: Int)

fun rowLayout(row: Element): List<CellPos> {
    var pos = 0
    return row.cells().map { tc ->
        val g = tc.deep("gridSpan").firstOrNull()
        val sp = g?.attrW("val")?.toIntOrNull() ?: 1
        val w0 = tc.deep("tcW").firstOrNull()
        val w = w0?.attrW("w")?.toIntOrNull() ?: 0
        CellPos(tc, pos, sp, w).also { pos += sp }
    }
}

/** صف «Total général»: خانة واحدة تحت كل مجاميع الأعمدة الرقمية. */
fun mergeGrand(row: Element, nums: List<Int>, dom: Document) {
    if (nums.isEmpty()) return
    val first = nums.min()
    val last = nums.max()
    val cover = rowLayout(row).filter { it.start in first..last }
    if (cover.isEmpty()) return
    if (cover.size > 1 || cover[0].span != last - first + 1) {
        val keep = cover[0]
        val span = last - first + 1
        var g = keep.tc.deep("gridSpan").firstOrNull()
        var pr = keep.tc.deep("tcPr").firstOrNull()
        if (pr == null) {
            pr = dom.w("tcPr")
            keep.tc.insertBefore(pr, keep.tc.firstChild)
        }
        val w0 = pr.deep("tcW").firstOrNull()
        if (g == null) {
            g = dom.w("gridSpan")
            if (w0 != null) pr.insertBefore(g, w0.nextSibling) else pr.insertBefore(g, pr.firstChild)
        }
        g.setW("val", span.toString())
        val tw = cover.sumOf { it.w }
        if (w0 != null && tw > 0) {
            w0.setW("w", tw.toString())
            w0.setW("type", "dxa")
        }
        cover.drop(1).forEach { it.tc.parentNode?.removeChild(it.tc) }
        keep.tc.deep("p").forEach { p ->
            var pp = p.deep("pPr").firstOrNull()
            if (pp == null) {
                pp = dom.w("pPr")
                p.insertBefore(pp, p.firstChild)
            }
            var jc = pp.deep("jc").firstOrNull()
            if (jc == null) {
                jc = dom.w("jc")
                pp.appendChild(jc)
            }
            jc.setW("val", "center")
        }
    }
}

/** يحذف الخلايا الفارغة بعد آخر عمود رقمي ويحوّلها إلى gridAfter. */
fun trimRow(row: Element, nums: List<Int>, dom: Document) {
    if (nums.isEmpty()) return
    val last = nums.max()
    val tail = rowLayout(row).filter { it.start > last }
    if (tail.isEmpty()) return
    if (tail.any { o -> o.tc.deep("t").any { (it.textContent ?: "").isNotBlank() } }) return
    val gridAfter = tail.sumOf { it.span }
    val wAfter = tail.sumOf { it.w }
    tail.forEach { it.tc.parentNode?.removeChild(it.tc) }
    var tr = row.kids().firstOrNull { it.localName == "trPr" }
    if (tr == null) {
        tr = dom.w("trPr")
        row.insertBefore(tr, row.kids().firstOrNull { it.localName == "tc" })
    }
    if (tr.deep("gridAfter").isEmpty()) {
        val ga = dom.w("gridAfter")
        ga.setW("val", gridAfter.toString())
        tr.insertBefore(ga, tr.firstChild)
        if (wAfter > 0) {
            val wa = dom.w("wAfter")
            wa.setW("w", wAfter.toString())
            wa.setW("type", "dxa")
            tr.insertBefore(wa, ga.nextSibling)
        }
    }
}

/** yyyy-MM-dd → dd/MM/yyyy، وإلا نص فارغ. */
fun fmtDate(iso: String?): String {
    val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(iso ?: "") ?: return ""
    return "${m.groupValues[3]}/${m.groupValues[2]}/${m.groupValues[1]}"
}
