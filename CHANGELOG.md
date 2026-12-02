# Changelog

All notable changes to **M. ASSAHTOUT TV** are documented in this file.

## [1.2.3] - 2026-12-02

### Fixed
- **AI Video Summarization (Gemini)**: Updated the primary Gemini API model from `gemini-2.5-flash` / `gemini-2.0-flash` to `gemini-3.8-flash` with an automatic fallback loop across `["gemini-3.8-flash", "gemini-2.5-flash"]` on HTTP `404` / `503`.

## [1.2.2] - 2026-12-02

### Added
- **AI Video Summarization (Gemini)**: Instant TL;DW video summaries in Darija, Arabic, English, and French across Desktop GPUI (`Shift+S` / OSD button), Android TV player (OSD `AI Summary` modal with RTL alignment & Regenerate), and the Companion QR Web UI (`:8787`), backed by SQLite caching and shared `assahtout-core` summarization.

### Fixed
- **Android TV Remote `Back` (`Retour`) Navigation**: Proper Cobalt-style route back-stack across all screens, priority dismissal and D-Pad focus restoration for open overlays/dialogs (`AuthDialog`, `UpdateDialog`, `AI Summary`, Sleep Timer, Player drawer/menus), `targetSdk 35` `OnBackPressedDispatcher` compatibility, and rail-first + double-back exit guard (`"Press Back again to exit"` within 2 seconds) on `Home`.
