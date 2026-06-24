# Architecture

## Overview

The app follows **Clean Architecture + MVVM** with a single-Activity, multi-Fragment UI driven by
the Navigation Component. Dependencies flow inward: `presentation → domain ← data`. The domain
layer is pure Kotlin (no Android types), so business rules are testable and framework-agnostic.

```
┌──────────────────────────────────────────────────────────────┐
│ Presentation (Activities, Fragments, ViewModels, ViewBinding)  │
│   MainActivity · SplashFragment · HomeFragment                 │
│   OutgoingCallFragment · IncomingCallFragment · VideoCallFragment
│   HomeViewModel · CallViewModel                                │
└───────────────▲────────────────────────────────────────────┬─┘
                │ StateFlow                          use cases │
┌───────────────┴────────────────────────────────────────────▼─┐
│ Domain (pure Kotlin)                                           │
│   Models: NearbyDevice, ConnectionState, CallState, CallInfo…  │
│   Repository interfaces: ConnectionRepository, CallRepository  │
│   Use cases: discovery + call                                  │
└───────────────▲──────────────────────────────────────────────┘
                │ implements
┌───────────────┴──────────────────────────────────────────────┐
│ Data                                                           │
│   ConnectionRepositoryImpl ─► WiFiDirectManager                │
│   CallRepositoryImpl (orchestrator) ─► SignalingManager        │
│                                       ─► EncryptionManager      │
│                                       ─► WebRTCManager           │
│                                       ─► AudioRouteManager       │
│                                       ─► StatsCollector          │
│   UserPreferences (DataStore) · CallForegroundService          │
└────────────────────────────────────────────────────────────────┘
```

## Layer responsibilities

### Presentation
- **MainActivity** — hosts the `NavHostFragment`, registers/unregisters the Wi-Fi Direct receiver
  with the activity lifecycle, **centrally observes `CallState`** to route to the incoming/active
  screens from anywhere, starts/stops `CallForegroundService`, and enters **Picture-in-Picture**
  on `onUserLeaveHint` during an active call.
- **ViewModels** are thin: they expose repository `StateFlow`s and call use cases. `CallViewModel`
  is activity-scoped (shared across the ringing/in-call fragments) so call state survives navigation.

### Domain
- Defines the contracts (`ConnectionRepository`, `CallRepository`) and the models that describe the
  full connection and call lifecycles required by the spec.
- Use cases wrap single operations (start discovery, connect, accept call, toggle mic…), keeping
  ViewModels declarative.

### Data
- **WiFiDirectManager** wraps `WifiP2pManager`: discovery (with 10s auto-refresh), connect (fast GO
  negotiation), disconnect, connection-info parsing, and a connect timeout watchdog. A dedicated
  `WiFiDirectBroadcastReceiver` translates system broadcasts into callbacks.
- **SignalingManager** runs the local TCP control channel (server on the group owner, client on the
  peer), performs the ECDH handshake, encrypts/decrypts every subsequent message, and emits a
  heartbeat + watchdog to surface `CONNECTION_LOST`.
- **EncryptionManager** owns all crypto (see below).
- **WebRTCManager** owns the `PeerConnectionFactory`, local camera/mic capture, the
  `PeerConnection` (DTLS-SRTP, Unified Plan), renderers, controls, and adaptive bitrate.
- **AudioRouteManager** handles audio focus, speaker, and Bluetooth SCO routing.
- **StatsCollector** reduces `getStats()` into quality / resolution / fps.
- **CallRepositoryImpl** is the orchestrator that wires all of the above into the call state machine.

## Call sequence (happy path)

```
Device A (caller)                         Device B (callee)
─────────────────                         ─────────────────
tap Connect ─────────── Wi-Fi Direct group forms ──────────►
       │ (group owner = TCP server, client = TCP connect)
       ├── open socket ──────────────────────────────────►
       │   KEY_EXCHANGE (cleartext public key) ◄──────────►  KEY_EXCHANGE
       │   derive ECDH shared secret → HKDF → AES-256 key (both sides)
       │
startOutgoingCall
   CALL_REQUEST (enc) ─────────────────────────────────────►  shows Incoming screen
                                                  tap Accept
   create PeerConnection + local media (callee) first
       ◄──────────────────────────────────── CALL_ACCEPT (enc)
create PeerConnection + local media (caller)
createOffer → SDP_OFFER (enc) ─────────────────────────────►  setRemoteDescription
                                                  createAnswer
       ◄──────────────────────────────── SDP_ANSWER (enc)
ICE_CANDIDATE (enc)  ◄───────────────────────────────────►  ICE_CANDIDATE (enc)
       │
       └──────── DTLS-SRTP media (video+audio) flows directly ────────┘
                         Active call · stats · duration
end / hang up → CALL_END (enc); ephemeral keys destroyed (PFS)
```

Because there are no ICE servers configured, WebRTC uses **host candidates only** over the Wi-Fi
Direct subnet — entirely local, no STUN/TURN.

## Encryption design

| Concern | Choice |
|--------|--------|
| Key agreement | ECDH on NIST **P-256** (`secp256r1`), ephemeral key pair per call |
| KDF | **HKDF-HMAC-SHA256** (extract + expand) with a salt = SHA-256(sorted public keys) |
| Symmetric | **AES-256-GCM**, 12-byte random IV prepended to ciphertext, 128-bit auth tag |
| Media | WebRTC **DTLS-SRTP** (mandatory) negotiated inside the encrypted signaling |
| Verification | Fingerprint = SHA-256(sorted public keys), shown as text + QR |
| PFS | Ephemeral keys + session key zeroized in `EncryptionSession.destroy()` at call end |

Sorting the public keys before hashing makes the salt and fingerprint **role-independent**, so both
the group owner and the client derive an identical AES key and display the same fingerprint.

## Signaling protocol

Newline-delimited JSON over TCP (port `8888`). The only cleartext frame is `KEY_EXCHANGE` (public
keys are public by nature). Every other frame is wrapped as `{"enc":"<base64(iv|ciphertext|tag)>"}`.

Message types: `KEY_EXCHANGE`, `CALL_REQUEST`, `CALL_ACCEPT`, `CALL_REJECT`, `SDP_OFFER`,
`SDP_ANSWER`, `ICE_CANDIDATE`, `CALL_END`, `CONNECTION_LOST`, `HEARTBEAT`.

## Lifecycle & resource safety

- `CallForegroundService` (type `connectedDevice|camera|microphone`) keeps the process alive while
  backgrounded or in PiP.
- `WebRTCManager.close()` stops/dispose the capturer, sources, tracks and peer connection; renderers
  are released when the call view is destroyed. `shutdown()` disposes the factory + EglBase.
- ICE candidates that arrive before the remote description is set are **buffered** and drained.
- The connect timeout, ring timeout, and signaling heartbeat watchdog prevent stuck states.

## Production hardening (not exhaustive)

- Add **authenticated** key exchange (e.g., short-authentication-string / SAS confirmation in UI is
  present via fingerprint, but enforce user confirmation before media for the strongest MITM
  resistance).
- Pin the WebRTC version and audit transitive native libraries.
- Add reconnection/renegotiation for long calls with network churn.
- Persist nothing sensitive; the app already disables backups and stores only a display name.
