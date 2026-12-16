package com.vetassistant.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vetassistant.app.core.*
import org.json.JSONObject

private val Warn = Color(0xFFFBBF24)

private enum class Pick { None, SrcSaved, SrcArchive }

/**
 * استخراج شهادات صحية من ملفات قديمة (لكل أنواع اللقاحات): ملف الجزئية من الهاتف أو قاعدة البيانات أو الأرشيف،
 * ونموذج الشهادة من «نماذج العمل» أو من الهاتف؛ ثم شهادة واحدة أو عدد محدد أو الكل مع تنزيل وطباعة.
 */
@Composable
fun OldHealthScreen(vac: JSONObject, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var src by remember { mutableStateOf<OldSource?>(null) }
    var srcName by remember { mutableStateOf("") }
    var tpl by remember { mutableStateOf<ByteArray?>(null) }
    var tplName by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today()) }
    var msg by remember { mutableStateOf("") }
    var pick by remember { mutableStateOf(Pick.None) }
    var q by remember { mutableStateOf("") }
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var pdf by remember { mutableStateOf<java.io.File?>(null) }

    fun loadSource(name: String, bytes: ByteArray) {
        try { src = readOldPartials(bytes); srcName = name; chosen = emptySet(); msg = "" } catch (e: Exception) { msg = "تعذرت قراءة الملف: ${e.message}" }
    }
    val srcPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) try { val (n, b) = readPicked(ctx, uri); loadSource(n, b) } catch (e: Exception) { msg = "تعذر فتح الملف: ${e.message}" }
    }
    val tplPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) try { val (n, b) = readPicked(ctx, uri); Docx.open(b); tpl = b; tplName = n; msg = "" } catch (e: Exception) { msg = "ليس ملف Word صالحاً: ${e.message}" }
    }

    pdf?.let { f -> PdfPreviewDialog(f, "الشهادات الصحية") { pdf = null } }

    Column(Modifier.fillMaxSize()) {
        TopBar("شهادات من ملف قديم", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (msg.isNotEmpty()) Note(msg, Warn)

            Text("1) ملف الجزئية (المصدر)", color = Accent)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn("من الهاتف", Modifier.weight(1f), color = Color(0xFF334155)) { srcPicker.launch(arrayOf("*/*")) }
                Btn("قاعدة البيانات", Modifier.weight(1f), color = Color(0xFF334155)) { pick = Pick.SrcSaved }
                Btn("الأرشيف", Modifier.weight(1f), color = Color(0xFF334155)) { pick = Pick.SrcArchive }
            }
            if (src != null) Note("✔ $srcName — ${src!!.parts.size} جزئية، ${src!!.parts.sumOf { it.rows.size }} سطراً", Accent)
            src?.warnings?.forEach { Note("⚠ $it", Warn) }

            Text("2) نموذج الشهادة", color = Accent)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn("نموذج العمل", Modifier.weight(1f), color = Color(0xFF334155)) {
                    val b = Ops.templateBytes(Ops.templateOf(vac.optString("id"), "health"))
                    if (b == null) msg = "لا يوجد نموذج «شهادة صحية» في «نماذج العمل» لهذا اللقاح." else { tpl = b; tplName = "نموذج العمل"; msg = "" }
                }
                Btn("إدراج نموذج", Modifier.weight(1f), color = Color(0xFF334155)) { tplPicker.launch(arrayOf("*/*")) }
            }
            if (tpl != null) Note("✔ $tplName", Accent)

            val s = src
            val t = tpl
            if (s != null && t != null) {
                val an = remember(t, s) { try { hcAnalyze(Docx.open(t), s.cols) } catch (e: Exception) { null } }
                val groups = remember(s) { hcGroupsPerPartial(s.cols, s.parts, oldLookup(s.cols)) }
                if (an == null) { Note("تعذر تحليل نموذج الشهادة.", Warn); return@Column }
                an.warnings.forEach { Note("⚠ $it", Warn) }
                hcMissingColumns(an, s.cols).takeIf { it.isNotEmpty() }?.let { Note("⚠ أعمدة ناقصة في الملف تحتاجها الشهادة: " + it.joinToString("، "), Warn) }
                if (groups.isEmpty()) { Note("لا توجد أسطر مملوءة في الملف.", Warn); return@Column }

                Text("3) اختر الشهادات (${groups.size} شهادة)", color = Accent)
                Fld("تاريخ الشهادات (عند غياب فترة الجزئية)", date) { date = it }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Btn("تحديد الكل", Modifier.weight(1f), color = Color(0xFF334155)) { chosen = groups.indices.toSet() }
                    Btn("إلغاء التحديد", Modifier.weight(1f), color = Color(0xFF334155)) { chosen = emptySet() }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Fld("من رقم", from, Modifier.weight(1f), number = true) { from = it }
                    Fld("إلى رقم", to, Modifier.weight(1f), number = true) { to = it }
                    Btn("حدّد المدى", Modifier.weight(1f), color = Color(0xFF334155)) {
                        val a = from.toIntOrNull() ?: 1; val b = to.toIntOrNull() ?: groups.size
                        chosen = chosen + groups.indices.filter { it + 1 in minOf(a, b)..maxOf(a, b) }
                    }
                }
                Fld("بحث بالاسم", q) { q = it }
                val nq = norm(q)
                val shown = groups.withIndex().filter { nq.isEmpty() || norm(it.value.rowName).contains(nq) }
                shown.take(80).forEach { (i, g) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Checkbox(checked = i in chosen, onCheckedChange = { on -> chosen = if (on) chosen + i else chosen - i })
                        Text("${i + 1}. ${g.rowName} · رقم ${g.number} · ${g.sheep}", color = Color.White)
                    }
                }
                if (shown.size > 80) Note("يظهر أول 80 فقط؛ استعمل البحث أو المدى.")

                val sel = chosen.sorted().map { groups[it] }
                fun build(): ByteArray = buildHealth(t, s.cols, Ops.hcCfg(), sel, date).bytes
                Note("المحدد: ${sel.size} شهادة", Accent)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Btn("تنزيل (${sel.size})", Modifier.weight(1f), enabled = sel.isNotEmpty(), color = Color(0xFF38BDF8)) {
                        try { Ops.share(ctx, build(), "شهادات صحية (${sel.size}).docx") } catch (e: Exception) { msg = "تعذر التصدير: ${e.message}" }
                    }
                    Btn(if (busy) "..." else "طباعة (${sel.size})", Modifier.weight(1f), enabled = sel.isNotEmpty() && !busy, color = Accent2) {
                        try {
                            busy = true
                            Printer.makePdf(ctx, build(), "شهادات صحية") { f -> busy = false; if (f == null) msg = "تعذر إنشاء PDF" else pdf = f }
                        } catch (e: Exception) { busy = false; msg = "تعذر: ${e.message}" }
                    }
                }
            }
        }
    }

    if (pick == Pick.SrcSaved) {
        val files = Store.arr("files").objs().filter { it.optString("lib") == "1" && it.optString("format") == "docx" }
        AlertDialog(
            onDismissRequest = { pick = Pick.None }, title = { Text("اختر ملف جزئية محفوظاً") },
            text = {
                if (files.isEmpty()) Text("لا توجد ملفات Word محفوظة. أضفها من «قاعدة البيانات ← الملفات المحفوظة».")
                else LazyColumn { items(files) { f ->
                    TextButton(onClick = { pick = Pick.None; loadSource(f.optString("name"), libraryFile(f.optString("id")).readBytes()) }) { Text(f.optString("name")) }
                } }
            },
            confirmButton = {}, dismissButton = { TextButton(onClick = { pick = Pick.None }) { Text("إغلاق") } },
        )
    }
    if (pick == Pick.SrcArchive) {
        val old = Store.arr("campaigns").objs().filter { it.optBoolean("archived", false) }.reversed()
        AlertDialog(
            onDismissRequest = { pick = Pick.None }, title = { Text("الملفات السابقة") },
            text = {
                if (old.isEmpty()) Text("لا توجد عمليات سابقة في الأرشيف.")
                else LazyColumn { items(old) { c ->
                    TextButton(onClick = {
                        pick = Pick.None
                        val ch = Reports.chain(c)
                        if (ch == null || ch.parts.isEmpty()) msg = "هذه العملية بلا جزئيات."
                        else { src = OldSource(ch.cols, ch.parts, emptyList()); srcName = c.optString("name"); chosen = emptySet(); msg = "" }
                    }) { Text(c.optString("name")) }
                } }
            },
            confirmButton = {}, dismissButton = { TextButton(onClick = { pick = Pick.None }) { Text("إغلاق") } },
        )
    }
}

