package com.vetassistant.app.core

import org.w3c.dom.Element
import java.text.Normalizer

/** تطبيع عناوين الأعمدة: حروف صغيرة، إزالة التشكيل والمسافات والرموز. */
fun normalizeHeader(s: String?): String {
    val n = Normalizer.normalize((s ?: "").lowercase(), Normalizer.Form.NFD)
    return n.replace(Regex("[\\u0300-\\u036f\\u064B-\\u065F\\u0670]"), "")
        .replace(Regex("[\\s_ـ\\-/\\\\.]"), "")
        .replace(Regex("[^\\u0600-\\u06FFa-z0-9]"), "")
}

private val RULES: List<Pair<String, List<String>>> = listOf(
    "fatherAr" to listOf("اسمالاببالعربية", "اسمالاب", "اسم الاب"),
    "fatherFr" to listOf("nomdupere", "prenomdupere", "pere", "fathername", "اسمالاببالفرنسية"),
    "nameAr" to listOf("اسمولقبالمربيبالعربية", "اسمولقببالعربية", "الاسمواللققبالعربية", "الاسمبالعربية", "الاسمالعربي", "اللقببالعربية", "اسمبالعربية"),
    "nameFr" to listOf("nometprenomfrancais", "nometprenomfr", "nomfrancais", "الاسمواللقببالفرنسية", "الاسمبالفرنسية"),
    "lookup" to listOf(
        "nomsprenoms", "nomprenoms", "nomsprenom", "nomsetprenom", "nometprenoms", "nomsprenomsdeleleveur", "nomsetprenoms",
        "nometprenom", "nomprenom", "nomdeleveur", "nomduproprietaire", "اسمولقبالمربي", "اسمالمربي", "الاسم واللقب", "الاسم", "المربي",
    ),
    "municipalityAr" to listOf("البلديةبالعربية", "بلدية", "البلدية"),
    "municipality" to listOf("commune", "municipalite", "communeautrelangue", "البلديةبالفرنسية"),
    "areaAr" to listOf("المنطقةبالعربية", "منطقةبالعربية"),
    "area" to listOf("zonelieu", "zone", "region", "منطقةتربيةالماشية", "المنطقة"),
    "card" to listOf("carteprofessionnelle", "numerocarteprofessionnelle", "رقمبطاقةالفلاح", "رقمالبطاقةالمهنية", "بطاقةالفلاح"),
    "cinDate" to listOf(
        "delivreele", "delivree", "datedelivrance", "dateemission", "تاريخاصدارالبطاقة", "تاريخالبطاقة",
        "تاريخالاصدار", "تاريخاصدار", "تاريخالصدور", "الصادرةبتاريخ", "صادرةفي",
    ),
    "cin" to listOf("n°cinpc", "cinpc", "numerocindidentite", "رقمبطاقةالتعريفالوطنية", "رقمالتعريفالوطنية", "رقمبطاقةالهوية", "رقمبطاقةالتعريف", "بطاقةالتعريف", "رقمالهوية"),
    "sheep" to listOf("nbrovinvaccine", "nombreovin", "عددالاغنام", "عددالغنم", "عددالماشية", "الاغنام", "الغنم"),
    "ewes" to listOf("dontbrebis", "brebis", "عددالنعاج", "النعاج"),
    "daira" to listOf("dairadu", "daira", "الدائرة"),
    "notes" to listOf("observations", "remarques", "ملاحظات", "ملاحظة"),
)

private val NUMBER_RE = Regex("^(n|no|num|numero|numerodordre|ndordre|ordre|رقم|الرقم|رت|رقمالتسلسل|التسلسل|رقمالقائمة|الرقمالتسلسلي|الرقمالترتيبي|رقمترتيبي)$")

/** يحوّل عنوان عمود إلى حقل معروف (اسم، أب، بلدية، بطاقة...) أو "" إن لم يُعرف. */
fun canonicalWordField(header: String): String {
    val h = normalizeHeader(header)
    if (NUMBER_RE.matches(h)) return "number"
    if (h == "cin" || h == "ncin") return "cin"
    for ((field, aliases) in RULES) if (aliases.any { h.contains(normalizeHeader(it)) }) return field
    return ""
}

val NAME_FIELDS = listOf("lookup", "nameAr", "nameFr")

private val NUM_COL_RE = Regex(
    "(nbr|nombre|عدد|ovin|bovin|caprin|brebis|chevre|dont|vache|veau|genisse|taureau|taurillon|velle|bouvillon|عجل|عجول|بقر|ثور|ماشية|اغنام|أغنام|نعاج|ماعز)",
    RegexOption.IGNORE_CASE,
)

class Col(val i: Int, val label: String, var field: String, var num: Boolean = false) {
    val isArabic get() = label.any { it in '؀'..'ۿ' }
}

