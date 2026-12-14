package com.vetassistant.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vetassistant.app.core.*
import org.json.JSONObject

private class RowState(bid: String, init: Map<Int, String>) {
    var bid by mutableStateOf(bid)
    var sugg by mutableStateOf("")
    var fromFile by mutableStateOf(false)
    val review: SnapshotStateMap<Int, Boolean> = mutableStateMapOf()
    val v: SnapshotStateMap<Int, String> = mutableStateMapOf<Int, String>().also { it.putAll(init) }
}

@Composable
fun PartialsSection(camp: JSONObject, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val rev = Store.rev
    val list = remember(rev) { Ops.partials(camp.optString("id")) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var creating by remember { mutableStateOf(false) }
    val tpl = remember { Ops.templateBytes(Ops.templateOf(camp.optString("vaccine"), "partial")) }
    if (tpl == null) {
        Column(Modifier.fillMaxSize()) { TopBar("الجزئيات", onBack); Note("لا يوجد نموذج «حصيلة جزئية» لهذا اللقاح. أضفه من «نماذج العمل».") }
        return
    }
    if (creating || editing != null) {
        PartialEditor(camp, tpl, editing) { editing = null; creating = false }
        return
    }
    var msg by remember { mutableStateOf("") }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar("الجزئيات", onBack)
            if (msg.isNotEmpty()) Note(msg, Accent)
            if (list.isNotEmpty()) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Btn("تصدير كل الجزئيات في ملف واحد") {
                    try {
                        val cols = Ops.columns(tpl)
                        val bytes = buildPartials(tpl, cols, Ops.docCfg(), Ops.partInputs(cols, list.map { Ops.toPartData(it) }))
                        Ops.share(ctx, bytes, camp.optString("name") + " - الجزئيات.docx")
                    } catch (e: Exception) { msg = "تعذر التصدير: ${e.message}" }
                }
            }
            if (list.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("لا توجد جزئيات.\nاضغط + لإضافة جزئية.", color = Muted, fontSize = 16.sp) }
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list) { p ->
                    ListRow("جزئية رقم ${p.optInt("number")}", "${fmtDate(p.optString("from"))} → ${fmtDate(p.optString("to"))} · ${Ops.rowsOf(p).count { it.values.values.any { s -> s.isNotBlank() } }} سطر") { editing = p }
                }
            }
        }
        FloatingActionButton(onClick = { creating = true }, modifier = Modifier.align(Alignment.BottomStart).padding(20.dp), containerColor = Accent) { Icon(Icons.Filled.Add, null, tint = Color.Black) }
    }
}

private val INFO = setOf("fatherAr", "fatherFr", "area", "areaAr", "municipality", "municipalityAr", "card", "cin", "cinDate", "daira", "dairaAr")

/** قيم حقول المربي من سطر الجدول بحسب حقول الأعمدة. */
private fun rowFields(cols: List<Col>, r: RowState): Map<String, String> {
    val m = LinkedHashMap<String, String>()
    for (c in cols) {
        val s = (r.v[c.i] ?: "").trim()
        if (s.isEmpty()) continue
        when (c.field) {
            "lookup" -> m[if (c.isArabic) "nameAr" else "nameFr"] = s
            "nameAr", "nameFr" -> m[c.field] = s
            in INFO -> m[c.field] = s
        }
    }
    return m
}

private fun brdJson(m: Map<String, String>): JSONObject = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, v) } }

private class Issues(val cell: Map<Pair<Int, Int>, String>, val msgs: List<String>)

