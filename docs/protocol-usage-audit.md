# Protocol usage audit

Audited 2026-12-08 against PinnaceHost v0.1.5 (`c8f41be`), updated 2026-12-11 against
PinnaceHost v0.1.6 (`2b45092`), 2026-12-13 against v0.1.7 (`b2e9efe`) and 2026-12-24 against
`30ab51e`. The protocol surface is
taken from `native/PinnaceHost/Protocol/v1.md` and the generated
`core/protocol/src/main/java/app/pinnace/core/ffi/pinnace_ffi.kt`; the Android side counts only
production code under `app/src/main`. The baseline is `eaafd04` (M7). Section 8 records what M8
changed, section 8b what M9 changed, section 8c what M10 changed, section 8e what the
v0.1.6 sync changed, section 8f what the v0.1.7 sync changed, and section 8g what the `30ab51e`
sync changed.

This audit complements [protocol-compatibility.md](protocol-compatibility.md), which documents the
verified upstream pin, the FFI audit and the *Not tested* matrix. This document answers a narrower
question: **which protocol messages the host exposes that the client never uses**, as a proxy for
missing functionality.

## Summary

| Surface | Defined (`30ab51e`) | Used | Still unused |
| --- | ---: | ---: | ---: |
| Control requests | 31 | 25 | 6 (4 Agents, `setPasteboard`, `bridgeDevice`) |
| Control responses | 40 | 34, plus `pasteboard` received and left unread | 5 (Agents) |
| Blobs | 6 | 4 | 2 (`AgentImage`, `Cursor`) |

> Note: v0.1.6 replaced the 4 `Surface*` requests and 3 `Surface*` responses with 15 `Agent*` requests,
> 5 `Agent*` responses, and `Blob.AgentImage`, and added `Leave` + `AuthPrompt`. v0.1.7 folded those
> 15 requests into `fetchThreads`, `startThread`, `thread` and `fetchModels`, merged the Dock menu
> into `fetchMenu`, and added `setPasteboard`/`pasteboard` and `bridgeDevice` (section 8f).

"M8" is the preview/bitrate/unlock/close-control work in PR #4; "M10" is the display, capability
and role work in section 8c. The remaining gaps are listed below with the code that would need to
change.

## 1. Control requests never sent at baseline (9)

