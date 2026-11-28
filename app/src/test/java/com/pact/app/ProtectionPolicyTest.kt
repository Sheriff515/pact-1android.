package com.pact.app

import com.pact.app.core.AdultProtection
import com.pact.app.core.BlocklistManager
import com.pact.app.core.DnsAction
import com.pact.app.core.Policy
import com.pact.app.core.ProtectionState
import com.pact.app.core.WebVerdict
import com.pact.app.data.AccessRequestEntity
import com.pact.app.data.CustomDomainEntity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scenarios from the test table that can be checked without a phone. */
class ProtectionPolicyTest {
    private val now = System.currentTimeMillis()

    private fun loadRealList() {
        val lines = File("src/main/assets/adult_domains_seed.txt").readLines().asSequence()
        BlocklistManager.installForTest(com.pact.app.core.BlocklistParser.parse(lines))
        ProtectionState.updateDomains(emptyList())
        ProtectionState.updateGrants(emptyList())
    }

    @Test fun namedAdultSitesAndMirrorsAreBlockedByNetworkFilter() {
        loadRealList()
        for (h in listOf("www.pornhub.com", "pornhub.com", "www.xvideos.com", "xhamster.com", "www.xnxx.com", "www.redtube.com",
            "xhamster2.com", "xvideos2.com", "xnxx.tv", "pornhubpremium.com", "xhamster.desi", "m.xvideos.es"))
            assertEquals("dns $h", DnsAction.BLOCK_ADULT, Policy.dnsVerdict(h, now))
    }

    @Test fun adultIsBlockedInEveryBrowserRegardlessOfSettings() {          // Brave and Chrome use the same policy
        loadRealList()
        for (educational in listOf(false, true))
            for (h in listOf("pornhub.com", "www.xvideos.com", "xhamster.com"))
                assertEquals("browser $h edu=$educational", WebVerdict.ADULT, Policy.browserVerdict(h, now, educational))
    }

    @Test fun ordinaryWebsitesAreAllowedByDefault() {
        loadRealList()
        for (h in listOf("www.wikipedia.org", "news.ycombinator.com", "www.bbc.co.uk", "github.com", "example.org"))
            assertEquals("dns $h", DnsAction.ALLOW, Policy.dnsVerdict(h, now))
        assertEquals(WebVerdict.ALLOW, Policy.browserVerdict("news.ycombinator.com", now, educationalActive = false))
        assertEquals(WebVerdict.UNAPPROVED, Policy.browserVerdict("news.ycombinator.com", now, educationalActive = true)) // opt-in strict mode only
    }

    @Test fun nothingCanUnlockAdult_approvalsGrantsAndOverrideDoNotApply() {
        loadRealList()
        ProtectionState.updateDomains(listOf(CustomDomainEntity("APPROVE:pornhub.com", "pornhub.com", "APPROVE", 0)))
        ProtectionState.updateGrants(listOf(AccessRequestEntity(1, "SITE", "pornhub.com", "x", "a long justification text here", 0, 0, "GRANTED", Long.MAX_VALUE)))
        assertEquals(DnsAction.BLOCK_ADULT, Policy.dnsVerdict("www.pornhub.com", now))
        assertEquals(WebVerdict.ADULT, Policy.browserVerdict("pornhub.com", now, false))
        assertFalse(AdultProtection.CAN_BE_OVERRIDDEN)
        assertFalse(AdultProtection.CAN_REQUEST_ACCESS)
        assertTrue(AdultProtection.requestOverride().startsWith("DENIED"))
    }

    @Test fun ordinaryCustomBlocksStillUseTheAccessRequestSystem() {
        loadRealList()
        ProtectionState.updateDomains(listOf(CustomDomainEntity("BLOCK:distraction.example", "distraction.example", "BLOCK", 0)))
        assertEquals(DnsAction.BLOCK_CUSTOM, Policy.dnsVerdict("distraction.example", now))
        ProtectionState.updateGrants(listOf(AccessRequestEntity(2, "SITE", "distraction.example", "x", "a long justification text here", 0, 0, "GRANTED", now + 60_000)))
        assertEquals(DnsAction.ALLOW, Policy.dnsVerdict("distraction.example", now))     // temporary grant works for non-adult
    }
}
