package com.vetassistant.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vetassistant.app.core.*
import org.json.JSONObject

private val Warn = Color(0xFFFBBF24)

@Composable
private fun Line(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(v, color = Color.White, fontSize = 15.sp)
    }
}

@Composable
fun MonthlySection(camp: JSONObject, vac: JSONObject, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val rev = Store.rev
    val ch = remember(rev) { Reports.chain(camp) }
    var sel by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TopBar("الحصيلة الشهرية", onBack)
        if (ch == null) { Note("لا يوجد نموذج «حصيلة جزئية» لهذا اللقاح."); return@Column }
        if (ch.calcs.isEmpty()) { Note("لا توجد جزئيات مملوءة بعد."); return@Column }
        if (ch.monthlyTpl == null) Note("⚠ لا يوجد نموذج «شهرية/نهائية» لهذا اللقاح. أضفه من «نماذج العمل».", Warn)
        val keys = ch.calcs.keys.toList()
        val mk = if (sel in keys) sel else keys.last()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                keys.forEach { k ->
                    Text(
                        monthLabelAr(k), color = if (k == mk) Color.Black else Color.White, fontSize = 13.sp,
                        modifier = Modifier.background(if (k == mk) Accent else Card, RoundedCornerShape(10.dp)).clickable { sel = k; msg = "" }.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            val c = ch.calcs.getValue(mk)
            val rec = Ops.monthRec(camp.optString("id"), mk)
            var received by remember(mk, rev) { mutableStateOf(rec?.optString("received") ?: "") }
            var lost by remember(mk, rev) { mutableStateOf(rec?.optString("lost") ?: "") }
            var opening by remember(mk, rev) { mutableStateOf(rec?.optString("opening") ?: "") }
            if (mk == keys.first()) Note("الجرعات المستلمة الابتدائية للعملية: " + (camp.optString("initialDoses").ifBlank { "لم تُدرج" } ) + " (تُحسب تلقائياً في هذا الشهر).", Accent)
            Fld("جرعات إضافية مستلمة هذا الشهر (اختياري — تُضاف إلى المستلم)", received, number = true) { received = it }
            Fld("الجرعات الضائعة (إلزامي)", lost, number = true) { lost = it }
            if (lost.isBlank()) Note("⚠ الجرعات الضائعة إلزامية — أدخلها (0 إن لم يضع شيء).", Warn)
            if (c.received == 0L && received.isBlank()) Note("⚠ لم تُدرج أي جرعات مستلمة لهذا الشهر — هل نسيتها؟", Warn)
            Fld("المخزون الافتتاحي" + (if (c.opening != null && opening.isBlank()) " (تلقائي: ${c.opening})" else ""), opening, number = true) { opening = it }
            Btn("حفظ وإعادة الحساب") { Ops.saveMonthRec(camp.optString("id"), mk, lost, opening, received); msg = "تم الحفظ." }
            if (msg.isNotEmpty()) Note(msg, Accent)
            Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).padding(12.dp)) {
                Line("عدد المربين", c.farmers.toString())
                Line("الملقحون", c.sheep.toString())
                c.ewes?.let { Line("منها", it.toString()) }
                Line("المستعمل", c.used.toString())
                Line("المستلم", c.received.toString())
                Line("الضائع", (c.lost ?: 0).toString())
                Line("الافتتاحي", (c.opening ?: 0).toString())
                Line("المتبقي", (c.remaining ?: 0).toString())
            }
            c.issues.forEach { Note("⚠ " + it.reason, Warn) }
            Btn("تصدير الحصيلة الشهرية", enabled = ch.monthlyTpl != null) {
                if (lost.isBlank()) { msg = "أدخل الجرعات الضائعة أولاً (0 إن لم يضع شيء)."; return@Btn }
                Ops.saveMonthRec(camp.optString("id"), mk, lost, opening, received)
                val fresh = Reports.chain(camp)
                val r = fresh?.let { Reports.buildMonth(it, mk) }
                if (r == null) msg = "تعذر بناء الوثيقة." else Ops.share(ctx, r.bytes, camp.optString("name") + " - شهرية ${monthLabelAr(mk)}.docx")
            }
        }
    }
}

@Composable
fun FinalSection(camp: JSONObject, vac: JSONObject, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val rev = Store.rev
    val ch = remember(rev) { Reports.chain(camp) }
    var msg by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TopBar("الحصيلة النهائية", onBack)
        if (ch == null) { Note("لا يوجد نموذج «حصيلة جزئية» لهذا اللقاح."); return@Column }
        if (ch.calcs.isEmpty()) { Note("لا توجد جزئيات مملوءة بعد."); return@Column }
        val f = Reports.final(ch)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Note("تُجمع من الحصائل الشهرية (${f.recs.size} شهر). يُستعمل نموذج الشهرية نفسه.")
            Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).padding(12.dp)) {
                Line("عدد المربين", f.farmers.toString())
                Line("الملقحون", f.sheep.toString())
                f.ewes?.let { Line("منها", it.toString()) }
                Line("المستلم", f.received.toString())
                Line("الضائع", f.lost.toString())
                Line("المستعمل", f.used.toString())
                Line("الافتتاحي", (f.opening ?: 0).toString())
                Line("المتبقي", (f.remaining ?: 0).toString())
            }
            f.issues.forEach { Note("⚠ " + it.reason, Warn) }
            if (ch.monthlyTpl == null) Note("⚠ لا يوجد نموذج «شهرية/نهائية».", Warn)
            if (msg.isNotEmpty()) Note(msg, Accent)
            Btn("تصدير الحصيلة النهائية", enabled = ch.monthlyTpl != null) {
                val r = Reports.buildFinal(ch)
                if (r == null) msg = "تعذر بناء الوثيقة." else Ops.share(ctx, r.bytes, camp.optString("name") + " - نهائية.docx")
            }
        }
    }
}

