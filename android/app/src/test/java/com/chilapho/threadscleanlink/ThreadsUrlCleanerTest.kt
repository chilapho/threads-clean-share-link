package com.chilapho.threadscleanlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadsUrlCleanerTest {

    @Test
    fun stripTrackingParams_removesXmt() {
        val input =
            "https://www.threads.com/@uuonbze8964uu/post/DhX0CfNGEwh?xmt=AQG0NO9eIEmAe93gzaWtDyeFyJIoHO5TmhenoXS6d2ui_38SlG_TUgekDmwwjenDBRkfWNUM"
        val result = ThreadsUrlCleaner.stripTrackingParams(input)
        assertNotNull(result)
        assertTrue(result!!.changed)
        assertEquals("https://www.threads.com/@uuonbze8964uu/post/DhX0CfNGEwh", result.url)
    }

    @Test
    fun stripTrackingParams_removesXmtAndSlofCaseInsensitiveAndPreservesOtherParamsAndFragment() {
        val input = "https://www.threads.net/@user/post/ABC123?XMT=foo&hl=en&slof=1#reply"
        val result = ThreadsUrlCleaner.stripTrackingParams(input)
        assertNotNull(result)
        assertTrue(result!!.changed)
        assertEquals("https://www.threads.net/@user/post/ABC123?hl=en#reply", result.url)
    }

    @Test
    fun stripTrackingParams_leavesCleanUrlUnchanged() {
        val input = "https://www.threads.com/@user/post/ABC123"
        val result = ThreadsUrlCleaner.stripTrackingParams(input)
        assertNotNull(result)
        assertFalse(result!!.changed)
        assertEquals(input, result.url)
    }

    @Test
    fun isShareRedirectUrl_detectsThreadsShareAndTPaths() {
        assertTrue(ThreadsUrlCleaner.isShareRedirectUrl("https://www.threads.com/share/GNFc0129B"))
        assertTrue(ThreadsUrlCleaner.isShareRedirectUrl("https://threads.net/share/AbC123"))
        assertTrue(ThreadsUrlCleaner.isShareRedirectUrl("https://www.threads.com/t/C1a2B3c4D5e"))
        assertFalse(ThreadsUrlCleaner.isShareRedirectUrl("https://www.threads.com/@user/post/ABC123"))
        assertFalse(ThreadsUrlCleaner.isShareRedirectUrl("https://example.com/share/GNFc0129B"))
    }

    @Test
    fun isValidResolvedUrl_rejectsLoginAndShareRedirects() {
        val original = "https://www.threads.com/share/GNFc0129B"
        assertFalse(ThreadsUrlCleaner.isValidResolvedUrl("https://www.threads.com/login", original))
        assertFalse(ThreadsUrlCleaner.isValidResolvedUrl("https://www.threads.com/login/?next=%2F", original))
        assertFalse(ThreadsUrlCleaner.isValidResolvedUrl("https://www.threads.com/share/OTHER", original))
        assertFalse(ThreadsUrlCleaner.isValidResolvedUrl(original, original))
        assertTrue(
            ThreadsUrlCleaner.isValidResolvedUrl(
                "https://www.threads.com/@uuonbze8964uu/post/DhX0CfNGEwh?xmt=abc",
                original
            )
        )
    }

    @Test
    fun extractFirstUrl_trimsTrailingPunctuation() {
        val text = "Check this out: https://www.threads.com/share/GNFc0129B). Pretty cool!"
        assertEquals("https://www.threads.com/share/GNFc0129B", ThreadsUrlCleaner.extractFirstUrl(text))
        assertNull(ThreadsUrlCleaner.extractFirstUrl("no link here"))
    }

    @Test
    fun extractUrlFromHtml_supportsCanonicalOgUrlAndMetaRefresh() {
        val canonicalHtml =
            """<html><head><link rel="canonical" href="https://www.threads.com/@user/post/ABC?xmt=1&amp;slof=1" /></head></html>"""
        assertEquals(
            "https://www.threads.com/@user/post/ABC?xmt=1&slof=1",
            ThreadsUrlCleaner.extractUrlFromHtml(canonicalHtml)
        )

        val ogHtml =
            """<html><head><meta content="https://www.threads.com/@user/post/DEF" property="og:url"></head></html>"""
        assertEquals(
            "https://www.threads.com/@user/post/DEF",
            ThreadsUrlCleaner.extractUrlFromHtml(ogHtml)
        )

        val refreshHtml =
            """<html><head><meta http-equiv="refresh" content="0;url=https://www.threads.com/@user/post/GHI?xmt=2"></head></html>"""
        assertEquals(
            "https://www.threads.com/@user/post/GHI?xmt=2",
            ThreadsUrlCleaner.extractUrlFromHtml(refreshHtml)
        )
    }

    @Test
    fun navigateHeaders_includeSecFetchNavigationHeaders() {
        val headers = ThreadsUrlCleaner.NAVIGATE_HEADERS
        assertEquals("document", headers["Sec-Fetch-Dest"])
        assertEquals("navigate", headers["Sec-Fetch-Mode"])
        assertEquals("none", headers["Sec-Fetch-Site"])
        assertEquals("?1", headers["Sec-Fetch-User"])
        assertEquals("1", headers["Upgrade-Insecure-Requests"])
    }
}
