# Contributing to Mulic

Mulic is an Android and Windows desktop fork of [Metrolist](https://github.com/MetrolistGroup/Metrolist) licensed under GPL-3.0. Contributions, bug fixes, and pull requests are welcome. See [docs/mulic-development.md](docs/mulic-development.md) for the full architecture and conflict-free contribution guide.

## Getting Started

- **Target branch:** Open pull requests against `mulic` (the default branch).
- **Platform scope:** Mulic ships Android (`androidApp` + `shared`) and Windows desktop (`desktopApp` + `shared`). iOS (`iosApp`) is preserved from upstream for clean merges.
- **Keep upstream diffs minimal:** Put new Mulic code under `com.metrolist.shared.mulic`, `com.metrolist.android.mulic`, or `com.metrolist.desktop.mulic` with minimal hooks in upstream files so future `upstream/main` merges stay clean. Never hardcode overrides in upstream files — add a setting in `Settings.kt` defaulted via `MulicFeatures` in `MulicConfig.kt`.

## Strings & Localization

- Never hardcode user-facing text in Kotlin. Add English strings to `shared/src/commonMain/composeResources/values/strings.xml` and reference them via `stringResource(Res.string.<key>)`.
- Use plain apostrophes (`'`, not `\'`) in `shared/src/commonMain/composeResources/values/strings.xml`.
- Never manually edit `values-*/strings.xml` locale catalogs.

## Building & Testing

- Upstream Metrolist builds require **Java 25**, **Android compileSdk 37.2**, and **NDK 30.0.16248370**.
- Pull requests automatically run the **Mulic PR Check** workflow (`.github/workflows/mulic-pr-check.yml`), which validates `strings.xml`, runs `:shared:testAndroidHostTest`, and compiles `:androidApp:compileStandardDebugKotlin`.
- Add unit tests under `shared/src/commonTest/` for sync/merge logic, parsers, codecs, backup/restore, or data-integrity fixes.

## Pull Request Guidelines

- Keep each PR focused on one bug or feature and use Conventional Commits (e.g., `fix(mulic): ...`, `feat(mulic): ...`).
- Do not bump `appVersion` in `gradle.properties` (releases are versioned and published via CI).
- Fill in the `AI usage:` line in the PR template honestly (or write `AI usage: No AI was used.`).
- General-purpose fixes that also apply to upstream Metrolist are encouraged to be contributed upstream as well.
