package com.jhaa2k.pinpocket

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/** Looks only at publicly advertised video files. Does not use an account or WebView. */
internal object PublicPinVideo {
    sealed interface Result {
        data class File(val link: PinLinks.Result, val poster: PinLinks.Result? = null) : Result
        data class PosterOnly(val poster: PinLinks.Result) : Result
        data object DownloadsDisabled : Result
        data object LoginRequired : Result
        data object AccessDenied : Result
        data object Removed : Result
        data object TemporarilyUnavailable : Result
        data object NotAvailable : Result
        data object NetworkError : Result
    }

    private val webHosts = setOf("www.pinterest.com", "pinterest.com")
    private val pinPath = Regex("""/pin/([0-9]{1,32})(?:/sent)?/?""")
    private val shortPath = Regex("""/[A-Za-z0-9_-]{1,64}/?""")
    private val redirectPath = Regex("""/url_shortener/[A-Za-z0-9_-]{1,64}/redirect/?""")
    private val meta = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val attribute = Regex("""([a-zA-Z_:][a-zA-Z0-9_:\-]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>]+))""")
    private val explicitOptOut = Regex("""["'](?:is_video_download_enabled|video_download_enabled|allow_video_download|isVideoDownloadEnabled|videoDownloadEnabled|allowVideoDownload)["']\s*:\s*false\b""", RegexOption.IGNORE_CASE)
    private val jsonLd = Regex("""<script\b([^>]{0,2048})>([\s\S]{0,131072}?)</script\s*>""", RegexOption.IGNORE_CASE)
    private val jsonLdType = Regex("""\btype\s*=\s*["']application/ld\+json["']""", RegexOption.IGNORE_CASE)
    private val videoObject = Regex("\"@type\"\\s*:\\s*\"VideoObject\"")
    private val videoContent = Regex("\"contentUrl\"\\s*:\\s*\"([^\"]{1,2048})\"")
    private val videoKeys = setOf("og:video:secure_url", "og:video:url", "og:video")
    // Pinterest can return a sign-in redirect inside an HTTP 200 page. Do not execute it.
    private val authGate = Regex("""window\.__PWS_REDIRECT_PENDING__\s*=\s*["']auth_gate["']""")
    private val redirects = setOf(301, 302, 303, 307, 308)
    private const val maxBytes = 2 * 1024 * 1024

