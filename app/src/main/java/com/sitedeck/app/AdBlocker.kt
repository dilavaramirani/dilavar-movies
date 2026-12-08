package com.sitedeck.app

import android.content.Context
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Request-level ad blocker. Loads the lightweight blocklist from
 * assets/ad_hosts.txt once and matches request hosts against it.
 */
object AdBlocker {

    private val fragments = mutableListOf<String>()
    private val EMPTY = ByteArrayInputStream(ByteArray(0))

    fun load(context: Context) {
        if (fragments.isNotEmpty()) return
        try {
            context.assets.open("ad_hosts.txt").bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim().lowercase()
                    if (line.isNotEmpty() && !line.startsWith("#")) {
                        fragments.add(line)
                    }
                }
            }
        } catch (_: Exception) {
            // Missing blocklist should never break browsing.
        }
    }

    /** True when the request host contains any blocklist fragment. */
    fun isAdHost(host: String?): Boolean {
        if (host == null || fragments.isEmpty()) return false
        val h = host.lowercase()
        for (f in fragments) {
            if (h.contains(f)) return true
        }
        return false
    }

    fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", EMPTY)
}
