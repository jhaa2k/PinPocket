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
}
