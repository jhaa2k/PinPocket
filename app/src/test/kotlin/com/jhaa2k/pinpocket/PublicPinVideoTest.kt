package com.jhaa2k.pinpocket

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicPinVideoTest {
    @Test fun publicPinMetadataCanExposeAValidVideoFile() {
        val file = PublicPinVideo.advertisedVideo("""
            <meta content='https://v1.pinimg.com/videos/sample.mp4?one=1&amp;two=2' property='og:video:secure_url'>
            <meta property="og:image" content="https://i.pinimg.com/example.jpg">
        """.trimIndent())
        assertEquals("https://v1.pinimg.com/videos/sample.mp4?one=1&two=2", file?.uri?.toString())
        assertEquals(PinLinks.Kind.VIDEO, file?.kind)
    }

    @Test fun rejectedSourcesAreNotMistakenForFiles() {
        listOf(
            "https://v.pinimg.com/stream.m3u8",
            "https://v.pinimg.com.attacker.example/clip.mp4",
            "https://www.pinterest.com/player.html",
            "http://v.pinimg.com/clip.mp4"
        ).forEach { assertNull(PublicPinVideo.advertisedVideo("""<meta property="og:video" content="$it">""")) }
        assertNull(PublicPinVideo.advertisedVideo("""<html><title>Pinterest Login</title></html>"""))
    }

    @Test fun downloadOptOutAndAmbiguousMetadataAreRespected() {
        val meta = """<meta property="og:video" content="https://v.pinimg.com/clip.mp4">"""
        assertNull(PublicPinVideo.advertisedVideo(meta + """<script>{"video_download_enabled":false}</script>"""))
        assertNull(PublicPinVideo.advertisedVideo(meta + """<meta property="og:video:url" content="https://v.pinimg.com/other.mp4">"""))
    }

    @Test fun onlyRecognizedPublicRedirectRoutesAreFollowed() {
        assertTrue(PublicPinVideo.expectedRoute(URI("https://pin.it/abc123")))
        assertTrue(PublicPinVideo.expectedRoute(URI("https://api.pinterest.com/url_shortener/abc123/redirect/")))
        assertTrue(PublicPinVideo.expectedRoute(URI("https://www.pinterest.com/pin/12345/sent/")))
        assertFalse(PublicPinVideo.expectedRoute(URI("https://www.pinterest.com/login/?next=/pin/12345/")))
        assertFalse(PublicPinVideo.expectedRoute(URI("https://pinterest.com.example.org/pin/12345/")))
        assertFalse(PublicPinVideo.expectedRoute(URI("http://pin.it/abc123")))
    }

    @Test fun shareAndLoginTrackingResolveToTheCanonicalPublicPage() {
        val canonical = URI("https://www.pinterest.com/pin/12345/")
        assertEquals(canonical, PublicPinVideo.canonicalPin(URI("https://www.pinterest.com/pin/12345/sent/?tracking=share")))
        assertEquals(canonical, PublicPinVideo.publicPinFromLogin(
            URI("https://www.pinterest.com/login/?next=%2Fpin%2F12345%2Fsent%2F%3Ftracking%3Dshare")
        ))
        assertNull(PublicPinVideo.publicPinFromLogin(
            URI("https://www.pinterest.com/login/?next=https%3A%2F%2Ftest.example%2Fpin%2F12345%2F")
        ))
        assertNull(PublicPinVideo.publicPinFromLogin(
            URI("https://www.pinterest.com/login/?next=%2Fpin%2F123%2F&next=%2Fpin%2F456%2F")
        ))
    }

    @Test fun publicVideoObjectCanExposeADirectMp4WithoutOpenGraph() {
        val html = """
            <script type="application/ld+json">
            {"@context":"https://schema.org","@type":"VideoObject",
             "contentUrl":"https:\/\/v1.pinimg.com\/videos\/sample.mp4"}
            </script>
        """.trimIndent()
        assertEquals("https://v1.pinimg.com/videos/sample.mp4", PublicPinVideo.advertisedVideo(html)?.uri?.toString())
        assertNull(PublicPinVideo.advertisedVideo(html.replace("VideoObject", "Article")))
        assertNull(PublicPinVideo.advertisedVideo(html.replace(".mp4", ".m3u8")))
    }

    @Test fun http200LoginShellIsNotMistakenForAnUnsupportedPublicPin() {
        val shell = """
            <html><script>window.__PWS_REDIRECT_PENDING__="auth_gate";
            window.location.replace("/login/?next=%2Fpin%2F12345%2F")</script></html>
        """.trimIndent()
        assertEquals(PublicPinVideo.Result.LoginRequired, PublicPinVideo.readPublicPage(shell))
        assertEquals(PublicPinVideo.Result.LoginRequired,
            PublicPinVideo.readPublicPage("<html></html>", afterLoginRedirect = true))
        assertEquals(PublicPinVideo.Result.NotAvailable, PublicPinVideo.readPublicPage("<html></html>"))
    }

    @Test fun publicFilePosterAndDownloadOptOutRemainSeparate() {
        val poster = """<meta property="og:image" content="https://i.pinimg.com/example.jpg">"""
        val video = """<meta property="og:video" content="https://v.pinimg.com/clip.mp4">"""
        assertTrue(PublicPinVideo.readPublicPage(poster) is PublicPinVideo.Result.PosterOnly)
        assertTrue(PublicPinVideo.readPublicPage(poster + video) is PublicPinVideo.Result.File)
        assertEquals(PublicPinVideo.Result.DownloadsDisabled, PublicPinVideo.readPublicPage(
            poster + video + """<script>{"video_download_enabled":false}</script>"""
        ))
    }
}
