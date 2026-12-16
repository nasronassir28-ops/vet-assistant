package com.vetassistant.app

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vetassistant.app.core.Brd
import com.vetassistant.app.core.Dict
import com.vetassistant.app.core.Reg
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

// ---------- تخزين القاموس والمربين ----------

private val FIELDS = listOf(
    "name", "nameFr", "nameAr", "father", "fatherFr", "fatherAr", "area", "areaFr", "areaAr", "municipality", "municipalityFr", "municipalityAr",
    "daira", "dairaAr", "card", "cin", "cinDate", "phone", "notes", "doubt",
)

fun toBrd(o: JSONObject): Brd {
    val m: Brd = LinkedHashMap()
    val it = o.keys()
    while (it.hasNext()) {
        val k = it.next()
        if (k == "review") continue
        val v = o.opt(k)
        if (v is String || v is Number || v is Boolean) m[k] = v.toString()
    }
    o.optJSONObject("review")?.let { r -> val ks = r.keys(); while (ks.hasNext()) { val k = ks.next(); if (r.optBoolean(k, false)) m["review:$k"] = "1" } }
    return m
}

fun writeBack(o: JSONObject, m: Brd) {
    for ((k, v) in m) if (!k.startsWith("review:")) o.put(k, v)
    for (k in FIELDS) if (!m.containsKey(k)) o.remove(k)
    val r = JSONObject()
    for ((k, v) in m) if (k.startsWith("review:") && v == "1") r.put(k.removePrefix("review:"), true)
    if (r.length() > 0) o.put("review", r) else o.remove("review")
    o.put("updatedAt", java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()))
}

fun loadDict(): Dict {
    val j = Store.obj("dictionary")
    val d = Dict()
    j.optJSONObject("tokens")?.let { t -> val ks = t.keys(); while (ks.hasNext()) { val k = ks.next(); d.tokens[k] = t.optString(k) } }
    j.optJSONObject("cand")?.let { c ->
        val ks = c.keys()
        while (ks.hasNext()) { val k = ks.next(); val o = c.optJSONObject(k) ?: continue; val m = LinkedHashMap<String, Int>(); val ks2 = o.keys(); while (ks2.hasNext()) { val a = ks2.next(); m[a] = o.optInt(a) }; d.cand[k] = m }
    }
    j.optJSONObject("places")?.let { p -> val ks = p.keys(); while (ks.hasNext()) { val k = ks.next(); val a = p.optJSONArray(k) ?: continue; d.places[k] = a.optString(0) to a.optString(1) } }
    return d
}

fun saveDict(d: Dict) {
    val j = Store.obj("dictionary")
    j.put("tokens", JSONObject().also { o -> d.tokens.forEach { (k, v) -> o.put(k, v) } })
    j.put("cand", JSONObject().also { o -> d.cand.forEach { (k, m) -> o.put(k, JSONObject().also { x -> m.forEach { (a, n) -> x.put(a, n) } }) } })
    j.put("places", JSONObject().also { o -> d.places.forEach { (k, v) -> o.put(k, JSONArray().put(v.first).put(v.second)) } })
}


private fun displayName(o: JSONObject) = o.optString("nameAr").ifBlank { o.optString("nameFr") }.ifBlank { o.optString("name") }

// ---------- الملفات المحفوظة ----------

fun libraryFile(id: String): File = File(Store.blobDir("library"), Store.safeName(id))

internal fun readPicked(ctx: android.content.Context, uri: Uri): Pair<String, ByteArray> {
    var name = "ملف"
    ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (i >= 0 && c.moveToFirst()) name = c.getString(i) ?: name
    }
    return name to ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
}

/** يستخرج المربين من ملف ويدمجهم في السجل. يعيد رسالة النتيجة. */
fun importBreedersFrom(name: String, bytes: ByteArray): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return try {
        val (cands, err) = Reg.candidates(Reg.readTables(bytes, ext))
        if (err != null) return err
        if (cands.isEmpty()) return "الجدول لا يحتوي صفوف مربّين"
        val dict = loadDict()
        val arr = Store.arr("breeders")
        val objs = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        val maps = objs.map { toBrd(it) }.toMutableList()
        val before = maps.size
        val res = Reg.importInto(cands, maps, dict, { "b" + UUID.randomUUID().toString().replace("-", "").take(10) }, today())
        for (i in 0 until before) writeBack(objs[i], maps[i])
        for (i in before until maps.size) { val o = JSONObject(); writeBack(o, maps[i]); arr.put(o) }
        saveDict(dict)
        Store.save()
        "تمّ: ${res.added} جديد، ${res.merged} مكتمل في السجل، ${res.doubts} مشتبه به" +
            (if (res.suggested > 0) "، ${res.suggested} اقتُرحت ترجمته (الخانات الحمراء تحتاج مراجعتك)" else "") +
            (if (res.skipped > 0) "، ${res.skipped} مكرر في الملف" else "")
    } catch (e: Exception) {
        "تعذّرت قراءة الملف: ${e.message}"
    }
}

