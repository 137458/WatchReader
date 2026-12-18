# WatchReader Context

## Product

WatchReader is a local-first reader for round Android watches. The primary target is the mainland China OPPO Watch X2, which runs ColorOS Watch rather than Wear OS. Wear Compose is used as a UI library; the app must not depend on Wear OS services. Built-in TTS is out of scope.

Supported import formats and build commands are in [README.md](README.md). Device-specific behavior and the limits of hardware verification are in [docs/DEVICE.md](docs/DEVICE.md).

## Architecture

- Kotlin, Jetpack Compose, DataStore, and app-private storage.
- Source files, normalized UTF-8 reading text, and indexes are stored separately. Reader positions, search results, and bookmarks use UTF-16 character offsets.
- Imports and restores are staged and validated before publishing. Backups are ZIP archives; LAN transfer runs only while its screen is foregrounded.
- Main source packages: `app` (screens and lifecycle), `core` (models and state), `device` (crown, haptics, round layout), `library` (storage and backup), `reading` (reader windows and RSVP), `text` (parsing and indexing), `transfer` (HTTP upload and QR), and `ui` (themes and shared Compose components).

## Watch Interaction

- `WristActivity` intercepts crown input; `CrownInput` normalizes rotary and pointer-style axes, applies the system scroll factor at 0.5x, and enforces a one-pixel minimum.
- Scroll haptics count pixels actually consumed by the reader or list. The threshold comes from `crown_vibrator_instance` and defaults to 24px. RSVP rate changes use the strong damper in `reading/Rsvp.kt`.
- Discrete focus-wheel navigation is limited to the empty bookshelf and transfer screen.
- ColorOS linearmotor effect 302 is optional; other devices use the Android vibrator fallback. Round-screen insets are calculated from the current window dimensions by `RoundLayout`.
- The app nests Material 3 and Wear Compose Material 3 themes. Prefer those theme tokens and components over custom UI.

## Decisions and Verification

The current rebuild baseline is [ADR-024](docs/adr/ADR-024-round-reader.md); [ADR-026](docs/adr/ADR-026-oppo-linearmotor-haptics.md) records crown haptics, and [ADR-025](docs/adr/ADR-025-wear-semantic-haptics.md) is superseded. Older ADRs are historical unless a current decision explicitly retains a constraint.

Build commands are in [README.md](README.md). Use only `app/build/outputs/apk/release/app-release.apk` for watch installation; host tests, package checks, and physical-device checks are separate.
