package com.vetassistant.app

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<android.net.Uri?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val ok = Store.exportBackup(ctx, uri)
            Toast.makeText(ctx, if (ok) "تم حفظ النسخة الاحتياطية" else "فشل الحفظ", Toast.LENGTH_LONG).show()
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) pending = uri }

    Column(Modifier.fillMaxSize()) {
        TopBar("النسخ الاحتياطي", onBack)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("البيانات الحالية: ${Store.count("breeders")} مربٍّ، ${Store.count("operations")} عملية، ${Store.count("certificates")} شهادة", color = Muted, fontSize = 14.sp)
            Button(onClick = {
                val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                export.launch("vet-backup-$d.json")
            }, Modifier.fillMaxWidth()) { Text("حفظ نسخة احتياطية كاملة") }
            OutlinedButton(onClick = { import.launch(arrayOf("application/json", "text/plain", "*/*")) }, Modifier.fillMaxWidth()) {
                Text("استيراد نسخة احتياطية (من التطبيق القديم أو الجديد)")
            }
            Text("الملف نفسه الذي يصدّره التطبيق القديم يمكن استيراده هنا بما فيه القوالب والأرشيف.", color = Muted, fontSize = 12.sp)
        }
    }
    pending?.let { uri ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("استبدال البيانات؟") },
            text = { Text("سيُستبدل كل ما في التطبيق ببيانات الملف المختار.") },
            confirmButton = {
                TextButton(onClick = {
                    val r = Store.importBackup(ctx, uri)
                    pending = null
                    Toast.makeText(ctx, r.message, Toast.LENGTH_LONG).show()
                }) { Text("استيراد", color = Color(0xFFF43F5E)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("إلغاء") } },
        )
    }
}
