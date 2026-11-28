package com.pact.app.core

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/** Plain description of one focus activity. daysMask: bit0 = Monday ... bit6 = Sunday. */
data class ScheduleSpec(
    val id: Long,
    val name: String,
    val daysMask: Int,
    val startMinute: Int,
    val endMinute: Int,
    val allowedPackages: Set<String>
)

object ScheduleEngine {
    const val ALL_DAYS = 0b1111111
    const val WEEKDAYS = 0b0011111

    private fun dayBit(d: DayOfWeek) = 1 shl (d.value - 1) // Monday = 1 -> bit0

    fun isActive(s: ScheduleSpec, now: LocalDateTime): Boolean {
        val minute = now.hour * 60 + now.minute
        val today = (s.daysMask and dayBit(now.dayOfWeek)) != 0
        val yesterday = (s.daysMask and dayBit(now.dayOfWeek.minus(1))) != 0
        return when {
            s.startMinute == s.endMinute -> today               // all day
            s.startMinute < s.endMinute -> today && minute >= s.startMinute && minute < s.endMinute
            else -> (today && minute >= s.startMinute) || (yesterday && minute < s.endMinute)
        }
    }

    fun activeNow(all: List<ScheduleSpec>, now: LocalDateTime): List<ScheduleSpec> =
        all.filter { isActive(it, now) }

    /** When the currently active window ends (for countdowns). */
    fun endsAt(s: ScheduleSpec, now: LocalDateTime): LocalDateTime {
        val endTime = LocalTime.of(s.endMinute / 60, s.endMinute % 60)
        var end = now.toLocalDate().atTime(endTime)
        if (s.startMinute == s.endMinute) return now.toLocalDate().plusDays(1).atStartOfDay()
        if (!end.isAfter(now)) end = end.plusDays(1)
        return end
    }

    /** Strictest rule: a package is allowed only if EVERY active activity allows it. */
    fun isPackageAllowed(active: List<ScheduleSpec>, pkg: String): Boolean =
        active.all { pkg in it.allowedPackages }

    /** Next start within the coming 7 days, or null. */
    fun nextStart(all: List<ScheduleSpec>, now: LocalDateTime): Pair<ScheduleSpec, LocalDateTime>? {
        var best: Pair<ScheduleSpec, LocalDateTime>? = null
        for (s in all) {
            for (d in 0..7) {
                val date = now.toLocalDate().plusDays(d.toLong())
                if ((s.daysMask and dayBit(date.dayOfWeek)) == 0) continue
                val start = date.atTime(s.startMinute / 60, s.startMinute % 60)
                if (start.isAfter(now)) {
                    if (best == null || start.isBefore(best.second)) best = s to start
                    break
                }
            }
        }
        return best
    }

    /** Minutes of scheduled focus time that fall on [date] (used by statistics). */
    fun scheduledMinutesOn(all: List<ScheduleSpec>, date: java.time.LocalDate): Int {
        var minutes = 0
        for (s in all) {
            if ((s.daysMask and dayBit(date.dayOfWeek)) != 0) {
                minutes += if (s.startMinute == s.endMinute) 1440
                else if (s.startMinute < s.endMinute) s.endMinute - s.startMinute
                else 1440 - s.startMinute               // overnight: the part before midnight
            }
            val prev = date.dayOfWeek.minus(1)
            if (s.startMinute > s.endMinute && (s.daysMask and dayBit(prev)) != 0) minutes += s.endMinute
        }
        return minutes.coerceAtMost(1440)
    }

    fun formatMinute(m: Int): String = "%02d:%02d".format(m / 60, m % 60)
    fun formatDuration(d: Duration): String {
        val mins = d.toMinutes()
        return if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
    }
}
