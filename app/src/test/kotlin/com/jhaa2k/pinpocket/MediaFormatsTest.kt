package com.jhaa2k.pinpocket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaFormatsTest {
    @Test fun acceptsVerifiedMp4() {
        assertEquals("video/mp4", MediaFormats.verifiedResponse("mp4", 206, "Video/MP4; x=y"))
    }
    @Test fun rejectsRedirectsAndErrorPages() {
        assertNull(MediaFormats.verifiedResponse("mp4", 302, "video/mp4"))
        assertNull(MediaFormats.verifiedResponse("mp4", 200, "text/html"))
        assertNull(MediaFormats.verifiedResponse("mp4", 403, "video/mp4"))
    }
    @Test fun classifiesSharedContent() {
        assertEquals("jpg", MediaFormats.extension("image/jpeg"))
        assertEquals("gif", MediaFormats.extension("image/gif"))
        assertNull(MediaFormats.extension("text/html"))
    }
}
