package com.vetassistant.app.core

/** نماذج بيانات نقية (بلا Android) لحسابات الحصائل. */
class RowData(val breederId: String, val values: Map<Int, String>)

class PartData(
    val id: String,
    val number: Int,
    val year: Int,
    val from: String,
    val to: String,
    val date: String,
    val updatedAt: String,
    val doses: String,
    val rows: List<RowData>,
)

/** يقرأ عدداً صحيحاً من نص (أرقام عربية/غربية)، وإلا null. */
fun num(v: String?): Long? {
    val s = westernDigits((v ?: "").trim()).replace(" ", "").replace(" ", "")
    if (s.isEmpty()) return null
    return s.toLongOrNull()
}

fun isNamed(cols: List<Col>, r: RowData): Boolean {
    val nc = cols.firstOrNull { it.field in NAME_FIELDS } ?: return false
    return (r.values[nc.i] ?: "").trim().isNotEmpty()
}

fun hasCounts(cols: List<Col>, r: RowData): Boolean =
    cols.any { it.field != "number" && isNumCol(it) && (num(r.values[it.i]) ?: 0) > 0 }

/** صف معتبر: له اسم مربٍّ (ومع عملية ثنائية اللقاح يجب أن يحمل أعداداً). */
fun isFilled(cols: List<Col>, r: RowData, paired: Boolean = false): Boolean =
    isNamed(cols, r) && (!paired || hasCounts(cols, r))

fun sums(cols: List<Col>, rows: List<RowData>, paired: Boolean = false): Map<Int, Long> {
    val out = LinkedHashMap<Int, Long>()
    for (col in cols) {
        if (col.field == "number" || !isNumCol(col)) continue
        var t = 0L
        for (r in rows) {
            if (!isFilled(cols, r, paired)) continue
            t += num(r.values[col.i]) ?: 0L
        }
        out[col.i] = t
    }
    return out
}

fun monthOf(p: PartData): String = (p.to.ifEmpty { p.date }).take(7)

