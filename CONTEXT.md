# WatchReader Context

## Product and Runtime

WatchReader is a local-first TXT / EPUB reader for round Android watches. Its primary target is the mainland China edition of OPPO Watch X2, which runs a non-Wear-OS ColorOS Watch system. Wear Compose is used only as a UI component library; runtime behavior must not depend on Wear OS services or APIs. ColorOS linearmotor haptics are an optional device adapter with a standard Android vibrator fallback.

Built-in speech is permanently out of scope. Supported import formats and device-specific behavior are summarized in [README.md](README.md) and [docs/DEVICE.md](docs/DEVICE.md).

## Architecture

- Kotlin, Jetpack Compose, DataStore, and app-private storage.
- Imported originals are kept separately from bounded UTF-8 reading text and indexes. Reader, bookmarks, search, progress, and RSVP share UTF-16 text offsets.
- Imports and restores are staged and validated before publishing. Backups are ZIP archives; LAN transfer is foreground-only.
- Full decision history is in [docs/adr/](docs/adr/README.md). ADR-024 defines the rebuild; ADR-026 defines crown haptic output.

## Watch Interaction

- Normalize rotary encoder and pointer-style crown input in `WristActivity`; use the system vertical scroll factor, 0.5 scroll damping, and a one-pixel minimum.
- Continuous lists and the reader account haptic distance only from pixels actually consumed. The threshold comes from `crown_vibrator_instance`, defaulting to 24px.
- The empty bookshelf and transfer screen retain their discrete focus-wheel behavior from ADR-020. RSVP rate control retains ADR-007 damping.
- Crown ticks use the ColorOS `linearmotor` waveform when available, matching Settings effect 302 at strength 2 with replace-pending scheduling. Other Android devices use the standard vibrator fallback. Both continuous scrolling and discrete focus share the output adapter.
- Round-screen layouts use the measured safe insets in `RoundLayout`. UI styling uses Material 3 theme tokens and Wear Compose controls where suitable.

## Build and Verification

Use the repository Gradle wrapper:

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleRelease
```

Install only `app/build/outputs/apk/release/app-release.apk` on a watch. Host tests, APK verification, and physical device checks are distinct; see [docs/VERIFICATION.md](docs/VERIFICATION.md).
