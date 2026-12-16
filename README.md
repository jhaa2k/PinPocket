# PinPocket (Flutter preview)

Paste a Pinterest link or share one to PinPocket on Android. If the source makes a compatible video available, save it to the PinPocket gallery album. No account inside the app. Only save media you have permission to download.

## Android build

GitHub Actions builds and verifies a debug-signed APK from main. Get `PinPocket-Flutter-preview` from the run's Artifacts section and extract the APK. This preview uses a separate application ID (`com.pinsave.pinsave`); it does not overwrite the prior native PinPocket installation.

For a local build with Flutter 3.32.8, Android SDK, JDK 17 and Python 3:

    bash setup.sh
    flutter analyze
    flutter build apk --debug

Some Pinterest links do not expose a video to signed-out clients. A public share link alone does not guarantee a downloadable file.
