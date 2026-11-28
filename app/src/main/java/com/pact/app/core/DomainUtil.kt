package com.pact.app.core

/** Pure helpers for working with host names. No Android dependencies (unit-testable). */
object DomainUtil {
    private val HOST_REGEX =
        Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

    fun normalize(host: String): String = host.trim().lowercase().trimEnd('.')

    /** "a.b.example.com" -> [a.b.example.com, b.example.com, example.com] */
    fun parents(host: String): List<String> {
        val labels = host.split('.')
        if (labels.size < 2) return listOf(host)
        val out = ArrayList<String>(labels.size - 1)
        for (i in 0..labels.size - 2) out.add(labels.subList(i, labels.size).joinToString("."))
        return out
    }

    fun isValidHost(s: String): Boolean = s.length <= 253 && HOST_REGEX.matches(s)

    /** Accepts "https://www.x.com/path?q", "x.com/path", "x.com:443" ... returns the host or null. */
    fun extractHost(input: String): String? {
        var s = input.trim().lowercase()
        if (s.isEmpty()) return null
        val schemeIdx = s.indexOf("://")
        if (schemeIdx >= 0) s = s.substring(schemeIdx + 3)
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        s = s.substringAfter('@')
        s = s.substringBefore(':')
        s = s.trim().trimEnd('.')
        return if (isValidHost(s)) s else null
    }
}

/** A set of domains. A host matches when it OR any parent domain is in the set. */
class BlockSet(private val domains: Set<String>) {
    val size: Int get() = domains.size
    fun matches(host: String): Boolean {
        for (p in DomainUtil.parents(host)) if (p in domains) return true
        return false
    }
    fun matchedEntry(host: String): String? {
        for (p in DomainUtil.parents(host)) if (p in domains) return p
        return null
    }
    companion object { val EMPTY = BlockSet(emptySet()) }
}

/**
 * Conservative keyword / TLD heuristics for adult-looking domains that are not (yet) on a list.
 * Deliberately conservative: it runs inside the DNS filter for ALL apps, so a false positive
 * would break a normal website. It is a safety net, not a substitute for the lists.
 */
object Suspicion {
    private val badTlds = setOf("xxx", "porn", "sex", "sexy", "adult", "cam")
    private val strongSubstrings = listOf(
        "porn", "hentai", "xvideos", "xnxx", "xhamster", "redtube", "youporn", "brazzers",
        "chaturbate", "stripchat", "bongacams", "livejasmin", "onlyfans", "camgirl", "camsex",
        "spankbang", "jerkmate", "nsfw", "xxx", "nudes", "xvideo", "tube8", "eporner", "hclips", "pornhat", "thumbzilla", "motherless", "xxnx"
    )
    private val tokens = setOf(
        "sex", "sexy", "nude", "nudes", "naked", "fuck", "fucking", "boobs", "tits", "milf",
        "bdsm", "fetish", "escort", "escorts", "hookup", "hookups", "orgy", "camgirls", "erotic"
    )

    /** Returns a short reason when the host looks adult, else null. */
    fun adultReason(host: String): String? {
        val labels = host.split('.')
        if (labels.size < 2) return null
        val tld = labels.last()
        if (tld in badTlds) return "adult top-level domain .$tld"
        // Look at every label except the TLD (registered name and subdomains).
        for (i in 0 until labels.size - 1) {
            val label = labels[i]
            for (s in strongSubstrings) if (label.contains(s)) return "keyword \"$s\""
            for (t in label.split('-', '_')) {
                val alpha = t.trimEnd { it.isDigit() }
                if (alpha in tokens) return "keyword \"$alpha\""
            }
        }
        return null
    }

    /** Suspicious in a *browser address bar* (stricter; used only by the accessibility layer). */
    fun browserReason(host: String): String? {
        adultReason(host)?.let { return it }
        if (host.split('.').any { it.startsWith("xn--") }) return "internationalised (look-alike) domain"
        return null
    }
}