private fun findIssues(cols: List<Col>, rows: List<RowState>): Issues {
    val cell = HashMap<Pair<Int, Int>, String>()
    val msgs = ArrayList<String>()
    val nameCols = cols.filter { it.field in NAME_FIELDS }
    val info = cols.filter { it.field in INFO }
    val nums = cols.filter { it.field != "number" && isNumCol(it) }
    fun nm(r: RowState) = nameCols.map { (r.v[it.i] ?: "").trim() }.firstOrNull { it.isNotEmpty() } ?: ""
    val active = rows.indices.filter { i -> nm(rows[i]).isNotEmpty() || nums.any { !(rows[i].v[it.i] ?: "").isBlank() } }
    for (i in active) {
        val r = rows[i]; val n = i + 1
        if (nm(r).isEmpty()) { nameCols.firstOrNull()?.let { cell[i to it.i] = "الاسم ناقص" }; msgs.add("سطر $n: الاسم ناقص") }
        for (c in info) if ((r.v[c.i] ?: "").isBlank()) { cell[i to c.i] = "ناقص"; msgs.add("سطر $n (${nm(r).ifEmpty { "؟" }}): «${c.label.replace("\n", " ")}» ناقص") }
        if (nums.isNotEmpty() && nums.all { (r.v[it.i] ?: "").isBlank() }) { nums.forEach { cell[i to it.i] = "لا أعداد" }; msgs.add("سطر $n (${nm(r).ifEmpty { "؟" }}): لا توجد أعداد") }
        if (r.sugg.isNotEmpty()) { nameCols.firstOrNull()?.let { cell[i to it.i] = "اسم مشابه" }; msgs.add("سطر $n: الاسم يشبه مربّياً في السجل — اختر من الاقتراح أو تجاهله") }
        r.review.forEach { (ci, on) -> if (on) cell[i to ci] = "ترجمة آلية" }
    }
    // تكرار نفس المربي، وأرقام مشتركة بين مربّين مختلفين
    for (a in active.indices) for (b in a + 1 until active.size) {
        val i = active[a]; val j = active[b]
        val ri = rows[i]; val rj = rows[j]
        val same = (ri.bid.isNotEmpty() && ri.bid == rj.bid) || (nm(ri).isNotEmpty() && Reg.nb(nm(ri)) == Reg.nb(nm(rj)))
        if (same) {
            nameCols.firstOrNull()?.let { cell[i to it.i] = "مكرر"; cell[j to it.i] = "مكرر" }
            msgs.add("سطر ${i + 1} وسطر ${j + 1}: المربّي مكرر (${nm(ri)})")
            continue
        }
        for (c in info.filter { it.field == "card" || it.field == "cin" }) {
            val x = (ri.v[c.i] ?: "").replace(" ", ""); val y = (rj.v[c.i] ?: "").replace(" ", "")
            if (x.isNotEmpty() && x == y) {
                cell[i to c.i] = "مشترك"; cell[j to c.i] = "مشترك"
                msgs.add("سطر ${i + 1} وسطر ${j + 1}: «${c.label.replace("\n", " ")}» مشترك بين مربّيين مختلفين")
            }
        }
    }
    return Issues(cell, msgs)
}

private fun colWidth(c: Col) = when {
    c.field in NAME_FIELDS -> 160
    isNumCol(c) -> 90
    c.field == "cinDate" -> 110
    else -> 120
}

