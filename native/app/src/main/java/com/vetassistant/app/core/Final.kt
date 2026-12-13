package com.vetassistant.app.core

/** حصيلة شهرية محفوظة (نتيجة computeMonth وقت الحفظ) مع بصمة جزئياتها وقتها. */
class MonthRec(val key: String, val parts: List<PartData>, val calc: MonthCalc?, val savedStamp: String, val updatedAt: String)

class FinalCalc(
    val vc: Int,
    val recs: List<MonthRec>,
    val sheep: Long,
    val ewes: Long?,
    val farmers: Int,
    val received: Long,
    val lost: Long,
    val used: Long,
    val opening: Long?,
    val remaining: Long?,
    val sums: Map<Int, Long>,
    val from: String,
    val to: String,
    val date: String,
    val issues: List<Issue>,
    val stamp: String,
)

/** حساب الحصيلة النهائية = تجميع الحصائل الشهرية المحفوظة (افتتاحي أول شهر، متبقي آخر شهر، مجاميع الباقي). */
fun computeFinal(cols: List<Col>, recs: List<MonthRec>): FinalCalc {
    val issues = ArrayList<Issue>()
    val all = recs.flatMap { it.parts }
    fun sum(f: (MonthCalc) -> Long?) = recs.sumOf { r -> r.calc?.let { f(it) } ?: 0L }
    val sums = LinkedHashMap<Int, Long>()
    recs.forEach { r -> r.calc?.sums?.forEach { (k, v) -> sums[k] = (sums[k] ?: 0L) + v } }
    for (r in recs) {
        if (r.calc == null) issues.add(Issue("شهر ${monthLabelAr(r.key)} بلا حصيلة شهرية محفوظة."))
        else if (r.savedStamp != stamp(r.parts)) issues.add(Issue("حصيلة ${monthLabelAr(r.key)} الشهرية قديمة (تغيّرت جزئياتها بعد حفظها)."))
    }
    if (recs.isEmpty()) issues.add(Issue("لا توجد جزئيات مملوءة في هذه العملية."))
    val first = recs.firstOrNull()?.calc
    val last = recs.lastOrNull()?.calc
    val opening = first?.opening
    val remaining = last?.remaining
    val received = sum { it.received }
    val lost = sum { it.lost }
    val used = sum { it.used }
    if (opening != null && remaining != null && opening + received - lost - used != remaining)
        issues.add(Issue("عدم اتساق: الافتتاحي + المستلم − الضائع − المستعمل (${opening + received - lost - used}) لا يساوي المتبقي ($remaining). راجع الشهريات."))
    if (remaining != null && remaining < 0) issues.add(Issue("المتبقي النهائي سالب."))
    val nc = cols.firstOrNull { it.field in NAME_FIELDS }
    val farmers = HashSet<String>().also { s ->
        for (p in all) for (r in p.rows) if (isFilled(cols, r)) s.add(r.breederId.ifEmpty { normalizeHeader(nc?.let { r.values[it.i] } ?: "") })
    }.size
    val froms = all.map { it.from }.filter { it.isNotEmpty() }.sorted()
    val tos = all.map { it.to }.filter { it.isNotEmpty() }.sorted()
    val end = recs.lastOrNull()?.let { monthEnd(it.key) } ?: tos.lastOrNull() ?: ""
    return FinalCalc(
        last?.vc ?: 1, recs, sum { it.sheep },
        if (recs.any { it.calc?.ewes != null }) sum { it.ewes } else null,
        farmers, received, lost, used, opening, remaining, sums,
        froms.firstOrNull() ?: all.map { it.date }.filter { it.isNotEmpty() }.sorted().firstOrNull() ?: "",
        end, end, issues, recs.joinToString("|") { it.key + ":" + (if (it.calc != null) it.updatedAt else "-") },
    )
}

/** قيم تُمرَّر إلى buildMonthly للنهائية. */
fun finalValues(r: FinalCalc): Map<String, Long> {
    val v = LinkedHashMap<String, Long>()
    v["sheep"] = r.sheep; v["farmers"] = r.farmers.toLong()
    v["received"] = r.received * r.vc; v["receivedEach"] = r.received
    v["lost"] = r.lost; v["used"] = r.used
    r.opening?.let { v["opening"] = it }
    r.remaining?.let { v["remaining"] = it }
    v["blank"] = 0L; v["vc"] = r.vc.toLong()
    r.ewes?.let { v["ewes"] = it }
    r.sums.forEach { (k, x) -> v["col:$k"] = x }
    return v
}
