package com.jhaa2k.pinpocket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinPosterTest {
    @Test fun readsOnlyClearlyAdvertisedPinterestPhoto() {
        val photo = "https://i.pinimg.com/736x/a/b/c.jpg"
        assertEquals(photo, PublicPinVideo.advertisedPoster(
            """<meta property="og:image" content="$photo"><meta property="og:image:secure_url" content="$photo">"""
        )?.uri?.toString())
        assertNull(PublicPinVideo.advertisedPoster(
            """<meta property="og:image" content="https://i.pinimg.com.evil.test/a.jpg">"""
        ))
    }

    @Test fun rejectsConflictingPosters() {
        assertNull(PublicPinVideo.advertisedPoster(
            """<meta property="og:image" content="https://i.pinimg.com/a.jpg"><meta property="og:image" content="https://i.pinimg.com/b.jpg">"""
        ))
    }
}
