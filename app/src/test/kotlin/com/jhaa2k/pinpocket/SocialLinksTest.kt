package com.jhaa2k.pinpocket

import org.junit.Assert.*
import org.junit.Test

class SocialLinksTest {
    @Test fun recognizesSharedPosts() {
        mapOf(
            "https://www.instagram.com/reel/ABC_91/?igsh=foo" to SocialLinks.Platform.INSTAGRAM,
            "https://www.facebook.com/share/r/ABC123/" to SocialLinks.Platform.FACEBOOK,
            "https://www.facebook.com/watch/?v=123" to SocialLinks.Platform.FACEBOOK,
            "https://vm.tiktok.com/ABC123/" to SocialLinks.Platform.TIKTOK,
            "https://x.com/example/status/12345" to SocialLinks.Platform.X,
            "https://youtu.be/AbCd1234EFG" to SocialLinks.Platform.YOUTUBE,
            "https://www.youtube.com/shorts/AbCd1234EFG" to SocialLinks.Platform.YOUTUBE,
            "https://www.threads.com/@example/post/ABC123" to SocialLinks.Platform.THREADS
        ).forEach { (url, platform) ->
            assertEquals(platform, SocialLinks.parse("Check this: $url")?.platform)
            assertNull(PinLinks.parse(url))
        }
    }

    @Test fun rejectsUntrustedHostsCredentialsAndNonPostPages() {
        listOf(
            "https://www.instagram.com.evil.test/reel/ABC",
            "https://user@www.instagram.com/reel/ABC",
            "https://www.instagram.com:9443/reel/ABC",
            "http://www.instagram.com/reel/ABC",
            "https://www.instagram.com/accounts/login/",
            "https://www.facebook.com/watch/?redirect=123",
            "https://youtube.com/watch?list=123",
            "https://x.com/home",
            "https://www.instagram.com/reel/ABC%2f.."
        ).forEach { assertNull(it, SocialLinks.parse(it)) }
    }
}