@Composable
private fun PartialEditor(camp: JSONObject, tpl: ByteArray, existing: JSONObject?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val cols = remember { Ops.columns(tpl) }
    val shownCols = remember { cols.filter { it.field != "number" && it.field != "notes" } }
    val cfg = remember { Ops.docCfg() }
    val dict = remember { loadDict() }
    val regJson = remember { Ops.breeders() }
    val regMaps = remember { regJson.map { toBrd(it) } }
    val extra: List<Brd> by remember { lazy { loadLibraryCandidates() } }
    val campId = camp.optString("id")
    val nextNo = remember { (Ops.partials(campId).maxOfOrNull { it.optInt("number") } ?: 0) + 1 }
    var number by remember { mutableStateOf((existing?.optInt("number") ?: nextNo).toString()) }
    var from by remember { mutableStateOf(existing?.optString("from") ?: today()) }
    var to by remember { mutableStateOf(existing?.optString("to") ?: today()) }
    var date by remember { mutableStateOf(existing?.optString("date") ?: today()) }
    fun blank(): RowState {
        val r = RowState("", emptyMap())
        for (c in cols) when (c.field) {
            "municipality" -> r.v[c.i] = Ops.pf("municipality")
            "municipalityAr" -> r.v[c.i] = Ops.pf("municipalityAr").ifEmpty { Ops.pf("municipality") }
            "daira" -> r.v[c.i] = Ops.pf("daira")
            "dairaAr" -> r.v[c.i] = Ops.pf("dairaAr").ifEmpty { Ops.pf("daira") }
        }
        return r
    }
    val rows = remember {
        mutableStateListOf<RowState>().also { l ->
            if (existing != null) Ops.rowsOf(existing).forEach { l.add(RowState(it.breederId, it.values)) }
            if (l.isEmpty()) l.add(blank())
        }
    }
    var msg by remember { mutableStateOf("") }
    var confirmDel by remember { mutableStateOf(false) }
    var warnSave by remember { mutableStateOf<(() -> Unit)?>(null) }
    BackHandler { onClose() }

    fun fillFrom(r: RowState, b: JSONObject, overwriteName: Boolean) {
        for (c in cols) {
            if (c.field == "number" || isNumCol(c)) continue
            val isName = c.field in NAME_FIELDS
            val x = Ops.breederValue(b, c)
            if (x.isEmpty()) continue
            if (isName) { if (overwriteName) r.v[c.i] = x }
            else if ((r.v[c.i] ?: "").isBlank()) r.v[c.i] = x
        }
    }

    /** يبحث عن المربي بعد كتابة اسمه: السجل أولاً ثم الملفات المحفوظة؛ يملأ الباقي أو ينبّه للتشابه. */
    fun autoFill(r: RowState, nameCol: Col) {
        val name = (r.v[nameCol.i] ?: "").trim()
        r.sugg = ""; r.fromFile = false
        if (name.length < 2) { r.bid = ""; return }
        val fields = rowFields(cols, r)
        val fathers = listOf(fields["fatherFr"].orEmpty(), fields["fatherAr"].orEmpty())
        val hit = Reg.find(name, regMaps, dict, fields["cin"].orEmpty(), fields["card"].orEmpty(), fathers)
        if (hit != null && hit.kind in listOf("cin", "exact", "high")) {
            val j = regJson.firstOrNull { it.optString("id") == hit.b["id"] }
            if (j != null) { r.bid = j.optString("id"); fillFrom(r, j, true); return }
        }
        val ex = Reg.find(name, extra, dict, fields["cin"].orEmpty(), fields["card"].orEmpty(), fathers)
        if (ex != null && ex.kind in listOf("cin", "exact", "high")) {
            r.bid = ""; r.fromFile = true; fillFrom(r, brdJson(ex.b), true); return
        }
        r.bid = ""
        if (hit != null) r.sugg = hit.b["id"].orEmpty()
        // اسم جديد: أكمل المقابل العربي/الفرنسي إن كان في الجدول عمودان
        val frCol = cols.firstOrNull { it.field == "nameFr" }; val arCol = cols.firstOrNull { it.field == "nameAr" }
        if (frCol != null && arCol != null) {
            if (nameCol.i == frCol.i && (r.v[arCol.i] ?: "").isBlank()) { val t = Reg.translate(name, dict); r.v[arCol.i] = t.text; if (!t.sure) r.review[arCol.i] = true }
        }
    }

    fun toRows(): List<RowData> = rows.map { RowData(it.bid, it.v.toMap()) }
    fun save(): JSONObject? {
        val no = number.toIntOrNull()
        if (no == null) { msg = "رقم الجزئية غير صحيح."; return null }
        val arr = Store.arr("breeders")
        rows.forEach { r ->
            val f = rowFields(cols, r)
            if (f.keys.none { it == "nameAr" || it == "nameFr" }) return@forEach
            if (r.bid.isEmpty()) {
                val b = JSONObject().put("id", newId()).put("createdAt", today())
                f.forEach { (k, v) -> b.put(k, v) }
                b.put("name", f["nameFr"] ?: f["nameAr"] ?: "")
                val m = toBrd(b); Reg.autoFill(m, dict); writeBack(b, m)
                val dup = Ops.breeders().firstOrNull { x -> val y = toBrd(x); Reg.find(b.optString("name"), listOf(y), dict, f["cin"].orEmpty(), f["card"].orEmpty()) != null }
                if (dup != null) r.bid = dup.optString("id") else { arr.put(b); r.bid = b.optString("id") }
            } else {
                Ops.breeders().firstOrNull { it.optString("id") == r.bid }?.let { b ->
                    f.forEach { (k, v) -> if (b.optString(k).isBlank()) b.put(k, v) }
                }
            }
        }
        return Ops.savePartial(campId, existing, no, from, to, date, toRows())
    }

    val issues = findIssues(cols, rows)
    val totalW = shownCols.sumOf { colWidth(it) } + 90
    Column(Modifier.fillMaxSize()) {
        TopBar(if (existing == null) "جزئية جديدة" else "جزئية رقم ${existing.optInt("number")}", onClose)
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Fld("رقم", number, Modifier.weight(1f), true) { number = it }
            Fld("الإنجاز", date, Modifier.weight(2f)) { date = it }
        }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Fld("من", from, Modifier.weight(1f)) { from = it }
            Fld("إلى", to, Modifier.weight(1f)) { to = it }
        }
        if (msg.isNotEmpty()) Note(msg, Color(0xFFFBBF24))
        if (issues.msgs.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).background(Color(0x55F43F5E), RoundedCornerShape(10.dp)).padding(8.dp)) {
                Text("⚠ ${issues.msgs.size} تنبيه — أصلحها قبل التصدير (الخانات الحمراء)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                issues.msgs.take(4).forEach { Text("• $it", color = Color.White, fontSize = 12.sp) }
                if (issues.msgs.size > 4) Text("… و${issues.msgs.size - 4} أخرى", color = Color.White, fontSize = 12.sp)
            }
        }
        val nameCol = cols.firstOrNull { it.field in NAME_FIELDS }
        rows.forEachIndexed { idx, r ->
            if (r.sugg.isNotEmpty() && nameCol != null) {
                val b = regJson.firstOrNull { it.optString("id") == r.sugg }
                if (b != null) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).background(Color(0xFF0F1830), RoundedCornerShape(8.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("سطر ${idx + 1}: هل تقصد «${Ops.bTitle(b, nameCol.isArabic)}» بن ${b.optString("fatherFr").ifEmpty { b.optString("fatherAr") }}؟", color = Accent, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { r.bid = b.optString("id"); r.sugg = ""; fillFrom(r, b, true) }) { Text("نعم") }
                    TextButton(onClick = { r.sugg = "" }) { Text("لا") }
                }
            }
        }
        Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
            Column(Modifier.width(totalW.dp).fillMaxSize()) {
                Row(Modifier.background(Color(0xFF1E293B))) {
                    Box(Modifier.width(90.dp).padding(4.dp), contentAlignment = Alignment.Center) { Text("#", color = Accent, fontSize = 12.sp) }
                    shownCols.forEach { c -> Box(Modifier.width(colWidth(c).dp).padding(4.dp), contentAlignment = Alignment.Center) { Text(c.label.replace("\n", " "), color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) } }
                }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(rows) { idx, r ->
                        Row(Modifier.border(androidx.compose.foundation.BorderStroke(0.5.dp, Color(0xFF334155))), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.width(90.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${idx + 1}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
                                IconButton(onClick = { rows.removeAt(idx); if (rows.isEmpty()) rows.add(blank()) }) { Icon(Icons.Filled.Delete, null, tint = Color(0xFFF87171)) }
                            }
                            shownCols.forEach { c ->
                                val why = issues.cell[idx to c.i]
                                val red = why != null && why != "ترجمة آلية"
                                Box(Modifier.width(colWidth(c).dp).padding(2.dp).background(if (red) Color(0x66F43F5E) else if (why != null) Color(0x66F59E0B) else Color(0xFF111827), RoundedCornerShape(6.dp)).padding(6.dp)) {
                                    BasicTextField(
                                        value = r.v[c.i] ?: "", onValueChange = { s ->
                                            r.v[c.i] = westernDigits(s); r.review.remove(c.i)
                                            if (c.field in NAME_FIELDS && r.bid.isNotEmpty()) r.bid = ""
                                        },
                                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp), cursorBrush = SolidColor(Accent), singleLine = true,
                                        modifier = Modifier.fillMaxWidth().onFocusChanged { st -> if (!st.isFocused && c.field in NAME_FIELDS && r.bid.isEmpty() && (r.v[c.i] ?: "").isNotBlank()) autoFill(r, c) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val totals = sums(cols, toRows().filter { isFilled(cols, it) })
            val txt = cols.filter { it.field != "number" && isNumCol(it) }.joinToString("   ") { c -> c.label.replace("\n", " ").take(14) + ": " + (totals[c.i] ?: 0) }
            if (txt.isNotEmpty()) Text("المجاميع — $txt", color = Accent, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn("＋ سطر", Modifier.weight(1f), color = Color(0xFF334155)) { rows.add(blank()) }
                Btn("حفظ", Modifier.weight(1f)) {
                    val go = { val p = save(); if (p != null) { msg = ""; onClose() } }
                    if (issues.msgs.isNotEmpty()) warnSave = go else go()
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn("حفظ وتصدير", Modifier.weight(1f), color = Color(0xFF38BDF8)) {
                    val go = {
                        val p = save()
                        if (p != null) try {
                            val pd = Ops.toPartData(p)
                            val bytes = buildPartials(tpl, cols, cfg, Ops.partInputs(cols, listOf(pd)))
                            Ops.share(ctx, bytes, camp.optString("name") + " - جزئية ${pd.number}.docx")
                        } catch (e: Exception) { msg = "تعذر التصدير: ${e.message}" }
                    }
                    if (issues.msgs.isNotEmpty()) warnSave = go else go()
                }
                if (existing != null) Btn("حذف", Modifier.weight(1f), color = Color(0xFFF87171)) { confirmDel = true }
            }
        }
    }
    warnSave?.let { go ->
        AlertDialog(
            onDismissRequest = { warnSave = null },
            title = { Text("⚠ توجد ${issues.msgs.size} تنبيهات") },
            text = { Text(issues.msgs.take(6).joinToString("\n") + if (issues.msgs.size > 6) "\n…" else "") },
            confirmButton = { TextButton(onClick = { warnSave = null; go() }) { Text("متابعة رغم ذلك", color = Color(0xFFF87171)) } },
            dismissButton = { TextButton(onClick = { warnSave = null }) { Text("أصلحها أولاً") } },
        )
    }
    if (confirmDel && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDel = false }, title = { Text("حذف الجزئية؟") },
            confirmButton = { TextButton(onClick = { Ops.deletePartial(existing.optString("id")); confirmDel = false; onClose() }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { confirmDel = false }) { Text("إلغاء") } },
        )
    }
}
