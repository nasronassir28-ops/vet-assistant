package com.vetassistant.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vetassistant.app.core.*
import org.json.JSONObject

private enum class ASec { None, Partials, Monthly, Final, Health, Nominal }

private val Amber = Color(0xFFFBBF24)

/**
 * الأرشيف: ملف لكل عملية يُنشأ بمجرد إنشائها. محتوياته تُبنى دائماً من آخر بيانات محفوظة،
 * فكل تعديل يظهر في الملف تلقائياً. العمليات السابقة تنتقل إلى «الملفات السابقة» وتبقى قابلة للتعديل.
 */
@Composable
fun ArchiveScreen(onBack: () -> Unit) {
    val rev = Store.rev
    var campId by remember { mutableStateOf<String?>(null) }
    var sec by remember { mutableStateOf(ASec.None) }
    val camps = remember(rev) { Store.arr("campaigns").objs().sortedByDescending { it.optString("created") } }
    val camp = campId?.let { id -> camps.firstOrNull { it.optString("id") == id } }
    val vac = camp?.let { c -> vaccines().firstOrNull { it.optString("id") == c.optString("vaccine") } }
    BackHandler(enabled = camp != null) { if (sec != ASec.None) sec = ASec.None else campId = null }
    when {
        camp == null -> Column(Modifier.fillMaxSize()) {
            TopBar("الأرشيف", onBack)
            val cur = camps.filter { !it.optBoolean("archived", false) }
            val old = camps.filter { it.optBoolean("archived", false) }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (camps.isEmpty()) Note("لا توجد ملفات بعد. كل عملية تبدأها من «تلقيح الأغنام/الأبقار» يُنشأ لها ملف هنا باسمها.")
                if (cur.isNotEmpty()) Text("العمليات الحالية", color = Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                cur.forEach { c -> ListRow(c.optString("name"), campSub(c)) { campId = c.optString("id") } }
                if (old.isNotEmpty()) Text("الملفات السابقة", color = Amber, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                old.forEach { c -> ListRow(c.optString("name"), campSub(c)) { campId = c.optString("id") } }
            }
        }
        vac == null -> Column(Modifier.fillMaxSize()) { TopBar(camp.optString("name"), { campId = null }); Note("اللقاح الخاص بهذه العملية غير موجود في «نماذج العمل».", Amber) }
        sec == ASec.None -> ArchiveFile(camp, vac, { campId = null }) { sec = it }
        sec == ASec.Partials -> PartialsSection(camp) { sec = ASec.None }
        sec == ASec.Monthly -> MonthlySection(camp, vac) { sec = ASec.None }
        sec == ASec.Final -> FinalSection(camp, vac) { sec = ASec.None }
        sec == ASec.Health -> HealthSection(camp, vac) { sec = ASec.None }
        sec == ASec.Nominal -> NominalSection(camp, vac) { sec = ASec.None }
    }
}

private fun campSub(c: JSONObject): String {
    val v = vaccines().firstOrNull { it.optString("id") == c.optString("vaccine") }?.optString("name").orEmpty()
    return v + " • " + Ops.partials(c.optString("id")).size + " جزئية"
}

@Composable
private fun FileRow(title: String, sub: String, onEdit: () -> Unit, bytes: () -> ByteArray?, fileName: String, onMsg: (String) -> Unit) {
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var pdf by remember { mutableStateOf<java.io.File?>(null) }
    pdf?.let { f -> PdfPreviewDialog(f, fileName.removeSuffix(".docx")) { pdf = null } }
    Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        if (sub.isNotEmpty()) Text(sub, color = Muted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Btn("تعديل", Modifier.weight(1f), color = Color(0xFF334155)) { onEdit() }
            Btn("تنزيل", Modifier.weight(1f), color = Color(0xFF38BDF8)) {
                try { val b = bytes(); if (b == null) onMsg("تعذر بناء الملف (تحقق من النماذج).") else Ops.share(ctx, b, fileName) } catch (e: Exception) { onMsg("تعذر: ${e.message}") }
            }
            Btn(if (busy) "..." else "طباعة", Modifier.weight(1f), enabled = !busy, color = Accent2) {
                try {
                    val b = bytes()
                    if (b == null) onMsg("تعذر بناء الملف (تحقق من النماذج).")
                    else if (fileName.endsWith(".docx")) {
                        busy = true
                        Printer.makePdf(ctx, b, fileName.removeSuffix(".docx")) { f -> busy = false; if (f == null) onMsg("تعذر إنشاء PDF") else pdf = f }
                    } else Ops.open(ctx, b, fileName)
                } catch (e: Exception) { busy = false; onMsg("تعذر: ${e.message}") }
            }
        }
    }
}