fun monthLabelAr(k: String): String {
    val m = Regex("^(\\d{4})-(\\d{2})$").find(k) ?: return k
    val names = listOf("جانفي", "فيفري", "مارس", "أفريل", "ماي", "جوان", "جويلية", "أوت", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
    return names[m.groupValues[2].toInt() - 1] + " " + m.groupValues[1]
}

fun monthLabelFr(k: String): String {
    val m = Regex("^(\\d{4})-(\\d{2})$").find(k) ?: return ""
    val names = listOf("JANVIER", "FEVRIER", "MARS", "AVRIL", "MAI", "JUIN", "JUILLET", "AOUT", "SEPTEMBRE", "OCTOBRE", "NOVEMBRE", "DECEMBRE")
    return names[m.groupValues[2].toInt() - 1] + " " + m.groupValues[1]
}

fun monthEnd(k: String): String {
    val m = Regex("^(\\d{4})-(\\d{2})$").find(k) ?: return ""
    val y = m.groupValues[1].toInt()
    val mo = m.groupValues[2].toInt()
    val d = java.time.YearMonth.of(y, mo).lengthOfMonth()
    return "%04d-%02d-%02d".format(y, mo, d)
}

/** الجزئيات المملوءة مجمّعة حسب الشهر (مفتاح yyyy-MM مرتّب). */
fun groupByMonth(cols: List<Col>, parts: List<PartData>, paired: Boolean = false): java.util.TreeMap<String, List<PartData>> {
    val m = java.util.TreeMap<String, MutableList<PartData>>()
    for (p in parts.sortedWith(compareBy({ it.year }, { it.number }))) {
        if (p.rows.none { isFilled(cols, it, paired) }) continue
        val k = monthOf(p)
        if (k.isEmpty()) continue
        m.getOrPut(k) { ArrayList() }.add(p)
    }
    @Suppress("UNCHECKED_CAST")
    return m as java.util.TreeMap<String, List<PartData>>
}

fun stamp(ps: List<PartData>): String = ps.joinToString("|") { it.id + ":" + it.updatedAt }

/** الأعمدة التي تُحسب ضمن «عدد الملقحين» (تستثني عمود «منها النعاج» ونحوه). */
fun usedCols(cols: List<Col>): List<Col> {
    val nums = cols.filter { it.field != "number" && isNumCol(it) }
    fun sub(x: Col) = x.field == "ewes" || Regex("dont|منها|brebis|chevre|femelle|معزات|نعاج|اناث|انثى").containsMatchIn(normalizeHeader(x.label).replace(Regex("[أإآ]"), "ا"))
    val tot = nums.filter { !sub(it) }
    if (tot.isNotEmpty()) return tot
    val s = nums.filter { it.field == "sheep" }
    if (s.isNotEmpty()) return s
    val ne = nums.filter { it.field != "ewes" }
    return if (ne.isNotEmpty()) listOf(ne[0]) else emptyList()
}

class Issue(val reason: String)

class MonthCalc(
    val parts: List<PartData>,
    val rows: Int,
    val farmers: Int,
    val sums: Map<Int, Long>,
    val sheep: Long,
    val vc: Int,
    val animals: Long,
    val ewes: Long?,
    val used: Long,
    val received: Long,
    val receivedSrc: String,
    val lost: Long?,
    val opening: Long?,
    val openSrc: String,
    val remaining: Long?,
    val from: String,
    val to: String,
    val date: String,
    val issues: List<Issue>,
    val stamp: String,
)

/**
 * حساب الحصيلة الشهرية: المستعمل = مجموع الملقحين، المتبقي = الافتتاحي + المستلم − الضائع − المستعمل.
 * prev* تأتي من الحصيلة الشهرية المحفوظة للشهر السابق إن وُجدت.
 */
fun computeMonth(
    cols: List<Col>,
    months: Map<String, List<PartData>>,
    month: String,
    lostRaw: String,
    openingRaw: String,
    receivedRaw: String,
    vc: Int,
    prevRemaining: Long?,
    prevStale: Boolean,
    paired: Boolean = false,
): MonthCalc {
    val parts = months[month] ?: emptyList()
    val issues = ArrayList<Issue>()
    val allRows = parts.flatMap { it.rows }
    val sm = sums(cols, allRows, paired)
    val rows = allRows.count { isFilled(cols, it, paired) }
    val animals = usedCols(cols).sumOf { sm[it.i] ?: 0L }
    val used = animals
    val sc = cols.firstOrNull { it.field == "sheep" } ?: usedCols(cols).firstOrNull()
    val ec = cols.firstOrNull { it.field == "ewes" }

    val legacy = parts.sumOf { num(it.doses) ?: 0L }
    val rr = receivedRaw.trim()
    var received = 0L
    var receivedSrc: String
    if (rr.isNotEmpty()) {
        val n = num(rr)
        if (n == null) { issues.add(Issue("الجرعات المستلمة ليست رقماً صحيحاً.")); receivedSrc = "" } else { received = n; receivedSrc = "manual" }
    } else if (legacy > 0) { received = legacy; receivedSrc = "legacy" } else { receivedSrc = "none" }

    val keys = months.keys.sorted()
    val idx = keys.indexOf(month)
    var opening: Long? = null
    var openSrc = ""
    if (idx > 0) {
        val pk = keys[idx - 1]
        if (prevRemaining != null) {
            opening = prevRemaining
            openSrc = "auto"
            if (prevStale) issues.add(Issue("حصيلة ${monthLabelAr(pk)} الشهرية قديمة (تغيّرت جزئياتها بعد حفظها)، فالمخزون الافتتاحي قد يكون غير صحيح. أعد حفظها."))
        } else issues.add(Issue("الشهر السابق (${monthLabelAr(pk)}) بلا حصيلة شهرية محفوظة، فلا يمكن حساب المخزون الافتتاحي تلقائياً."))
    }
    if (opening == null) {
        val o = num(openingRaw)
        if (o != null) { opening = o; openSrc = "manual" }
        else if (idx == 0) { opening = 0; openSrc = "first" }
        else issues.add(Issue("اكتب المخزون الافتتاحي يدوياً (لا شهرية سابقة)."))
    }
    val l = lostRaw.trim()
    var lost: Long? = null
    if (l.isEmpty()) issues.add(Issue("الجرعات الضائعة إجبارية — اكتب الرقم، واكتب 0 إن لم تضع أي جرعة."))
    else {
        val n = num(l)
        if (n == null) issues.add(Issue("الجرعات الضائعة ليست رقماً صحيحاً."))
        else if (n < 0) issues.add(Issue("الجرعات الضائعة لا تقبل رقماً سالباً."))
        else lost = n
    }
    val remaining = if (opening != null && lost != null && receivedSrc.isNotEmpty()) opening + received - lost - used else null
    if (opening != null && used > opening + received)
        issues.add(Issue("تنبيه: عدد الملقحين ($used) أكثر من الجرعات المتوفرة (${opening + received} = المتبقي السابق $opening + المستلم $received). ينقصك ${used - opening - received} جرعة. راجع المستلمة أو الجزئيات."))
    else if (remaining != null && remaining < 0)
        issues.add(Issue("المتبقي سالب ($remaining): المستعمل والضائع أكثر من المتوفر. راجع الجرعات."))
    val froms = parts.map { it.from }.filter { it.isNotEmpty() }.sorted()
    val tos = parts.map { it.to }.filter { it.isNotEmpty() }.sorted()
    if (parts.isEmpty()) issues.add(Issue("لا جزئيات مملوءة في هذا الشهر."))
    val keysSet = HashSet<String>()
    val nc = cols.firstOrNull { it.field in NAME_FIELDS }
    val cc = cols.firstOrNull { it.field == "cin" }
    for (p in parts) for (r in p.rows) {
        if (!isFilled(cols, r, paired) || nc == null) continue
        keysSet.add(r.breederId.ifEmpty { normalizeHeader(r.values[nc.i]) + "#" + (if (cc != null) (r.values[cc.i] ?: "").trim() else "") })
    }
    val from = if (Regex("^\\d{4}-\\d{2}$").matches(month)) "$month-01" else (froms.firstOrNull() ?: parts.map { it.date }.filter { it.isNotEmpty() }.sorted().firstOrNull() ?: "")
    val to = monthEnd(month).ifEmpty { tos.lastOrNull() ?: "" }
    return MonthCalc(
        parts, rows, keysSet.size, sm,
        if (cols.any { it.field == "sheep" } && sc != null) (sm[sc.i] ?: 0L) else animals,
        vc, animals, if (ec != null) (sm[ec.i] ?: 0L) else null, used, received, receivedSrc, lost, opening, openSrc, remaining,
        from, to, to, issues, stamp(parts),
    )
}
