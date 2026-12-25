# Threads - Clean Copied Share Link

A Tampermonkey userscript that resolves shortened Threads share links copied via **Share → Copy link** (`https://www.threads.com/share/...`), strips profile-linking tracking parameters (`xmt` and `slof`), and writes the clean post URL (`https://www.threads.com/@user/post/...`) directly to your clipboard.

## Install

1. Install [Tampermonkey](https://www.tampermonkey.net/).
2. Click the direct install link:
   **[Install `threads-clean-share-link.user.js`](https://raw.githubusercontent.com/chilapho/threads-clean-share-link/main/threads-clean-share-link.user.js)**
3. Confirm installation in Tampermonkey.

## How it works

1. Intercepts clipboard copy methods on `threads.com` and `threads.net` (`navigator.clipboard.writeText`, `navigator.clipboard.write`, `DataTransfer.prototype.setData`, and `document.execCommand('copy')`), while leaving non-link copies (such as copying an image) untouched.
2. Detects `/share/` (and `/t/`) redirect URLs and resolves them via `GM_xmlhttpRequest` (trying a single-hop manual `Location` header read first, with `HEAD` and `GET` fallbacks).
3. Strips `xmt` and `slof` query parameters from the resolved URL.
4. Writes the clean post URL to the clipboard via `GM_setClipboard` and caches resolved links in memory so re-copies are instant.

## Android App (Share Sheet)

For the native Threads Android app, download `threads-clean-share-link.apk` from [GitHub Releases](https://github.com/chilapho/threads-clean-share-link/releases/latest) and install it.

1. In the Threads app, tap **Share → More / Share via… → Clean Threads Link**.
2. The app resolves the `/share/` redirect in the background, strips `xmt` and `slof`, copies the clean URL to your clipboard, and shows a brief toast.
3. You can also open **Clean Threads Link** directly and tap **Clean Link from Clipboard** to clean a Threads link already in your clipboard.

### Building from source

**Prerequisites:**
- JDK 17
- Android SDK (API 35, with `ANDROID_HOME` configured)
- Gradle 8.10+ (or Android Studio)

Run unit tests and build the debug APK:

```bash
cd android
gradle testDebugUnitTest assembleDebug
```

The built APK will be at `android/app/build/outputs/apk/debug/app-debug.apk`.

To install it directly on a connected device via ADB:

```bash
adb install android/app/build/outputs/apk/debug/app-debug.apk
```

**CI builds:** Pushing to `main` builds and uploads the APK as a GitHub Actions artifact via `.github/workflows/android-build.yml`. Pushing a `v*` tag also publishes a GitHub Release with `threads-clean-share-link.apk` attached.

## License

[MIT](LICENSE)
