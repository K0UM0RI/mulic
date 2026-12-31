<div align="center">
  <h1><img src="assets/logo/wordmark.svg" width="420" alt="Mulic" /></h1>
  <p><strong>A fast, customizable YouTube Music client for Android and Windows, forked from <a href="https://github.com/MetrolistGroup/Metrolist">Metrolist</a>.</strong></p>
  <p>
    <a href="https://github.com/K0UM0RI/mulic/releases/latest"><img src="https://img.shields.io/github/v/release/K0UM0RI/mulic?style=for-the-badge&labelColor=0d1117" alt="Latest release" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/github/license/K0UM0RI/mulic?style=for-the-badge&labelColor=0d1117" alt="License" /></a>
    <a href="https://github.com/K0UM0RI/mulic/releases"><img src="https://img.shields.io/github/downloads/K0UM0RI/mulic/total?style=for-the-badge&labelColor=0d1117" alt="Downloads" /></a>
    <img src="https://img.shields.io/badge/Android-APK-3DDC84?style=for-the-badge&logo=android&logoColor=white&labelColor=0d1117" alt="Android APK" />
    <img src="https://img.shields.io/badge/Windows-x64%20Installer-0078D6?style=for-the-badge&logo=windows&logoColor=white&labelColor=0d1117" alt="Windows x64 Installer" />
  </p>
  <p>
    <a href="https://github.com/K0UM0RI/mulic/releases/latest/download/Mulic.apk">Download Android APK</a> ·
    <a href="https://github.com/K0UM0RI/mulic/releases/latest/download/Mulic-Setup-Windows.exe">Download Windows Installer</a> ·
    <a href="https://k0um0ri.github.io/mulic/">Website</a> ·
    <a href="https://k0um0ri.github.io/mulic/privacy.html">Privacy Policy</a> ·
    <a href="https://k0um0ri.github.io/mulic/terms.html">Terms of Service</a>
  </p>
</div>

## Downloads & Installation

| Platform | Download | Notes |
| :--- | :--- | :--- |
| **Android (Universal APK)** | [`Mulic.apk`](https://github.com/K0UM0RI/mulic/releases/latest/download/Mulic.apk) | Signed universal APK (`com.koumori.mulic`) with in-app self-updater. |
| **Windows (x64 Installer)** | [`Mulic-Setup-Windows.exe`](https://github.com/K0UM0RI/mulic/releases/latest/download/Mulic-Setup-Windows.exe) | Windows installer supporting all-users (`Program Files`, UAC) or current-user install, with Start Menu shortcut and seamless in-app updates. |
| **Checksums** | [`SHA256SUMS.txt`](https://github.com/K0UM0RI/mulic/releases/latest/download/SHA256SUMS.txt) | SHA-256 verification hashes for all release artifacts. |

> **Note:** Windows builds are currently unsigned, so Windows SmartScreen may show an "Unknown publisher" prompt on first launch. Click **More info → Run anyway** to start the app.

## What differs from upstream Metrolist

Mulic keeps upstream Metrolist's YouTube Music playback engine and Material 3 design while isolating personal tweaks so `upstream/main` merges stay small and clean.

### Shared (Android & Windows)

- **True Shuffle & Offline-Aware Queues:** Unbiased Fisher-Yates shuffle with repeat avoidance and instant offline playlist loading.
- **1-Tap Offline Mode & Offline History Replay:** Quick offline toggle in the top bar; queued offline listens replay to YouTube Music automatically when back online so Recap and recommendations stay accurate.
- **Reworked Player & Sleep Timer:** Streamlined player transport row with 1-tap Add to Playlist, plus 1-tap sleep timer presets with fade-out enabled by default.
- **Private Google Drive Sync & Backup:** Syncs listening stats and full database/settings backups privately across Android and Windows using Google Drive's hidden `appDataFolder` (`drive.appdata`), with native Google sign-in on Android and browser OAuth + DPAPI token encryption on Windows.
- **Appearance & Customization:** Toggle to disable Material Expressive squiggly shapes across the app, organized settings subpages, and Spotify-style library filter order.
- **Privacy-First & Self-Updating:** Upstream Sentry crash telemetry disabled; in-app update checks pointed at `K0UM0RI/mulic`.

### Android-Specific

- **Home Screen Widgets:** Skinny `4×1` Material You Mini Player, tap-to-play `2×2` Song Cover widget, monochrome Dot Matrix widget, and `4×2` player with shuffle & repeat controls.
- **Battery & Background Efficiency:** Offload polling backoff, lifecycle-aware collectors, installed-widget IPC short-circuiting, and battery/storage-aware WorkManager sync constraints.

## Documentation

- [MULIC.md](MULIC.md) — Identity, architecture, roadmap, upstream sync workflow, and automated release pipeline.
- [docs/mulic-google-drive-setup.md](docs/mulic-google-drive-setup.md) — Google Cloud `drive.appdata` OAuth setup guide.
- [SECURITY.md](SECURITY.md) — Security reporting instructions for Mulic and upstream Metrolist.

## Attribution & License

Mulic is built on top of [Metrolist](https://github.com/MetrolistGroup/Metrolist) by the Metrolist development team and is distributed under the [GNU General Public License v3.0](LICENSE).

## Disclaimer

This project is not affiliated with, funded, authorized, or endorsed by YouTube, Google LLC, MetroList MLS, or their affiliates and subsidiaries. Using third-party clients to access YouTube Music may violate YouTube's Terms of Service; use at your own risk.
