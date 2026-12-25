package com.chilapho.threadscleanlink

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

object ThreadsUrlCleaner {

    private val PARAMS_TO_REMOVE = setOf("xmt", "slof")
    private val THREADS_HOST_REGEX = Regex("""^(?:www\.)?threads\.(?:com|net)$""", RegexOption.IGNORE_CASE)
    private val SHARE_PATH_REGEX = Regex("""^/(?:share|t)/[^/]+""", RegexOption.IGNORE_CASE)
    private val INVALID_RESOLVED_PATH_REGEX = Regex("""^/(?:share|t|login)(?:/|$)""", RegexOption.IGNORE_CASE)
    private val URL_EXTRACT_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    private val CANONICAL_HREF_FIRST = Regex(
        """<link[^>]+href=["']([^"']+)["'][^>]+rel=["']canonical["']""",
        RegexOption.IGNORE_CASE
    )
    private val CANONICAL_REL_FIRST = Regex(
        """<link[^>]+rel=["']canonical["'][^>]+href=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val OG_URL_PROP_FIRST = Regex(
        """<meta[^>]+property=["']og:url["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val OG_URL_CONTENT_FIRST = Regex(
        """<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:url["']""",
        RegexOption.IGNORE_CASE
    )
    private val META_REFRESH_REGEX = Regex(
        """<meta[^>]+http-equiv=["']refresh["'][^>]+content=["'][^"']*url=([^"';\s]+)""",
        RegexOption.IGNORE_CASE
    )

    private const val MAX_HOPS = 5
    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 8000
    private const val MAX_HTML_BYTES = 64 * 1024
    private const val MOBILE_CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    internal val NAVIGATE_HEADERS = mapOf(
        "User-Agent" to MOBILE_CHROME_UA,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9",
        "Sec-Fetch-Dest" to "document",
        "Sec-Fetch-Mode" to "navigate",
        "Sec-Fetch-Site" to "none",
        "Sec-Fetch-User" to "?1",
        "Upgrade-Insecure-Requests" to "1"
    )

    enum class Status {
        CLEANED,
        ALREADY_CLEAN,
        FALLBACK_ORIGINAL,
        NOT_THREADS_LINK
    }

    data class CleanOutcome(
        val status: Status,
        val url: String?
    )

    data class StripResult(
        val url: String,
        val changed: Boolean
    )

    fun extractFirstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL_EXTRACT_REGEX.find(text) ?: return null
        var candidate = match.value
        while (candidate.isNotEmpty()) {
            val last = candidate.last()
            val shouldTrim = when (last) {
                '.', ',', ')', ']', ';', '!' -> true
                '?' -> !candidate.dropLast(1).contains('?')
                else -> false
            }
            if (shouldTrim) {
                candidate = candidate.dropLast(1)
            } else {
                break
            }
        }
        return candidate.takeIf { it.isNotEmpty() }
    }

    fun isThreadsHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        return THREADS_HOST_REGEX.matches(host)
    }

    fun isShareRedirectUrl(rawUrl: String): Boolean {
        val uri = parseUri(rawUrl) ?: return false
        if (!isThreadsHost(uri.host)) return false
        val path = uri.rawPath ?: return false
        return SHARE_PATH_REGEX.containsMatchIn(path)
    }

    fun isValidResolvedUrl(candidateUrl: String?, originalUrl: String): Boolean {
        if (candidateUrl.isNullOrBlank() || candidateUrl == originalUrl) return false
        val uri = parseUri(candidateUrl) ?: return false
        if (!isThreadsHost(uri.host)) return false
        val path = uri.rawPath ?: "/"
        return !INVALID_RESOLVED_PATH_REGEX.containsMatchIn(path)
    }

