package com.sitedeck.app

import org.json.JSONObject

/** A single user-configured site button. */
data class Site(
    val id: Long,
    var name: String,
    var url: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("url", url)

    companion object {
        fun fromJson(o: JSONObject): Site = Site(
            id = o.optLong("id", System.currentTimeMillis()),
            name = o.optString("name", "Untitled"),
            url = o.optString("url", "https://example.org")
        )
    }
}

/** Prepends https:// when the URL has no scheme. */
fun normalizeUrl(raw: String): String {
    val trimmed = raw.trim()
    return if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) trimmed else "https://$trimmed"
}
