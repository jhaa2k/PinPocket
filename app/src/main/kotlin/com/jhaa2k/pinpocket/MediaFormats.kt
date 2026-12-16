package com.jhaa2k.pinpocket

internal object MediaFormats {
    private val byExtension = mapOf(
        "mp4" to "video/mp4",
        "webm" to "video/webm",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
    )
    fun mime(extension: String?): String? = byExtension[extension?.lowercase()]
    fun extension(mime: String?): String? = byExtension.entries.firstOrNull { it.value == mime }?.key
    fun verifiedResponse(extension: String?, status: Int, header: String?): String? {
        val type = header?.substringBefore(';')?.trim()?.lowercase()
        return type?.takeIf { status in 200..299 && it == mime(extension) }
    }
    internal data class Response(val status: Int, val mime: String?)

    // Some CDNs reject a byte-range probe even though the regular file is public.
    // Retry just the metadata request, never an authentication error or a redirect.
    internal fun probe(extension: String?, request: (Boolean) -> Response): String? {
        if (mime(extension) == null) return null
        return try {
            val first = request(true)
            val response = if (first.status in setOf(400, 405, 416)) request(false) else first
            verifiedResponse(extension, response.status, response.mime)
        } catch (_: java.io.IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }
}
