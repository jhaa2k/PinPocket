package com.jhaa2k.pinpocket

/** A public CDN file that passed the preview's status and media-type check. */
internal class VerifiedMedia private constructor(val file: PinLinks.Result, val mime: String) {
    val url: String get() = file.uri.toString()

    companion object {
        fun probe(file: PinLinks.Result, request: (Boolean) -> MediaFormats.Response): VerifiedMedia? {
            if (PinLinks.classify(file.uri.toString()) != file) return null
            val mime = MediaFormats.probe(file.extension, request) ?: return null
            return VerifiedMedia(file, mime)
        }
    }
}