class Analysis(
    val kind: String,
    val title: String,
    val columns: List<Col>,
    val capacity: Int,
    val hasTotalRow: Boolean,
    val pages: Int,
    val warnings: List<String>,
    val summary: List<String>,
)

/** يحدد هل العمود رقمي (يُجمع): يعتمد الفحص على القيم الظاهرة وإلا على اسم العمود. */
fun isNumCol(c: Col): Boolean = c.num || c.field == "sheep" || c.field == "ewes" || (c.field != "number" && c.field.isEmpty() && NUM_COL_RE.containsMatchIn(c.label))

/** تحليل قالب Word: يبحث عن أفضل جدول عناوين ويستخلص الأعمدة والسعة وسطر المجموع ونوع الوثيقة. */
fun analyzeDocx(d: Docx): Analysis {
    val kids = d.body.kids()
    val tables = kids.filter { it.localName == "tbl" }
    class Best(val ri: Int, val labels: List<String>, val fields: List<String>, val score: Int, val rows: List<Element>, val table: Element)
    var best: Best? = null
    for (t in tables) {
        val rows = t.rows()
        for (ri in 0 until minOf(rows.size, 4)) {
            val labels = rows[ri].cells().map { clean(it.text()) }
            val fields = labels.map { if (it.isNotEmpty()) canonicalWordField(it) else "" }
            val score = fields.count { it.isNotEmpty() && it != "number" }
            if (score >= 3 && (best == null || score > best!!.score)) best = Best(ri, labels, fields, score, rows, t)
        }
    }
    val all = clean(kids.joinToString(" ") { it.text() })
    val kind = when {
        Regex("BILAN\\s+PARTIEL|الحصيلة\\s+الجزئية", RegexOption.IGNORE_CASE).containsMatchIn(all) -> "partial"
        Regex("BILAN\\s+MENSUEL|الحصيلة\\s+الشهرية", RegexOption.IGNORE_CASE).containsMatchIn(all) -> "monthly"
        Regex("BILAN\\s+FINAL|الحصيلة\\s+النهائية", RegexOption.IGNORE_CASE).containsMatchIn(all) -> "final"
        Regex("CERTIFICAT|شهادة", RegexOption.IGNORE_CASE).containsMatchIn(all) -> "health"
        best != null -> "nominal"
        else -> "other"
    }
    val title = kids.map { clean(it.text()) }.firstOrNull { Regex("BILAN|الحصيلة", RegexOption.IGNORE_CASE).containsMatchIn(it) }?.take(140) ?: ""
    val warnings = ArrayList<String>()
    val b = best
    if (b == null) {
        val sum = tables.map { t -> t.rows().map { r -> r.cells().map { clean(it.text()) } }.filter { it.size == 2 && it[0].isNotEmpty() } }.firstOrNull { it.size >= 3 }
        if (sum == null) warnings.add("لم أجد جدولاً بعناوين أعمدة معروفة ولا جدول ملخص.")
        return Analysis(kind, title, emptyList(), 0, false, 0, warnings, sum?.map { it[0] } ?: emptyList())
    }
    val cols = b.labels.mapIndexed { i, l -> Col(i, l, b.fields[i]) }
    val after = b.rows.drop(b.ri + 1)
    val totalRe = Regex("^(total|totaux|المجموع|المجموع الكلي)$", RegexOption.IGNORE_CASE)
    val ti = after.indexOfFirst { r -> r.cells().any { totalRe.matches(clean(it.text())) } }
    val capacity = if (ti >= 0) ti else after.size
    val hj = b.labels.joinToString("|")
    val pages = tables.count { t -> t.rows().getOrNull(b.ri)?.cells()?.joinToString("|") { clean(it.text()) } == hj }
    for (col in cols) {
        if (col.field.isNotEmpty() && col.field != "sheep" && col.field != "ewes") continue
        val vs = after.take(maxOf(capacity, 0)).mapNotNull { r -> r.cells().getOrNull(col.i)?.let { clean(it.text()).replace(" ", "") } }.filter { it.isNotEmpty() }
        if (vs.size >= 2 && vs.all { v -> v.all { it.isDigit() } }) col.num = true
    }
    if (b.rows[b.ri].cells().any { it.deep("gridSpan").isNotEmpty() }) warnings.add("صف العناوين فيه خلايا مدموجة؛ راجع تعيين الأعمدة.")
    if (ti < 0) warnings.add("لم أجد سطر «Total/المجموع» في الجدول.")
    if (capacity < 1) warnings.add("لا توجد صفوف بيانات في الجدول.")
    if (cols.none { it.field == "sheep" }) warnings.add("لم أتعرف على عمود عدد الملقحين.")
    if (cols.none { it.field in NAME_FIELDS }) warnings.add("لم أتعرف على عمود اسم المربي.")
    return Analysis(kind, title, cols, capacity, ti >= 0, pages, warnings, emptyList())
}
