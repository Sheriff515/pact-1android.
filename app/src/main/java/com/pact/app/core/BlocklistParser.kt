package com.pact.app.core

/** Parses hosts-file, plain-domain and AdBlock ("||domain^") blocklists. Pure Kotlin. */
object BlocklistParser {
    /**
     * Infrastructure domains that must never be blocked, even if a (compromised or sloppy)
     * list contains them. Protects against a poisoned update bricking the phone's internet.
     */
    private val NEVER_BLOCK = setOf(
        "google.com", "googleapis.com", "gstatic.com", "googleusercontent.com", "gvt1.com", "gvt2.com",
        "apple.com", "icloud.com", "microsoft.com", "windows.com", "live.com", "amazon.com",
        "amazonaws.com", "cloudfront.net", "cloudflare.com", "akamai.net", "akamaihd.net", "fastly.net",
        "github.com", "githubusercontent.com", "wikipedia.org", "wikimedia.org", "whatsapp.com",
        "whatsapp.net", "facebook.com", "instagram.com", "xiaomi.com", "mi.com", "miui.com",
        "safaricom.co.ke", "mpesa.co.ke", "android.com", "mozilla.org", "mozilla.com", "anthropic.com",
        "netlify.app", "supabase.co", "firebaseio.com", "firebase.google.com"
    )

    fun parse(lines: Sequence<String>): Set<String> {
        val out = HashSet<String>()
        for (raw in lines) {
            var line = raw.trim()
            if (line.isEmpty() || line[0] == '#' || line[0] == '!') continue
            line = line.substringBefore('#').trim()
            val host: String? = if (line.startsWith("||")) {
                line.removePrefix("||").substringBefore('^').substringBefore('/')
            } else {
                val parts = line.split(' ', '\t').filter { it.isNotEmpty() }
                when {
                    parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1" || parts[0] == "::") -> parts[1]
                    parts.size == 1 -> parts[0]
                    else -> null
                }
            }
            val h = host?.trim()?.lowercase()?.trimEnd('.') ?: continue
            if (!DomainUtil.isValidHost(h)) continue
            if (h in NEVER_BLOCK) continue
            out.add(h)
        }
        return out
    }

    fun isNeverBlock(host: String) = host in NEVER_BLOCK
}

/** Built-in approved (educational) domains plus education / government suffix rules. */
object Education {
    private val approved = BlockSet(
        setOf(
            // Search engines (SafeSearch is enforced on them by the DNS filter)
            "google.com", "bing.com", "duckduckgo.com",
            // Reference and learning
            "wikipedia.org", "wikimedia.org", "wiktionary.org", "khanacademy.org", "coursera.org", "edx.org",
            "openstax.org", "brilliant.org", "desmos.com", "geogebra.org", "duolingo.com", "ted.com",
            "britannica.com", "archive.org", "gutenberg.org", "nationalgeographic.com", "nature.com",
            "jstor.org", "sciencedirect.com", "who.int", "un.org", "worldbank.org", "imf.org",
            "bbc.com", "bbc.co.uk",
            // Programming / IT study
            "w3schools.com", "developer.mozilla.org", "stackoverflow.com", "stackexchange.com",
            "github.com", "kotlinlang.org", "android.com", "python.org", "geeksforgeeks.org", "oracle.com"
        )
    )

    private val levelOnes = setOf("edu", "gov", "mil")
    private val secondLevels = setOf("ac", "edu", "gov", "go", "sc")

    fun isApprovedBuiltIn(host: String): Boolean {
        if (approved.matches(host)) return true
        val labels = host.split('.')
        if (labels.size >= 2 && labels.last() in levelOnes) return true
        if (labels.size >= 3 && labels[labels.size - 2] in secondLevels) return true // ac.ke, go.ke, edu.au, ac.uk ...
        return false
    }
}
