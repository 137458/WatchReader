# WatchReader 3

WatchReader is a local-first TXT and ebook reader for round Android watches. Its primary target is the mainland China OPPO Watch X2 running ColorOS Watch; Wear Compose supplies UI components, not Wear OS services.

## Features

- Imports TXT, Markdown, HTML/XHTML, FB2, EPUB 2/3, and unencrypted PalmDOC MOBI/PRC/AZW. Source files are limited to 64 MiB and normalized text to 12 million characters.
- Provides chapter navigation, bookmarks, reading progress, cross-book search, daily reading statistics, and RSVP reading.
- Stores source files separately from indexed UTF-8 reading text. SHA-256 fingerprints prevent duplicate imports.
- Exports and restores ZIP backups with preview and validation.
- Offers foreground-only LAN uploads through a browser page and QR code.
- Uses round-screen insets, crown scrolling, distance-based haptics, and Material 3 themes bridged to Wear Compose components.

## Build

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleRelease
```

Install only the Release artifact on a watch:

`app/build/outputs/apk/release/app-release.apk`

See [CONTEXT.md](CONTEXT.md) for architecture and interaction constraints, [docs/DEVICE.md](docs/DEVICE.md) for hardware verification, and [docs/adr/](docs/adr/) for architecture decisions.
