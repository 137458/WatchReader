# WatchReader Context

## Product

WatchReader is a local-first reader for round Android watches. The primary target is the mainland China OPPO Watch X2, which runs ColorOS Watch rather than Wear OS. Wear Compose is used as a UI library; the app must not depend on Wear OS services. Built-in TTS is out of scope.

Supported import formats and build commands are in [README.md](README.md). Device-specific behavior and the limits of hardware verification are in [docs/DEVICE.md](docs/DEVICE.md).

## Architecture

- Kotlin, Jetpack Compose, DataStore, and app-private storage.
- Source files, normalized UTF-8 reading text, and indexes are stored separately. Reader positions, search results, and bookmarks use UTF-16 character offsets.
- Imports and restores are staged and validated before publishing. Backups are ZIP archives; LAN transfer runs only while its screen is foregrounded.
- Main source packages: `app` (screens, font resolver, overlays, and lifecycle), `core` (models, state codec, search, and reading ledger), `device` (crown, haptics, round layout), `library` (storage, atomic staged imports, and ZIP backup), `reading` (projection, reader windows, auto-scroll, seek planner, and RSVP), `text` (streaming format parsers and block-cached document index), `transfer` (foreground bidirectional HTTP transfer and QR), and `ui` (light/dark/night-red themes and shared Compose components).

## Watch Interaction

- `WristActivity` intercepts crown input; `CrownInput` normalizes rotary and pointer-style axes, applies the system scroll factor at 0.5x, and enforces a one-pixel minimum.
- Scroll haptics count pixels actually consumed by the reader or list. The threshold comes from `crown_vibrator_instance` and defaults to 24px. All scrollable screens and reader overlays (including the empty bookshelf, LAN transfer screen, and seek overlay) uniformly scroll vertically via `CrownScalingList` or the reader viewport; only the non-scrolling RSVP screen keeps the strong damper in `reading/Rsvp.kt` (discrete focus-wheel routing was removed).
- ColorOS linearmotor effect 302 is optional; other devices use the Android vibrator fallback. Round-screen insets are calculated from the current window dimensions by `RoundLayout`.
- The app nests Material 3 and Wear Compose Material 3 themes across light, dark, and pure-black deep-red night-vision palettes (`DisplayMode.NIGHT_RED`). Prefer those theme tokens and components over custom UI.
- Reader auto-scroll halts on touch, crown input, tap, overlay open, or `ON_PAUSE`/`ON_STOP` lifecycle transitions; full-book seek overlays require explicit confirmation before jumping.

## Decisions and Verification

The current rebuild baseline is [ADR-024](docs/adr/ADR-024-round-reader.md); [ADR-026](docs/adr/ADR-026-oppo-linearmotor-haptics.md) records crown haptics, and [ADR-025](docs/adr/ADR-025-wear-semantic-haptics.md) is superseded. Older ADRs are historical unless a current decision explicitly retains a constraint.

Build commands are in [README.md](README.md). Use only `app/build/outputs/apk/release/app-release.apk` for watch installation; host tests, package checks, and physical-device checks are separate.