@Composable
fun DatabaseScreen(onBack: () -> Unit) {
    var sub by remember { mutableStateOf(0) }
    when (sub) {
        1 -> SavedFilesScreen { sub = 0 }
        2 -> RegistryScreen { sub = 0 }
        else -> Column(Modifier.fillMaxSize()) {
            TopBar("قاعدة البيانات", onBack)
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val rev = Store.rev
                DbTile("الملفات المحفوظة", "${Store.count("files")} ملف — أدرج هنا الحصائل الجزئية وغيرها من هاتفك", Icons.Filled.FolderOpen, listOf(Color(0xFF14B8A6), Color(0xFF22C55E))) { sub = 1 }
                DbTile("سجل المربين", "${Store.count("breeders")} مربٍّ — جدول بالفرنسية والعربية يُملأ من الملفات", Icons.Filled.Groups, listOf(Accent2, Color(0xFF8B5CF6))) { sub = 2 }
                if (rev < 0) Text("")
            }
        }
    }
}

@Composable
private fun DbTile(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, colors: List<Color>, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Brush.linearGradient(colors), RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = Color.White)
        Column {
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = Color(0xFFE5E7EB), fontSize = 13.sp)
        }
    }
}

@Composable
fun SavedFilesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val rev = Store.rev
    val list = remember(rev) { Store.arr("files").objs().filter { it.optString("lib") == "1" }.reversed() }
    var msg by remember { mutableStateOf("") }
    var sel by remember { mutableStateOf<JSONObject?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        var n = 0
        for (u in uris) try {
            val (name, bytes) = readPicked(ctx, u)
            val id = UUID.randomUUID().toString().replace("-", "").take(16)
            libraryFile(id).writeBytes(bytes)
            Store.arr("files").put(JSONObject().put("id", id).put("lib", "1").put("name", name).put("format", name.substringAfterLast('.', "").lowercase()).put("size", bytes.size).put("addedAt", today()))
            n++
        } catch (e: Exception) { msg = "تعذّرت قراءة ملف: ${e.message}" }
        if (n > 0) { Store.save(); msg = "أُضيف $n ملف" }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar("الملفات المحفوظة (${list.size})", onBack)
            Note("اضغط «إدراج ملفات» واختر الملفات من الهاتف (الحصائل الجزئية خصوصاً). تُحفظ كما هي، ومنها يملأ التطبيق سجل المربين.")
            Btn("إدراج ملفات من الهاتف", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                picker.launch(arrayOf("*/*"))
            }
            if (msg.isNotEmpty()) Note(msg, Accent)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list) { f -> ListRow(f.optString("name"), "${f.optString("format").uppercase()} • ${f.optInt("size") / 1024} KB • ${f.optString("addedAt")}") { sel = f } }
            }
        }
    }
    sel?.let { f ->
        val ext = f.optString("format")
        val canRead = ext in listOf("docx", "xlsx", "csv")
        AlertDialog(
            onDismissRequest = { sel = null },
            title = { Text(f.optString("name")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (canRead) Btn("استخراج المربين إلى السجل") {
                        val b = libraryFile(f.optString("id")).readBytes()
                        msg = importBreedersFrom(f.optString("name"), b); sel = null
                    }
                    Btn("فتح / مشاركة", color = Accent2) { Ops.open(ctx, libraryFile(f.optString("id")).readBytes(), f.optString("name")); sel = null }
                    Btn("حذف", color = Rose) {
                        val a = Store.arr("files")
                        for (i in 0 until a.length()) if (a.optJSONObject(i) === f) { a.remove(i); break }
                        libraryFile(f.optString("id")).delete(); Store.save(); sel = null
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { sel = null }) { Text("إغلاق") } },
        )
    }
}

// ---------- سجل المربين ----------

private class RCol(val f: String, val fr: String, val ar: String, val w: Int)