@Composable
fun HealthSection(camp: JSONObject, vac: JSONObject, onBack: () -> Unit) {
    var old by remember { mutableStateOf(false) }
    if (old) { OldHealthScreen(vac) { old = false }; return }
    val ctx = LocalContext.current
    val rev = Store.rev
    val ch = remember(rev) { Reports.chain(camp) }
    val tpl = remember { Ops.templateBytes(Ops.templateOf(vac.optString("id"), "health")) }
    var date by remember { mutableStateOf(today()) }
    var q by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TopBar("الشهادات الصحية", onBack)
        Btn("استخراج شهادات من ملف قديم", Modifier.fillMaxWidth().padding(16.dp, 8.dp), color = Accent2) { old = true }
        if (ch == null) { Note("لا يوجد نموذج «حصيلة جزئية» لهذا اللقاح."); return@Column }
        if (tpl == null) { Note("لا يوجد نموذج «شهادة صحية» لهذا اللقاح. أضفه من «نماذج العمل»."); return@Column }
        val groups = remember(rev) { Reports.healthGroups(ch) }
        if (groups.isEmpty()) { Note("لا توجد جزئيات مملوءة بعد."); return@Column }
        val an = remember { hcAnalyze(Docx.open(tpl), ch.cols) }
        val cfg = Ops.hcCfg()
        val problems = remember(rev, date) { groups.associateWith { hcCheck(ch.cols, cfg, it, date, an) }.filter { it.value.isNotEmpty() } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Note("${groups.size} شهادة — شهادة لكل مربٍّ تجمع كل جزئياته.")
            an.warnings.forEach { Note("⚠ $it", Warn) }
            Fld("تاريخ الشهادات", date) { date = it }
            if (problems.isNotEmpty()) {
                Note("⚠ ${problems.size} شهادة فيها نقص:", Warn)
                problems.entries.take(8).forEach { (g, p) -> Note("• ${g.rowName}: " + p.joinToString("، "), Warn) }
            }
            if (msg.isNotEmpty()) Note(msg, Accent)
            Btn("كل الشهادات (${groups.size})") {
                try { Ops.share(ctx, Reports.buildHealthDoc(ch, tpl, groups, date), camp.optString("name") + " - كل الشهادات.docx") } catch (e: Exception) { msg = "تعذر التصدير: ${e.message}" }
            }
            Fld("شهادة مربٍّ واحد: اكتب اسمه", q) { q = it }
            val nq = norm(q)
            if (nq.length >= 1) groups.filter { norm(it.rowName).contains(nq) }.take(6).forEach { g ->
                ListRow(g.rowName, "رقم ${g.number} · ${g.sheep}") {
                    try { Ops.share(ctx, Reports.buildHealthDoc(ch, tpl, listOf(g), date), "شهادة - ${g.rowName}.docx") } catch (e: Exception) { msg = "تعذر التصدير: ${e.message}" }
                }
            }
        }
    }
}

@Composable
fun NominalSection(camp: JSONObject, vac: JSONObject, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val rev = Store.rev
    val ch = remember(rev) { Reports.chain(camp) }
    val tpl = remember { Ops.templateBytes(Ops.templateOf(vac.optString("id"), "nominal")) }
    var date by remember { mutableStateOf(today()) }
    var msg by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TopBar("القائمة الاسمية", onBack)
        if (ch == null) { Note("لا يوجد نموذج «حصيلة جزئية» لهذا اللقاح."); return@Column }
        if (tpl == null) { Note("لا يوجد نموذج «قائمة اسمية» (Excel) لهذا اللقاح. أضفه من «نماذج العمل»."); return@Column }
        val groups = remember(rev) { Reports.healthGroups(ch) }
        val an = remember { try { analyzeXlsx(tpl) } catch (e: Exception) { null } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (an == null) { Note("تعذر قراءة ملف Excel.", Warn); return@Column }
            an.warnings.forEach { Note("⚠ $it", Warn) }
            Note("${groups.size} مربٍّ — سطر لكل مربٍّ على نموذجك مع المجاميع.")
            Fld("التاريخ", date) { date = it }
            if (msg.isNotEmpty()) Note(msg, Accent)
            Btn("تصدير القائمة الاسمية", enabled = groups.isNotEmpty() && an.columns.isNotEmpty()) {
                try {
                    val bytes = buildNominal(tpl, an, groups, NominalCtx(camp.optString("name"), date, ch.cols, Ops.hcCfg()))
                    Ops.shareAs(ctx, bytes, camp.optString("name") + " - القائمة الاسمية.xlsx")
                } catch (e: Exception) { msg = "تعذر التصدير: ${e.message}" }
            }
        }
    }
}
