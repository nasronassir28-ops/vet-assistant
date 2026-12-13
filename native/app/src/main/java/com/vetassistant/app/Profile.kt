package com.vetassistant.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val FIELDS = listOf(
    "vet" to "اسم الطبيب البيطري (بالفرنسية)",
    "vetAr" to "اسم الطبيب البيطري (بالعربية)",
    "avn" to "رقم AVN",
    "municipality" to "البلدية (بالفرنسية)",
    "municipalityAr" to "البلدية (بالعربية)",
    "daira" to "الدائرة (بالفرنسية)",
    "dairaAr" to "الدائرة (بالعربية)",
    "wilaya" to "الولاية (بالفرنسية)",
    "wilayaAr" to "الولاية (بالعربية)",
)

/** بيانات المستخدم: تُكتب مرة واحدة وتُستعمل في كل وثيقة. لا توجد قيم افتراضية. */
@Composable
fun ProfileScreen(onBack: () -> Unit) {
    val st = remember { mutableStateMapOf<String, String>().also { m -> FIELDS.forEach { (k, _) -> m[k] = Ops.pf(k) } } }
    Column(Modifier.fillMaxSize()) {
        TopBar("بياناتي", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Note("تُكتب هذه البيانات مرة واحدة وتُملأ تلقائياً في كل وثيقة (الترويسة، الشهادات…).")
            FIELDS.forEach { (k, l) -> Fld(l, st[k] ?: "") { st[k] = it } }
            Btn("حفظ") { Ops.setProfile(st.toMap()); onBack() }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            var upd by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
            Note("الإصدار ${Updater.currentName(ctx)}")
            Btn(if (Updater.checking) "جارٍ الفحص…" else "فحص التحديثات", enabled = !Updater.checking, color = androidx.compose.ui.graphics.Color(0xFF38BDF8)) {
                scope.launch { upd = if (Updater.manualCheck(ctx)) "يوجد تحديث جديد." else "أنت على آخر إصدار." }
            }
            if (upd.isNotEmpty()) Note(upd, Accent)
        }
    }
}
