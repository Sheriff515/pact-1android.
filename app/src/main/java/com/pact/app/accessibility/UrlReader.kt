package com.pact.app.accessibility

import android.view.accessibility.AccessibilityNodeInfo
import com.pact.app.core.BrowserSupport
import com.pact.app.core.DomainUtil

/** Reads the address-bar text of supported browsers through the accessibility tree. */
object UrlReader {
    fun read(root: AccessibilityNodeInfo, pkg: String): String? {
        val ids = BrowserSupport.urlViewIds(pkg) ?: emptyList()
        for (id in ids) {
            val nodes = try { root.findAccessibilityNodeInfosByViewId(id) } catch (_: Exception) { null } ?: continue
            for (n in nodes) {
                val t = n.text?.toString()
                if (!t.isNullOrBlank()) return t
            }
        }
        // Fallback when a browser update renamed the view id: look for an address-bar-like node.
        var budget = 400
        fun walk(n: AccessibilityNodeInfo?, depth: Int): String? {
            if (n == null || depth > 12 || budget-- <= 0) return null
            val id = n.viewIdResourceName ?: ""
            if ((id.contains("url") || id.contains("omnibox") || id.contains("location_bar")) && !n.text.isNullOrBlank()) {
                val t = n.text.toString()
                if (DomainUtil.extractHost(t) != null) return t
            }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)?.let { return it }
            return null
        }
        return walk(root, 0)
    }

    /** True if any node on screen displays [needle] (case-sensitive). Used by the tamper guard. */
    fun screenContains(root: AccessibilityNodeInfo?, needle: String): Boolean {
        var budget = 500
        fun walk(n: AccessibilityNodeInfo?, depth: Int): Boolean {
            if (n == null || depth > 14 || budget-- <= 0) return false
            if (n.text?.contains(needle) == true || n.contentDescription?.contains(needle) == true) return true
            for (i in 0 until n.childCount) if (walk(n.getChild(i), depth + 1)) return true
            return false
        }
        return walk(root, 0)
    }
}