private val RCOLS = listOf(
    RCol("nameFr", "Nom et prénom", "الاسم واللقب (فرنسي)", 150), RCol("nameAr", "الاسم واللقب", "عربي", 150),
    RCol("fatherFr", "Nom du père", "اسم الأب (فرنسي)", 120), RCol("fatherAr", "اسم الأب", "عربي", 120),
    RCol("municipality", "Commune", "البلدية (فرنسي)", 120), RCol("municipalityAr", "البلدية", "عربي", 120),
    RCol("area", "Zone", "المنطقة (فرنسي)", 110), RCol("areaAr", "المنطقة", "عربي", 110),
    RCol("daira", "Daïra", "الدائرة (فرنسي)", 100), RCol("dairaAr", "الدائرة", "عربي", 100),
    RCol("card", "N° carte pro.", "رقم البطاقة", 110), RCol("cin", "N° CIN", "رقم التعريف", 120),
    RCol("cinDate", "Délivrée le", "تاريخ الإصدار", 100), RCol("phone", "Tél.", "الهاتف", 100), RCol("notes", "ملاحظات", "", 140),
)

private fun brdTitle(m: Brd) = m["nameAr"].orEmpty().ifBlank { m["nameFr"].orEmpty() }.ifBlank { m["name"].orEmpty() }

@Composable
fun RegistryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val rev = Store.rev
    var q by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var pickSaved by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<JSONObject?>(null) }
    val objs = remember(rev) { Store.arr("breeders").objs() }
    val shown = remember(rev, q) {
        val n = norm(q)
        val l = if (n.isEmpty()) objs else objs.filter { o -> val h = norm(FIELDS.joinToString(" ") { o.optString(it) }); n.split(" ").all { h.contains(it) } }
        l.sortedBy { norm(displayName(it)) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try { val (n, b) = readPicked(ctx, uri); msg = importBreedersFrom(n, b) } catch (e: Exception) { msg = "تعذّرت قراءة الملف: ${e.message}" }
    }
    fun commit(o: JSONObject, f: String, v: String) {
        val dict = loadDict()
        val maps = objs.map { toBrd(it) }
        val idx = objs.indexOf(o)
        if (idx < 0) return
        val snap = maps.map { LinkedHashMap(it) }
        Reg.setField(maps[idx], f, v, maps, dict)
        maps.forEachIndexed { i, m -> if (m != snap[i]) writeBack(objs[i], m) }
        saveDict(dict)
        Store.save()
    }
    val totalW = RCOLS.sumOf { it.w } + 50
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
            Text("سجل المربين (${objs.size})", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
            IconButton(onClick = { picker.launch(arrayOf("*/*")) }) { Icon(Icons.Filled.UploadFile, null, tint = Accent) }
            IconButton(onClick = { pickSaved = true }) { Icon(Icons.Filled.FolderOpen, null, tint = Accent) }
            IconButton(onClick = {
                val dict = loadDict(); val maps = objs.map { toBrd(it) }.toMutableList(); var n = 0
                maps.forEachIndexed { i, m -> val before = LinkedHashMap(m); if (Reg.autoFill(m, dict)) { writeBack(objs[i], m); n++ } else if (m != before) writeBack(objs[i], m) }
                val f = Reg.fillAll(maps); if (f > 0) maps.forEachIndexed { i, m -> writeBack(objs[i], m) }
                saveDict(dict); Store.save(); msg = "ملأتُ الناقص: $n ترجمة و$f من معلومات المربين الآخرين"
            }) { Icon(Icons.Filled.AutoFixHigh, null, tint = Warm) }
            IconButton(onClick = {
                val o = JSONObject().put("id", "b" + UUID.randomUUID().toString().replace("-", "").take(10)).put("createdAt", today()).put("updatedAt", today())
                Store.arr("breeders").put(o); Store.save()
            }) { Icon(Icons.Filled.Add, null, tint = Color.White) }
        }
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("ابحث بالاسم أو البطاقة أو البلدية") },
            leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
        Text(
            if (msg.isNotEmpty()) msg else "اكتب الاسم بالعربية في الخانة العربية وسيملأ التطبيق ويتعلم ما تصحّحه. الأحمر = ترجمة آلية تحتاج مراجعتك.",
            color = if (msg.isNotEmpty()) Accent else Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
            Column(Modifier.width(totalW.dp).fillMaxSize()) {
                Row(Modifier.background(Color(0xFF1E293B))) {
                    Box(Modifier.width(50.dp))
                    RCOLS.forEach { c ->
                        Column(Modifier.width(c.w.dp).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(c.fr, color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                            if (c.ar.isNotEmpty()) Text(c.ar, color = Muted, fontSize = 10.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(shown, key = { it.optString("id") }) { o ->
                        val review = o.optJSONObject("review")
                        Row(Modifier.border(BorderStroke(0.5.dp, Color(0xFF334155))), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(50.dp), contentAlignment = Alignment.Center) {
                                IconButton(onClick = { delete = o }) { Icon(Icons.Filled.Delete, null, tint = Rose) }
                            }
                            RCOLS.forEach { c ->
                                val key = c.f
                                val v = if (key == "municipality" || key == "area") o.optString(key).ifEmpty { o.optString(key + "Fr") } else o.optString(key)
                                val red = review?.optBoolean(key, false) == true
                                Cell(o.optString("id") + key + v + red, v, red, c.w) { nv -> if (nv != v) commit(o, key, nv) }
                            }
                        }
                    }
                }
            }
        }
    }
    delete?.let { o ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text("حذف المربّي من السجل؟") }, text = { Text(displayName(o).ifEmpty { "(بلا اسم)" }) },
            confirmButton = { TextButton(onClick = {
                val a = Store.arr("breeders"); for (i in 0 until a.length()) if (a.optJSONObject(i) === o) { a.remove(i); break }
                Store.save(); delete = null
            }) { Text("حذف", color = Rose) } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("إلغاء") } },
        )
    }
    if (pickSaved) {
        val files = Store.arr("files").objs().filter { it.optString("lib") == "1" && it.optString("format") in listOf("docx", "xlsx", "csv") }
        AlertDialog(
            onDismissRequest = { pickSaved = false },
            title = { Text("اختر ملفاً محفوظاً") },
            text = {
                if (files.isEmpty()) Text("لا توجد ملفات محفوظة بعد. أضفها من «الملفات المحفوظة».")
                else LazyColumn { items(files) { f ->
                    TextButton(onClick = { pickSaved = false; msg = importBreedersFrom(f.optString("name"), libraryFile(f.optString("id")).readBytes()) }) { Text(f.optString("name")) }
                } }
            },
            confirmButton = {}, dismissButton = { TextButton(onClick = { pickSaved = false }) { Text("إغلاق") } },
        )
    }
}

