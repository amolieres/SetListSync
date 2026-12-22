---
name: android-module-structure
description: Project layout, package/dependency rules, and (future) modularization guidance for the SetListSync KMP project. Use this skill whenever deciding where a new class, feature, use case or screen should live, adding a Gradle module, touching version catalogs or Gradle config, or asking "how should I structure this", "where does X live", "add a feature", "add a module", "convention plugin". Describes the CURRENT single-module layout first; multi-module/convention-plugin guidance is kept only as a future option.
---

# SetListSync Project Structure

## Current state (follow this)

Gradle modules (`settings.gradle.kts`): `:composeApp`, `:shared`, `:androidApp`. `:server` exists on disk but is not included yet (Phase 2). There is **no `:core:*` / `:feature:*` split and no `:build-logic`** — layering is enforced by **packages inside `composeApp`**, under `composeApp/src/commonMain/kotlin/com/amolieres/setlistync/`:

```
core/domain/<area>/{model,repository,usecase}   areas: user, band (band, members, gigs, sets), song, preferences
core/data/                                       repository impls, local/ (Room), preferences/ (DataStore), remote/<provider>/ (Ktor + dto)
core/network/ApiConfig.kt                        git-ignored API keys
core/util/                                       small pure helpers
feature/<feature>/presentation/                  ViewModel, UiState, UiEvent, Event, Route
feature/<feature>/ui/                            Root, Screen, components, NavGraph
app/navigation|theme|designsystem/               NavHost, Material 3 theme, AppDimens + App* components
common/di|util/                                  Koin modules, expect/actual platform helpers
```

Features today: `user`, `main`, `settings`, `band/{creation,detail,edit,members,songs,songDetail,gig/detail,gig/edit}`.

### Dependency rules (packages)

| Package | May import |
|---|---|
| `feature/*/presentation` | `core/domain`, other features' `Route` classes only for navigation |
| `feature/*/ui` | own `presentation`, `app/designsystem`, `app/theme`, `core/domain` models |
| `core/data` | `core/domain` |
| `core/domain` | nothing outside `core/domain` (pure Kotlin, no Room/Ktor/Compose) |
| `common/di` | everything (wiring only) |

Known violation, do not replicate: `UserPreferencesRepository` interface lives in `core/data/preferences` and is imported by domain use cases. New repository interfaces go in `core/domain/<area>/repository`.

### Where does new code go?

- New domain concept → `core/domain/<area>/model`, interface in `.../repository`, use cases in `.../usecase` (one class per use case, `operator fun invoke`).
- New persistence → `core/data/local/{entity,dao}` + `core/data/<area>/XxxRepositoryImpl` (see **android-data-layer** for the Room checklist).
- New external API → `core/data/remote/<provider>/` (`XxxApi` + `dto/`) exposed through a domain repository interface.
- New screen → `feature/<feature>/{presentation,ui}`; a sub-screen of an existing feature goes in a sub-package (`feature/band/gig/edit`). See **android-presentation-mvi**.
- Reusable UI → `app/designsystem/components` (prefix `App`). Feature-specific UI stays in the feature's `ui` package.
- Platform specifics → `expect` in `commonMain/.../common/util|di`, `actual` in `androidMain`/`iosMain`/`jvmMain`.
- Register everything in Koin (see **android-di-koin**) and add a `Fake…` in `commonTest/.../fake/` for any new repository interface (see **android-testing**).

### Source sets

`composeApp` targets Android (KMP library plugin `com.android.kotlin.multiplatform.library`), iOS (`iosArm64`, `iosSimulatorArm64`, static framework `ComposeApp`) and JVM desktop. **No Web target** (`webMain/` is an unused leftover). Room/DataStore are not available for JS/Wasm. Only `:shared` still declares js/wasmJs.

### Gradle / catalog rules

- All versions and coordinates in `gradle/libs.versions.toml`; never hardcode a version in a `build.gradle.kts`.
- Room KSP: add the compiler to every `ksp<Target>` configuration (see `composeApp/build.gradle.kts`).
- Never commit local Artifactory changes in `settings.gradle.kts` or `ApiConfig.kt`.

---

## Future option: modularization (only when a concrete need appears)

Not planned for Phase 1. Reasonable triggers: Phase 2 server sharing domain models/DTOs with the app (extract to `:shared`), build times, or enforcing boundaries. If/when that happens, the target layout is:

```
:androidApp / :composeApp (entry points)
:build-logic                    ← convention plugins (kmp-library, compose, koin, ktor, room)
:core:domain | :core:data | :core:presentation | :core:design-system
:feature:<name>:{domain,data,presentation}
```

with rules: domain depends on nothing; data and presentation depend on domain; features never depend on each other (cross-feature navigation via lambda callbacks); everything may use `core:domain`. Extract in this order: `core:domain` (models + repository interfaces) → `core:design-system` (`app/designsystem` + `app/theme`) → one feature at a time. Do not start this without an explicit request.
