package com.jhaa2k.pinpocket

/** Resolves only an explicitly requested download. Never opens a web view or fetches a poster. */
internal object PinDownload {
    sealed interface Result {
        data class Ready(val media: VerifiedMedia, val sourcePin: String?) : Result
        data class Unavailable(val message: String) : Result
    }

    fun resolve(
        source: PinLinks.Result,
        lookup: (PinLinks.Result) -> PublicPinVideo.Result = PublicPinVideo::lookup,
        verify: (PinLinks.Result) -> VerifiedMedia?,
    ): Result {
        val isPin = source.kind == PinLinks.Kind.PIN
        val file = if (isPin) {
            when (val pin = lookup(source)) {
                is PublicPinVideo.Result.File -> pin.link
                PublicPinVideo.Result.LoginRequired, PublicPinVideo.Result.AccessDenied ->
                    return Result.Unavailable("Pinterest didn’t publish a file this app can download for this Pin.")
                PublicPinVideo.Result.DownloadsDisabled ->
                    return Result.Unavailable("Downloads are turned off for this Pin.")
                PublicPinVideo.Result.Removed ->
                    return Result.Unavailable("This Pin is unavailable. Check the link.")
                PublicPinVideo.Result.TemporarilyUnavailable, PublicPinVideo.Result.NetworkError ->
                    return Result.Unavailable("Couldn’t reach Pinterest. Try again.")
                is PublicPinVideo.Result.PosterOnly, PublicPinVideo.Result.NotAvailable ->
                    return Result.Unavailable("No downloadable video file was found for this Pin.")
            }
        } else source
        if (Thread.currentThread().isInterrupted) return Result.Unavailable("Download cancelled.")
        val media = verify(file) ?: return Result.Unavailable("Couldn’t verify the file. Try again.")
        return Result.Ready(media, source.uri.toString().takeIf { isPin })
    }
}