/** خانة جدول قابلة للتعديل: تُحفظ عند مغادرة الخانة، فيتعلم القاموس ويُحدَّث الباقي. */
@Composable
private fun Cell(k: String, value: String, red: Boolean, w: Int, onCommit: (String) -> Unit) {
    var t by remember(k) { mutableStateOf(value) }
    var focused by remember(k) { mutableStateOf(false) }
    Box(Modifier.width(w.dp).padding(2.dp).background(if (red) Color(0x55F43F5E) else Color(0xFF111827), RoundedCornerShape(6.dp)).padding(6.dp)) {
        BasicTextField(
            value = t, onValueChange = { t = com.vetassistant.app.core.westernDigits(it) },
            textStyle = TextStyle(color = Color.White, fontSize = 13.sp), cursorBrush = SolidColor(Accent), singleLine = true,
            modifier = Modifier.fillMaxWidth().onFocusChanged { s -> if (focused && !s.isFocused) onCommit(t.trim()); focused = s.isFocused },
        )
    }
}

/** مربّون مستخرجون من الملفات المحفوظة (docx/xlsx/csv) لاستعمالهم في ملء الجزئيات. */
fun loadLibraryCandidates(): List<Brd> {
    val out = ArrayList<Brd>()
    for (f in Store.arr("files").objs().filter { it.optString("lib") == "1" && it.optString("format") in listOf("docx", "xlsx", "csv") }) {
        try {
            val file = libraryFile(f.optString("id")); if (!file.exists()) continue
            val (c, _) = Reg.candidates(Reg.readTables(file.readBytes(), f.optString("format")))
            c.forEach { x ->
                val m: Brd = LinkedHashMap()
                x.m.forEach { (k, v) -> if (v.isNotEmpty()) m[k] = v }
                m["father"] = x.m["fatherFr"].orEmpty().ifEmpty { x.m["fatherAr"].orEmpty() }
                m["municipalityFr"] = x.m["municipality"].orEmpty(); m["areaFr"] = x.m["area"].orEmpty()
                m["id"] = "x"
                out.add(m)
            }
        } catch (e: Exception) { }
    }
    return out
}
