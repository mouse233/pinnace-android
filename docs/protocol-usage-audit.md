# Protocol usage audit

Audited 2026-12-08 against the pinned PinnaceHost v0.1.5 (`c8f41be`). The protocol surface is
taken from `native/PinnaceHost/Protocol/v1.md` and the generated
`core/protocol/src/main/java/app/pinnace/core/ffi/pinnace_ffi.kt`; the Android side counts only
production code under `app/src/main`. The baseline is `eaafd04` (M7). Section 8 records what M8
changed and section 8b what M9 changed.

This audit complements [protocol-compatibility.md](protocol-compatibility.md), which documents the
verified upstream pin, the FFI audit and the *Not tested* matrix. This document answers a narrower
question: **which protocol messages the host exposes that the client never uses**, as a proxy for
missing functionality.

## Summary

| Surface | Defined | Used at baseline | Closed by M8 | Still unused |
| --- | ---: | ---: | ---: | ---: |
| Control requests | 33 | 24 | 3 | 6 |
| Control responses | 38 | 31 handled, 7 dropped | 2 | 5 |
| Blobs | 4 | 3 | 1 | 0 |

"M8" is the preview/bitrate/unlock/close-control work in PR #4. The remaining gaps are listed
below with the code that would need to change.

## 1. Control requests never sent at baseline (9)

