# Physics Practical Lab — Android WebView App

Android wrapper that automatically loads the bundled `Physics Practical Lab` HTML application (`app/src/main/assets/index.html`) inside a hardened, full-screen `WebView`.

## Key Features
- **Auto-loads offline on launch** via `WebViewAssetLoader` (`https://appassets.androidplatform.net/assets/index.html`), keeping `window.isSecureContext === true` so `localStorage`, `sessionStorage`, and clipboard APIs work reliably without enabling `file://` access.
- **Native Print Support**: Redirects `window.print()` to Android's `PrintManager` so users can print or save experiment reports as PDF.
- **CSV Export Support**: Intercepts `blob:` `<a download>` exports and saves CSV files straight to the device's `Downloads` folder (`MediaStore` on Android 10+, public Downloads on Android 7–9) with a Toast confirmation.
- **Live Theme & Edge-to-Edge Sync**: Pads content cleanly around status bar, navigation bar, camera cutouts, and soft keyboard insets, and automatically matches system bar icon colors to the lab's light/dark toggle.
- **Smart Back Navigation**: Closes the in-page experiments drawer dialog before stepping back or exiting.
- **Optional 3D & Logo**: Has `INTERNET` permission so Three.js 3D apparatus views and the COMSATS logo load when online, falling back seamlessly to built-in 2D interactive simulations when offline.
- **Adaptive Launcher Icon**: Matches the pendulum icon in the web app, including legacy PNG icons for Android 7.0–7.1 and Android 13+ monochrome support.

## Project Details
- **Application ID**: `edu.comsats.physicslab`
- **Min SDK**: 24 (Android 7.0)
- **Target / Compile SDK**: 35 (Android 15)
- **Main entry**: `app/src/main/java/edu/comsats/physicslab/MainActivity.kt`
- **Bundled web app**: `app/src/main/assets/index.html`

## Updating the Web App
Replace `app/src/main/assets/index.html` with a newer version of the single-file HTML page and rebuild.

## Building & Installing
```bash
# Debug APK
gradle assembleDebug

# Install onto a connected device or emulator
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Release APK (add signingConfig in app/build.gradle.kts before publishing)
gradle assembleRelease
```
