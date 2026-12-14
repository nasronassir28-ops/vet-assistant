package com.vetassistant.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

private enum class Sec { None, Partials, Monthly, Final, Health, Nominal }

/** مسار فرع (أغنام/أبقار): اللقاح ← العملية ← القسم. زر الرجوع يصعد درجة درجة. */
@Composable
fun BranchFlow(branch: String, title: String, onExit: () -> Unit) {
    val rev = Store.rev
    var vacId by remember { mutableStateOf<String?>(null) }
    var campId by remember { mutableStateOf<String?>(null) }
    var sec by remember { mutableStateOf(Sec.None) }
    val vacs = remember(rev) { vaccines().filter { it.optString("branch").ifEmpty { "sheep" } == branch } }
    val vac = vacs.firstOrNull { it.optString("id") == vacId }
    val camp = campId?.let { id -> Store.arr("campaigns").objs().firstOrNull { it.optString("id") == id } }

    BackHandler {
        when {
            sec != Sec.None -> sec = Sec.None
            camp != null -> campId = null
            vac != null -> vacId = null
            else -> onExit()
        }
    }
    when {
        vac == null -> Column(Modifier.fillMaxSize()) {
            TopBar(title, onExit)
            if (vacs.isEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("لا توجد لقاحات في هذا الفرع.\nمن «نماذج العمل» أضف لقاحاً ونماذجه أولاً.", color = Muted, fontSize = 16.sp)
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vacs) { v -> ListRow(v.optString("name"), Ops.campaigns(v.optString("id")).size.toString() + " عملية") { vacId = v.optString("id") } }
            }
        }
        camp == null -> CampaignsScreen(vac, { vacId = null }) { campId = it.optString("id") }
        sec == Sec.None -> CampaignHome(camp, vac, { campId = null }) { sec = it }
        sec == Sec.Partials -> PartialsSection(camp) { sec = Sec.None }
        sec == Sec.Monthly -> MonthlySection(camp, vac) { sec = Sec.None }
        sec == Sec.Final -> FinalSection(camp, vac) { sec = Sec.None }
        sec == Sec.Health -> HealthSection(camp, vac) { sec = Sec.None }
        sec == Sec.Nominal -> NominalSection(camp, vac) { sec = Sec.None }
    }
}

@Composable
private fun CampaignsScreen(vac: JSONObject, onBack: () -> Unit, onOpen: (JSONObject) -> Unit) {
    val rev = Store.rev
    val list = remember(rev) { Ops.campaigns(vac.optString("id")).sortedBy { it.optBoolean("archived", false) } }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<JSONObject?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(vac.optString("name"), onBack)
            if (list.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("لا توجد عمليات.\nاضغط + لبدء عملية جديدة.", color = Muted, fontSize = 16.sp) }
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list) { c ->
                    val n = Ops.partials(c.optString("id")).size
                    val arch = c.optBoolean("archived", false)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { ListRow(c.optString("name") + (if (arch) "  (أرشيف)" else ""), "$n جزئية") { onOpen(c) } }
                        TextButton(onClick = { c.put("archived", !arch); Store.save() }) { Text(if (arch) "استرجاع" else "أرشفة", fontSize = 12.sp) }
                        TextButton(onClick = { deleting = c }) { Text("حذف", color = androidx.compose.ui.graphics.Color(0xFFF87171), fontSize = 12.sp) }
                    }
                }
            }
        }
        FloatingActionButton(onClick = { adding = true }, modifier = Modifier.align(Alignment.BottomStart).padding(20.dp), containerColor = Accent) { Icon(Icons.Filled.Add, null, tint = androidx.compose.ui.graphics.Color.Black) }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var initial by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false }, title = { Text("عملية جديدة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Fld("اسم العملية (مثال: حملة 2026)", name) { name = it }
                    Fld("كمية اللقاح المستلمة الابتدائية (الجرعات)", initial, number = true) { initial = it }
                    Text("يمكنك تركها فارغة وإدراجها لاحقاً، لكن سنذكّرك بها.", color = Muted, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { val c = Ops.newCampaign(vac, name.trim(), initial.trim()); adding = false; onOpen(c) }) { Text("بدء") } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("إلغاء") } },
        )
    }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("حذف العملية؟") },
            text = { Text("ستُحذف «${c.optString("name")}» وكل جزئياتها وحصائلها.") },
            confirmButton = { TextButton(onClick = { Ops.deleteCampaign(c.optString("id")); deleting = null }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun CampaignHome(camp: JSONObject, vac: JSONObject, onBack: () -> Unit, onSec: (Sec) -> Unit) {
    val v = vac.optString("id")
    val missing = listOf("partial" to "الجزئية", "monthly" to "الشهرية/النهائية", "health" to "الشهادة").filter { Ops.templateOf(v, it.first) == null }
    Column(Modifier.fillMaxSize()) {
        TopBar(camp.optString("name"), onBack)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var initial by remember(camp) { mutableStateOf(camp.optString("initialDoses")) }
            Fld("كمية اللقاح المستلمة الابتدائية (الجرعات)", initial, number = true) { initial = it; camp.put("initialDoses", it.trim()); Store.save() }
            if (initial.isBlank()) Note("⚠ لم تُدرج كمية اللقاح المستلمة الابتدائية.", androidx.compose.ui.graphics.Color(0xFFFBBF24))
            if (!Ops.profileReady()) Note("⚠ أكمل «بياناتي» من الصفحة الرئيسية ليُملأ اسمك وبلديتك في الوثائق.", androidx.compose.ui.graphics.Color(0xFFFBBF24))
            if (missing.isNotEmpty()) Note("⚠ ينقص نموذج: " + missing.joinToString("، ") { it.second } + " — أضفه من «نماذج العمل».", androidx.compose.ui.graphics.Color(0xFFFBBF24))
            Btn("الحصيلة الجزئية (إدخال المربين)") { onSec(Sec.Partials) }
            Btn("الحصيلة الشهرية") { onSec(Sec.Monthly) }
            Btn("الحصيلة النهائية") { onSec(Sec.Final) }
            Btn("الشهادات الصحية") { onSec(Sec.Health) }
            Btn("القائمة الاسمية (Excel)") { onSec(Sec.Nominal) }
        }
    }
}