@Composable
private fun ArchiveFile(camp: JSONObject, vac: JSONObject, onBack: () -> Unit, onSec: (ASec) -> Unit) {
    val rev = Store.rev
    val ch = remember(rev) { Reports.chain(camp) }
    var msg by remember { mutableStateOf("") }
    val name = camp.optString("name")
    val vid = vac.optString("id")
    Column(Modifier.fillMaxSize()) {
        TopBar(name, onBack)
        if (ch == null) { Note("لا يوجد نموذج «حصيلة جزئية» لهذا اللقاح.", Amber); return@Column }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (msg.isNotEmpty()) Note(msg, Amber)
            val months = ch.months.keys.sorted()
            if (months.isEmpty()) Note("لا توجد جزئيات مملوءة بعد في هذه العملية.")

            // --- الجزئيات: ملف واحد وتحته كل شهر مستقل ---
            Text("الحصيلة الجزئية", color = Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            val allParts = Ops.partials(camp.optString("id"))
            FileRow("ملف الجزئيات (كل الأشهر)", "${allParts.size} جزئية", { onSec(ASec.Partials) }, { partialsBytes(ch, camp, null) }, "$name - الجزئيات.docx") { msg = it }
            months.forEach { mk ->
                val n = ch.months[mk]?.size ?: 0
                FileRow(monthLabelAr(mk), "$n جزئية", { onSec(ASec.Partials) }, { partialsBytes(ch, camp, mk) }, "$name - جزئيات ${monthLabelAr(mk)}.docx") { msg = it }
            }

            // --- الشهرية ---
            if (months.isNotEmpty()) Text("الحصيلة الشهرية", color = Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
            months.forEach { mk ->
                val rec = Ops.monthRec(camp.optString("id"), mk)
                val noLost = rec?.optString("lost").isNullOrBlank()
                val noRecv = (ch.calcs[mk]?.received ?: 0L) == 0L
                val warn = listOfNotNull(if (noLost) "⚠ أدخل الجرعات الضائعة (إلزامي)" else null, if (noRecv) "⚠ لم تُدرج الجرعات المستلمة" else null).joinToString(" • ")
                FileRow("شهرية " + monthLabelAr(mk), warn, { onSec(ASec.Monthly) }, {
                    if (noLost) throw Exception("أدخل الجرعات الضائعة أولاً (إلزامي) من «تعديل»")
                    Reports.buildMonth(ch, mk)?.bytes
                }, "$name - شهرية ${monthLabelAr(mk)}.docx") { msg = it }
            }

            // --- النهائية ---
            if (months.isNotEmpty()) {
                Text("الحصيلة النهائية", color = Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                FileRow("الحصيلة النهائية", "تُجمع من ${months.size} شهر", { onSec(ASec.Final) }, {
                    val miss = months.filter { Ops.monthRec(camp.optString("id"), it)?.optString("lost").isNullOrBlank() }
                    if (miss.isNotEmpty()) throw Exception("أدخل الجرعات الضائعة لشهر " + miss.joinToString("، ") { monthLabelAr(it) })
                    Reports.buildFinal(ch)?.bytes
                }, "$name - نهائية.docx") { msg = it }

                // --- الشهادات الصحية: ملف واحد لكل المربين، بتاريخ نهاية آخر شهر ---
                Text("الشهادات الصحية", color = Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                val hTpl = Ops.templateBytes(Ops.templateOf(vid, "health"))
                if (hTpl == null) Note("لا يوجد نموذج شهادة صحية لهذا اللقاح.", Amber)
                else FileRow("كل الشهادات في ملف واحد", "شهادة لكل مربٍّ في كل جزئية، بتاريخ نهاية شهر جزئيتها", { onSec(ASec.Health) }, {
                    val mk = months.last()
                    Reports.buildHealthDoc(ch, hTpl, Reports.healthGroupsPerPartial(ch), monthEnd(mk.take(4).toInt(), mk.takeLast(2).toInt()))
                }, "$name - الشهادات الصحية.docx") { msg = it }

                // --- القائمة الاسمية ---
                val nTpl = Ops.templateBytes(Ops.templateOf(vid, "nominal"))
                if (nTpl != null) {
                    Text("القائمة الاسمية", color = Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                    FileRow("القائمة الاسمية (Excel)", "", { onSec(ASec.Nominal) }, {
                        val an = analyzeXlsx(nTpl)
                        val mk = months.last()
                        buildNominal(nTpl, an, Reports.healthGroups(ch), NominalCtx(name, monthEnd(mk.take(4).toInt(), mk.takeLast(2).toInt()), ch.cols, Ops.hcCfg()))
                    }, "$name - القائمة الاسمية.xlsx") { msg = it }
                }
            }
        }
    }
}

/** ملف الجزئيات كله أو شهر واحد منه؛ الترقيم التسلسلي للمربين يستمر عبر كل الجزئيات. */
private fun partialsBytes(ch: Chain, camp: JSONObject, month: String?): ByteArray? {
    val parts = Ops.partials(camp.optString("id")).map { Ops.toPartData(it) }
    val inputs = Ops.partInputs(ch.cols, parts)
    val keep = if (month == null) inputs else {
        val nums = parts.filter { monthOf(it) == month }.map { it.number }.toSet()
        inputs.filter { it.number in nums }
    }
    if (keep.isEmpty()) return null
    return buildPartials(ch.partialTpl, ch.cols, Ops.docCfg(), keep)
}