    fun stripTrackingParams(rawUrl: String): StripResult? {
        val uri = parseUri(rawUrl) ?: return null
        val scheme = uri.scheme ?: return null
        val authority = uri.rawAuthority ?: return null
        if (!isThreadsHost(uri.host)) return null

        val rawQuery = uri.rawQuery
        if (rawQuery.isNullOrEmpty()) {
            return StripResult(url = rawUrl, changed = false)
        }

        val kept = mutableListOf<String>()
        var changed = false

        for (segment in rawQuery.split('&')) {
            if (segment.isEmpty()) continue
            val key = segment.substringBefore('=').lowercase()
            if (key in PARAMS_TO_REMOVE) {
                changed = true
            } else {
                kept.add(segment)
            }
        }

        if (!changed) {
            return StripResult(url = rawUrl, changed = false)
        }

        val rebuilt = buildString {
            append(scheme)
            append("://")
            append(authority)
            append(uri.rawPath ?: "")
            if (kept.isNotEmpty()) {
                append('?')
                append(kept.joinToString("&"))
            }
            val fragment = uri.rawFragment
            if (fragment != null) {
                append('#')
                append(fragment)
            }
        }

        return StripResult(url = rebuilt, changed = true)
    }

    fun extractUrlFromHtml(html: String): String? {
        if (html.isEmpty()) return null
        val patterns = listOf(
            CANONICAL_REL_FIRST,
            CANONICAL_HREF_FIRST,
            OG_URL_PROP_FIRST,
            OG_URL_CONTENT_FIRST,
            META_REFRESH_REGEX
        )
        for (pattern in patterns) {
            val match = pattern.find(html)
            val value = match?.groupValues?.getOrNull(1)
            if (!value.isNullOrBlank()) {
                return value.replace("&amp;", "&")
            }
        }
        return null
    }

    fun resolveAndClean(inputText: String?): CleanOutcome {
        val rawUrl = extractFirstUrl(inputText) ?: return CleanOutcome(Status.NOT_THREADS_LINK, null)
        val uri = parseUri(rawUrl) ?: return CleanOutcome(Status.NOT_THREADS_LINK, null)
        if (!isThreadsHost(uri.host)) {
            return CleanOutcome(Status.NOT_THREADS_LINK, null)
        }

        if (!isShareRedirectUrl(rawUrl)) {
            val stripped = stripTrackingParams(rawUrl)
                ?: return CleanOutcome(Status.NOT_THREADS_LINK, null)
            return if (stripped.changed) {
                CleanOutcome(Status.CLEANED, stripped.url)
            } else {
                CleanOutcome(Status.ALREADY_CLEAN, stripped.url)
            }
        }

        return try {
            var current = rawUrl
            for (hop in 0 until MAX_HOPS) {
                val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    for ((key, value) in NAVIGATE_HEADERS) {
                        setRequestProperty(key, value)
                    }
                }

                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val location = conn.getHeaderField("Location") ?: break
                        val next = URI(current).resolve(location).toString()
                        if (isValidResolvedUrl(next, rawUrl)) {
                            val stripped = stripTrackingParams(next)
                            return CleanOutcome(Status.CLEANED, stripped?.url ?: next)
                        }
                        if (isShareRedirectUrl(next)) {
                            current = next
                            continue
                        }
                        break
                    } else if (code in 200..299) {
                        val html = readUpTo(conn, MAX_HTML_BYTES)
                        val extracted = extractUrlFromHtml(html)
                        if (isValidResolvedUrl(extracted, rawUrl)) {
                            val resolved = extracted!!
                            val stripped = stripTrackingParams(resolved)
                            return CleanOutcome(Status.CLEANED, stripped?.url ?: resolved)
                        }
                        break
                    } else {
                        break
                    }
                } finally {
                    conn.disconnect()
                }
            }

            CleanOutcome(Status.FALLBACK_ORIGINAL, stripTrackingParams(rawUrl)?.url ?: rawUrl)
        } catch (_: Exception) {
            CleanOutcome(Status.FALLBACK_ORIGINAL, stripTrackingParams(rawUrl)?.url ?: rawUrl)
        }
    }

    private fun parseUri(rawUrl: String): URI? {
        return try {
            URI(rawUrl.trim())
        } catch (_: Exception) {
            null
        }
    }

    private fun readUpTo(conn: HttpURLConnection, maxBytes: Int): String {
        val stream = conn.inputStream ?: return ""
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var total = 0
            while (total < maxBytes) {
                val toRead = minOf(buffer.size, maxBytes - total)
                val read = input.read(buffer, 0, toRead)
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
            out.toString(Charsets.UTF_8.name())
        }
    }
}
