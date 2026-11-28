package com.pact.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pact.app.data.PactDatabase
import java.text.DateFormat
import java.util.Date

@Composable
fun RequestsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { PactDatabase.get(ctx) }
    val list by db.requests().observeRecent().collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Access requests", onClose)
        if (list.isEmpty()) {
            Text("No requests yet. When PACT blocks an app or site you can ask for temporary access by explaining why.",
                color = PactColors.Muted, modifier = Modifier.padding(20.dp))
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { r ->
                PactCard {
                    Text("${r.label}  •  ${r.status}", color = PactColors.White, fontWeight = FontWeight.Bold)
                    Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.requestedAt)), color = PactColors.Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("\"${r.justification}\"", color = PactColors.Silver, fontSize = 13.sp)
                }
            }
        }
    }
}
