# PinPocket for Android

**Keep the Pin. Save the file when it's available.**

PinPocket is an independent Android app for collecting Pinterest links and saving supported media files locally. It's not affiliated with Pinterest.

## What it does

- Paste a Pinterest link (or send it from Android Share) and tap **Download file**. PinPocket checks for a direct video advertised by the public Pin.
- Download a supported direct video, photo or GIF link you have permission to save.
- Keep a regular Pin in your library and reopen it in Pinterest when you want.
- Import supported images and videos shared from other apps and reopen or share your local files without an account or backend.

**Pin link ≠ media link.** A `pin.it` or Pinterest page is not itself a file. If a public Pin does not advertise an unambiguous direct video, or opens a login page, no file is downloaded. You can still save the link separately. The app does not sign in or fetch protected streams. If Pinterest offers a download for a Pin, use its download option, then share the resulting file to PinPocket. [Pinterest's download help](https://help.pinterest.com/en/article/download-an-image) describes limits.

## Build

Native Android, Kotlin, min API 29 (Android 10). Use JDK 17, Android SDK 35, and Gradle 8.9.

```sh
gradle --no-daemon testDebugUnitTest lintDebug assembleDebug
```

The Android CI workflow exports `PinPocket-preview.apk` as an artifact. Development previews use a debug key and don't update a permanently signed production build.

## Release

Use **Android signed candidate** from `main` with the `android-production` environment. Configure a separate PinPocket PKCS#12 keystore and set the four environment secrets: `ANDROID_KEYSTORE_B64`, `ANDROID_STORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`. Set `ANDROID_CERT_SHA256` as an environment variable to the signing certificate's SHA-256 fingerprint. Never commit the keystore, export its contents in build logs, or share its passwords. Keep an encrypted backup of the same key and increase `versionCode` for updates.

The workflow verifies the certificate and uploads `PinPocket-universal.apk` and its SHA-256 checksum. It does not publish automatically. Test the package on a real Android device before uploading the same APK to Releases.

## Privacy

No account, telemetry, or ad SDK. Saved link history stays on your device. Network traffic is needed for direct downloads and visiting Pinterest. Use links or files you have permission to download.

### Social links and local status files

Paste a Reel or share a post from Instagram, Facebook, TikTok, X, YouTube or Threads. PinPocket detects the platform and offers **Open original** and **Save link**, not a promise of a downloadable file. Pinterest file downloads still use the supported public-media flow. For other platforms, use their built-in download option if available, then **Import from phone**.

**WhatsApp Status** opens Android’s read-only folder picker. Choose the local `.Statuses` folder if your picker exposes it, then select one image or video to save to Downloads. No background scans, broad storage access, or persistent folder grants. If your device hides the folder, import a copy shared by the sender instead.
