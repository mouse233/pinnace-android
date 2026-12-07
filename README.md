# Pinnace for Android

Unofficial Android client for Pinnace. Not affiliated with or endorsed by the original developer.

A native Android remote desktop client for macOS hosts, built on the upstream [PinnaceHost](https://github.com/hiouttime/PinnaceHost) Rust protocol core. Kotlin, Jetpack Compose, and Material 3 Expressive — no WebView, no cross-platform UI framework.

## Status

Early development. The repository currently contains the project whitepaper and repository scaffolding only. There is no installable build yet; milestones and acceptance criteria are defined in the whitepaper.

## Documents

- [WHITEPAPER.md](WHITEPAPER.md) — product scope, engineering standards, architecture, and milestone plan (M0–M6).

## Planned requirements

- PinnaceHost running on a Mac reachable by IP address (default port `5988`).
- Android 12 (API 31) or later; `arm64-v8a` as the primary target ABI.
- Direct IP connection only — no built-in VPN, relay, or NAT traversal.

## Explicitly out of scope (MVP)

- Tailscale, WireGuard, Cloudflare, ICE/STUN/TURN, relays.
- mDNS/NSD discovery and network scanning.
- Accounts, telemetry, ads, or developer-operated services.

## License

[Apache License 2.0](LICENSE). Reused upstream code remains under its own license and notices; see the whitepaper for the compatibility policy.
