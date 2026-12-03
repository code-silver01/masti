# QuickKahoot

Ultra-fast Android screen-capture quiz assistant built with Kotlin, Jetpack Compose, Android `MediaProjection`, Google ML Kit on-device OCR, and low-latency AI inference.

## Requirements
- Android 13+ (API 33+)
- No root access required
- No PC connection required after installation

## Build Instructions

### Prerequisites
- JDK 17+ (e.g., Android Studio JBR)
- Android SDK (API 36 platform + build-tools 35+)

### Build APKs from Command Line
```powershell
# Windows (PowerShell)
.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
```

```bash
# macOS / Linux
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

Output APKs:
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Release APK: `app/build/outputs/apk/release/app-release.apk`

## Usage
1. Install the APK on your Android 13+ phone.
2. Open **QuickKahoot**, select your AI provider (**Gemini API** with `gemini-2.5-flash-lite` or **OpenAI-Compatible** such as Groq), enter your API key, and tap **Save Configuration**.
3. Tap **Start Capture** and grant:
   - Display over other apps (`SYSTEM_ALERT_WINDOW`)
   - Notifications (`POST_NOTIFICATIONS`)
   - Screen capture (`MediaProjection`)
4. Open Kahoot. A small floating bolt button stays on screen.
5. Tap the floating button on any question to display the dark floating overlay with:
   ```
   CORRECT ANSWER

   [Answer text]
   ```
6. Tap the answer overlay to dismiss it, or return to QuickKahoot / the notification to tap **Stop Capture**.
