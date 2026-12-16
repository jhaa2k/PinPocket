package com.jhaa2k.pinpocket

import java.net.URI
import java.util.Locale

/** Classifies share links and explicit media URLs without fetching or scraping Pin pages. */
object PinLinks {
    enum class Kind { PIN, VIDEO, PHOTO, GIF }

    data class Result(val uri: URI, val kind: Kind, val extension: String?)

    private val url = Regex("""https://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val shortPath = Regex("""/[A-Za-z0-9_-]{1,64}/?""")
    private val pinPath = Regex("""/pin/[0-9]{1,32}(?:/sent)?/?""")
    private val mediaPath = Regex("""/[A-Za-z0-9_./-]+""")
    private val photoExts = setOf("jpg", "jpeg", "png", "webp")

    fun parse(text: String): Result? {
        if (text.length > 16_384) return null
        return url.findAll(text).take(16).firstNotNullOfOrNull { candidate ->
            classify(candidate.value.trimEnd('.', ',', ')', ']', '}', '!', ';'))
        }
    }

    internal fun classify(value: String): Result? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.rawUserInfo != null ||
            (uri.port != -1 && uri.port != 443) || uri.rawFragment != null
        ) return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val path = uri.rawPath.orEmpty()
        if ((host == "pin.it" && shortPath.matches(path)) ||
            (host in setOf("www.pinterest.com", "pinterest.com") && pinPath.matches(path))
        ) return Result(uri, Kind.PIN, null)
        if (!mediaPath.matches(path) || path.split('/').any { it == "." || it == ".." }) return null
        val ext = path.substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)
        val kind = when {
            host in setOf("v.pinimg.com", "v1.pinimg.com") && ext in setOf("mp4", "webm") -> Kind.VIDEO
            host == "i.pinimg.com" && ext in photoExts -> Kind.PHOTO
            host == "i.pinimg.com" && ext == "gif" -> Kind.GIF
            else -> return null
        }
        return Result(uri, kind, ext)
    }
}
