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

private fun newBreederFrom(cols: List<Col>, r: RowState): JSONObject? {
    val b = JSONObject().put("id", newId())
    var named = false
    for (c in cols) {
        val s = (r.v[c.i] ?: "").trim()
        if (s.isEmpty()) continue
        when (c.field) {
            "lookup" -> { b.put(if (c.isArabic) "nameAr" else "nameFr", s); named = true }
            "nameAr", "nameFr" -> { b.put(c.field, s); named = true }
            "fatherAr", "fatherFr", "area", "areaAr", "municipality", "municipalityAr", "card", "cin", "cinDate", "daira", "dairaAr" -> b.put(c.field, s)
        }
    }
    return if (named) b else null
}

@Composable
private fun PartialEditor(camp: JSONObject, tpl: ByteArray, existing: JSONObject?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val cols = remember { Ops.columns(tpl) }
    val cfg = remember { Ops.docCfg() }
    val breeders = remember { Ops.breeders() }
    val campId = camp.optString("id")
    val nextNo = remember { (Ops.partials(campId).maxOfOrNull { it.optInt("number") } ?: 0) + 1 }
    var number by remember { mutableStateOf((existing?.optInt("number") ?: nextNo).toString()) }
    var from by remember { mutableStateOf(existing?.optString("from") ?: today()) }
    var to by remember { mutableStateOf(existing?.optString("to") ?: today()) }
    var date by remember { mutableStateOf(existing?.optString("date") ?: today()) }
    val rows = remember {
        mutableStateListOf<RowState>().also { l ->
            if (existing != null) Ops.rowsOf(existing).forEach { l.add(RowState(it.breederId, it.values)) }
            if (l.isEmpty()) l.add(RowState("", emptyMap()))
        }
    }
    var msg by remember { mutableStateOf("") }
    var confirmDel by remember { mutableStateOf(false) }
    BackHandler { onClose() }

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
    if (existing == null && rows.size == 1 && rows[0].v.isEmpty()) { rows.clear(); rows.add(blank()) }

    fun toRows(): List<RowData> = rows.map { RowData(it.bid, it.v.toMap()) }
    fun save(): JSONObject? {
        val no = number.toIntOrNull()
        if (no == null) { msg = "رقم الجزئية غير صحيح."; return null }
        // مربّون جدد يُضافون إلى السجل تلقائياً
        rows.forEach { r ->
            if (r.bid.isEmpty()) newBreederFrom(cols, r)?.let { b ->
                val key = norm(Ops.bTitle(b, false).ifEmpty { Ops.bTitle(b, true) }) + "|" + norm(b.optString("fatherFr").ifEmpty { b.optString("fatherAr") })
                val dup = Ops.breeders().firstOrNull { x -> norm(Ops.bTitle(x, false).ifEmpty { Ops.bTitle(x, true) }) + "|" + norm(x.optString("fatherFr").ifEmpty { x.optString("fatherAr") }) == key }
                if (dup != null) r.bid = dup.optString("id") else { Store.arr("breeders").put(b); r.bid = b.optString("id") }
            }
        }
        return Ops.savePartial(campId, existing, no, from, to, date, toRows())
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(if (existing == null) "جزئية جديدة" else "جزئية رقم ${existing.optInt("number")}", onClose)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Fld("رقم الجزئية", number, Modifier.weight(1f), true) { number = it }
                    Fld("تاريخ الإنجاز", date, Modifier.weight(2f)) { date = it }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Fld("الفترة من", from, Modifier.weight(1f)) { from = it }
                    Fld("إلى", to, Modifier.weight(1f)) { to = it }
                }
            }
            if (msg.isNotEmpty()) item { Note(msg, Color(0xFFFBBF24)) }
            itemsIndexed(rows) { idx, r ->
                Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${idx + 1}", color = Accent, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { rows.removeAt(idx); if (rows.isEmpty()) rows.add(blank()) }) { Text("حذف السطر", color = Color(0xFFF87171), fontSize = 12.sp) }
                    }
                    cols.filter { it.field != "number" && it.field != "notes" }.forEach { c ->
                        val isName = c.field in NAME_FIELDS
                        Fld(c.label.replace("\n", " "), r.v[c.i] ?: "", number = isNumCol(c)) { s ->
                            r.v[c.i] = s
                            if (isName && r.bid.isNotEmpty()) r.bid = ""
                        }
                        if (isName && r.bid.isEmpty()) {
                            val q = norm(r.v[c.i] ?: "")
                            if (q.length >= 2) {
                                val sug = breeders.filter { norm(Ops.bTitle(it, true) + " " + Ops.bTitle(it, false)).contains(q) }.take(5)
                                sug.forEach { b ->
                                    Text(
                                        Ops.bTitle(b, c.isArabic) + "  ·  " + b.optString("fatherFr").ifEmpty { b.optString("fatherAr") },
                                        color = Accent, fontSize = 14.sp,
                                        modifier = Modifier.fillMaxWidth().background(Color(0xFF0F1830), RoundedCornerShape(8.dp)).clickable {
                                            r.bid = b.optString("id")
                                            cols.forEach { cc -> if (cc.field != "number" && !isNumCol(cc)) { val x = Ops.breederValue(b, cc); if (x.isNotEmpty()) r.v[cc.i] = x } }
                                            if (cols.none { it.field == "daira" && !(r.v[it.i] ?: "").isBlank() }) cols.firstOrNull { it.field == "daira" }?.let { r.v[it.i] = Ops.pf("daira") }
                                        }.padding(10.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                val totals = sums(cols, toRows().filter { isFilled(cols, it) })
                val txt = cols.filter { it.field != "number" && isNumCol(it) }.joinToString("   ") { c -> c.label.replace("\n", " ").take(14) + ": " + (totals[c.i] ?: 0) }
                if (txt.isNotEmpty()) Note("المجاميع — $txt", Accent)
            }
            item { Btn("＋ سطر جديد", color = Color(0xFF334155)) { rows.add(blank()) } }
            item {
                Btn("حفظ") { val p = save(); if (p != null) { msg = ""; onClose() } }
            }
            item {
                Btn("حفظ وتصدير هذه الجزئية", color = Color(0xFF38BDF8)) {
                    val p = save() ?: return@Btn
                    try {
                        val pd = Ops.toPartData(p)
                        val bytes = buildPartials(tpl, cols, cfg, Ops.partInputs(cols, listOf(pd)))
                        Ops.share(ctx, bytes, camp.optString("name") + " - جزئية ${pd.number}.docx")
                    } catch (e: Exception) { msg = "تعذر التصدير: ${e.message}" }
                }
            }
            if (existing != null) item { Btn("حذف الجزئية", color = Color(0xFFF87171)) { confirmDel = true } }
        }
    }
    if (confirmDel && existing != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDel = false }, title = { Text("حذف الجزئية؟") },
            confirmButton = { TextButton(onClick = { Ops.deletePartial(existing.optString("id")); confirmDel = false; onClose() }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { confirmDel = false }) { Text("إلغاء") } },
        )
    }
}
