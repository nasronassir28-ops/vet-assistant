package com.vetassistant.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import com.vetassistant.app.core.westernDigits

/** حقل نصي: الأرقام العربية تتحول إلى غربية (0-9) دائماً. */
@Composable
fun Fld(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), number: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(westernDigits(it)) },
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
    )
}

@Composable
fun Btn(text: String, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true, color: Color = Accent, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.Black),
        shape = RoundedCornerShape(12.dp),
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
}

@Composable
fun ListRow(title: String, sub: String = "", onClick: () -> Unit) {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(14.dp),
    ) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (sub.isNotEmpty()) Text(sub, color = Muted, fontSize = 12.sp)
    }
}

@Composable
fun Note(text: String, color: Color = Muted) {
    Text(text, color = color, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
}

@Composable
fun UpdateDialogHost() {
    val info = Updater.available ?: return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var err by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (Updater.progress == null) Updater.dismiss() },
        title = { Text("تحديث جديد متاح") },
        text = {
            androidx.compose.foundation.layout.Column {
                Text(info.name + (if (info.notes.isNotBlank()) "\n" + info.notes.take(200) else ""))
                Updater.progress?.let { Text("جارٍ التنزيل… $it%") }
                if (err.isNotEmpty()) Text(err, color = Color(0xFFF87171))
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(enabled = Updater.progress == null, onClick = { scope.launch { err = Updater.downloadAndInstall(ctx, info) ?: "" } }) { Text("تحديث الآن") } },
        dismissButton = { androidx.compose.material3.TextButton(enabled = Updater.progress == null, onClick = { Updater.dismiss() }) { Text("لاحقاً") } },
    )
}
