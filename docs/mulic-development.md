# Mulic development guide

Mulic is an Android and Windows desktop fork of [Metrolist](https://github.com/MetrolistGroup/Metrolist) maintained on the `mulic` branch. This guide explains how to separate Mulic changes from upstream Metrolist changes, avoid merge conflicts with `upstream/main`, and prepare clean pull requests for either repository.

Base build setup, module layout, and upstream policies live in [development.md](development.md), [checks.md](checks.md), [strings.md](strings.md), and [AGENTS.md](../AGENTS.md). Follow those documents first, then apply the fork rules below.

## Deciding where a change belongs

Every change falls into one of two tracks. Pick the track before you create a branch.

| Track | Examples | Target branch | Allowed Mulic references |
| --- | --- | --- | --- |
| Mulic-only | Branding, `MulicAboutScreen`, Google Drive `appDataFolder` sync and backup, Windows Inno Setup installer, fork updater URLs, Mulic default settings | `mulic` on `K0UM0RI/mulic` | Yes, inside `mulic` packages and `MulicConfig` / `MulicFeatures` |
| Upstream-eligible | Bug fixes, crash fixes, playback or cache reliability, performance improvements, opt-in features that fit Metrolist | `<type>/<short-kebab-case>` off `upstream/main` | None |

Upstream Metrolist rejects several categories of features outright, listed under "Rejected features" in [AGENTS.md](../AGENTS.md). Do not open upstream PRs for rejected features. If a feature is useful for Mulic and does not belong upstream, keep it isolated on `mulic` behind a setting.

When you fix a bug or performance issue that also affects Metrolist, build the fix off `upstream/main` first, open the upstream PR, and cherry-pick the clean commit onto `mulic`. Do not mix Mulic branding or `MulicFeatures` flags into that commit.

## Keeping upstream merges conflict-free

Mulic regularly merges `upstream/main` to pick up YouTube API and playback fixes. Keep diffs against upstream files small so merges stay predictable.

### Package and file isolation

Put new Mulic logic, models, workers, and UI screens in dedicated packages:

- `shared/src/commonMain/kotlin/com/metrolist/shared/mulic/`
- `shared/src/jvmSharedMain/kotlin/com/metrolist/shared/mulic/`
- `androidApp/src/main/kotlin/com/metrolist/android/mulic/`
- `desktopApp/src/jvmMain/kotlin/com/metrolist/desktop/mulic/`

Call into those packages from upstream files with short 1 to 5 line hooks instead of rewriting upstream screens or services in place. Do not delete upstream screens, settings, or helpers that Mulic disables by default. Gate them behind a setting or a `MulicFeatures` flag so upstream edits to those files continue to merge cleanly.

### Identity and storage boundaries

Keep these boundaries intact across Android and desktop:

- Keep the Android Gradle `namespace` as `com.metrolist.android`. Only `applicationId` changes to `com.koumori.mulic` (`com.koumori.mulic.debug` for debug builds).
- Keep internal storage, cache, and XDG directory names unchanged (for example, `metrolist` data folders). Renaming internal storage paths breaks upgrades for existing users by orphaning databases, downloads, and WebView cookies.
- Centralize fork URLs, repository slugs, APK names, and backup filename prefixes in `MulicConfig` (`shared/src/commonMain/kotlin/com/metrolist/shared/mulic/MulicConfig.kt`).
- Keep `com.metrolist.shared.mulic.**`, `com.metrolist.android.mulic.**`, and `com.metrolist.desktop.mulic.**` preserved in ProGuard rules when adding serialized models or reflection-accessed classes.

### Setting-first rule

Never hardcode a fork-only UI or behavior override directly in an upstream file. Add a real preference in `PreferenceKeys.kt` and `Settings.kt`, default it ON in Mulic through `MulicFeatures`, and preserve upstream behavior when the user turns it OFF.

Do this:

```kotlin
// shared/src/commonMain/kotlin/com/metrolist/shared/constants/PreferenceKeys.kt
val CompactPlayerControlsKey = booleanPreferencesKey("compactPlayerControls")

// shared/src/commonMain/kotlin/com/metrolist/shared/settings/Settings.kt
var compactPlayerControls by preference(
    CompactPlayerControlsKey,
    MulicFeatures.SPOTIFY_LAYOUT,
)

// Upstream player screen hook
if (compactPlayerControls) {
    CompactPlayerTransportControls(...)
} else {
    StandardPlayerTransportControls(...)
}
```

Do not do this:

```kotlin
// Replaces upstream UI directly with no setting and causes merge conflicts on every player update.
if (MulicFeatures.SPOTIFY_LAYOUT) {
    // 120 lines of inline custom player UI pasted into PlayerLayout.kt
}
```

This rule gives users a way back to stock Metrolist behavior, keeps upstream code paths compiling, and lets opt-in features move upstream later without a rewrite.

### Intentionally removed upstream features

When Mulic intentionally removes an upstream UI feature instead of exposing a setting for it, gate the removal behind a dedicated `MulicFeatures` flag (keeping upstream files intact for clean merges) and record it here:

- **Home mood/activity filter bar (`MulicFeatures.REMOVE_HOME_GENRE_CHIPS`):** The top `Energize` / `Commute` / `Relax` / `Feel good` chip bar on Home and its `hideHomeGenreChips` Settings toggle are removed on Android and Desktop because Mulic's Home sub-tabs replace top-level Home filtering and active mood chips hid the sub-tabs across sessions. `HomeViewModel` auto-clears any persisted `selectedChip` while keeping `uiState.chips` available internally for continuation feeds.
- **Support prompt (`SupportPrompt()`):** Omitted from Android `MetrolistApp.kt` and desktop `Main.kt`.

## Cross-device sync, display profiles, and UI invariants

Mulic syncs settings, listening stats, and display profiles between Android and Windows desktop via Google Drive `appDataFolder`. New settings and UI tweaks must respect these invariants.

### Non-portable and sync-excluded keys

Any preference that depends on device hardware, OS capabilities, window geometry, startup registration, local file paths, or per-device automation must be excluded from cross-device sync in `shared/src/commonMain/kotlin/com/metrolist/shared/settings/Settings.kt`.

- Add device-local keys to `nonPortableKeys` when they must not move across backup or sync (for example, `AutoDriveBackupEnabledKey` or `ActiveDisplayProfileFontFallbackKey`).
- Add sync-only exclusions to `syncExcludedKeys` when a key belongs in a local backup archive but must not overwrite another device during Drive sync.

```kotlin
private val nonPortableKeys = setOf(
    // ...
    AutoDriveBackupEnabledKey.name,
    ActiveDisplayProfileFontFallbackKey.name,
)
```

### Display profiles and cross-platform fonts

When you add a visual or layout setting that users expect to save with their appearance setup, wire it into `DisplayProfiles.kt` (`DisplayProfileSnapshot`, `captureCurrent`, `apply`, and `isModified`).

Font names differ across Android and desktop. Any display profile or synced font setting must pass through the platform font availability check (`DisplayProfiles.fontAvailabilityCheck`) and record a local fallback instead of crashing or silently writing a broken font back to Drive.

### Material shapes and stock player sliders

Follow these UI rules in both shared and platform code:

- Route every `MaterialShapes` shape usage through `.orPlain()` so the `squigglyShapes` setting works consistently everywhere.
- Keep the DEFAULT (Standard) player seek bar on the stock Material 3 `Slider`. Only pass the player palette through `colors`. Do not replace or restyle its thumb, track, or dimensions.
- Take UI icons from `MetrolistIcons` and `MetrolistIconsBrand` under `shared/src/commonMain/kotlin/com/metrolist/shared/ui/icons/`. Add missing Material Symbols there with `materialSymbol` instead of adding new vector XML drawables.

## Strings, branding, and locale rules

- Never hardcode user-facing text in Kotlin. Add English strings only to `shared/src/commonMain/composeResources/values/strings.xml` and read them with `stringResource(Res.string.<key>)` or `pluralStringResource(Res.plurals.<key>, ...)`.
- Prefix Mulic-only string keys with `mulic_` so they never collide with new upstream keys during merges.
- Use plain straight apostrophes (`'`) in `shared/src/commonMain/composeResources/values/strings.xml`, not `\'`. `GenerateAndroidStringsTask` escapes quotes automatically for Android.
- Never edit `values-*/strings.xml` locale catalogs manually. Crowdin regenerates those files upstream.
- Validate `strings.xml` as well-formed XML with zero duplicate keys after every edit.
- Never hardcode `"en"` or `"US"` as silent locale fallbacks. Derive locale defaults from system locale, user settings, or resource directories.
- Replace user-facing `"Metrolist"` labels with `"Mulic"` on fork screens, installers, and exported filenames, while keeping upstream Metrolist attribution and GPL-3.0 credits intact (such as inside `MulicAboutScreen` and `LICENSE`).

## Contributing upstream to Metrolist

Follow this workflow when opening PRs against `MetrolistGroup/Metrolist`:

1. Fetch `upstream` and check open and closed issues and PRs to avoid duplicating existing or assigned work.
2. Create a fresh branch off `upstream/main` named `<type>/<short-kebab-case-description>` (for example, `fix/offline-playlist-cache`).
3. Verify zero Mulic references exist in the diff (`mulic`, `MulicConfig`, `MulicFeatures`, `K0UM0RI`).
4. Respect the upstream test policy in [AGENTS.md](../AGENTS.md). Only add tests for parsers, decoders, database migrations, backup/restore, credential/crypto code, and protocol codecs. Do not add view model, UI state, layout, or mock-mirror tests.
5. For `perf` PRs, include before-and-after benchmarks measured on the same hardware under the same workload for both the base revision and your branch.
6. Format changed Kotlin files with `ktlint --format` and run the relevant Gradle checks from [checks.md](checks.md).
7. Use Conventional Commits for commit messages and PR titles. Keep PR bodies to a few plain sentences without lists, include `fixes: #<issue>` or `related to: #<issue>` when applicable, and include a visible `AI usage:` line naming any AI models used (or `AI usage: No AI was used.`).
8. Check CI jobs after pushing and address review feedback on the PR branch before merging or cherry-picking.

## Upstream sync, versioning, and CI releases

- Preview an upstream merge without modifying your working tree:
  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts\mulic_upstream_sync.ps1 -DryRun
  ```
- Merge `upstream/main` into `mulic`, resolve conflicts by preserving isolated Mulic hooks, and verify `strings.xml` plus `git diff --check` before pushing.
- After every upstream merge, audit deleted files and moved settings (`git diff --diff-filter=D --name-only <prev>..HEAD` and UI/settings diffs) and report any features, buttons, or settings that upstream moved or removed.
- Never bump `appVersion` in `gradle.properties` during regular feature or fix commits.
- Cut signed Android and Windows releases by opening Actions, selecting `Mulic Release (Android + Windows)` (`.github/workflows/mulic-release.yml`), and clicking Run workflow on branch `mulic`. The workflow bumps `gradle.properties`, builds `Mulic.apk`, `Mulic-Setup-Windows.exe`, and `SHA256SUMS.txt`, updates `docs/` and `MULIC.md`, tags `v<X.Y.Z>`, and publishes the GitHub Release.
- Avoid running duplicate check workflows concurrently while a release workflow is already running on free runners.

## AI-assisted contributions

Contributors using AI coding agents should enforce these habits:

- Check `git status` before editing and never stage, revert, or reformat unrelated files.
- Scope searches to the relevant module (`androidApp/`, `shared/src/commonMain/`, `shared/src/jvmSharedMain/`, or `desktopApp/`). Skip generated outputs, vendored modules, and `values-*/strings.xml`.
- Search for line numbers before reading large files (`strings.xml`, `MusicService.kt`, `PlayerScreen.kt`, `PlayerLayout.kt`) and read only the needed line window.
- Keep local agent notes, keystores, and workspace helper directories excluded in `.git/info/exclude` (never commit `MULIC_AGENTS.md`, `MULIC_NOTES.md`, `.mulic-local/`, `.agents/`, `*.jks`, or `key.properties`).
- Run build, lint, or diff checks and report actual results without inventing verification.
- Declare every AI model used on the `AI usage:` line of upstream PR bodies.

## Pre-PR checklist

### For Mulic PRs (targeting `mulic`)

- [ ] New Mulic code lives under a `mulic` package with minimal hooks in upstream files.
- [ ] Behavior or UI changes use a preference in `PreferenceKeys.kt` and `Settings.kt` defaulted via `MulicFeatures`, with upstream behavior intact when OFF.
- [ ] Device-specific or non-syncable keys are listed in `Settings.nonPortableKeys` or `Settings.syncExcludedKeys`.
- [ ] New appearance settings are wired into `DisplayProfiles.kt`, and any `MaterialShapes` use `.orPlain()`.
- [ ] User-facing strings live in `values/strings.xml` with `mulic_` keys and plain apostrophes, and XML validation passes with zero duplicates.
- [ ] No local-only files, secrets, or manual `appVersion` bumps are in `git status`.
- [ ] Relevant checks and `git diff --check` pass.

### For upstream Metrolist PRs (targeting `upstream/main`)

- [ ] Branch is based on latest `upstream/main` with zero Mulic references in the diff.
- [ ] Change is not on the upstream rejected-features list and does not duplicate an existing or assigned PR.
- [ ] Tests follow [AGENTS.md](../AGENTS.md) (no UI, view model, or mock-mirror tests).
- [ ] Performance PRs include same-hardware before-and-after benchmarks.
- [ ] Kotlin changes are formatted with `ktlint --format`, PR body is plain prose with `AI usage:`, and CI is green.
