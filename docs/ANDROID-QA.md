# Android smoke test

Use an Android 11 device or emulator. The app requires Android 10 or later.

1. Install `PinPocket-preview.apk` from the Android CI artifact. A preview is debug-signed, not production-signed.
2. Launch in airplane mode and verify the Home, Downloads, Library, and Settings tabs open. Toggle the theme and reopen the app.
3. Paste a Pinterest Pin page or send one from the Android share sheet. Check the link, save it, and reopen it from Library. Confirm it does not claim to be a video file.
4. Test with a known downloadable direct Pinterest CDN media URL for content you own or have permission to download. Verify downloaded file bytes play or open, duplicate taps do not start another active download, and an unsupported or expired URL shows an error.
5. Share a JPEG or MP4 file from Files or Gallery into PinPocket, save it, then check that it opens and can be shared from Downloads.
6. Try cancelling a download; retry a failed one; remove a test bookmark and file using their confirmations.
7. On Android 15, check that system bars and the keyboard never cover the navigation or link input. Test TalkBack, 150% text, and landscape.

A successful test of step 3 is not evidence that step 4 works with the same Pin URL.
