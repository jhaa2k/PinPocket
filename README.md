# PinPocket for Android

**Keep the Pin. Save the file when it's available.**

PinPocket is an independent Android app for collecting Pinterest links and saving supported media files locally. It's not affiliated with Pinterest.

## What it does

- Paste a Pinterest link or share it from Android. PinPocket checks the link automatically and shows an available image or video preview. Tap **Download file** to save; previewing does not add a download.
- Download a supported direct video, photo or GIF link you have permission to save.
- Keep a regular Pin in your library and reopen it in Pinterest when you want.
- Open and share previously saved files from Downloads, without an account or backend. New device imports are disabled.

**Pin link ≠ media link.** A `pin.it` or Pinterest page is not itself a file. If a public Pin does not advertise an unambiguous direct video, or opens a login page, no file is downloaded. You can still save the link separately. The app does not sign in or fetch protected streams. [Pinterest's download help](https://help.pinterest.com/en/article/download-an-image) describes limits.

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

No account, telemetry, or ad SDK. Saved link history stays on your device. Network traffic is needed for previews, downloads and visiting Pinterest. Use links or files you have permission to download.

### Social links and previews

Pinterest is the only network download source. Links from YouTube, Instagram, Facebook, TikTok, X and Threads can be opened or bookmarked, but PinPocket offers no download action for them.

Use **Downloads → Preview** for saved images and compatible videos. Existing saved files are not deleted.
