package com.vetassistant.app

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vetassistant.app.core.Docx
import com.vetassistant.app.core.analyzeDocx
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** أنواع النماذج. الشهرية تخدم النهائية أيضاً (تتبدل كلمة MENSUEL بـ FINAL تلقائياً). */
val TEMPLATE_KINDS = listOf(
    "partial" to "حصيلة جزئية",
    "monthly" to "حصيلة شهرية / نهائية",
    "health" to "شهادة صحية",
    "nominal" to "قائمة اسمية",
    "other" to "أخرى",
)

fun kindLabel(k: String) = TEMPLATE_KINDS.firstOrNull { it.first == k }?.second ?: "أخرى"

/** مسار الملف الأصلي للنموذج: يُحفظ كما رُفع بالبايت دون أي تعديل، وكل مخرجات التطبيق نسخ منه. */
fun templateFile(id: String): File = File(Store.blobDir("templates"), Store.safeName(id))

private fun detectKind(bytes: ByteArray, ext: String): String {
    if (ext == "xlsx") return "nominal"
    return try {
        when (analyzeDocx(Docx.open(bytes)).kind) {
            "partial" -> "partial"
            "monthly", "final" -> "monthly"
            "health" -> "health"
            else -> "other"
        }
    } catch (e: Exception) {
        "other"
    }
}

/** يضيف نموذجاً إلى المكتبة: البايتات الأصلية كما هي، والتحليل للعرض فقط. */
fun addTemplate(name: String, ext: String, bytes: ByteArray, vaccine: String = "", branch: String = ""): JSONObject {
    val id = UUID.randomUUID().toString().replace("-", "").take(16)
    templateFile(id).writeBytes(bytes)
    val rec = JSONObject()
        .put("id", id)
        .put("name", name.substringBeforeLast('.'))
        .put("kind", detectKind(bytes, ext))
        .put("format", ext)
        .put("size", bytes.size)
        .put("vaccine", vaccine)
        .put("branch", branch)
        .put("fileName", name)
        .put("addedAt", java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()))
    Store.arr("templates").put(rec)
    Store.save()
    return rec
}

@Composable
fun TemplatesInner(vac: JSONObject, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val rev = Store.rev
    val list = remember(rev) {
        val a = Store.arr("templates")
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { !it.optBoolean("temp", false) && it.optString("vaccine") == vac.optString("id") }
    }
    var msg by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var deleting by remember { mutableStateOf<JSONObject?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            var name = "نموذج.docx"
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.moveToFirst()) name = c.getString(i) ?: name
            }
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext != "docx" && ext != "xlsx") { msg = "الصيغ المدعومة: Word (docx) وExcel (xlsx)."; return@rememberLauncherForActivityResult }
            val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            val rec = addTemplate(name, ext, bytes, vac.optString("id"), vac.optString("branch"))
            msg = "أُضيف «${rec.optString("name")}» كـ ${kindLabel(rec.optString("kind"))} — يمكنك تغيير النوع بالضغط عليه."
        } catch (e: Exception) {
            msg = "تعذر قراءة الملف: ${e.message}"
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(vac.optString("name"), onBack)
            Text(
                "ملفاتك تُحفظ كما هي دون أي تغيير، وكل ما يخرجه التطبيق نسخة منها.",
                color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            if (msg.isNotEmpty()) Text(msg, color = Accent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("لا توجد نماذج لهذا اللقاح بعد.\nاضغط + وأضف نماذجه: الجزئية، الشهرية، الشهادة…", color = Muted, fontSize = 16.sp)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list) { t ->
                        Row(
                            Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).clickable { editing = t }.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(t.optString("name"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(kindLabel(t.optString("kind")) + " · " + t.optString("format").uppercase() + " · " + (t.optInt("size") / 1024) + " ك.ب", color = Muted, fontSize = 12.sp)
                            }
                            IconButton(onClick = { deleting = t }) { Icon(Icons.Filled.Delete, null, tint = Color(0xFFF87171)) }
                        }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { picker.launch(arrayOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) },
            modifier = Modifier.align(Alignment.BottomStart).padding(20.dp), containerColor = Accent,
        ) { Icon(Icons.Filled.Add, null, tint = Color.Black) }
    }

    editing?.let { t ->
        var name by remember(t) { mutableStateOf(t.optString("name")) }
        var kind by remember(t) { mutableStateOf(t.optString("kind")) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("النموذج") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("الاسم") }, singleLine = true)
                    Text("النوع:", color = Muted, fontSize = 13.sp)
                    TEMPLATE_KINDS.forEach { (k, l) ->
                        Row(Modifier.fillMaxWidth().clickable { kind = k }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (kind == k) "◉" else "○", color = Accent, fontSize = 18.sp)
                            Text("  $l", fontSize = 15.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { t.put("name", name.trim().ifEmpty { t.optString("name") }); t.put("kind", kind); Store.save(); editing = null }) { Text("حفظ") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("إلغاء") } },
        )
    }
    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف النموذج؟") },
            text = { Text("«${t.optString("name")}» سيُحذف من المكتبة.") },
            confirmButton = {
                TextButton(onClick = {
                    val a = Store.arr("templates")
                    for (i in a.length() - 1 downTo 0) if (a.optJSONObject(i)?.optString("id") == t.optString("id")) a.remove(i)
                    templateFile(t.optString("id")).delete()
                    Store.save(); deleting = null
                }) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } },
        )
    }
}


