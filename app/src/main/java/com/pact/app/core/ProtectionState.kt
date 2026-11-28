package com.pact.app.core

import com.pact.app.data.AccessRequestEntity
import com.pact.app.data.CustomDomainEntity
import com.pact.app.data.ScheduleEntity
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableSharedFlow

/** In-memory copy of the rules, hydrated from Room, read by the VPN and accessibility services. */
object ProtectionState {
    @Volatile var schedules: List<ScheduleSpec> = emptyList()
    @Volatile var customBlock: BlockSet = BlockSet.EMPTY
    @Volatile var approved: BlockSet = BlockSet.EMPTY
    @Volatile private var grants: Map<String, Long> = emptyMap()

    fun updateSchedules(list: List<ScheduleEntity>) {
        schedules = list.filter { it.enabled }.map { it.toSpec() }
    }

    fun updateDomains(list: List<CustomDomainEntity>) {
        customBlock = BlockSet(list.filter { it.kind == "BLOCK" }.map { it.domain }.toSet())
        approved = BlockSet(list.filter { it.kind == "APPROVE" }.map { it.domain }.toSet())
    }

    fun updateGrants(list: List<AccessRequestEntity>) {
        val m = HashMap<String, Long>()
        for (r in list) if (r.status == "GRANTED") {
            val key = "${r.targetType}:${r.target}"
            m[key] = maxOf(m[key] ?: 0L, r.grantedUntil)
        }
        grants = m
    }

    fun hasAppGrant(pkg: String, now: Long) = (grants["APP:$pkg"] ?: 0L) > now

    fun hasSiteGrant(host: String, now: Long): Boolean {
        val g = grants
        if (g.isEmpty()) return false
        for (p in DomainUtil.parents(host)) if ((g["SITE:$p"] ?: 0L) > now) return true
        return false
    }
}

fun ScheduleEntity.toSpec() = ScheduleSpec(
    id, name, daysMask, startMinute, endMinute,
    allowedPackages.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
)

/** In-process event bus so the VPN can tell the accessibility service about a blocked site. */
data class WebBlockEvent(val host: String, val verdict: DnsAction)

object ProtectionBus {
    val webBlocks = MutableSharedFlow<WebBlockEvent>(extraBufferCapacity = 16)
}

enum class DnsAction { ALLOW, BLOCK_ADULT, BLOCK_CUSTOM, BLOCK_SUSPICIOUS, BLOCK_BYPASS }
enum class WebVerdict { ALLOW, ADULT, CUSTOM, SUSPICIOUS, UNAPPROVED }

object Policy {
    /** Decision used by the VPN DNS filter. Applies to every app, always. */
    fun dnsVerdict(host: String, now: Long): DnsAction {
        if (BlocklistManager.adult.matches(host)) return DnsAction.BLOCK_ADULT
        if (host in com.pact.app.dns.DohBypass.canaryAndResolverHosts) return DnsAction.BLOCK_BYPASS
        if (ProtectionState.hasSiteGrant(host, now)) return DnsAction.ALLOW
        if (ProtectionState.customBlock.matches(host)) return DnsAction.BLOCK_CUSTOM
        if (!ProtectionState.approved.matches(host) && Suspicion.adultReason(host) != null) return DnsAction.BLOCK_SUSPICIOUS
        return DnsAction.ALLOW
    }

    /** Decision used by the accessibility layer for the page shown in a browser's address bar. */
    fun browserVerdict(host: String, now: Long, educationalActive: Boolean): WebVerdict {
        if (BlocklistManager.adult.matches(host)) return WebVerdict.ADULT
        if (ProtectionState.hasSiteGrant(host, now)) return WebVerdict.ALLOW
        if (ProtectionState.customBlock.matches(host)) return WebVerdict.CUSTOM
        if (ProtectionState.approved.matches(host)) return WebVerdict.ALLOW
        if (Suspicion.browserReason(host) != null) return WebVerdict.SUSPICIOUS
        if (educationalActive && !Education.isApprovedBuiltIn(host)) return WebVerdict.UNAPPROVED
        return WebVerdict.ALLOW
    }
}
