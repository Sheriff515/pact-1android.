package com.pact.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "schedules")
data class ScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** bit0 = Monday ... bit6 = Sunday */
    val daysMask: Int,
    val startMinute: Int,
    val endMinute: Int,
    /** comma-separated package names that stay usable during this activity */
    val allowedPackages: String,
    val enabled: Boolean = true
)

/** kind = "BLOCK" (custom blocked domain) or "APPROVE" (approved / educational website). */
@Entity(tableName = "custom_domains")
data class CustomDomainEntity(
    @PrimaryKey val key: String,       // "BLOCK:example.com"
    val domain: String,
    val kind: String,
    val addedAt: Long
)

@Entity(tableName = "events")
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val target: String,
    val label: String,
    val timestamp: Long,
    val detail: String = ""
)

/**
 * Access request with justification.
 * targetType: APP | SITE | FALSE_POSITIVE
 * status: WAITING | GRANTED | EXPIRED | CANCELLED | REPORTED
 */
@Entity(tableName = "access_requests")
data class AccessRequestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val targetType: String,
    val target: String,
    val label: String,
    val justification: String,
    val requestedAt: Long,
    val availableAt: Long,
    val status: String,
    val grantedUntil: Long = 0
)

object EventType {
    const val APP_BLOCK = "APP_BLOCK"
    const val WEB_ADULT = "WEB_ADULT"
    const val WEB_CUSTOM = "WEB_CUSTOM"
    const val WEB_SUSPICIOUS = "WEB_SUSPICIOUS"
    const val BROWSER_UNAPPROVED = "BROWSER_UNAPPROVED"
    const val CONTENT_DETECTED = "CONTENT_DETECTED"
    const val REQUEST = "REQUEST"
    const val OVERRIDE = "OVERRIDE"
    const val PROTECTION_LAPSE = "PROTECTION_LAPSE"
}

data class TargetCount(val target: String, val label: String, val cnt: Int)