/** لقاحات المستخدم: كل لقاح تابع لفرع (أغنام/أبقار) وله نماذجه. لا لقاحات مدمجة. */
fun vaccines(): List<JSONObject> {
    val a = Store.obj("profile").optJSONArray("vaccines") ?: return emptyList()
    return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
}

val BRANCHES = listOf("sheep" to "🐑 تلقيح الأغنام", "cattle" to "🐄 تلقيح الأبقار")

fun addVaccine(name: String, branch: String) {
    val p = Store.obj("profile")
    val a = p.optJSONArray("vaccines") ?: org.json.JSONArray().also { p.put("vaccines", it) }
    a.put(
        JSONObject().put("id", "v_" + UUID.randomUUID().toString().replace("-", "").take(10))
            .put("name", name).put("title", "نماذج لقاح $name").put("branch", branch)
            .put("em", if (branch == "cattle") "🐄" else "🐑").put("custom", true),
    )
    Store.save()
}

@Composable
fun TemplatesScreen(onBack: () -> Unit) {
    val rev = Store.rev
    var open by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<JSONObject?>(null) }
    val vacs = remember(rev) { vaccines() }
    val cur = open?.let { id -> vacs.firstOrNull { it.optString("id") == id } }
    androidx.activity.compose.BackHandler(enabled = cur != null) { open = null }
    if (cur != null) { TemplatesInner(cur) { open = null }; return }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar("نماذج العمل", onBack)
            Text("لكل لقاح نماذجه الخاصة. أضف لقاحاً ثم أضف إليه نماذجه. تُحفظ ملفاتك كما هي دون تغيير.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (vacs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("لا توجد لقاحات بعد.\nاضغط + لإضافة أول لقاح.", color = Muted, fontSize = 16.sp) }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BRANCHES.forEach { (bid, bname) ->
                        val inBr = vacs.filter { (it.optString("branch").ifEmpty { "sheep" }) == bid }
                        if (inBr.isNotEmpty()) {
                            item { Text(bname, color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
                            items(inBr) { v ->
                                val n = Store.arr("templates").let { a -> (0 until a.length()).count { a.optJSONObject(it)?.optString("vaccine") == v.optString("id") } }
                                Row(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).clickable { open = v.optString("id") }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(v.optString("name"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                        Text("$n نموذج", color = Muted, fontSize = 12.sp)
                                    }
                                    IconButton(onClick = { deleting = v }) { Icon(Icons.Filled.Delete, null, tint = Color(0xFFF87171)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        FloatingActionButton(onClick = { adding = true }, modifier = Modifier.align(Alignment.BottomStart).padding(20.dp), containerColor = Accent) { Icon(Icons.Filled.Add, null, tint = Color.Black) }
    }

    if (adding) {
        var name by remember { mutableStateOf("") }
        var br by remember { mutableStateOf("sheep") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("لقاح جديد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("اسم اللقاح (مثال: الجدري)") }, singleLine = true)
                    BRANCHES.forEach { (k, l) ->
                        Row(Modifier.fillMaxWidth().clickable { br = k }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (br == k) "◉" else "○", color = Accent, fontSize = 18.sp)
                            Text("  $l", fontSize = 15.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { addVaccine(name.trim(), br); adding = false }) { Text("إضافة") } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("إلغاء") } },
        )
    }
    deleting?.let { v ->
        val used = Store.arr("templates").let { a -> (0 until a.length()).any { a.optJSONObject(it)?.optString("vaccine") == v.optString("id") } }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف اللقاح؟") },
            text = { Text(if (used) "«${v.optString("name")}» يحتوي نماذج. احذفها أولاً ثم احذف اللقاح." else "سيُحذف «${v.optString("name")}» من القائمة.") },
            confirmButton = {
                TextButton(enabled = !used, onClick = {
                    val a = Store.obj("profile").optJSONArray("vaccines")
                    if (a != null) for (i in a.length() - 1 downTo 0) if (a.optJSONObject(i)?.optString("id") == v.optString("id")) a.remove(i)
                    Store.save(); deleting = null
                }) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } },
        )
    }
}
