package com.pact.app.dns

/** Minimal DNS wire-format helpers. Pure Kotlin/JVM, unit-tested. */
class DnsQuestion(val id: Int, val name: String, val type: Int, val qclass: Int, val questionEnd: Int)

object DnsPacket {
    const val TYPE_A = 1
    const val TYPE_AAAA = 28
    const val RCODE_NOERROR = 0
    const val RCODE_NXDOMAIN = 3

    private fun u16(d: ByteArray, p: Int) = ((d[p].toInt() and 0xFF) shl 8) or (d[p + 1].toInt() and 0xFF)

    fun parseQuestion(d: ByteArray, len: Int): DnsQuestion? {
        if (len < 12) return null
        val flags = u16(d, 2)
        if (flags and 0x8000 != 0) return null            // a response, not a query
        if (((flags shr 11) and 0xF) != 0) return null    // only standard queries
        if (u16(d, 4) != 1) return null                   // exactly one question
        var p = 12
        val sb = StringBuilder()
        while (true) {
            if (p >= len) return null
            val l = d[p].toInt() and 0xFF
            if (l == 0) { p++; break }
            if (l and 0xC0 != 0) return null
            if (p + 1 + l > len) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 0 until l) sb.append((d[p + 1 + i].toInt() and 0xFF).toChar())
            p += 1 + l
        }
        if (p + 4 > len) return null
        return DnsQuestion(u16(d, 0), sb.toString().lowercase(), u16(d, p), u16(d, p + 2), p + 4)
    }

    private fun responseBase(query: ByteArray, qEnd: Int, rcode: Int, answers: Int): ByteArray {
        val out = ByteArray(qEnd)
        System.arraycopy(query, 0, out, 0, qEnd)
        val rd = out[2].toInt() and 0x01
        out[2] = (0x80 or rd).toByte()          // QR=1, copy RD
        out[3] = (0x80 or rcode).toByte()       // RA=1
        out[4] = 0; out[5] = 1                   // QDCOUNT = 1
        out[6] = (answers shr 8).toByte(); out[7] = answers.toByte()
        out[8] = 0; out[9] = 0; out[10] = 0; out[11] = 0
        return out
    }

    fun nxdomain(query: ByteArray, qEnd: Int): ByteArray = responseBase(query, qEnd, RCODE_NXDOMAIN, 0)
    fun noData(query: ByteArray, qEnd: Int): ByteArray = responseBase(query, qEnd, RCODE_NOERROR, 0)

    fun addressResponse(query: ByteArray, qEnd: Int, type: Int, addrs: List<ByteArray>, ttl: Int): ByteArray {
        val base = responseBase(query, qEnd, RCODE_NOERROR, addrs.size)
        val out = java.io.ByteArrayOutputStream()
        out.write(base)
        for (a in addrs) {
            out.write(0xC0); out.write(0x0C)               // name = pointer to the question
            out.write(type shr 8); out.write(type and 0xFF)
            out.write(0); out.write(1)                      // class IN
            out.write(ttl ushr 24); out.write(ttl ushr 16); out.write(ttl ushr 8); out.write(ttl)
            out.write(a.size shr 8); out.write(a.size and 0xFF)
            out.write(a)
        }
        return out.toByteArray()
    }

    fun buildQuery(id: Int, name: String, type: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(id shr 8); out.write(id and 0xFF)
        out.write(0x01); out.write(0x00)       // RD
        out.write(0); out.write(1); out.write(0); out.write(0); out.write(0); out.write(0); out.write(0); out.write(0)
        for (label in name.split('.')) {
            val b = label.toByteArray(Charsets.US_ASCII)
            out.write(b.size); out.write(b)
        }
        out.write(0)
        out.write(type shr 8); out.write(type and 0xFF)
        out.write(0); out.write(1)
        return out.toByteArray()
    }

    private fun skipName(d: ByteArray, start: Int, len: Int): Int {
        var p = start
        while (p < len) {
            val l = d[p].toInt() and 0xFF
            if (l == 0) return p + 1
            if (l and 0xC0 == 0xC0) return p + 2
            p += 1 + l
        }
        return -1
    }

    /** Pulls A (type 1) or AAAA (type 28) addresses out of a response. */
    fun extractAddresses(resp: ByteArray, len: Int, type: Int): List<ByteArray> {
        if (len < 12) return emptyList()
        if ((resp[3].toInt() and 0x0F) != 0) return emptyList()
        val qd = u16(resp, 4)
        val an = u16(resp, 6)
        var p = 12
        repeat(qd) {
            p = skipName(resp, p, len)
            if (p < 0) return emptyList()
            p += 4
        }
        val want = if (type == TYPE_A) 4 else 16
        val out = ArrayList<ByteArray>()
        repeat(an) {
            p = skipName(resp, p, len)
            if (p < 0 || p + 10 > len) return out
            val t = u16(resp, p)
            val rdlen = u16(resp, p + 8)
            p += 10
            if (p + rdlen > len) return out
            if (t == type && rdlen == want) out.add(resp.copyOfRange(p, p + rdlen))
            p += rdlen
        }
        return out
    }
}

/** DNS-level SafeSearch enforcement targets published by the search engines themselves. */
object SafeSearch {
    private val googleRegex = Regex("^www\\.google\\.(com?\\.)?[a-z]{2,3}$")

    /** Host to resolve INSTEAD of [host], or null when the host is not SafeSearch-managed. */
    fun targetFor(host: String): String? = when {
        host == "google.com" || googleRegex.matches(host) -> "forcesafesearch.google.com"
        host == "www.bing.com" -> "strict.bing.com"
        host == "www.youtube.com" || host == "m.youtube.com" || host == "youtubei.googleapis.com" ||
            host == "youtube.googleapis.com" || host == "www.youtube-nocookie.com" -> "restrict.youtube.com"
        host == "duckduckgo.com" || host == "www.duckduckgo.com" -> "safe.duckduckgo.com"
        else -> null
    }
}

/** Domains used by browsers/OS to bypass the system resolver with encrypted DNS. */
object DohBypass {
    val canaryAndResolverHosts = setOf(
        "use-application-dns.net", "mask.icloud.com", "mask-h2.icloud.com",
        "dns.google", "dns.google.com", "dns64.dns.google", "cloudflare-dns.com", "one.one.one.one",
        "mozilla.cloudflare-dns.com", "chrome.cloudflare-dns.com", "family.cloudflare-dns.com",
        "security.cloudflare-dns.com", "dns.cloudflare.com", "dns.quad9.net", "dns9.quad9.net",
        "dns.adguard.com", "dns.adguard-dns.com", "dns.nextdns.io", "doh.opendns.com", "dns.opendns.com",
        "doh.cleanbrowsing.org", "doh.dns.sb", "dns.sb", "doh.libredns.gr"
    )

    /** Public resolver IPs routed into PACT so encrypted-DNS connections to them can be refused. */
    val resolverIps = listOf(
        "8.8.8.8", "8.8.4.4", "1.1.1.1", "1.0.0.1", "1.1.1.2", "1.0.0.2", "9.9.9.9", "149.112.112.112",
        "208.67.222.222", "208.67.220.220", "94.140.14.14", "94.140.15.15"
    )
}
