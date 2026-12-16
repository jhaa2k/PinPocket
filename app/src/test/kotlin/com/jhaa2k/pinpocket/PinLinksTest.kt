package com.jhaa2k.pinpocket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinLinksTest {
    @Test fun shareTextIsClassifiedAsPinNotVideoFile() {
        val link = "https://pin.it/AbcTest123"
        val result = PinLinks.parse("Take a look! ($link)")
        assertEquals(PinLinks.Kind.PIN, result?.kind)
        assertEquals(link, result?.uri.toString())
        assertNull(result?.extension)
        assertEquals(PinLinks.Kind.PIN, PinLinks.parse("https://www.pinterest.com/pin/12345/")?.kind)
    }

    @Test fun knownDirectFormatsAreRecognized() {
        assertEquals(PinLinks.Kind.VIDEO, PinLinks.parse("https://v.pinimg.com/videos/clip.MP4?foo=bar")?.kind)
        assertEquals(PinLinks.Kind.PHOTO, PinLinks.parse("https://i.pinimg.com/photos/test.webp")?.kind)
        assertEquals(PinLinks.Kind.GIF, PinLinks.parse("https://i.pinimg.com/photos/test.gif")?.kind)
    }

    @Test fun unsupportedAndDeceptiveUrlsAreRejected() {
        listOf(
            "http://i.pinimg.com/photo.png",
            "https://i.pinimg.com.evil.test/photo.png",
            "https://evil.test@i.pinimg.com/photo.png",
            "https://v.pinimg.com:8443/clip.mp4",
            "https://v.pinimg.com/playlist.m3u8",
            "https://www.pinterest.com/user/board/",
            "https://i.pinimg.com/../../x.png",
            "https://i.pinimg.com/x.mp4",
            "https://v.pinimg.com/x.mp4#anything",
            "https://v.pinimg.com/malformed%/x.mp4",
        ).forEach { assertNull(it, PinLinks.parse(it)) }
    }
}
