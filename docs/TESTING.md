# Testing

## Automated tests

### Unit tests (JVM) — `app/src/test`

| Test | Verifies |
|------|----------|
| `EncryptionManagerTest` | ECDH→HKDF→AES-GCM round-trip both directions, matching fingerprints, fresh ephemeral keys (PFS), GCM tamper detection, key destruction |
| `SignalingMessageTest` | Every signaling message survives JSON serialize → parse |
| `ConnectionQualityTest` | RTT/loss → quality bucket mapping |
| `ExtensionsTest` | Call-duration formatting, hex encoding, Wi-Fi P2P status mapping |

Run:

```bash
./gradlew testDebugUnitTest
```

> The unit-test classpath includes the real `org.json` so protocol tests run without Robolectric.

### Instrumented / integration tests — `app/src/androidTest`

| Test | Verifies |
|------|----------|
| `SignalingIntegrationTest` | Spins up a server + client `SignalingManager` over loopback, completes the ECDH handshake, asserts both reach `READY`, fingerprints match, and an **encrypted** `CALL_REQUEST` is delivered and decrypted |

Run on a connected device/emulator:

```bash
./gradlew connectedDebugAndroidTest
```

## Manual: connection testing guide

1. Install on two phones (A and B); enable Wi-Fi on both; grant permissions.
2. On both, open the app → Home shows **Searching…** then the other device appears within ~10s.
3. Tap **Refresh** to force a re-scan; the list updates without flicker.
4. On A, tap **Connect** next to B.
   - A shows **Connecting…** then **Connected**.
   - Expected states observed in order: `Searching → DeviceFound → Connecting → Connected`.
5. Move B out of range (or turn off its Wi-Fi) → A surfaces **Connection failed / Disconnected**.
6. Verify the connect timeout: tap Connect, then deny/ignore on B → A times out after ~30s with a
   friendly message.

## Manual: call testing guide

1. With A and B connected, A's call auto-rings B (outgoing screen on A, full-screen incoming on B).
2. **Accept** on B → both transition to the video call screen; remote video fills the screen, local
   preview floats top-right.
3. Validate controls on each device:
   - **Mute/Unmute** — icon toggles; the other side stops/starts hearing you.
   - **Camera on/off** — icon toggles; remote video freezes/black then resumes.
   - **Switch camera** — front/rear swap; local preview mirroring flips for the front camera.
   - **Speaker** — toggles loudspeaker vs earpiece.
   - **Bluetooth** — connect a BT headset before/after the call; audio routes to it automatically.
4. **Call info**: duration counts up every second; quality chip changes with network conditions;
   resolution shows `1280x720 · 30fps` once media stabilizes.
5. **Reject path**: place a call and tap **Reject** on B → A shows "Call was rejected" and returns Home.
6. **Timeout path**: place a call and don't answer → both auto-cancel after ~45s.
7. **PiP**: during a call press Home → the call shrinks into a PiP window and audio/video continue;
   tap it to restore full screen.
8. **Stability**: run a call for 30+ minutes; confirm no crash, no runaway memory, audio/video stay
   in sync, and ending the call cleans up (no lingering camera LED / notification).

## Manual: encryption validation guide

1. During an active call, tap **Verify session** on both devices.
2. Confirm the **session fingerprint** strings are **identical** on A and B.
3. Confirm the **QR codes** are identical (scan B's QR with any reader on A — same payload).
4. Confirm the green **End-to-end encrypted** badge is visible during the call.
5. Negative check (MITM intuition): the fingerprint is derived from both ephemeral public keys, so a
   tampered key exchange would produce **mismatched** fingerprints — never proceed if they differ.
6. PFS check: end the call and start a new one — the fingerprint changes every session because keys
   are ephemeral and destroyed on hang-up.

### Optional: confirm media is encrypted on the wire

- The WebRTC SDP includes `a=fingerprint:sha-256 …` and `a=setup:` lines and uses
  `UDP/TLS/RTP/SAVPF` profiles — i.e. **DTLS-SRTP**. You can log the local/remote SDP in
  `CallRepositoryImpl` (debug only) to inspect this. Captured RTP packets are encrypted payloads.
- Signaling frames on TCP port `8888` are `{"enc":"…"}` envelopes (AES-256-GCM) except the initial
  `KEY_EXCHANGE`.
