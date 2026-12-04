# Changelog

All notable changes to **M. ASSAHTOUT TV** are documented in this file.

## [1.2.7] - 2026-12-04

### Added — The Neural & Spacetime God-Mode Update ("Chaïtaneya Edition")
- **Biometric Mind-Reader HUD**: Real-time Windows Media Foundation webcam tracking (`Cam: Active`) directly inside the Watch Page control bar with privacy-first default-OFF sensor locking.
- **Cryo-Time Freeze**: Automatic frosted-glass playback pause when the viewer looks away (`>= 1.5s`) and instant resume when gaze returns, plus an instant `Test Cryo Freeze (3s)` preview button.
- **AI Darija Confusion Explainer (`Shift+M`)**: Instant `-15s` rewind, `0.85x` playback slow-down, and crystal-clear Moroccan Darija explanation card powered by Gemini (`gemini-3.5-flash-lite` + fallback chain).
- **Dopamine Vault (`Shift+D`)**: Laugh detection & one-click 10-second highlight clip capture (`[max(0, t - 10), t]`), persistent SQLite storage, and instant clip replay inside the Mind-Reader HUD.
- **Spacetime Gravitational Scroll & Singularity Launch**: Toggleable `Sci-Fi Physics` feed pill enabling scroll-velocity Doppler stretch with cyan/amber chromatic glow, cursor gravitational lensing with accretion rings, and a `320ms` black-hole singularity launch animation into playback.
- **Laser X-Ray Frame Scanner (`X`)**: Sweeping holographic laser scanline over the active video frame to extract on-screen code snippets (with one-click `Copy Code`) and identified scene objects/tools via Gemini Vision.

### Fixed
- Placed the `Mind-Reader` control pill cleanly outside `left.overflow_hidden()` in `src/player/view.rs` so it renders across all desktop window sizes, fixed `Shift+M` mute key collisions, guarded `Test Cryo Freeze (3s)` against premature auto-resume while the camera is active, and surfaced Gemini API errors cleanly in the Darija HUD.

## [1.2.6] - 2026-12-02

### Fixed
- **Desktop `Skip silence` Filter**: Replaced silent property writes with labeled libmpv `af add @skipsilence:lavfi=[silenceremove=stop_periods=-1:stop_duration=0.3:stop_threshold=-30dB:detection=peak]` / `af remove @skipsilence` commands, logged mpv return codes and active `af` readback, and re-applied the filter in `MpvEvent::FileLoaded`.
- **Android TV In-App Updater & Installer**: Fixed release lookup to prioritize `android-tv-v*` releases with valid `.apk` assets over `/releases/latest`, bypassed OkHttp disk cache during APK downloads, validated `PK` ZIP magic bytes and byte counts before launch, and added `ACTION_INSTALL_PACKAGE` fallback in `AppUpdater` and `<queries>`.

## [1.2.5] - 2026-12-02

### Fixed
- **Desktop `Skip silence` Filter**: Replaced silent `set_property_string("af", ...)` calls with labeled libmpv `af add @skipsilence:lavfi=[silenceremove=stop_periods=-1:stop_duration=0.3:stop_threshold=-30dB:detection=peak]` / `af remove @skipsilence` commands, added return-code and active-`af` readback logging, ensured re-application in `MpvEvent::FileLoaded`, and removed dead `silencedetect` speed-override logic.

## [1.2.4] - 2026-12-02

### Fixed
- **AI Video Summarization (Gemini)**: Switched default model to `gemini-3.5-flash-lite` with an ordered HTTP `404` fallback chain (`["gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-3.5-flash", "gemini-2.5-flash-lite"]`) plus live `/v1beta/models` auto-discovery so new API keys never hit `404`.
- **Desktop Player & UI**: Enforced single-slot replacement for bottom-left toasts in `src/ui/mod.rs` and updated `Skip silence` in `src/player/controller.rs` to apply `lavfi=[silenceremove=stop_periods=-1:stop_duration=0.35:stop_threshold=-38dB]` across toggles, seeks, and quality reloads.

## [1.2.3] - 2026-12-02

### Fixed
- **AI Video Summarization (Gemini)**: Updated the primary Gemini API model from `gemini-2.5-flash` / `gemini-2.0-flash` to `gemini-3.8-flash` with an automatic fallback loop across `["gemini-3.8-flash", "gemini-2.5-flash"]` on HTTP `404` / `503`.

## [1.2.2] - 2026-12-02

### Added
- **AI Video Summarization (Gemini)**: Instant TL;DW video summaries in Darija, Arabic, English, and French across Desktop GPUI (`Shift+S` / OSD button), Android TV player (OSD `AI Summary` modal with RTL alignment & Regenerate), and the Companion QR Web UI (`:8787`), backed by SQLite caching and shared `assahtout-core` summarization.

### Fixed
- **Android TV Remote `Back` (`Retour`) Navigation**: Proper Cobalt-style route back-stack across all screens, priority dismissal and D-Pad focus restoration for open overlays/dialogs (`AuthDialog`, `UpdateDialog`, `AI Summary`, Sleep Timer, Player drawer/menus), `targetSdk 35` `OnBackPressedDispatcher` compatibility, and rail-first + double-back exit guard (`"Press Back again to exit"` within 2 seconds) on `Home`.