| Request | Protocol meaning | Baseline behaviour | Status |
| --- | --- | --- | --- |
| `fetchPreview` (#5) | JPEG of the host's screen | Never sent; an incoming `Blob.Preview` was discarded | Done in M8 |
| `setMaxBitrate` (#10) | Change the bitrate cap mid-session | Never sent; the session always used the 20 Mbit/s default | Done in M8 |
| `setFitsContent` (#11) | Switch between fitted and original size | Never sent; `fitsContent` is hard-coded `true` in `RemoteSession` | **Missing** |
| `unlock` (#23) | Unlock the Mac's lock screen with its login password | Never sent; `screenLocked` only updated a state flow with no UI | Done in M8 |
| `captureFailed` (#25) | Why the phone cannot provide its camera | The camera direction is not implemented | **Missing** |
| `fetchSurfaceThreads` (#29) | List structured agent/terminal threads | Surfaces/Conversations are not implemented | **Missing** |
| `watchSurfaceThread` (#30) | Stream incremental thread updates | Not implemented | **Missing** |
| `unwatchSurfaceThread` (#31) | Stop streaming a thread | Not implemented | **Missing** |
| `performSurfaceAction` (#32) | Perform an action on a thread | Not implemented | **Missing** |

After M8, six requests remain unused: `setFitsContent`, `captureFailed`, and the four surface
messages.

## 2. Control responses dropped at baseline (7)

`RemoteSession.onControl` ends with `else -> Unit`, so any response without an explicit branch is
silently discarded.

| Response | Effect of dropping it | Status |
| --- | --- | --- |
| `unlockFailed` | A failed unlock had no feedback (and `unlock` was never sent) | Done in M8 |
| `captureWanted` | The host could ask for the phone's camera; the request was ignored | **Missing** |
| `requestCameraKeyframe` | Camera keyframe recovery was impossible | **Missing** |
| `closeButton` | The host's traffic-light coordinates were unused; closing still worked only through the More sheet | Done in M8 |
| `surfaceThreads` | No Conversations list | **Missing** |
| `surfaceUpdate` | No thread content or status stream | **Missing** |
| `surfaceActionFailed` | No action feedback | **Missing** |

After M8, five responses remain unhandled: `captureWanted`, `requestCameraKeyframe`,
`surfaceThreads`, `surfaceUpdate`, `surfaceActionFailed`.

## 3. Responses stored but not consumed

- `textInputFocus` / `textInputMoved` were written to `textInputFlow` but no UI collected them.
  The IME used to be a fixed bottom row. **Closed by M9:** the row now follows the host's field
  and caret, and a caret marker is drawn on the picture.
- `screenLocked` / `screenUnlocked` only maintained `lockedUser` at baseline. M8 adds the
  full-screen unlock overlay and the `unlock` request. **Closed by M8.**
- `controller` only maps `Controller.You` to control gating. **Closed by M9:** a banner names the
  device that operates the Mac (`Controller.Other(name)`), or says none does
  (`Controller.Nobody`), and offers to take control.
- `HostInfo` fields: `locked` was never read at baseline (M8 reads it as the initial lock
  state); `controller` and `surfaceProviders` are still unread.

## 4. Blobs and media

- `Blob.Preview`: discarded at baseline. M8 decodes it for the starting overlay and the device
  cards and keeps it in memory only.
- Client → host `video` (camera): never sent.
- `bottle`: not surfaced. The protocol explicitly allows ignoring it, so this is not a defect.

## 5. SessionOptions, codecs and feature gating

- `fullChroma = false` and `hdr = false` are fixed. HEVC Main10/HDR/4:4:4 are not supported (the
  whitepaper lists them for v0.4).
- `maxFps` came from `HostProfile.maxFps`, which was dead. **Closed by M9:** it is passed to
  `SessionOptions` and the session starts with the profile's limit.
- **Opus was declared but cannot play.** **Closed by M9:** `audioCodecs` now lists only AAC-ELD,
  the one codec `AudioPlayer` decodes.
- `SessionRole.OBSERVE` is never used; every session asks for `CONTROL`.
- `HostFeature` gating was limited to `LAUNCHER`, `MENU_BAR` and `TOUCH_BAR`. M8 adds `UNLOCK`;
  M9 adds `AUDIO`, which also hides the sound item in the More sheet. `TEXT_INPUT`, `CAMERA` and
  `SURFACES` remain ungated.
- `HostProfile.audioEnabled` was dead. **Closed by M9:** it seeds the sound setting and
  `SessionOptions.audio`, and turning sound on later starts the player lazily.
- `HostProfile.maxBitrate` was dead. **Closed by M9:** it seeds `SessionOptions.maxBitrate`
  (clamped to 0.5–100 Mbit/s) on top of M8's in-session quality control.

## 6. Transport FFI exposed but unused

These are host-side or future-transport APIs; the README already excludes most of them from the
MVP.

- `Listener` (host-side accept), `Connection.admit` (host side).
- `IceAgent`, `IceServer`, `IceCredentials`, `AnswerOutcome` (ICE/STUN/TURN).
- `Tailnet`, `TailnetLogin`, `tailnetGenerateMachineKey`, `tailnetLoginWithAuthKey`.
- `PathGroup.settled/refresh/best/active/keepAddresses` (`networkChanged` is used since M9).
- `Connection.peerIp`, `videoBacklog`, `isSameTailnetUser`.
- `setLogSink`: the core's logs are not bridged.
- DNS-SD / `_pinnace._tcp` discovery and `SavedAddress`.

**`PathGroup.networkChanged()` was not reported.** At baseline the app had no
`ConnectivityManager` callback, so a Wi-Fi ↔ cellular switch was never reported to the core and
the session only noticed when `recv` failed. **Closed by M9:** `RemoteScreen` registers a default
network callback (debounced, skipping its first `onAvailable`) and calls
`ConnectedHost.networkChanged()`; the live connection stays on its path until another answers.

## 7. Classification

**MVP gaps (all closed by M9)**

1. `maxBitrate` / `maxFps` settings and per-host `audioEnabled` — M8 made the bitrate adjustable
   per session; M9 wires the profile's defaults.
2. Network-change recovery via `networkChanged`.
3. The Opus declaration (Opus is no longer advertised).
4. `Controller.Other` / `Controller.Nobody` status in the UI.
5. IME positioning from `textInputFocus` / `textInputMoved`.

**Roadmap features (host exposes them; whitepaper puts them later)**

- Camera return path, remote unlock (done in M8), Surfaces/Conversations, screen preview (done in
  M8), the two-step close control (done in M8), HDR/4:4:4.
- `setFitsContent` has no UI; it is a display preference rather than a new capability.

**Later milestones**

- mDNS discovery, Tailscale/WireGuard, Cloudflare/ICE/STUN/TURN, native relay.

## 8. M8 update (PR #4)

M8 implements four of the messages above and changes the counts to 27/33 requests, 33/38
responses (5 dropped) and 4/4 blobs:

- `fetchPreview` is sent in the admitted phase, just before `beginSession`; `Blob.Preview` is
  cached in memory (`PreviewCache`), shown behind the starting overlay and on device cards.
- `setMaxBitrate` is sent from More → Stream quality (3/5/10/20/50 Mbit/s, clamped to 0.5–100
  Mbit/s) and seeds `SessionOptions.maxBitrate`.
- `unlock` is sent from a full-screen unlock overlay. An opt-in, Keystore-encrypted Mac password
  is released only after the platform biometric/device-credential prompt; otherwise the person
  types it. `unlockFailed` is shown, and a saved password the host rejects is deleted.
- `closeButton` drives a two-step control: the traffic-light cluster is blocked from pointer
  input, a tap opens a larger client-drawn close button, and a second tap sends `closeWindow`.

The same PR corrects the README's stale "Touch Bar UI out of scope" entry and adds section 3b to
[protocol-compatibility.md](protocol-compatibility.md).

## 8b. M9 update (protocol completion)

M9 closes the five MVP gaps without adding protocol surface; the counts stay 27/33 requests,
33/38 responses (5 dropped) and 4/4 blobs.

- **Network changes** are reported from a default `ConnectivityManager.NetworkCallback`
  (`ACCESS_NETWORK_STATE`), debounced and ignoring the callback's first `onAvailable`, which
  describes the network the session is already on. `ConnectedHost.networkChanged()` re-confirms
  every path while the live connection keeps working.
- **Audio codecs**: `audioCodecs` lists only AAC-ELD. `HostProfile.audioEnabled` seeds
  `SessionOptions.audio`, and `HostFeature.AUDIO` must be present for the sound item to appear.
  A session started muted creates its player when sound is turned on instead of needing a restart.
- **Per-host limits**: the profile read during admission is carried on `ConnectedHost`
  (`audioEnabled`, `maxBitrate`, `maxFps`) into `RemoteSession`; the bitrate is clamped to
  0.5–100 Mbit/s.
- **Ownership**: `RemoteSession.controller` is collected. While another device operates the Mac,
  a banner reads `Controller.Other(name)` (or the generic hint when the name is blank); with
  `Controller.Nobody` it says no device does. Both offer `takeControl`.
- **Text input**: `textInputFocus` / `textInputMoved` frame and caret place the text row next to
  the host's field, flipping above it when the keyboard covers the space below, and a caret marker
  is drawn on the picture. Pure placement logic lives in `ImePlacement.kt` with JVM tests.

Still unused after M9: six requests (`setFitsContent`, `captureFailed`, `fetchSurfaceThreads`,
`watchSurfaceThread` ×2, `performSurfaceAction`) and five responses (`captureWanted`,
`requestCameraKeyframe`, `surfaceThreads`, `surfaceUpdate`, `surfaceActionFailed`), plus the
camera, ICE/tailnet and discovery APIs listed in section 6.

## 9. Documentation drift at baseline

- [protocol-compatibility.md](protocol-compatibility.md) §2 listed only `Listener`, `IceAgent`,
  `Tailnet`, `TailnetLogin` and `AnswerOutcome` as unused. It did not record the nine unsent
  requests or the seven dropped responses, which made the protocol look more covered than it was.
- [README.md](../README.md) listed Touch Bar UI as out of scope although the client already
  implemented it.

## 10. Method

- Counted sealed subclasses in the generated bindings: 33 `ControlRequest`, 38 `ControlResponse`,
  4 `Blob`.
- Matched each type against `RemoteSession.onControl`, `onBlob` and the session commands in
  `app/src/main`.
- Checked `SessionOptions`, `HostFeature` gates, profile fields and `ConnectivityManager` usage by
  grep.
- No real host was available; this is a static audit of code and protocol, not an interoperability
  test.
