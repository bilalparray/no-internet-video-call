# Build

## Build variants

| Variant | minify | shrink | id suffix | Notes |
|---------|--------|--------|-----------|-------|
| `debug` | off | off | `.debug` | Day-to-day development; installs alongside release |
| `release` | on (R8) | on | — | ProGuard/R8 with WebRTC + Hilt keep rules |

## Command line

```bash
# Debug APK
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk

# Install debug on a connected device
./gradlew installDebug

# Release APK (unsigned unless you configure signing — see below)
./gradlew assembleRelease

# Run all JVM unit tests
./gradlew testDebugUnitTest

# Run instrumented tests on a connected device/emulator
./gradlew connectedDebugAndroidTest

# Lint
./gradlew lintDebug
```

On Windows use `gradlew.bat` instead of `./gradlew`.

## Signing a release build

Add a keystore and a `signingConfig` to `app/build.gradle.kts` (kept out of source control):

```kotlin
android {
    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("KEYSTORE_PATH") ?: "release.keystore")
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
        }
    }
}
```

Then:

```bash
./gradlew assembleRelease
# or an Android App Bundle:
./gradlew bundleRelease
```

## ProGuard / R8

`app/proguard-rules.pro` keeps:
- all `org.webrtc.**` (heavy JNI + reflection),
- Hilt/Dagger + `javax.inject`,
- coroutines internals,
- the signaling/domain model classes used with JSON,
- enum `values()/valueOf()` used in `when` and parsing.

If you add new model classes that are (de)serialized, add corresponding keep rules.

## Troubleshooting

- **WebRTC artifact not found** — confirm `mavenCentral()` (and the JitPack fallback) are present in
  `settings.gradle.kts`, then adjust the `webrtc` version in `gradle/libs.versions.toml`.
- **`Duplicate class org.webrtc...`** — ensure only one WebRTC dependency is on the classpath.
- **Foreground-service type errors on Android 14** — the manifest already declares
  `connectedDevice|camera|microphone`; make sure the matching runtime permissions are granted.
