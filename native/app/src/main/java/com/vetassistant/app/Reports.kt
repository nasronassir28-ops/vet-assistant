package com.vetassistant.app

import com.vetassistant.app.core.*
import org.json.JSONObject

/** سلسلة حسابات عملية واحدة: الأعمدة من نموذج الجزئية، الأشهر من الجزئيات، الحسابات متتابعة (متبقي شهر = افتتاحي التالي). */
class Chain(
    val cols: List<Col>,
    val parts: List<PartData>,
    val months: Map<String, List<PartData>>,
    val calcs: LinkedHashMap<String, MonthCalc>,
    val vc: Int,
    val monthlyTpl: ByteArray?,
    val partialTpl: ByteArray,
)

object Reports {
    fun chain(camp: JSONObject): Chain? {
        val vac = camp.optString("vaccine")
        val pBytes = Ops.templateBytes(Ops.templateOf(vac, "partial")) ?: return null
        val cols = Ops.columns(pBytes)
        val mBytes = Ops.templateBytes(Ops.templateOf(vac, "monthly"))
        val vc = if (mBytes != null) try { vaccineCount(readSummary(Docx.open(mBytes), cols)) } catch (e: Exception) { 1 } else 1
        val parts = Ops.partials(camp.optString("id")).map { Ops.toPartData(it) }
        val months = groupByMonth(cols, parts)
        val calcs = LinkedHashMap<String, MonthCalc>()
        var prev: Long? = null
        val initial = camp.optString("initialDoses").trim().toLongOrNull() ?: 0L
        val sortedKeys = months.keys.sorted()
        for (mk in sortedKeys) {
            val rec = Ops.monthRec(camp.optString("id"), mk)
            // المستلم الفعلي = الجرعات الأولية (في أول شهر فقط) + ما أُضيف لاحقاً في هذا الشهر
            val extraS = rec?.optString("received")?.trim().orEmpty()
            val effReceived = if (extraS.isEmpty() && (mk != sortedKeys.first() || initial == 0L)) "" else ((extraS.toLongOrNull() ?: 0L) + (if (mk == sortedKeys.first()) initial else 0L)).toString()
            val c = computeMonth(
                cols, months, mk, rec?.optString("lost") ?: "", rec?.optString("opening") ?: "", effReceived,
                vc, prev, false,
            )
            calcs[mk] = c; prev = c.remaining
        }
        return Chain(cols, parts, months, calcs, vc, mBytes, pBytes)
    }

    fun monthValues(c: MonthCalc, vc: Int): Map<String, Long> {
        val v = LinkedHashMap<String, Long>()
        v["sheep"] = c.sheep; v["farmers"] = c.farmers.toLong(); v["received"] = c.received * vc; v["receivedEach"] = c.received
        v["used"] = c.used; v["blank"] = 0; v["vc"] = vc.toLong()
        c.lost?.let { v["lost"] = it }; c.opening?.let { v["opening"] = it }; c.remaining?.let { v["remaining"] = it }
        c.ewes?.let { v["ewes"] = it }
        c.sums.forEach { (k, x) -> v["col:$k"] = x }
        return v
    }

    fun buildMonth(ch: Chain, mk: String): MonthlyResult? {
        val t = ch.monthlyTpl ?: return null
        val c = ch.calcs[mk] ?: return null
        return buildMonthly(t, ch.cols, Ops.docCfg(), MonthlyCtx(false, monthLabelFr(mk), monthLabelAr(mk), c.from, c.to, c.date, monthValues(c, ch.vc), ch.vc))
    }

    fun final(ch: Chain): FinalCalc {
        val recs = ch.calcs.map { (k, c) -> MonthRec(k, ch.months[k] ?: emptyList(), c, stamp(ch.months[k] ?: emptyList()), "t") }
        return computeFinal(ch.cols, recs)
    }

    fun buildFinal(ch: Chain): MonthlyResult? {
        val t = ch.monthlyTpl ?: return null
        val fc = final(ch)
        return buildMonthly(t, ch.cols, Ops.docCfg(), MonthlyCtx(true, "", "", fc.from, fc.to, fc.date, finalValues(fc), fc.vc))
    }

    fun breederLookup(): (RowData) -> Map<String, String>? {
        val all = Ops.breeders().associateBy { it.optString("id") }
        return { r -> all[r.breederId]?.let { Ops.breederMap(it) } }
    }

    fun healthGroups(ch: Chain): List<HcGroup> = hcGroups(ch.cols, ch.parts, breederLookup())

    /** شهادة لكل مربٍّ في كل جزئية، تحمل تاريخ نهاية شهر تلك الجزئية، والترقيم متصل عبر الجزئيات. */
    fun healthGroupsPerPartial(ch: Chain): List<HcGroup> {
        val look = breederLookup()
        val out = ArrayList<HcGroup>()
        var seq = 0
        for (p in ch.parts.sortedWith(compareBy({ it.year }, { it.number }))) {
            val mk = monthOf(p)
            val end = if (Regex("^\\d{4}-\\d{2}$").matches(mk)) monthEnd(mk.take(4).toInt(), mk.takeLast(2).toInt()) else p.date
            val gs = hcGroups(ch.cols, listOf(p), look, seq)
            seq += p.rows.count { isFilled(ch.cols, it) && hasCounts(ch.cols, it) }
            gs.forEach { it.date = end }
            out.addAll(gs)
        }
        return out
    }

    fun buildHealthDoc(ch: Chain, tpl: ByteArray, groups: List<HcGroup>, date: String): ByteArray =
        buildHealth(tpl, ch.cols, Ops.hcCfg(), groups, date).bytes
}
