package com.jhaa2k.pinpocket

import java.net.URI
import java.util.Locale

/** Recognizes post links for bookmarking and opening, never as download targets. */
object SocialLinks {
    enum class Platform(val label: String) {
        INSTAGRAM("Instagram"), FACEBOOK("Facebook"), TIKTOK("TikTok"), X("X"),
        YOUTUBE("YouTube"), THREADS("Threads")
    }
    data class Result(val uri: URI, val platform: Platform)

    private val links = Regex("""https://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val instagram = Regex("""/(?:reels?|p|tv)/[\w-]{1,120}/?""")
    private val facebook = Regex("""/(?:reel/[0-9]+|share/(?:r|v|p)/[\w-]+|[\w.-]+/videos/[0-9]+|watch)/?""")
    private val tiktok = Regex("""/@[\w.-]+/(?:video|photo)/[0-9]+/?""")
    private val short = Regex("""/[\w-]{1,128}/?""")
    private val x = Regex("""/(?:[\w]+/status|i/web/status)/[0-9]+/?""")
    private val youtube = Regex("""/(?:shorts|live)/[\w-]{11}/?""")
    private val videoId = Regex("""(?:^|&)v=[\w-]{11}(?:&|$)""")
    private val threads = Regex("""/@[\w.-]+/post/[\w-]+/?""")

    fun parse(text: String): Result? {
        if (text.length > 16_384) return null
        return links.findAll(text).take(16).firstNotNullOfOrNull {
            classify(it.value.trimEnd('.', ',', ')', ']', '}', '!', ';'))
        }
    }

    private fun classify(value: String): Result? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", true) || uri.rawUserInfo != null ||
            (uri.port != -1 && uri.port != 443)) return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val path = uri.rawPath.orEmpty()
        val platform = when (host) {
            "instagram.com", "www.instagram.com" -> Platform.INSTAGRAM.takeIf { instagram.matches(path) }
            "facebook.com", "www.facebook.com", "m.facebook.com" -> Platform.FACEBOOK.takeIf {
                facebook.matches(path) && (path.trimEnd('/') != "/watch" ||
                    Regex("""(?:^|&)v=[0-9]+(?:&|$)""").containsMatchIn(uri.rawQuery.orEmpty()))
            }
            "fb.watch" -> Platform.FACEBOOK.takeIf { short.matches(path) }
            "tiktok.com", "www.tiktok.com", "m.tiktok.com" -> Platform.TIKTOK.takeIf { tiktok.matches(path) }
            "vm.tiktok.com", "vt.tiktok.com" -> Platform.TIKTOK.takeIf { short.matches(path) }
            "x.com", "www.x.com", "twitter.com", "www.twitter.com", "mobile.twitter.com" ->
                Platform.X.takeIf { x.matches(path) }
            "youtube.com", "www.youtube.com", "m.youtube.com" -> Platform.YOUTUBE.takeIf {
                youtube.matches(path) || (path == "/watch" && videoId.containsMatchIn(uri.rawQuery.orEmpty()))
            }
            "youtu.be" -> Platform.YOUTUBE.takeIf { Regex("""/[\w-]{11}/?""").matches(path) }
            "threads.net", "www.threads.net", "threads.com", "www.threads.com" ->
                Platform.THREADS.takeIf { threads.matches(path) }
            else -> null
        } ?: return null
        return Result(uri, platform)
    }
}
