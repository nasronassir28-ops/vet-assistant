package com.vetassistant.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vetassistant.app.core.fmtDate

/** بحث شامل: يبحث عن مربٍّ بالاسم ويعرض العمليات والجزئيات التي ورد فيها. */
@Composable
fun SearchScreen(onBack: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val rev = Store.rev
    val nq = norm(q)
    val camps = remember(rev) { Store.arr("campaigns").objs().associateBy { it.optString("id") } }
    val parts = remember(rev) { Store.arr("partials").objs() }
    val found = remember(nq, rev) {
        if (nq.length < 2) emptyList() else Ops.breeders().filter {
            norm(Ops.bTitle(it, true) + " " + Ops.bTitle(it, false) + " " + it.optString("cin") + " " + it.optString("card")).contains(nq)
        }.take(30)
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("بحث", onBack)
        Column(Modifier.padding(16.dp)) { Fld("اسم المربي أو رقم بطاقته", q) { q = it } }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(found) { b ->
                val id = b.optString("id")
                val where = parts.filter { p -> Ops.rowsOf(p).any { it.breederId == id } }
                    .joinToString("\n") { p -> (camps[p.optString("campaign")]?.optString("name") ?: "؟") + " — جزئية ${p.optInt("number")} (${fmtDate(p.optString("date"))})" }
                ListRow(Ops.bTitle(b, true).ifEmpty { Ops.bTitle(b, false) }, listOf(Ops.bTitle(b, false), b.optString("cin"), where.ifEmpty { "لم يرد في أي جزئية" }).filter { it.isNotEmpty() }.joinToString("\n")) { }
            }
        }
    }
}
