# Mulic (Metrolist Fork)

Mulic is a personalized Android and Windows desktop fork of [Metrolist](https://github.com/MetrolistGroup/Metrolist) designed to stay easy to rebase/merge with upstream YouTube API fixes.

## Identity & Layout

- **App Name:** `Mulic` (`Mulic Debug` for debug builds)
- **Android Package ID (`applicationId`):** `com.koumori.mulic` (`Mulic.apk`)
- **Windows Desktop Identity:** App ID `com.koumori.mulic.desktop` · AUMID `Mulic.Desktop` (`Mulic-Setup-Windows.exe`)
- **Upstream `namespace`:** kept as `com.metrolist.android` to avoid churn during merges
- **Working Branch:** `mulic`
- **Upstream Remote:** `upstream` → `https://github.com/MetrolistGroup/Metrolist.git`
- **Fork Remote:** `origin` → `https://github.com/K0UM0RI/mulic.git`
- **Landing Page & Legal:** [k0um0ri.github.io/mulic](https://k0um0ri.github.io/mulic/) ([Privacy](https://k0um0ri.github.io/mulic/privacy.html) · [Terms](https://k0um0ri.github.io/mulic/terms.html))
- **Latest Signed Release:** [v14.2.18](https://github.com/K0UM0RI/mulic/releases/tag/v14.2.18) (`Mulic.apk`)
- **Isolated Mulic Code:** `shared/src/commonMain/kotlin/com/metrolist/shared/mulic/` (`MulicConfig.kt`)
- **Contributor & Fork Development Guide:** [docs/mulic-development.md](docs/mulic-development.md)
- **In-App Updater:** points to `K0UM0RI/mulic` GitHub Releases (`Mulic.apk` on Android, `DesktopUpdateManager` on Windows)
- **Crash Reporting:** upstream Sentry telemetry disabled (`includeCrashReporting = false`)

## Roadmap

1. **Phase 1 (Done):** Custom identity, isolated `MulicConfig` / `MulicFeatures` scaffold, updater pointed at `K0UM0RI/mulic`, free `ubuntu-latest` signed GitHub Actions release workflow.
2. **Phase 2 (Done):** Spotify-style layout defaults (keeping Metrolist's M3 theme for easy merges), 1-tap Offline Mode toggle, Spotify-style Library filter order, full Metrolist feature set kept intact, 1-tap sleep timer presets with fade-out enabled by default.
3. **Phase 3 (Done):** Unbiased Fisher-Yates `TrueShuffleEngine`, anti-repeat start/reshuffle, strict offline playable filtering, and instant offline big-playlist loading with unit tests.
4. **Phase 4 (Done):** Offline YouTube watch-history queuing enabled by default + `MulicOfflineHistoryBridge` and `WorkManager` background replay worker (`MulicOfflineHistorySyncWorker`) feeding offline listens back into YTM Recap & suggestions.
5. **Phase 5 (Done):** Custom listening stats synced to Google Drive's hidden `appDataFolder` (`drive.appdata`, native Android Google Account Picker via `play-services-auth`, zero embedded secrets, rolling snapshots, conflict-free merge + unit tests).
6. **Performance & Battery (Done):** Audio offload background polling backoff (`PlaybackPollingPolicy` / `ExoPlaybackPlayer`), lifecycle-aware root collectors and update checks (`MetrolistApp`), installed-widget IPC short-circuit (`InstalledWidgetCache`), conditional offline history periodic sync (`MulicOfflineHistorySyncWorker`), and battery/storage WorkManager constraints (`AutomaticBackupWorker` / `MulicDriveStatsSyncWorker`).
7. **Windows Desktop (Done):** Branded Windows x64 Inno Setup installer (`Mulic-Setup-Windows.exe`) with seamless silent in-app updates via `DesktopUpdateManager`, `MulicAboutScreen`, and parallel CI builds in `Mulic Release (Android + Windows)`.

## Automated Update & Release Pipeline

Run these one-line commands from the repo root on Windows PowerShell:

- **Preflight & integrity check:**
  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts\mulic_pipeline.ps1 -CheckOnly
  ```
- **Preview an upstream sync without merging:**
  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts\mulic_upstream_sync.ps1 -DryRun
  ```
- **Preview the next patch release (no files modified, nothing pushed):**
  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts\mulic_pipeline.ps1 -BumpPatch -DryRun
  ```
- **Cut a signed release (triggers in-app self-updater on installed phones):**
  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts\mulic_pipeline.ps1 -BumpPatch
  ```
  Automatically bumps `gradle.properties` (`chore(mulic): bump appVersion`), updates `docs/` + `MULIC.md` (`docs(mulic): update site and docs`), pushes `mulic` and tag `v<X.Y.Z>`, auto-generates release notes from git commits in GitHub Actions, watches CI, and verifies `Mulic.apk` + GitHub Pages.
- **Sync upstream & run a non-publishing CI test build:**
  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts\mulic_pipeline.ps1 -SyncUpstream -TestBuildOnly
  ```
- **1-click release from GitHub Actions (no local commands needed):**
  Open **Actions → Mulic Release (Android + Windows) → Run workflow** on branch `mulic`, select `bump: patch` or `minor` (or enter `app_version`), check `publish_release: true`, and keep `commit_version: true`. CI builds and signs `Mulic.apk` (plus `Mulic-Setup-Windows.exe` when `build_windows` is enabled), commits the updated `gradle.properties`, `docs/`, and `MULIC.md`, tags `v<X.Y.Z>`, and publishes the GitHub Release (without re-triggering a duplicate workflow run).

## Upstream Sync Workflow

```powershell
git fetch upstream
git checkout mulic
git merge upstream/main
```

Keep Mulic-specific logic inside `com.metrolist.shared.mulic` and guard upstream touch points behind `MulicFeatures` flags so upstream merges stay small and predictable.

## GitHub Releases & Signing Reference

`K0UM0RI/mulic` is live with only the **`Mulic Release (Android + Windows)`** workflow enabled and signing secrets configured. To set up a fresh fork or cut a new release:

1. **Authenticate GitHub CLI on Windows:**
   ```powershell
   gh auth login
   ```
2. **Generate an Android release keystore (keep it private and backed up):**
   ```powershell
   keytool -genkeypair -v `
     -keystore androidApp\mulic-release.jks `
     -alias mulic `
     -keyalg RSA -keysize 2048 -validity 10000
   ```
   `*.jks` and `key.properties` are gitignored.
3. **Upload the 4 GitHub Actions Secrets:** `KEYSTORE_PATH` (base64 of `mulic-release.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS` (`mulic`), `KEY_PASSWORD`.
4. **Cut a release:**
   ```powershell
   git tag v14.2.18
   git push origin v14.2.18
   ```
   Or trigger **Actions → Mulic Release (Android + Windows) → Run workflow** (`publish_release: false` builds and uploads the APK and Windows installer artifacts without publishing a release).

## Local OAuth SHA-1 Helper (Phase 5)

Run `scripts\mulic_oauth_sha1.ps1` to print Debug and Release SHA-1/SHA-256 fingerprints for Google Drive `appDataFolder` setup (see [docs/mulic-google-drive-setup.md](docs/mulic-google-drive-setup.md)).
