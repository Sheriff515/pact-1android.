package com.pact.app

import com.pact.app.core.BlockSet
import com.pact.app.core.BlocklistParser
import com.pact.app.core.DomainUtil
import com.pact.app.core.Education
import com.pact.app.core.ScheduleEngine
import com.pact.app.core.ScheduleSpec
import com.pact.app.core.Suspicion
import com.pact.app.dns.DnsPacket
import com.pact.app.dns.Ipv4
import com.pact.app.dns.SafeSearch
import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {
    private fun seed(): BlockSet {
        val f = File("src/main/assets/adult_domains_seed.txt")
        return BlockSet(BlocklistParser.parse(f.readLines().asSequence()))
    }

    @Test fun bundledListBlocksKnownSitesAndNotNormalOnes() {
        val s = seed()
        assertTrue(s.size > 50_000)
        assertTrue(s.matches("www.pornhub.com"))
        assertFalse(s.matches("www.google.com"))
        assertFalse(s.matches("en.wikipedia.org"))
    }

    @Test fun parserHandlesHostsAndAdblockFormats() {
        val out = BlocklistParser.parse(sequenceOf("# c", "0.0.0.0 bad.example", "||ads.example^", "plain.example", "0.0.0.0 google.com"))
        assertEquals(setOf("bad.example", "ads.example", "plain.example"), out)   // google.com is never blocked
    }

    @Test fun heuristicsAreConservative() {
        assertNull(Suspicion.adultReason("essex.ac.uk"))
        assertNull(Suspicion.adultReason("wikipedia.org"))
        assertNotNull(Suspicion.adultReason("free-porn-videos.net"))
        assertNotNull(Suspicion.adultReason("something.xxx"))
    }

    @Test fun educationalDefaults() {
        assertTrue(Education.isApprovedBuiltIn("en.wikipedia.org"))
        assertTrue(Education.isApprovedBuiltIn("www.kicd.ac.ke"))
        assertFalse(Education.isApprovedBuiltIn("random-shop.example.com"))
    }

    @Test fun dnsPacketsRoundTrip() {
        val q = DnsPacket.buildQuery(0x1234, "www.example.com", DnsPacket.TYPE_A)
        val pq = DnsPacket.parseQuestion(q, q.size)!!
        assertEquals("www.example.com", pq.name)
        val r = DnsPacket.addressResponse(q, pq.questionEnd, 1, listOf(byteArrayOf(1, 2, 3, 4)), 60)
        assertEquals(1, DnsPacket.extractAddresses(r, r.size, 1).size)
        assertEquals(3, DnsPacket.nxdomain(q, pq.questionEnd)[3].toInt() and 0x0F)
        val udp = Ipv4.buildUdp(byteArrayOf(10, 0, 0, 2), byteArrayOf(10, 0, 0, 1), 53, 4000, r)
        assertEquals(0, Ipv4.checksum(udp, 0, 20))
    }

    @Test fun safeSearchTargets() {
        assertEquals("forcesafesearch.google.com", SafeSearch.targetFor("www.google.co.ke"))
        assertNull(SafeSearch.targetFor("maps.google.com"))
    }

    @Test fun schedules() {
        val night = ScheduleSpec(1, "Night", ScheduleEngine.ALL_DAYS, 22 * 60, 6 * 60, setOf("a"))
        assertTrue(ScheduleEngine.isActive(night, LocalDateTime.of(2026, 11, 23, 23, 0)))
        assertTrue(ScheduleEngine.isActive(night, LocalDateTime.of(2026, 11, 24, 5, 59)))
        assertFalse(ScheduleEngine.isActive(night, LocalDateTime.of(2026, 11, 24, 6, 0)))
    }
}
