# Mulic (Metrolist Fork)

Mulic is a personalized Android fork of [Metrolist](https://github.com/MetrolistGroup/Metrolist) designed to stay easy to rebase/merge with upstream YouTube API fixes.

## Identity & Layout

- **App Name:** `Mulic` (`Mulic Debug` for debug builds)
- **Package ID (`applicationId`):** `com.koumori.mulic`
- **Upstream `namespace`:** kept as `com.metrolist.android` to avoid churn during merges
- **Working Branch:** `mulic`
- **Upstream Remote:** `upstream` → `https://github.com/MetrolistGroup/Metrolist.git`
- **Fork Remote:** `origin` → `https://github.com/K0UM0RI/mulic.git` (once created)
- **Isolated Mulic Code:** `shared/src/commonMain/kotlin/com/metrolist/shared/mulic/` (`MulicConfig.kt`)
- **In-App Updater:** points to `K0UM0RI/mulic` GitHub Releases (`Mulic.apk`)
- **Crash Reporting:** upstream Sentry telemetry disabled (`includeCrashReporting = false`)

## Roadmap

1. **Phase 1 (Done):** Custom identity, isolated `MulicConfig` / `MulicFeatures` scaffold, updater pointed at `K0UM0RI/mulic`, free `ubuntu-latest` signed GitHub Actions release workflow.
2. **Phase 2 (Done):** Spotify-style layout defaults (keeping Metrolist's M3 theme for easy merges), 1-tap Offline Mode toggle, Spotify-style Library filter order, bloat hidden via `MulicFeatures` flags, 1-tap sleep timer presets with fade-out enabled by default.
3. **Phase 3 (Done):** Unbiased Fisher-Yates `TrueShuffleEngine`, anti-repeat start/reshuffle, strict offline playable filtering, and instant offline big-playlist loading with unit tests.
4. **Phase 4 (Done):** Offline YouTube watch-history queuing enabled by default + `MulicOfflineHistoryBridge` and `WorkManager` background replay worker (`MulicOfflineHistorySyncWorker`) feeding offline listens back into YTM Recap & suggestions.
5. **Phase 5 (Done):** Custom listening stats synced to Google Drive's hidden `appDataFolder` (`drive.appdata`, native Android Google Account Picker via `play-services-auth`, zero embedded secrets, rolling snapshots, conflict-free merge + unit tests).

## Upstream Sync Workflow

```powershell
git fetch upstream
git checkout mulic
git merge upstream/main
```

Keep Mulic-specific logic inside `com.metrolist.shared.mulic` and guard upstream touch points behind `MulicFeatures` flags so upstream merges stay small and predictable.

## First-Time GitHub & Release Signing Setup

1. **Authenticate GitHub CLI on Windows (one-time):**
   ```powershell
   gh auth login
   ```

2. **Create the `K0UM0RI/mulic` repo and push:**
   ```powershell
   gh repo create K0UM0RI/mulic --private --source . --remote origin --push
   ```
   *(If you want the in-app updater to download releases without authentication tokens, make the repo **public** or mirror signed releases to a separate public release repo.)*

3. **Disable upstream Metrolist GitHub Actions workflows:**
   In GitHub → **Actions**, disable the inherited upstream Metrolist workflows so only **`Mulic Android Release`** runs (avoiding missing `blacksmith` runners and upstream secrets).

4. **Generate your Android release keystore (keep it private & backed up):**
   ```powershell
   keytool -genkeypair -v `
     -keystore androidApp\mulic-release.jks `
     -alias mulic `
     -keyalg RSA -keysize 2048 -validity 10000
   ```
   `*.jks` and `key.properties` are already gitignored.

5. **Add 4 GitHub Actions Secrets** (Settings → Secrets and variables → Actions):
   - `KEYSTORE_PATH`: base64-encoded contents of `mulic-release.jks`
     ```powershell
     [Convert]::ToBase64String([IO.File]::ReadAllBytes("androidApp\mulic-release.jks"))
     ```
   - `KEYSTORE_PASSWORD`: keystore password
   - `KEY_ALIAS`: `mulic`
   - `KEY_PASSWORD`: key password

6. **Cut a release:**
   ```powershell
   git tag v14.2.1
   git push origin v14.2.1
   ```
   Or trigger **Actions → Mulic Android Release → Run workflow** manually (`publish_release: false` builds and uploads the APK artifact without publishing a release).

## Local OAuth SHA-1 Helper (Phase 5)

Run `scripts\mulic_oauth_sha1.ps1` to print Debug and Release SHA-1/SHA-256 fingerprints for Google Drive `appDataFolder` setup (see [docs/mulic-google-drive-setup.md](docs/mulic-google-drive-setup.md)).
