# Android smoke test

1. Install the CI preview on Android 10+. Debug signing may differ from a previous build. Do not uninstall with data you need.
2. Paste an eligible public Pinterest video link on Home. Verify automatic lookup and card, Play preview and no queue entry until Download file is tapped. Confirm repeated taps do not queue duplicates.
3. Test valid direct Pinterest JPEG, GIF and MP4 links. Image and GIF previews show a still; play MP4 before downloading. Denied or unsupported links must not expose a Download button.
4. Paste a second link before the first completes. The old result must not replace the current preview. Repeat via Android Share, after rotation, and while switching tabs.
5. In airplane mode check an unavailable link shows Try again. Check a Pinterest post requiring login has Open Pin and Save Pin link, but no Download file.
6. Verify YouTube, Instagram and other recognized post links only open or bookmark. Check no device import button and that PinPocket does not appear as an image/video share target.
7. Check previously saved and previously imported files remain in Downloads and preview/share correctly. Retry a failed Pinterest download and ensure it goes back to preview.
8. Check dark/light themes, TalkBack focus order, 150% text, 320dp width, and that Android 15 system bars don't overlap controls.

9. On a valid Pin with a slow or unavailable poster, confirm Play preview and Download file are available as soon as the video response is verified. First tap should open Downloads with one queue entry; if a remote file was removed after preview, the row should show the reason and offer a fresh lookup.
