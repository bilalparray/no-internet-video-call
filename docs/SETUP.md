# Setup

## 1. Tooling

| Tool | Version |
|------|---------|
| Android Studio | Ladybug 2024.2.1+ |
| JDK | 17 (bundled with Android Studio is fine) |
| Android Gradle Plugin | 8.5.2 |
| Gradle | 8.9 |
| Kotlin | 2.0.20 |
| compileSdk / targetSdk | 35 |
| minSdk | 26 (Android 8.0) |

## 2. Get the code into Android Studio

1. `File ▸ Open` and select the project root (the folder containing `settings.gradle.kts`).
2. Let Gradle sync. It will download all dependencies, including the WebRTC artifact
   `io.github.webrtc-sdk:android` from Maven Central.

If you cloned without a Gradle wrapper JAR, generate it once:

```bash
gradle wrapper --gradle-version 8.9
```

(Android Studio also offers to create the wrapper automatically.)

## 3. Dependencies of note

- **WebRTC**: `io.github.webrtc-sdk:android` — a maintained pre-built Google WebRTC for Android.
  If your environment requires a different distribution, change the `webrtc` version in
  `gradle/libs.versions.toml`; the API used here (`PeerConnectionFactory`, `Camera2Enumerator`,
  `SurfaceViewRenderer`, `JavaAudioDeviceModule`, DTLS-SRTP) is stable across recent builds.
- **Hilt**, **Navigation SafeArgs**, **DataStore**, **ZXing core** (QR), **Material 3**.

## 4. Permissions

The app requests these at runtime (handled on the splash screen with a rationale + settings flow):

- `CAMERA`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`
- `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `ACCESS_NETWORK_STATE`, `CHANGE_NETWORK_STATE`
- `NEARBY_WIFI_DEVICES` (Android 13+) **or** `ACCESS_FINE_LOCATION` (Android 12 and below — required
  for Wi-Fi Direct discovery)
- `BLUETOOTH_CONNECT` (Android 12+) for headset routing
- `POST_NOTIFICATIONS` (Android 13+) for the ongoing-call notification
- `FOREGROUND_SERVICE` (+ typed variants) for the call service

## 5. Device preparation (critical)

Wi-Fi Direct, camera, and microphone are effectively unavailable on standard emulators, so the call
path **must be tested on two physical devices**:

1. Install the app on **two** Android 8.0+ phones.
2. Enable **Wi-Fi** on both (they do **not** need to be on the same network and need **no** internet).
3. Keep the devices within a few meters.
4. Grant all permissions when prompted.

You're ready to build — see [`BUILD.md`](BUILD.md) — and test — see [`TESTING.md`](TESTING.md).