/**
 * بيانات المربي لأسطر ملف قديم: من «سجل المربين» إن وُجد، وإلا تُترجم قيم الملف (الاسم والأب والمنطقة)
 * بقاموس التطبيق، فتمتلئ خانات الاسم والمنطقة العربية في الشهادة.
 */
private fun oldLookup(cols: List<Col>): (RowData) -> Map<String, String>? {
    val all = Ops.breeders().map { toBrd(it) }
    val d = loadDict()
    fun cv(r: RowData, f: String) = cols.firstOrNull { it.field == f }?.let { (r.values[it.i] ?: "").trim() } ?: ""
    return { r ->
        val nm = cols.firstOrNull { it.field in NAME_FIELDS }?.let { (r.values[it.i] ?: "").trim() } ?: ""
        val fa = cv(r, "fatherFr").ifEmpty { cv(r, "fatherAr") }
        val area = cv(r, "area").ifEmpty { cv(r, "areaAr") }
        val out = LinkedHashMap<String, String>()
        fun ar(x: String) = if (x.isEmpty()) "" else if (hasAr(x)) x else Reg.translate(x, d).text
        if (nm.isNotEmpty()) { if (hasAr(nm)) out["nameAr"] = nm else { out["nameFr"] = nm; out["nameAr"] = ar(nm) } }
        if (fa.isNotEmpty()) { if (hasAr(fa)) out["fatherAr"] = fa else { out["fatherFr"] = fa; out["fatherAr"] = ar(fa) } }
        if (area.isNotEmpty()) { if (hasAr(area)) out["areaAr"] = area else { out["area"] = area; out["areaAr"] = Reg.translatePlace(area, d).text } }
        try {
            val m = Reg.find(nm, all, d, cv(r, "cin"), cv(r, "card"), listOf(cv(r, "fatherFr"), cv(r, "fatherAr")).filter { it.isNotEmpty() })
            if (m != null && m.kind in listOf("cin", "exact", "high", "cinTypo")) {
                Ops.breederMap(JSONObject(m.b as Map<*, *>)).forEach { (k, v) -> if (v.isNotBlank()) out[k] = v }
            }
        } catch (e: Exception) { }
        out
    }
}