    internal fun expectedRoute(uri: URI): Boolean {
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.rawUserInfo != null ||
            (uri.port != -1 && uri.port != 443) || uri.rawFragment != null) return false
        val path = uri.rawPath.orEmpty()
        return when (uri.host?.lowercase(Locale.ROOT)) {
            "pin.it" -> shortPath.matches(path)
            "api.pinterest.com" -> redirectPath.matches(path)
            in webHosts -> pinPath.matches(path)
            else -> false
        }
    }

    private fun isLogin(uri: URI): Boolean =
        uri.scheme.equals("https", ignoreCase = true) &&
            uri.host?.lowercase(Locale.ROOT) in webHosts &&
            uri.rawPath.orEmpty().trimEnd('/') in setOf("/login", "/signup")

    // Strip share-only tracking and query data, not authentication requirements.
    internal fun canonicalPin(uri: URI): URI? {
        if (!expectedRoute(uri) || uri.host?.lowercase(Locale.ROOT) !in webHosts) return null
        val id = pinPath.matchEntire(uri.rawPath.orEmpty())?.groupValues?.get(1) ?: return null
        return URI("https://www.pinterest.com/pin/$id/")
    }

    internal fun publicPinFromLogin(uri: URI): URI? {
        if (!isLogin(uri) || uri.rawUserInfo != null || (uri.port != -1 && uri.port != 443)) return null
        val raw = uri.rawQuery?.split('&')?.singleOrNull { it.startsWith("next=") } ?: return null
        if (raw.length > 1500) return null
        val target = runCatching {
            URI(URLDecoder.decode(raw.substringAfter('='), "UTF-8"))
        }.getOrNull() ?: return null
        if (target.isAbsolute || target.rawAuthority != null ||
            !pinPath.matches(target.rawPath.orEmpty())) return null
        return canonicalPin(URI("https://www.pinterest.com").resolve(target))
    }

    internal fun advertisedVideo(html: String): PinLinks.Result? {
        if (html.length > maxBytes || explicitOptOut.containsMatchIn(html)) return null
        val links = meta.findAll(html).mapNotNull { tag ->
            val attrs = attribute.findAll(tag.value).associate { match ->
                match.groupValues[1].lowercase(Locale.ROOT) to
                    match.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty()
            }
            val key = (attrs["property"] ?: attrs["name"])?.lowercase(Locale.ROOT)
            if (key !in videoKeys) return@mapNotNull null
            val value = attrs["content"]?.trim()?.replace("&amp;", "&", ignoreCase = true)
                ?.replace("&#38;", "&") ?: return@mapNotNull null
            PinLinks.classify(value)?.takeIf { it.kind == PinLinks.Kind.VIDEO }
        }.distinctBy { it.uri }.take(2).toList()
        // Multiple distinct videos do not tell us which file belongs to the requested Pin.
        if (links.isNotEmpty()) return links.singleOrNull()
        // Search declared VideoObject content URLs only, not arbitrary URLs or manifests.
        return jsonLd.findAll(html).filter { jsonLdType.containsMatchIn(it.groupValues[1]) }
            .map { it.groupValues[2] }
            .filter { videoObject.containsMatchIn(it) }
            .flatMap { videoContent.findAll(it) }
            .mapNotNull { PinLinks.classify(it.groupValues[1].replace("\\/", "/")) }
            .filter { it.kind == PinLinks.Kind.VIDEO }
            .distinctBy { it.uri }.take(2).toList().singleOrNull()
    }

    internal fun advertisedPoster(html: String): PinLinks.Result? {
        if (html.length > maxBytes) return null
        return meta.findAll(html).mapNotNull { tag ->
            val attrs = attribute.findAll(tag.value).associate { match ->
                match.groupValues[1].lowercase(Locale.ROOT) to
                    match.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty()
            }
            val key = (attrs["property"] ?: attrs["name"])?.lowercase(Locale.ROOT)
            if (key !in setOf("og:image", "og:image:url", "og:image:secure_url")) return@mapNotNull null
            attrs["content"]?.trim()?.replace("&amp;", "&", ignoreCase = true)?.let(PinLinks::classify)
                ?.takeIf { it.kind == PinLinks.Kind.PHOTO }
        }.distinctBy { it.uri }.take(2).toList().singleOrNull()
    }

    internal fun readPublicPage(html: String, afterLoginRedirect: Boolean = false): Result {
        if (authGate.containsMatchIn(html)) return Result.LoginRequired
        if (explicitOptOut.containsMatchIn(html)) return Result.DownloadsDisabled
        val file = advertisedVideo(html)
        val poster = advertisedPoster(html)
        return when {
            file != null -> Result.File(file, poster)
            afterLoginRedirect -> Result.LoginRequired
            poster != null -> Result.PosterOnly(poster)
            else -> Result.NotAvailable
        }
    }

    fun lookup(link: PinLinks.Result): Result {
        if (link.kind != PinLinks.Kind.PIN || !expectedRoute(link.uri)) return Result.NotAvailable
        return try {
            fetch(link.uri)
        } catch (_: java.io.IOException) {
            Result.NetworkError
        } catch (_: IllegalArgumentException) {
            Result.NotAvailable
        }
    }

    private fun fetch(start: URI): Result {
        var next = canonicalPin(start) ?: start
        val seen = mutableSetOf<URI>()
        var afterLoginRedirect = false
        repeat(7) {
            if (isLogin(next)) {
                afterLoginRedirect = true
                val publicPin = publicPinFromLogin(next) ?: return Result.LoginRequired
                if (publicPin in seen) return Result.LoginRequired
                next = publicPin
            }
            next = canonicalPin(next) ?: next
            if (!expectedRoute(next) || !seen.add(next)) return Result.NotAvailable

            val connection = next.toURL().openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 5_000
                connection.readTimeout = 5_000
                connection.setRequestProperty("Accept", "text/html,application/xhtml+xml")
                val status = connection.responseCode
                if (status in redirects) {
                    val location = connection.getHeaderField("Location") ?: return Result.NotAvailable
                    next = next.resolve(location)
                    return@repeat
                }
                when (status) {
                    401 -> return Result.LoginRequired
                    403 -> return Result.AccessDenied
                    404, 410 -> return Result.Removed
                    408, 429, in 500..599 -> return Result.TemporarilyUnavailable
                }
                if (status != 200 || next.host?.lowercase(Locale.ROOT) !in webHosts ||
                    !connection.contentType.orEmpty().contains("text/html", ignoreCase = true)
                ) return Result.NotAvailable

                val bytes = ByteArrayOutputStream()
                connection.inputStream.use { from ->
                    val buffer = ByteArray(8192)
                    while (bytes.size() < maxBytes) {
                        if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
                        val count = from.read(buffer, 0, minOf(buffer.size, maxBytes - bytes.size()))
                        if (count <= 0) break
                        bytes.write(buffer, 0, count)
                    }
                }
                return readPublicPage(bytes.toString(Charsets.UTF_8.name()), afterLoginRedirect)
            } finally {
                connection.disconnect()
            }
        }
        return Result.NotAvailable
    }
}
