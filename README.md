# Offline Video Call

A production-grade Android app for **secure, end-to-end-encrypted peer-to-peer video calling between
two nearby devices over Wi-Fi Direct — with no internet, no servers, no cloud, and no relays.**

Two phones discover each other over Wi-Fi Direct, form a direct link, exchange ephemeral keys, and
place a 720p/30fps WebRTC video call whose media and signaling are both encrypted end-to-end.

---

## Highlights

| Area | What it does |
|------|--------------|
| **Discovery** | Wi-Fi Direct peer discovery with 10s auto-refresh + manual refresh |
| **Connection** | Connect / disconnect / timeout handling with a full state machine |
| **Calling** | Outgoing ringing, full-screen incoming, accept / reject / timeout |
| **Media** | WebRTC video + audio, front/rear camera, switch camera, 720p@30fps, adaptive bitrate |
| **Controls** | Mute, camera on/off, switch camera, speaker, Bluetooth headset routing |
| **Security** | ECDH (P-256) key exchange, AES-256-GCM media-session crypto, HKDF, PFS, DTLS-SRTP |
| **Signaling** | Custom local TCP signaling, JSON protocol, **every message encrypted** |
| **Verification** | Encryption badge, session fingerprint, QR verification |
| **PiP** | Picture-in-Picture keeps the call running when minimized |
| **Audio DSP** | Echo cancellation, noise suppression, AGC, audio focus, speaker routing |

## Tech stack

Kotlin · Android SDK 35 (minSdk 26) · WebRTC · Wi-Fi Direct (`WifiP2pManager`) · CameraX-class
capture via WebRTC `Camera2Enumerator` · Coroutines + StateFlow · MVVM + Clean Architecture ·
Material Design 3 · Navigation Component · Hilt · ViewBinding.

## Requirements

- Android Studio Ladybug (2024.2.1) or newer
- Android Gradle Plugin 8.5+, Gradle 8.9
- JDK 17
- **Two physical Android devices** running Android 8.0 (API 26)+ — Wi-Fi Direct and camera/mic are
  not available on most emulators, so testing the call path requires real hardware.

## Quick start

```bash
# 1. Open the project in Android Studio (it will sync Gradle and fetch the WebRTC artifact).
# 2. Generate the Gradle wrapper if it isn't present:
gradle wrapper --gradle-version 8.9

# 3. Build a debug APK:
./gradlew assembleDebug          # macOS/Linux
gradlew.bat assembleDebug        # Windows

# 4. Install on both devices:
./gradlew installDebug
```

Then on **both** devices: open the app → grant permissions → one device taps **Connect** next to the
other → the call rings on the second device → **Accept** → you are in an encrypted video call.

See [`docs/SETUP.md`](docs/SETUP.md) and [`docs/BUILD.md`](docs/BUILD.md) for full instructions.

## Documentation

- [Architecture](docs/ARCHITECTURE.md) — layers, modules, data flow, call sequence, crypto design
- [Setup](docs/SETUP.md) — environment, dependencies, device prep
- [Build](docs/BUILD.md) — build variants, signing, ProGuard
- [Testing](docs/TESTING.md) — unit/integration tests + manual connection, call, and encryption guides

## Project layout

```
app/src/main/java/com/offlinevideocall/
├── OfflineVideoCallApp.kt          # @HiltAndroidApp + notification channel
├── di/                             # Hilt modules (repository bindings)
├── domain/                         # Pure business layer (no Android types)
│   ├── model/                      # NearbyDevice, ConnectionState, CallState, CallInfo, ...
│   ├── repository/                 # ConnectionRepository, CallRepository (interfaces)
│   └── usecase/                    # Discovery + call use cases
├── data/                           # Implementations / framework integration
│   ├── wifidirect/                 # WiFiDirectManager + BroadcastReceiver
│   ├── signaling/                  # SignalingManager + JSON message protocol
│   ├── encryption/                 # EncryptionManager (ECDH / AES-GCM / HKDF / fingerprint)
│   ├── webrtc/                     # WebRTCManager, AudioRouteManager, StatsCollector
│   ├── repository/                 # ConnectionRepositoryImpl, CallRepositoryImpl (orchestrator)
│   ├── preferences/                # DataStore (device name)
│   └── service/                    # CallForegroundService (keeps call alive in background/PiP)
├── presentation/                   # MVVM UI
│   ├── MainActivity.kt             # Nav host, PiP, central call-state navigation
│   ├── splash/  home/  outgoing/  incoming/  call/
└── util/                           # Constants, PermissionManager, extensions, QR generator
```

## Security model (short version)

- Per call, each device generates an **ephemeral** EC P-256 key pair (never persisted).
- Public keys are exchanged over the local socket; both sides run **ECDH** to get a shared secret.
- **HKDF-SHA256** stretches the secret into a 256-bit **AES-GCM** session key. A deterministic
  salt derived from both public keys means both peers compute the *same* key regardless of role.
- All signaling after the handshake is **AES-256-GCM** encrypted; WebRTC media is **DTLS-SRTP**.
- A **fingerprint** (SHA-256 of both public keys) is displayed + offered as a **QR code** so users
  can detect a man-in-the-middle.
- When the call ends, ephemeral keys are destroyed → **Perfect Forward Secrecy**.

There is no server, account, cloud, STUN/TURN, or relay anywhere in the system.

## License

Provided as a reference implementation. Review and harden before any production deployment
(see the "Production hardening" notes in `docs/ARCHITECTURE.md`).
"# no-internet-video-call" 
