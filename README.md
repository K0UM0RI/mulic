<div align="center">
  <h1>Mulic</h1>
  <p><strong>A personalized Android fork of <a href="https://github.com/MetrolistGroup/Metrolist">Metrolist</a> for YouTube Music.</strong></p>
  <p>
    <a href="https://github.com/K0UM0RI/mulic/releases/latest"><img src="https://img.shields.io/github/v/release/K0UM0RI/mulic?style=for-the-badge&labelColor=0d1117" alt="Latest release" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/github/license/K0UM0RI/mulic?style=for-the-badge&labelColor=0d1117" alt="License" /></a>
    <a href="https://github.com/K0UM0RI/mulic/releases"><img src="https://img.shields.io/github/downloads/K0UM0RI/mulic/total?style=for-the-badge&labelColor=0d1117" alt="Downloads" /></a>
  </p>
  <p>
    <a href="https://github.com/K0UM0RI/mulic/releases/latest/download/Mulic.apk">Download APK</a> ·
    <a href="https://k0um0ri.github.io/mulic/">Website</a> ·
    <a href="https://k0um0ri.github.io/mulic/privacy.html">Privacy Policy</a> ·
    <a href="https://k0um0ri.github.io/mulic/terms.html">Terms of Service</a>
  </p>
</div>

## What differs from upstream Metrolist

Mulic keeps upstream Metrolist's YouTube Music playback engine and Material 3 design while isolating personal tweaks so `upstream/main` merges stay small and clean:

- **Spotify-style defaults & minimal settings:** Streamlined settings focused on YouTube Music and Spotify-like defaults (dark theme, system refresh rate, English-only UI, audio-first playback, auto-download playlist additions).
- **1-tap Offline Mode & Sleep Timer presets:** Quick offline mode toggle and one-tap sleep timer presets with fade-out enabled by default.
- **Offline shuffle & big-playlist handling:** Strict offline playable filtering, instant offline playlist loading, and anti-repeat shuffle start paired with upstream spread shuffle.
- **Offline YouTube history replay:** Queues offline listens and replays them to YouTube Music when back online so Recap and recommendations stay accurate.
- **Google Drive stats sync:** Syncs listening stats to Google Drive's hidden `appDataFolder` (`drive.appdata`) with native Android account selection and zero embedded secrets.
- **No Sentry telemetry:** Upstream crash reporting is disabled (`includeCrashReporting = false`).
- **In-app self-updater:** Checks and downloads signed `Mulic.apk` releases from `K0UM0RI/mulic`.

## Documentation

- [MULIC.md](MULIC.md) — Identity, architecture, roadmap, upstream sync workflow, and automated release pipeline.
- [docs/mulic-google-drive-setup.md](docs/mulic-google-drive-setup.md) — Google Cloud `drive.appdata` OAuth setup guide.
- [SECURITY.md](SECURITY.md) — Security reporting instructions for Mulic and upstream Metrolist.

## Attribution & License

Mulic is built on top of [Metrolist](https://github.com/MetrolistGroup/Metrolist) by the Metrolist development team and is distributed under the [GNU General Public License v3.0](LICENSE).

## Disclaimer

This project is not affiliated with, funded, authorized, or endorsed by YouTube, Google LLC, MetroList MLS, or their affiliates and subsidiaries. Using third-party clients to access YouTube Music may violate YouTube's Terms of Service; use at your own risk.
