package com.jhaa2k.pinpocket

import org.junit.Assert.*
import org.junit.Test

class VerifiedMediaTest {
    private val video = PinLinks.classify("https://v.pinimg.com/videos/example.mp4")!!

    @Test fun approvedPreviewSuppliesDownloadDetailsWithoutAnotherProbe() {
        var requests = 0
        val media = VerifiedMedia.probe(video) {
            requests++
            assertTrue(it)
            MediaFormats.Response(206, "video/mp4")
        }!!
        assertEquals(video.uri.toString(), media.url)
        assertEquals("video/mp4", media.mime)
        assertEquals("mp4", media.file.extension)
        assertEquals(1, requests)
    }

    @Test fun authenticationRedirectsAndNonMediaAreNotDownloadable() {
        for (response in listOf(MediaFormats.Response(403, "video/mp4"),
            MediaFormats.Response(200, "text/html"), MediaFormats.Response(302, "video/mp4"))) {
            assertNull(VerifiedMedia.probe(video) { response })
        }
    }

    @Test fun linkOutsideTheApprovedCdnDoesNotMakeARequest() {
        val wrong = video.copy(uri = java.net.URI("https://example.org/video.mp4"))
        assertNull(VerifiedMedia.probe(wrong) { error("Unapproved host must not be contacted") })
    }
}
