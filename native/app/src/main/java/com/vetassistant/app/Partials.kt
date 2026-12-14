package com.vetassistant.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vetassistant.app.core.*
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Calendar

private class RowState(bid: String, init: Map<Int, String>) {
    var bid by mutableStateOf(bid)
    var sugg by mutableStateOf("")
    var fromFile by mutableStateOf(false)
    val review: SnapshotStateMap<Int, Boolean> = mutableStateMapOf()
    val v: SnapshotStateMap<Int, String> = mutableStateMapOf<Int, String>().also { it.putAll(init) }
}

private class Block(var rec: JSONObject?, number: Int, from: String, to: String, date: String) {
    var number by mutableStateOf(number)
    var from by mutableStateOf(from)
    var to by mutableStateOf(to)
    var date by mutableStateOf(date)
    val rows = mutableStateListOf<RowState>()
}

private class Env(val cols: List<Col>, val campId: String) {
    val dict = loadDict()
    val regJson = Ops.breeders().toMutableList()
    val regMaps = regJson.map { toBrd(it) }.toMutableList()
    val extra: List<Brd> by lazy { loadLibraryCandidates() }
    val nameCols = cols.filter { it.field in NAME_FIELDS }
    val nums = cols.filter { it.field != "number" && isNumCol(it) }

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

    /** صف فيه اسم أو أعداد (الخانات المعبّأة تلقائياً كالبلدية لا تُحسب). */
    fun active(r: RowState) = nameCols.any { !(r.v[it.i] ?: "").isBlank() } || nums.any { !(r.v[it.i] ?: "").isBlank() }
    fun named(r: RowState) = nameCols.any { !(r.v[it.i] ?: "").isBlank() }

