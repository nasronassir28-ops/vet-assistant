package com.vetassistant.app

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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

private fun JSONObject.s(k: String) = optString(k, "").trim()

private fun JSONObject.title(): String =
    s("nameAr").ifEmpty { s("name") }.ifEmpty { s("nameFr") }.ifEmpty { "(بلا اسم)" }

private fun JSONObject.father(): String = s("fatherAr").ifEmpty { s("father") }.ifEmpty { s("fatherFr") }
private fun JSONObject.muni(): String = s("municipalityAr").ifEmpty { s("municipality") }.ifEmpty { s("municipalityFr") }

private fun JSONObject.haystack(): String =
    norm(listOf("nameAr", "name", "nameFr", "fatherAr", "father", "fatherFr", "municipalityAr", "municipality", "card", "cin", "phone").joinToString(" ") { s(it) })

/** المربّون: قراءة من القاعدة، بحث مطبَّع، إضافة وتعديل وحذف. الحقول نفسها المستعملة في التطبيق القديم. */
@Composable
fun BreedersScreen(onBack: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var creating by remember { mutableStateOf(false) }
    val rev = Store.rev
    val all = remember(rev) {
        val a = Store.arr("breeders")
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.sortedBy { norm(it.title()) }
    }
    val shown by remember(all, q) {
        derivedStateOf {
            val n = norm(q)
            if (n.isEmpty()) all else all.filter { b -> n.split(" ").all { b.haystack().contains(it) } }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar("قاعدة البيانات (${all.size})", onBack)
            OutlinedTextField(
                value = q, onValueChange = { q = it }, singleLine = true,
                placeholder = { Text("ابحث بالاسم أو اللقب أو البلدية أو رقم البطاقة") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.s("id").ifEmpty { it.hashCode().toString() } }) { b ->
                    Column(
                        Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).clickable { editing = b }.padding(12.dp),
                    ) {
                        Text(b.title(), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                        val line = listOf(b.father().let { if (it.isEmpty()) "" else "بن/بنت $it" }, b.muni(), b.s("card")).filter { it.isNotEmpty() }.joinToString("  •  ")
                        if (line.isNotEmpty()) Text(line, color = Muted, fontSize = 13.sp)
                    }
                }
            }
        }
        FloatingActionButton(onClick = { creating = true }, modifier = Modifier.align(Alignment.BottomStart).padding(20.dp), containerColor = Accent) {
            Icon(Icons.Filled.Add, null, tint = Color(0xFF042F2E))
        }
    }
    if (creating) BreederDialog(null, onDismiss = { creating = false })
    editing?.let { BreederDialog(it, onDismiss = { editing = null }) }
}

@Composable
private fun BreederDialog(b: JSONObject?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(b?.s("nameAr")?.ifEmpty { b.s("name") } ?: "") }
    var father by remember { mutableStateOf(b?.s("fatherAr")?.ifEmpty { b.s("father") } ?: "") }
    var muni by remember { mutableStateOf(b?.s("municipalityAr")?.ifEmpty { b.s("municipality") } ?: "") }
    var card by remember { mutableStateOf(b?.s("card") ?: "") }
    var phone by remember { mutableStateOf(b?.s("phone") ?: "") }
    var notes by remember { mutableStateOf(b?.s("notes") ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (b == null) "مربٍّ جديد" else "تعديل المربّي", Modifier.weight(1f))
                if (b != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, null, tint = Rose) }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("الاسم واللقب", name) { name = it }
                Field("اسم الأب", father) { father = it }
                Field("البلدية", muni) { muni = it }
                Field("رقم بطاقة المربّي / التعريف", card) { card = it }
                Field("الهاتف", phone) { phone = it }
                Field("ملاحظات", notes) { notes = it }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val o = b ?: JSONObject().put("id", "b" + System.currentTimeMillis().toString(36)).put("createdAt", System.currentTimeMillis())
                o.put("nameAr", name.trim()).put("name", name.trim())
                o.put("fatherAr", father.trim()).put("father", father.trim())
                o.put("municipalityAr", muni.trim()).put("municipality", muni.trim())
                o.put("card", card.trim()).put("phone", phone.trim()).put("notes", notes.trim())
                o.put("updatedAt", System.currentTimeMillis())
                if (b == null) Store.arr("breeders").put(o)
                Store.save()
                onDismiss()
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
    if (confirmDelete && b != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("حذف المربّي؟") },
            text = { Text(b.title()) },
            confirmButton = {
                TextButton(onClick = {
                    val a = Store.arr("breeders")
                    for (i in 0 until a.length()) if (a.optJSONObject(i) === b) { a.remove(i); break }
                    Store.save()
                    confirmDelete = false
                    onDismiss()
                }) { Text("حذف", color = Rose) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun Field(label: String, v: String, onChange: (String) -> Unit) {
    OutlinedTextField(value = v, onValueChange = onChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
}