| Request | Protocol meaning | Baseline behaviour | Status |
| --- | --- | --- | --- |
| `fetchPreview` (#5) | JPEG of the host's screen | Never sent; an incoming `Blob.Preview` was discarded | Done in M8 |
| `setMaxBitrate` (#10) | Change the bitrate cap mid-session | Never sent; the session always used the 20 Mbit/s default | Done in M8 |
| `setFitsContent` (#11) | Switch between fitted and original size | Never sent; `fitsContent` is hard-coded `true` in `RemoteSession` | Done in M10 |
| `unlock` (#23) | Unlock the Mac's lock screen with its login password | Never sent; `screenLocked` only updated a state flow with no UI | Done in M8 |
| `captureFailed` (#25) | Why the phone cannot provide its camera | The camera direction is not implemented | Done in M10 (declines) |
| `fetchSurfaceThreads` (#29) | List structured agent/terminal threads | Surfaces/Conversations are not implemented | **Missing** |
| `watchSurfaceThread` (#30) | Stream incremental thread updates | Not implemented | **Missing** |
| `unwatchSurfaceThread` (#31) | Stop streaming a thread | Not implemented | **Missing** |
| `performSurfaceAction` (#32) | Perform an action on a thread | Not implemented | **Missing** |

After M8, six requests remained unused. M10 closes `setFitsContent` and `captureFailed` (the
client declines a camera request rather than capturing); the four surface messages remain.

## 2. Control responses dropped at baseline (7)

`RemoteSession.onControl` ends with `else -> Unit`, so any response without an explicit branch is
silently discarded.

| Response | Effect of dropping it | Status |
| --- | --- | --- |
| `unlockFailed` | A failed unlock had no feedback (and `unlock` was never sent) | Done in M8 |
| `captureWanted` | The host could ask for the phone's camera; the request was ignored | Done in M10 (declines) |
| `requestCameraKeyframe` | Camera keyframe recovery was impossible | Done in M10 (no camera sent) |
| `closeButton` | The host's traffic-light coordinates were unused; closing still worked only through the More sheet | Done in M8 |
| `surfaceThreads` | No Conversations list | **Missing** |
| `surfaceUpdate` | No thread content or status stream | **Missing** |
| `surfaceActionFailed` | No action feedback | **Missing** |

After M8, five responses remained unhandled. M10 handles `captureWanted` (declining with
`captureFailed`) and `requestCameraKeyframe` (no camera video is sent); the three surface
responses remain.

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

- `fullChroma = false` and `hdr = false` were fixed. **Closed by M10:** the session asks the
  device's HEVC decoder (profile levels and color formats) and advertises each flag only when a
  decoder reports it, so an H.264-only or SDR-only device keeps both off.
- `maxFps` came from `HostProfile.maxFps`, which was dead. **Closed by M9:** it is passed to
  `SessionOptions` and the session starts with the profile's limit.
- **Opus was declared but cannot play.** **Closed by M9:** `audioCodecs` listed only AAC-ELD at M9.
  *(Later updated: `AudioPlayer` and `AudioCodecs.available()` now support both AAC-ELD and Opus
  through `MediaCodec`, advertising each codec only when the device can configure and start its
  decoder.)*
- `SessionRole.OBSERVE` was never used; every session asked for `CONTROL`. **Closed by M10:** a
  per-host "watch only" setting starts the session as `OBSERVE`, and the existing take-control
  path switches it to operating.
- `HostFeature` gating was limited to `LAUNCHER`, `MENU_BAR` and `TOUCH_BAR`. M8 adds `UNLOCK`;
  M9 adds `AUDIO`, which also hides the sound item in the More sheet. **M10 adds `TEXT_INPUT`,
  which hides the Keyboard item (and with it the IME row).** `CAMERA` still has no UI to gate:
  the client never captures, but it now answers `captureWanted` with `captureFailed(off)`.
  `SURFACES` remains ungated because nothing is implemented.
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

**MVP gaps (all closed by M10)**

1. `maxBitrate` / `maxFps` settings and per-host `audioEnabled` — M8 made the bitrate adjustable
   per session; M9 wires the profile's defaults.
2. Network-change recovery via `networkChanged`.
3. The Opus declaration (Opus is no longer advertised).
4. `Controller.Other` / `Controller.Nobody` status in the UI.
5. IME positioning from `textInputFocus` / `textInputMoved`.
6. The display preference and role — M10 sends `setFitsContent` from More → Layout, offers a
   per-host default, gates the IME row on `HostFeature.TEXT_INPUT`, and starts a watch-only
   session as `SessionRole.OBSERVE`.

**Roadmap features (host exposes them; whitepaper puts them later)**

- Camera return path: the client answers `captureWanted` with `captureFailed(off)` instead of
  sending pictures, so the messages are handled but capture is not implemented. Surfaces/Conversations
  remain unimplemented.
- HDR and 4:4:4 are no longer a blanket roadmap item: M10 advertises them only when the device's
  decoder reports the capability. Marking them done still needs a real host and an HDR-capable
  display.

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
- **Audio codecs**: at M9, `audioCodecs` listed only AAC-ELD (later expanded to probe both
  AAC-ELD and Opus via `AudioCodecs.available()`). `HostProfile.audioEnabled` seeds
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

## 8c. M10 update (display, capabilities and role)

M10 changes the counts to 29/33 requests, 35/38 responses (3 dropped) and 4/4 blobs. It does not
add protocol surface; surfaces remain untouched.

- **`setFitsContent`** is sent from More → Layout ("Fit to screen" / "Original size") while the
  session runs, followed by a keyframe request. The per-host profile carries the default
  (`HostProfile.fitsContent`), and `SessionOptions.fitsContent` is seeded from it instead of being
  hard-coded `true`.
- **`fullChroma` / `hdr`** are no longer fixed `false`. `CodecCapabilities` asks the device's HEVC
  decoders for 4:4:4 (`COLOR_FormatYUV444Flexible` or `HEVCProfileMain444`) and HDR
  (`HEVCProfileMain10HDR10` / `...HDR10Plus`), and the session advertises each flag only when a
  decoder reports it. HEVC-only, as the protocol specifies, so an H.264-only offer keeps both off.
  The decision is split into a pure function with JVM tests.
- **`SessionRole.OBSERVE`** is used by a per-host "Watch only by default" setting
  (`HostProfile.observeOnly`): `beginSession` asks for `OBSERVE`, and the existing take-control
  path moves the session to operating. Pointer, keyboard, launches and unlock stay off until then.
- **`HostFeature.TEXT_INPUT`** now hides the More sheet's Keyboard item and with it the IME row.
  The request is never sent to a host that does not advertise the feature.

- **Camera requests are answered, not captured.** Full camera capture stays out of scope (product
  decision, 2026-12-08). `captureWanted` with a camera is answered with `captureFailed(off)`, and
  `requestCameraKeyframe` is consumed without a reply because no camera `video` frame is ever sent.
  No camera UI exists, so `HostFeature.CAMERA` still has nothing to gate.

## 8d. M11 update (connection settings)

M11 adds no protocol surface; the counts stay 29/33 requests, 35/38 responses (3 dropped) and
4/4 blobs. It makes the existing `SessionOptions.maxBitrate` / `maxFps` / `hdr` path choose its
values from the per-host connection settings. Automatic performance mode reads
`NET_CAPABILITY_NOT_METERED` and clamps the live bitrate with `SetMaxBitrate` when the network
changes; custom mode uses the chosen frame rate (host default, 30, 60, 120), bitrate (3–100 Mbit/s)
and HDR preference. `streamLimits` is pure and has JVM tests.

## 8e. PinnaceHost v0.1.6 sync

Synchronizing `native/PinnaceHost` from `v0.1.5` (`c8f41be`) to `v0.1.6` (`2b45092`) updates the
protocol counts to 30/45 requests, 36/41 responses (5 Agents responses dropped), and 4/5 blobs
(`Blob.AgentImage` ignored):

- **Breaking enum/record updates**: `AuthenticationFailure.TOO_MANY_ATTEMPTS` replaced with
  `CODES_USED_UP` plus `PASSWORD_LOCKED` / `PASSWORD_BUSY`; `Failure.ReadOnly` and
  `Failure.RequestGone` mapped to localized strings; `HostFeature.SURFACES` /
  `HostInfo.surfaceProviders` renamed upstream to `AGENTS` / `agentProviders`; `ControlRequest.Unlock`
  now takes `UnlockTarget`.
- **Deliberate `Leave`**: `RemoteSession.endQuietly()` sends `ControlRequest.Leave` before closing
  so a previously locked Mac restores windows and re-locks immediately, while unexpected drops keep
  the host's 60-second reconnect hold intact.
- **`AuthPrompt` + `UnlockTarget.PROMPT`**: `RemoteSession` exposes `authPrompt` from
  `ControlResponse.AuthPrompt` and `RemoteScreen` presents `AuthPromptDialog` (reusing the password
  and biometric unlock controls, and handling `UnlockFailure.PROMPT_GONE` without deleting the saved
  credential).
- **`CoreLog` heartbeat filtering**: drops `pinnace_ffi`'s 10-second `INFO` `the core:` heartbeat
  while preserving `WARN`/`ERROR` runtime stall and transport records.
- **Agents protocol deferred**: the 15 `Agent*` requests, 5 `Agent*` responses, and
  `Blob.AgentImage` remain unimplemented per the roadmap.

## 8f. PinnaceHost v0.1.7 sync

Synchronizing `native/PinnaceHost` from `v0.1.6` (`2b45092`) to `v0.1.7` (`b2e9efe`) keeps protocol
version 1 but renumbers its control messages, so the two releases cannot talk: a `v0.1.6` host's
`hello` no longer decodes (`NativeCoreSmokeTest` asserts it). The counts become 28/34 requests,
34/40 responses and 4/5 blobs:

- **Encoding became methods**: `encodeRequest`, `encodeInput`, `encodeReceiverReport` and the rest
  are gone; each type has `encode()`. The call sites are `AdmissionChannel`, `InputSender`,
  `RemoteSession` and the tests.
- **One menu message**: `FetchDockMenu`, `PressDockMenuItem` and the `DockMenu` response were folded
  into `FetchMenu`/`PressMenuItem`/`Menu` with a `MenuSource` (`Bar(pid, index)` or `Dock(path)`).
  `pressMenuItem` now takes the `MenuInfo` it presses in, since the request names the menu again;
  item paths are within that menu.
- **`ScreenLock`**: `ScreenLocked` and `ScreenUnlocked` became one message whose `user` is absent
  once the screen is unlocked. It is also sent as the session starts.
- **`frameSpread`**: `SessionOptions` and `SetMaxBitrate` carry it; this client always sends 1.
- **`HostInfo`**: adds the host app's `version` and a pending `update`; `agentProviders` moved
  ahead of the optional fields and is an empty list rather than absent; `HostFeature.AGENTS` is gone.
- **`VersionMismatch`**: a new core error for a preamble that names another protocol version,
  mapped to `SessionFailure.ProtocolVersion` and a message saying which end to update. It cannot
  catch the `v0.1.6` case above, where that end also says version 1.
- **Scroll distance**: a scroll's `changed` goes as a QUIC datagram and carries the distance since
  `began`; `ended` carries what is left. `ScrollTravel` keeps that running total in `InputSender`
  while the gesture code still measures one event at a time. `ScrollTravelTest` replays how the
  host reads the events and checks that what it applies equals what the finger moved.
- **HDR colour**: the host's HDR stream names no transfer function since v0.1.7. `HevcSps` reads
  the bit depth from the SPS and `VideoDecoder` declares BT.2020 with the HLG transfer for a
  10-bit stream. `HevcSpsTest` reads parameter sets written by libx265 and VideoToolbox.
- **Not taken**: `setPasteboard`/`pasteboard` (clipboard sync), the version-0 update stream and
  `HostInfo.update`, `bridgeDevice` and the `tunnel` channel, and the Agents protocol.

## 8g. PinnaceHost `30ab51e` sync

Synchronizing `native/PinnaceHost` from `v0.1.7` (`b2e9efe`) to upstream `30ab51e` keeps protocol
version 1 and renumbers/reshapes control requests again (`leave` moves from 31 to 28). The counts
become 25/31 requests, 34/40 responses and 4/6 blobs:

- **`DisplayRequest` (`mode` + `scale`)**: `SessionOptions.display` and `ResizeDisplay` now carry
  `DisplayRequest(size, mode, scale)`. `displayRequestOf` keeps `DisplayMode.WINDOWED` and reports
  the actual screen pixels per point of the requested viewport.
- **`SetStream(StreamOptions)`**: folds `SetMaxBitrate`, `SetFitsContent` and `SetAudio` into one
  request carrying the full `StreamOptions`. `RemoteSession.setStreamLimits`, `setFitsContent` and
  `setAudio` all send the current combined state.
- **`TouchBarItem(TouchBarAction)`**: folds `PressTouchBarItem` and `SetTouchBarValue` into one
  request taking `TouchBarAction.Press` or `TouchBarAction.SetValue`.
- **Microphone / files / Android host / cursor**: `CaptureWanted` adds `microphone` and
  `CaptureFailed` takes `CaptureSource` (both camera and microphone are answered with
  `CaptureFailure.OFF`). `HostPlatform.ANDROID` is mapped to `host_noun_android`. `Blob.Cursor` is
  handled as a no-op because the touch client has no local pointer cursor overlay yet.
  `Channel.FILE`, `FileMessage`, `HostFeature.FILES`/`MICROPHONE`, `Frame.lost` and
  `Connection.pathQueueMs` are exposed in the bindings but not wired into UI yet.
- **Upstream Kotlin UniFFI config**: `Core/ffi/uniffi.toml` now enables `android = true` (requiring
  `androidx.annotation:annotation` for `@RequiresApi` on `AndroidSystemCleaner`), maps `Integer`
  to `Int` (`ReceiverStats` clamps report values to `Int.MAX_VALUE`), and renames `close` to
  `shutdown` on `Connection`, `Listener`, `PairingGate`, `RelayClient`, `Tailnet` and
  `UpdateStream`.
- **Not taken**: `DisplayMode.FULL_SCREEN`/`EXTENDED` UI switcher, local cursor rendering for
  `Blob.Cursor`, file transfers (`Channel.FILE`), microphone capture, `AgentSettings.permissionMode`
  and the Agents protocol, clipboard sync, and `bridgeDevice`.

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
