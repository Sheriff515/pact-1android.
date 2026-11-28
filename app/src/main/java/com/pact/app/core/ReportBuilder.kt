package com.pact.app.core

import com.pact.app.data.EventEntity
import com.pact.app.data.EventType
import com.pact.app.data.ScheduleEntity
import java.time.LocalDate

data class DailyReport(
    val appBlocks: Int,
    val adultSiteBlocks: Int,
    val otherSiteBlocks: Int,
    val browserBlocks: Int,
    val contentDetections: Int,
    val requests: Int,
    val overrides: Int,
    val lapses: Int,
    val scheduledFocusMinutes: Int,
    val topApps: List<Pair<String, Int>>,
    val topSites: List<Pair<String, Int>>,
    val text: String
)

object ReportBuilder {
    fun build(events: List<EventEntity>, schedules: List<ScheduleEntity>, date: LocalDate = LocalDate.now()): DailyReport {
        fun count(t: String) = events.count { it.type == t }
        val apps = events.filter { it.type == EventType.APP_BLOCK }
            .groupBy { it.label }.map { it.key to it.value.size }.sortedByDescending { it.second }.take(5)
        val sites = events.filter { it.type == EventType.WEB_ADULT || it.type == EventType.WEB_CUSTOM || it.type == EventType.WEB_SUSPICIOUS || it.type == EventType.BROWSER_UNAPPROVED }
            .groupBy { it.target }.map { it.key to it.value.size }.sortedByDescending { it.second }.take(5)
        val focus = ScheduleEngine.scheduledMinutesOn(schedules.map { it.toSpec() }, date)
        val r = DailyReport(
            appBlocks = count(EventType.APP_BLOCK),
            adultSiteBlocks = count(EventType.WEB_ADULT),
            otherSiteBlocks = count(EventType.WEB_CUSTOM) + count(EventType.WEB_SUSPICIOUS),
            browserBlocks = count(EventType.BROWSER_UNAPPROVED),
            contentDetections = count(EventType.CONTENT_DETECTED),
            requests = count(EventType.REQUEST),
            overrides = count(EventType.OVERRIDE),
            lapses = count(EventType.PROTECTION_LAPSE),
            scheduledFocusMinutes = focus,
            topApps = apps, topSites = sites, text = ""
        )
        val sb = StringBuilder()
        sb.append("Distraction attempts stopped: ${r.appBlocks} app, ${r.adultSiteBlocks + r.otherSiteBlocks + r.browserBlocks} website.\n")
        if (r.contentDetections > 0) sb.append("Explicit-content screens covered: ${r.contentDetections}.\n")
        if (focus > 0) sb.append("Scheduled focus time today: ${focus / 60}h ${focus % 60}m.\n")
        if (r.topApps.isNotEmpty()) sb.append("Most tempting apps: ${r.topApps.joinToString { "${it.first} (${it.second})" }}.\n")
        if (r.requests > 0) sb.append("Access requests: ${r.requests}.\n")
        if (r.overrides > 0) sb.append("Emergency override used: ${r.overrides}x.\n")
        if (r.lapses > 0) sb.append("Protection interruptions: ${r.lapses}.\n")
        if (sb.isBlank()) sb.append("No blocks recorded today.")
        return r.copy(text = sb.toString().trim())
    }
}
