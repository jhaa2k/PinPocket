package com.jhaa2k.pinpocket

import org.junit.Assert.*
import org.junit.Test

class MediaProbeTest {
    @Test fun rejectedRangeFallsBackInTheSameAttempt() {
        for (code in listOf(400, 405, 416)) {
            val attempts = mutableListOf<Boolean>()
            val mime = MediaFormats.probe("mp4") { ranged ->
                attempts += ranged
                if (ranged) MediaFormats.Response(code, "text/html")
                else MediaFormats.Response(200, "video/mp4")
            }
            assertEquals("video/mp4", mime)
            assertEquals(listOf(true, false), attempts)
        }
    }

    @Test fun validPartialResponseIsNotRechecked() {
        val attempts = mutableListOf<Boolean>()
        assertEquals("video/webm", MediaFormats.probe("webm") { ranged ->
            attempts += ranged
            MediaFormats.Response(206, "video/webm")
        })
        assertEquals(listOf(true), attempts)
    }

    @Test fun rejectsAuthRedirectsAndTypeMismatchesWithoutRetrying() {
        for (code in listOf(200, 302, 401, 403, 404)) {
            var attempts = 0
            assertNull(MediaFormats.probe("mp4") {
                attempts++
                MediaFormats.Response(code, "text/html")
            })
            assertEquals(1, attempts)
        }
    }

    @Test fun handlesNetworkFailureWithoutEnqueueing() {
        assertNull(MediaFormats.probe("mp4") { throw java.io.IOException("offline") })
    }
}
