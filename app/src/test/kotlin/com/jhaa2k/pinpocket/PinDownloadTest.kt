package com.jhaa2k.pinpocket

import org.junit.Assert.*
import org.junit.Test

class PinDownloadTest {
    private val pin = "https://pin.it/2w1VqkSBK"
    private val video = requireNotNull(PinLinks.parse("https://v.pinimg.com/videos/a.mp4"))
    private val poster = requireNotNull(PinLinks.parse("https://i.pinimg.com/originals/a.jpg"))

    @Test fun pastedAndSharedLinksVerifyOnlyTheVideoOnce() {
        for (input in listOf(pin, "Found this Pin!\n$pin")) {
            var lookups = 0
            var verifications = 0
            val result = PinDownload.resolve(requireNotNull(PinLinks.parse(input)), {
                assertEquals(pin, it.uri.toString())
                lookups++
                PublicPinVideo.Result.File(video, poster)
            }) {
                assertEquals(video, it)
                verifications++
                VerifiedMedia.probe(it) { MediaFormats.Response(206, "video/mp4") }
            } as PinDownload.Result.Ready
            assertEquals(1, lookups)
            assertEquals(1, verifications)
            assertEquals(pin, result.sourcePin)
            assertEquals(video, result.media.file)
        }
    }

    @Test fun restrictedOrPosterOnlyPinsNeverQueueFiles() {
        val source = requireNotNull(PinLinks.parse(pin))
        for (response in listOf(PublicPinVideo.Result.LoginRequired, PublicPinVideo.Result.AccessDenied,
                PublicPinVideo.Result.DownloadsDisabled, PublicPinVideo.Result.PosterOnly(poster))) {
            val result = PinDownload.resolve(source, { response }) { error("No media request expected") }
            assertTrue(result is PinDownload.Result.Unavailable)
        }
    }

    @Test fun directVideoSkipsPinLookupAndRejectedMediaCannotQueue() {
        val ready = PinDownload.resolve(video, { error("No Pin lookup expected") }) {
            VerifiedMedia.probe(it) { MediaFormats.Response(200, "video/mp4") }
        }
        assertNull((ready as PinDownload.Result.Ready).sourcePin)
        assertTrue(PinDownload.resolve(video, { error("No Pin lookup expected") }) { null }
            is PinDownload.Result.Unavailable)
    }
}
