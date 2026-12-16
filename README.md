# WatchReader 3

WatchReader 3 is a new local-first reader for round Android watches such as OPPO Watch X/X2. The previous source tree is not used by the application. Device findings are retained as constraints and regression tests.

## Included

- TXT, Markdown, HTML/XHTML, FB2, EPUB 2/3 spine books, and unencrypted PalmDOC MOBI/AZW/PRC.
- Streaming import with SHA-256 de-duplication, a 64 MiB per-file limit, encoding detection, bounded short-page indexing, and absolute character offsets.
- Reader with raw/clean typography, size control, bookmarks, chapter navigation, cross-book search, resumable progress, crown scrolling, haptic distance ticks, and RSVP flash reading.
- Foreground-only LAN transfer with a browser upload page, one request per file, temporary-file validation, and automatic shelf refresh.
- ZIP backup and restore with path validation and book-content deduplication.
- Dark OLED-friendly and light Material 3 palettes, with a Wear Material 3 bridge and a measured safe inset layout for a 466x466 round screen.
- DataStore-backed atomic journal, staged restore preview, duplicate-aware merge, daily reading ledger, and foreground-only transfer lifecycle.

## Build

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleRelease
```

Install or test only the release artifact on a watch:

`app/build/outputs/apk/release/app-release.apk`

The prior implementation is kept only in the local snapshot under `.git/watchreader-local/20261215-draft` and is excluded from the new source tree.
