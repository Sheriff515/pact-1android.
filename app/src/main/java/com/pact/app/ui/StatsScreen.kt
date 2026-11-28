package com.pact.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pact.app.core.ReportBuilder
import com.pact.app.data.EventType
import com.pact.app.data.PactDatabase
import java.text.DateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

private val BLOCK_TYPES = setOf(
    EventType.APP_BLOCK, EventType.WEB_ADULT, EventType.WEB_CUSTOM, EventType.WEB_SUSPICIOUS,
    EventType.BROWSER_UNAPPROVED, EventType.CONTENT_DETECTED
)

@Composable
fun StatsScreen() {
    val ctx = LocalContext.current
    val db = remember { PactDatabase.get(ctx) }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val weekStart = today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
    val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val events by remember(weekStart) { db.events().observeSince(weekStart) }.collectAsState(initial = emptyList())
    val schedules by db.schedules().observeAll().collectAsState(initial = emptyList())

    val todays = events.filter { it.timestamp >= dayStart }
    val report = ReportBuilder.build(todays, schedules.filter { it.enabled })
    val perDay = (0..6).map { i ->
        val d = today.minusDays((6 - i).toLong())
        val s = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val e = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        d to events.count { it.timestamp in s until e && it.type in BLOCK_TYPES }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("Reports & statistics")

        PactCard {
            Text("Today's report", color = PactColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(report.text, color = PactColors.White, fontSize = 14.sp, lineHeight = 21.sp)
        }

        SectionTitle("Distraction attempts stopped — last 7 days")
        PactCard {
            val max = (perDay.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
            val barColor = PactColors.Blue
            val trackColor = PactColors.PanelHigh
            Canvas(Modifier.fillMaxWidth().height(130.dp)) {
                val slot = size.width / 7f
                val barW = slot * 0.5f
                perDay.forEachIndexed { i, (_, n) ->
                    val h = (size.height - 8f) * (n.toFloat() / max)
                    val x = i * slot + (slot - barW) / 2f
                    drawRoundRect(trackColor, Offset(x, 0f), Size(barW, size.height), CornerRadius(8f, 8f))
                    if (n > 0) drawRoundRect(barColor, Offset(x, size.height - h), Size(barW, h), CornerRadius(8f, 8f))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                perDay.forEach { (d, n) ->
                    Column(Modifier.weight(1f), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                        Text("$n", color = PactColors.Silver, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(d.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }, color = PactColors.Muted, fontSize = 10.sp)
                    }
                }
            }
        }

        SectionTitle("Today by category")
        PactCard {
            StatLine("Apps blocked during focus", report.appBlocks)
            StatLine("Adult websites blocked", report.adultSiteBlocks)
            StatLine("Other websites blocked", report.otherSiteBlocks + report.browserBlocks)
            StatLine("Explicit screens covered", report.contentDetections)
            StatLine("Access requests", report.requests)
            StatLine("Emergency overrides", report.overrides)
            StatLine("Protection interruptions", report.lapses)
        }

        if (report.topApps.isNotEmpty()) {
            SectionTitle("Most tempting apps today")
            PactCard { report.topApps.forEach { (n, c) -> StatLine(n, c) } }
        }
        if (report.topSites.isNotEmpty()) {
            SectionTitle("Most blocked sites today")
            PactCard { report.topSites.forEach { (n, c) -> StatLine(n, c) } }
        }

        SectionTitle("Recent activity")
        PactCard {
            val recent = events.take(25)
            if (recent.isEmpty()) Text("Nothing recorded yet.", color = PactColors.Muted)
            recent.forEach {
                Text(
                    "${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.timestamp))}  ${describe(it.type)}: ${it.label}",
                    color = PactColors.Silver, fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
        Text(
            "Focus time shown is what you SCHEDULED. Statistics count blocks that PACT recorded on this phone; they never leave it.",
            color = PactColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp)
        )
        Spacer(Modifier.height(24.dp))
    }
}

private fun describe(type: String) = when (type) {
    EventType.APP_BLOCK -> "App blocked"
    EventType.WEB_ADULT -> "Adult site blocked"
    EventType.WEB_CUSTOM -> "Custom-list site blocked"
    EventType.WEB_SUSPICIOUS -> "Suspicious site blocked"
    EventType.BROWSER_UNAPPROVED -> "Unapproved site"
    EventType.CONTENT_DETECTED -> "Explicit screen covered"
    EventType.REQUEST -> "Access request"
    EventType.OVERRIDE -> "Override"
    EventType.PROTECTION_LAPSE -> "PROTECTION STOPPED"
    else -> type
}

@Composable
private fun StatLine(label: String, value: Int) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, color = PactColors.Silver, modifier = Modifier.weight(1f), fontSize = 14.sp)
        Text("$value", color = PactColors.White, fontWeight = FontWeight.Bold)
    }
}
