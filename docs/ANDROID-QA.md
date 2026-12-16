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

### One-tap flow and compact actions

- Paste a permitted public media URL and tap Download file once. The progress bar should appear immediately; wait for one automatic queue entry. Repeat with keyboard Go and check that double-taps do not enqueue duplicates.
- Try a failed Pin resolution: leave the original input intact, show a distinct error, and never claim the file was saved. A reattempt from Downloads resolves the original Pin again.
- Leave Downloads open during a transfer: status should update and show Open file / Share on completion, without pressing Refresh.
- Try Import from phone with an MP4 and PNG; verify Open file from Downloads. Cancel the picker and verify the existing draft is retained.
- At 320dp width and large font scale, check the composer, tab row and row actions. Use TalkBack to identify icon-only actions.

- [ ] Paste and Android-share post links for Instagram, Facebook, TikTok, X, YouTube and Threads; confirm source button, bookmark and reopening. No download is queued for those post links.
- [ ] Paste a Pinterest direct media URL after a social link; confirm the source buttons disappear and Download returns without restarting.
- [ ] WhatsApp Status: choose `.Statuses`, cancel without copying, reopen and select one file. Confirm only that file appears in Downloads and the original is untouched.
- [ ] On an Android 11 device whose picker hides `.Statuses`, verify Import file still opens and saves a supported local file. Selecting any other folder must not list its files.
