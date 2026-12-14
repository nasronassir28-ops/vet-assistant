package com.vetassistant.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Vaccines
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(applicationContext)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                VetTheme { App() }
            }
        }
    }
}

enum class Screen { Home, Sheep, Cattle, Breeders, Database, Archive, Templates, Backup, Profile, Search }

@Composable
fun App() {
    var screen by rememberSaveable { mutableStateOf(Screen.Home) }
    // زر الرجوع في الهاتف يعود إلى الصفحة الأولى
    BackHandler(enabled = screen != Screen.Home) { screen = Screen.Home }
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { Updater.autoCheck(appCtx) }
    UpdateDialogHost()
    Box(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        when (screen) {
            Screen.Home -> Home(onOpen = { screen = it })
            Screen.Sheep -> BranchFlow("sheep", "تلقيح الأغنام") { screen = Screen.Home }
            Screen.Cattle -> BranchFlow("cattle", "تلقيح الأبقار") { screen = Screen.Home }
            Screen.Templates -> TemplatesScreen { screen = Screen.Home }
            Screen.Breeders -> BreedersScreen { screen = Screen.Home }
            Screen.Database -> DatabaseScreen { screen = Screen.Home }
            Screen.Archive -> ArchiveScreen { screen = Screen.Home }
            Screen.Backup -> BackupScreen { screen = Screen.Home }
            Screen.Profile -> ProfileScreen { screen = Screen.Home }
            Screen.Search -> SearchScreen { screen = Screen.Home }
        }
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
fun Soon(title: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("هذه الشاشة قيد البناء في المرحلة التالية", color = Muted, fontSize = 16.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun Home(onOpen: (Screen) -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Pets, null, tint = Accent)
            Spacer(Modifier.padding(4.dp))
            Text("المساعد البيطري", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
            IconButton(onClick = { onOpen(Screen.Search) }) { Icon(Icons.Filled.Search, null, tint = Color.White) }
        }
        // الصف العلوي: تلقيح الأغنام وتلقيح الأبقار
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("تلقيح الأغنام", Icons.Filled.Vaccines, listOf(Accent, Color(0xFF0EA5E9)), Modifier.weight(1f).height(130.dp)) { onOpen(Screen.Sheep) }
            Tile("تلقيح الأبقار", Icons.Filled.Vaccines, listOf(Warm, Rose), Modifier.weight(1f).height(130.dp)) { onOpen(Screen.Cattle) }
        }
        // تحته: عمود الأزرار على اليمين ومساحة الإعلان محجوزة في الوسط
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile("قاعدة البيانات", Icons.Filled.Groups, listOf(Accent2, Color(0xFF8B5CF6)), Modifier.weight(1f).fillMaxWidth(), "${Store.count("breeders")} مربٍّ") { onOpen(Screen.Database) }
                Tile("الأرشيف", Icons.Filled.Archive, listOf(Color(0xFF0EA5E9), Color(0xFF2563EB)), Modifier.weight(1f).fillMaxWidth(), "${Store.arr("campaigns").length()} عملية") { onOpen(Screen.Archive) }
                Tile("نماذج العمل", Icons.Filled.Description, listOf(Color(0xFF14B8A6), Color(0xFF22C55E)), Modifier.weight(1f).fillMaxWidth()) { onOpen(Screen.Templates) }
                Tile("النسخ الاحتياطي", Icons.Filled.Backup, listOf(Color(0xFF64748B), Color(0xFF334155)), Modifier.weight(1f).fillMaxWidth()) { onOpen(Screen.Backup) }
                Tile("بياناتي", Icons.Filled.Person, listOf(Color(0xFFF59E0B), Color(0xFFEF4444)), Modifier.weight(1f).fillMaxWidth(), if (Ops.profileReady()) null else "أكملها أولاً") { onOpen(Screen.Profile) }
            }
            // مساحة إعلان محجوزة غير مزعجة
            Box(
                Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(20.dp))
                    .border(BorderStroke(1.dp, Color(0xFF263052)), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) { Text("مساحة إعلانية", color = Color(0xFF334155), fontSize = 13.sp) }
        }
    }
}

@Composable
fun Tile(title: String, icon: ImageVector, colors: List<Color>, modifier: Modifier, sub: String? = null, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(colors)).clickable(onClick = onClick).padding(14.dp),
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.align(Alignment.TopStart))
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            if (sub != null) Text(sub, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
        }
    }
}