    fun fillFrom(r: RowState, b: JSONObject, overwriteName: Boolean) {
        for (c in cols) {
            if (c.field == "number" || isNumCol(c)) continue
            val isName = c.field in NAME_FIELDS
            val x = Ops.breederValue(b, c)
            if (x.isEmpty()) continue
            if (isName) { if (overwriteName) r.v[c.i] = x } else if ((r.v[c.i] ?: "").isBlank()) r.v[c.i] = x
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
        if (ex != null && ex.kind in listOf("cin", "exact", "high")) { r.bid = ""; r.fromFile = true; fillFrom(r, brdJson(ex.b), true); return }
        r.bid = ""
        if (hit != null) r.sugg = hit.b["id"].orEmpty()
        val frCol = cols.firstOrNull { it.field == "nameFr" }; val arCol = cols.firstOrNull { it.field == "nameAr" }
        if (frCol != null && arCol != null && nameCol.i == frCol.i && (r.v[arCol.i] ?: "").isBlank()) {
            val t = Reg.translate(name, dict); r.v[arCol.i] = t.text; if (!t.sure) r.review[arCol.i] = true
        }
    }

    /** يحفظ الجزئية فوراً (تلقائي). جدول فارغ كلياً لا يُحفظ، وإن أُفرغ جدول محفوظ تُحذف جزئيته. */
    fun persist(b: Block) {
        val act = b.rows.filter { active(it) }
        if (act.isEmpty()) { b.rec?.let { Ops.deletePartial(it.optString("id")) }; b.rec = null; return }
        val arr = Store.arr("breeders")
        act.forEach { r ->
            val f = rowFields(cols, r)
            if (f.keys.none { it == "nameAr" || it == "nameFr" }) return@forEach
            if (r.bid.isEmpty()) {
                val nb = JSONObject().put("id", newId()).put("createdAt", today())
                f.forEach { (k, v) -> nb.put(k, v) }
                nb.put("name", f["nameFr"] ?: f["nameAr"] ?: "")
                val m = toBrd(nb); Reg.autoFill(m, dict); writeBack(nb, m)
                val dup = regJson.firstOrNull { x -> Reg.find(nb.optString("name"), listOf(toBrd(x)), dict, f["cin"].orEmpty(), f["card"].orEmpty()) != null }
                if (dup != null) r.bid = dup.optString("id") else { arr.put(nb); regJson.add(nb); regMaps.add(toBrd(nb)); r.bid = nb.optString("id") }
            } else {
                regJson.firstOrNull { it.optString("id") == r.bid }?.let { x -> f.forEach { (k, v) -> if (x.optString(k).isBlank()) x.put(k, v) } }
            }
        }
        b.rec = Ops.savePartial(campId, b.rec, b.number, b.from, b.to, b.date, act.map { RowData(it.bid, it.v.toMap()) })
    }
}

fun monthEnd(y: Int, m: Int): String {
    val c = Calendar.getInstance(); c.set(y, m - 1, 1)
    return "%04d-%02d-%02d".format(y, m, c.getActualMaximum(Calendar.DAY_OF_MONTH))
}

private fun monthBtnLabel(b: Block): String {
    val k = b.to.ifEmpty { b.date }.take(7)
    return if (Regex("^\\d{4}-\\d{2}$").matches(k)) monthLabelAr(k) else "اختر الشهر"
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
    c.field == "number" -> 56
    c.field == "notes" -> 140
    c.field in NAME_FIELDS -> 160
    isNumCol(c) -> 90
    c.field == "cinDate" -> 110
    else -> 120
}


@Composable
fun PartialsSection(camp: JSONObject, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tpl = remember { Ops.templateBytes(Ops.templateOf(camp.optString("vaccine"), "partial")) }
    if (tpl == null) {
        Column(Modifier.fillMaxSize()) { TopBar("الجزئيات", onBack); Note("لا يوجد نموذج «حصيلة جزئية» لهذا اللقاح. أضفه من «نماذج العمل».") }
        return
    }
    val campId = camp.optString("id")
    val env = remember { Env(Ops.columns(tpl), campId) }
    val cap = remember { maxOf(Ops.capacity(tpl), 1) }
    val cfg = remember { Ops.docCfg() }
    fun newBlock(prev: Block?, existing: List<Block>): Block {
        val no = (existing.maxOfOrNull { it.number } ?: 0) + 1
        val cal = Calendar.getInstance()
        val y = cal.get(Calendar.YEAR); val m = cal.get(Calendar.MONTH) + 1
        val b = Block(null, no, prev?.from ?: "%04d-%02d-01".format(y, m), prev?.to ?: monthEnd(y, m), prev?.date ?: today())
        repeat(cap) { b.rows.add(env.blank()) }
        return b
    }
    val blocks = remember {
        mutableStateListOf<Block>().also { l ->
            Ops.partials(campId).forEach { p ->
                val b = Block(p, p.optInt("number"), p.optString("from"), p.optString("to"), p.optString("date"))
                Ops.rowsOf(p).forEach { b.rows.add(RowState(it.breederId, it.values)) }
                l.add(b)
            }
            l.add(newBlock(l.lastOrNull(), l))
        }
    }
    var msg by remember { mutableStateOf("") }
    var monthFor by remember { mutableStateOf<Block?>(null) }
    var delBlock by remember { mutableStateOf<Block?>(null) }
    var warnExport by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun compact(b: Block) { b.rows.removeAll { !env.active(it) } }
    fun advance() {
        val last = blocks.last()
        if (last.rows.none { env.active(it) }) { msg = "الجدول الأخير فارغ — اكتب فيه أولاً."; return }
        compact(last); env.persist(last)
        blocks.add(newBlock(last, blocks))
    }
    fun onCommit(b: Block) {
        env.persist(b)
        if (b === blocks.last() && b.rows.isNotEmpty() && b.rows.all { env.named(it) }) advance()
    }
    fun exportOne(b: Block) {
        env.persist(b)
        val rec = b.rec ?: run { msg = "الجدول فارغ."; return }
        try {
            val pd = Ops.toPartData(rec)
            val bytes = buildPartials(tpl, env.cols, cfg, Ops.partInputs(env.cols, listOf(pd)))
            Ops.share(ctx, bytes, camp.optString("name") + " - جزئية ${pd.number}.docx")
        } catch (e: Exception) { msg = "تعذر التصدير: ${e.message}" }
    }
    fun exportAll() {
        val saved = Ops.partials(campId)
        if (saved.isEmpty()) { msg = "لا توجد جزئيات للتصدير."; return }
        try {
            val bytes = buildPartials(tpl, env.cols, cfg, Ops.partInputs(env.cols, saved.map { Ops.toPartData(it) }))
            Ops.share(ctx, bytes, camp.optString("name") + " - الجزئيات.docx")
        } catch (e: Exception) { msg = "تعذر التصدير: ${e.message}" }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("الجزئيات", onBack)
        if (msg.isNotEmpty()) Note(msg, Color(0xFFFBBF24))
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp, 4.dp, 12.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(blocks, key = { _, b -> System.identityHashCode(b) }) { _, b ->
                val offset = blocks.takeWhile { it !== b }.sumOf { x -> x.rows.count { env.active(it) } }
                BlockView(env, b, offset, onCommit = { onCommit(b) }, onMonth = { monthFor = b }, onDelete = { delBlock = b },
                    onExport = {
                        val iss = findIssues(env.cols, b.rows)
                        if (iss.msgs.isNotEmpty()) warnExport = { exportOne(b) } else exportOne(b)
                    })
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("＋ جزئية جديدة (جدول إدراج جديد)", color = Color(0xFF334155)) { msg = ""; advance() }
                    Btn("تصدير كل الجزئيات في ملف واحد", color = Color(0xFF38BDF8)) { exportAll() }
                }
            }
        }
    }
    monthFor?.let { b ->
        var year by remember(b) { mutableStateOf((b.to.ifEmpty { b.date }.take(4).toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)).toString()) }
        AlertDialog(
            onDismissRequest = { monthFor = null },
            title = { Text("اختر شهر هذه الجزئية") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Fld("السنة", year, Modifier.fillMaxWidth(), true) { year = it }
                    val names = listOf("جانفي", "فيفري", "مارس", "أفريل", "ماي", "جوان", "جويلية", "أوت", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
                    for (r in 0 until 4) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (k in 0 until 3) {
                            val m = r * 3 + k + 1
                            Btn(names[m - 1], Modifier.weight(1f), color = Color(0xFF334155)) {
                                val y = year.toIntOrNull() ?: return@Btn
                                b.from = "%04d-%02d-01".format(y, m); b.to = monthEnd(y, m)
                                if (!b.date.startsWith("%04d-%02d".format(y, m))) b.date = b.to
                                env.persist(b); monthFor = null
                            }
                        }
                    }
                }
            },
            confirmButton = {}, dismissButton = { TextButton(onClick = { monthFor = null }) { Text("إلغاء") } },
        )
    }
    delBlock?.let { b ->
        AlertDialog(
            onDismissRequest = { delBlock = null }, title = { Text("حذف هذه الجزئية؟") },
            confirmButton = { TextButton(onClick = {
                b.rec?.let { Ops.deletePartial(it.optString("id")) }
                blocks.remove(b)
                if (blocks.isEmpty()) blocks.add(newBlock(null, blocks))
                delBlock = null
            }) { Text("حذف", color = Color(0xFFF87171)) } },
            dismissButton = { TextButton(onClick = { delBlock = null }) { Text("إلغاء") } },
        )
    }
    warnExport?.let { go ->
        AlertDialog(
            onDismissRequest = { warnExport = null }, title = { Text("⚠ توجد تنبيهات في هذه الجزئية") },
            confirmButton = { TextButton(onClick = { warnExport = null; go() }) { Text("تصدير رغم ذلك", color = Color(0xFFF87171)) } },
            dismissButton = { TextButton(onClick = { warnExport = null }) { Text("أصلحها أولاً") } },
        )
    }
}

