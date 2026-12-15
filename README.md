# SmartWebBrowser (Native Android)

Native Android (Kotlin) browser, WebApp workspace, floating Dock/Recents, Mouse/Trackpad overlay, Smart Note, and Encrypted DNS (DoH) / Proxy / 1.1.1.1 integration.

## Build APK from GitHub Actions
1. Push to `main` (or trigger **Build Android APK** under the GitHub **Actions** tab via `workflow_dispatch`).
2. Download **SmartWebBrowser-Debug-APK** (`app-debug.apk`) or **SmartWebBrowser-Release-APK** (`app-release.apk`) from the workflow run artifacts.

## Build APK Locally
```bash
./gradlew assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`.