@Composable
private fun BlockView(env: Env, b: Block, offset: Int, onCommit: () -> Unit, onMonth: () -> Unit, onDelete: () -> Unit, onExport: () -> Unit) {
    val cols = env.cols
    val issues = findIssues(cols, b.rows)
    LaunchedEffect(b.from, b.to, b.date) { delay(700); env.persist(b) }
    val totalW = cols.sumOf { colWidth(it) } + 44
    Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("الجزئية ${"%02d".format(b.number)}/${b.to.ifEmpty { b.date }.take(4)}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Btn(monthBtnLabel(b), Modifier, color = Accent2) { onMonth() }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, null, tint = Color(0xFFF87171)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Fld("الفترة من", b.from, Modifier.weight(1f)) { b.from = it }
            Fld("إلى", b.to, Modifier.weight(1f)) { b.to = it }
        }
        Fld("تاريخ الجزئية (le)", b.date) { b.date = it }
        if (issues.msgs.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(Color(0x55F43F5E), RoundedCornerShape(10.dp)).padding(8.dp)) {
                Text("⚠ ${issues.msgs.size} تنبيه — الخانات الحمراء تحتاج إصلاحاً", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                issues.msgs.take(4).forEach { Text("• $it", color = Color.White, fontSize = 12.sp) }
                if (issues.msgs.size > 4) Text("… و${issues.msgs.size - 4} أخرى", color = Color.White, fontSize = 12.sp)
            }
        }
        val nameCol = env.nameCols.firstOrNull()
        b.rows.forEachIndexed { idx, r ->
            if (r.sugg.isNotEmpty() && nameCol != null) {
                val x = env.regJson.firstOrNull { it.optString("id") == r.sugg }
                if (x != null) Row(Modifier.fillMaxWidth().background(Color(0xFF0F1830), RoundedCornerShape(8.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("سطر ${offset + idx + 1}: هل تقصد «${Ops.bTitle(x, nameCol.isArabic)}» بن ${x.optString("fatherFr").ifEmpty { x.optString("fatherAr") }}؟", color = Accent, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { r.bid = x.optString("id"); r.sugg = ""; env.fillFrom(r, x, true); onCommit() }) { Text("نعم") }
                    TextButton(onClick = { r.sugg = "" }) { Text("لا") }
                }
            }
        }
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Column(Modifier.width(totalW.dp)) {
                Row(Modifier.background(Color(0xFF1E293B))) {
                    Box(Modifier.width(44.dp))
                    cols.forEach { c -> Box(Modifier.width(colWidth(c).dp).padding(4.dp), contentAlignment = Alignment.Center) { Text(c.label.replace("\n", " "), color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) } }
                }
                b.rows.forEachIndexed { idx, r ->
                    Row(Modifier.border(BorderStroke(0.5.dp, Color(0xFF334155))), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { b.rows.remove(r); onCommit() }, modifier = Modifier.width(44.dp)) { Icon(Icons.Filled.Delete, null, tint = Color(0xFFF87171)) }
                        cols.forEach { c ->
                            if (c.field == "number") {
                                Box(Modifier.width(colWidth(c).dp), contentAlignment = Alignment.Center) { Text("${offset + idx + 1}", color = Muted, fontSize = 13.sp) }
                            } else {
                                val why = issues.cell[idx to c.i]
                                val red = why != null && why != "ترجمة آلية"
                                var was by remember(r, c.i) { mutableStateOf(false) }
                                Box(Modifier.width(colWidth(c).dp).padding(2.dp).background(if (red) Color(0x66F43F5E) else if (why != null) Color(0x66F59E0B) else Color(0xFF111827), RoundedCornerShape(6.dp)).padding(6.dp)) {
                                    BasicTextField(
                                        value = r.v[c.i] ?: "", onValueChange = { s ->
                                            r.v[c.i] = westernDigits(s); r.review.remove(c.i)
                                            if (c.field in NAME_FIELDS && r.bid.isNotEmpty()) r.bid = ""
                                        },
                                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp), cursorBrush = SolidColor(Accent), singleLine = true,
                                        modifier = Modifier.fillMaxWidth().onFocusChanged { st ->
                                            if (was && !st.isFocused) {
                                                if (c.field in NAME_FIELDS && r.bid.isEmpty() && (r.v[c.i] ?: "").isNotBlank()) env.autoFill(r, c)
                                                onCommit()
                                            }
                                            was = st.isFocused
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                val totals = sums(cols, b.rows.filter { env.active(it) }.map { RowData(it.bid, it.v.toMap()) }.filter { isFilled(cols, it) })
                Row(Modifier.background(Color(0xFF1E293B)).padding(vertical = 4.dp)) {
                    Box(Modifier.width(44.dp))
                    cols.forEachIndexed { k, c ->
                        Box(Modifier.width(colWidth(c).dp).padding(horizontal = 6.dp)) {
                            Text(if (k == 0) "Total" else if (c.field != "number" && isNumCol(c)) (totals[c.i] ?: 0).toString() else "", color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Btn("＋ صف", Modifier.weight(1f), color = Color(0xFF334155)) { b.rows.add(env.blank()) }
            Btn("تصدير هذه الجزئية", Modifier.weight(2f), color = Color(0xFF38BDF8)) { onExport() }
        }
    }
}
