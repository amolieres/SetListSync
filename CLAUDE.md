# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

SetListSync is a collaborative setlist manager for bands built with Kotlin Multiplatform (KMP + Compose Multiplatform). Package root: `com.amolieres.setlistync`.

- **Phase 1 (local, offline manager)** — almost complete: users, bands, members, songs (Deezer + GetSongBPM enrichment), gigs with multiple sets, drag-and-drop reorder, FR/EN. Remaining: member-specific song notes (domain/DAO exist, no UI), printer management. PDF and image (PNG) export are done: `core/export/SetlistLayout` (shared page layout as `DrawOp`s), `SetlistPdfGenerator` (dependency-free PDF writer, commonMain), `SetlistImageRenderer` (Compose `ImageBitmap` + `expect fun ImageBitmap.encodePng()`) and per-platform `ExportFileSharer` (share sheet on Android/iOS, save dialog on desktop), triggered from a PDF/Image menu in `GigDetailScreen`.
- **Phase 2 (live sync, backend)** and **Phase 3 (AI setlist builder)** — not started. `server/` is a Ktor "hello world".

`README.md` holds the roadmap and the feature status table; keep it in sync when a feature lands.

## Modules

| Module | Targets | Role |
|---|---|---|
| `composeApp/` | Android (KMP library), iOS, JVM desktop | All app code (UI + domain + data). Namespace `...setlistync.library` |
| `androidApp/` | Android | Thin `com.android.application` wrapper: `MainActivity` calls `App { androidContext(...) }` |
| `shared/` | Android, iOS, JVM, JS, WasmJs | Tiny shared lib (`Greeting`, `Platform`, constants). No UI, no app logic |
| `server/` | JVM | Ktor/Netty stub for Phase 2. **Not included in `settings.gradle.kts`** — `:server:run` does not work until `include(":server")` is added |
| `iosApp/` | iOS | Xcode wrapper around the `ComposeApp` static framework |

Only `:composeApp`, `:shared`, `:androidApp` are included in `settings.gradle.kts`. **There is no Web target in `composeApp`** (`composeApp/src/webMain/` and the `webpack.config.d/` folder are leftovers from the template and are not compiled); only `shared` still declares js/wasmJs.

## Build Commands

```bash
./gradlew :androidApp:installDebug          # Android app (use this one to run on device/emulator)
./gradlew :androidApp:assembleDebug
./gradlew :composeApp:run                   # Desktop (JVM)
./gradlew :composeApp:jvmTest               # Fast unit tests (commonTest runs here)
./gradlew test                              # Everything
./gradlew :composeApp:compileKotlinJvm      # Quick compile check
```

iOS: open `iosApp/` in Xcode. To check iOS compilation from the CLI: `./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64`.

Gradle 9.6.0 (wrapper, required by AGP 9.5), daemon JVM 21 (`gradle/gradle-daemon-jvm.properties`), configuration cache and build cache enabled.

### Local setup gotchas

- **`core/network/ApiConfig.kt` is git-ignored but required** (`GetSongBpmApi` imports it). A fresh clone does not compile until you create it:
  ```kotlin
  package com.amolieres.setlistync.core.network
  object ApiConfig { const val GET_SONG_BPM_API_KEY = "<key from https://getsongbpm.com/api>" }
  ```
- `local.properties` (git-ignored) must contain `sdk.dir`.
- `settings.gradle.kts` in the working tree may carry an **uncommitted** change adding two private R2S Artifactory repos in `pluginManagement`; it reads `ARTIFACTORY_USER`/`ARTIFACTORY_PASSWORD` env vars or the `artifactoryUser`/`artifactoryPassword` Gradle properties (`~/.gradle/gradle.properties`). The committed version does not need them. Never commit that change (private infra on a personal project).

## Architecture

Clean Architecture + MVVM with unidirectional data flow, **single module** (`composeApp`), layers separated by package under `composeApp/src/commonMain/kotlin/com/amolieres/setlistync/`:

```
core/
  domain/<area>/{model,repository,usecase}   → pure Kotlin. areas: user, band (band+members+gigs+sets), song, preferences
  data/                                      → repository impls, Room (local/), DataStore (preferences/), Ktor APIs (remote/)
  network/ApiConfig.kt                       → API keys (git-ignored)
  util/                                      → DurationFormatter
feature/<feature>/{presentation,ui}          → user, main, settings, band/{creation,detail,edit,members,songs,songDetail,gig/detail,gig/edit}
app/
  navigation/AppNavGraph.kt                  → NavHost, assembles feature graphs
  theme/ designsystem/                       → Material 3 theme, AppDimens, reusable App* components
common/
  di/                                        → Koin modules
  util/                                      → expect/actual: database builder, DataStore, dispatchers
```

Known layering leak: use cases import `UserPreferencesRepository` from `core.data.preferences` (its interface lives in data, not domain). Don't copy this for new code — put interfaces in `core/domain/*/repository`.

### Presentation pattern (per screen)

Files in `feature/<x>/presentation/`: `XxxViewModel`, `XxxUiState` (data class), `XxxUiEvent` (sealed — **user actions** sent to the VM via `onScreenEvent`), `XxxEvent` (sealed — **one-time effects** such as navigation, emitted via `SharedFlow`), `XxxRoute` (`@Serializable` nav route).
Files in `feature/<x>/ui/`: `XxxRoot` (gets the VM from Koin, collects state, wires navigation callbacks — existing Roots use `collectAsState()`, new ones should use `collectAsStateWithLifecycle()`), `XxxScreen` (stateless, previewable), plus sub-components.

Note the naming differs from the `android-presentation-mvi` skill (`Action`/`Event`) — see "Skills" below.

### Navigation

Type-safe Navigation Compose. Each screen has a `@Serializable` route (`BandDetailRoute(bandId)`, `UserAuthRoute`, …) in its `presentation` package. Each feature exposes a `NavGraphBuilder.xxxGraph(navController)` (`userGraph`, `mainGraph`, `settingsGraph`, `bandGraph`) assembled in `AppNavGraph`. `Root` composables receive `onNavigateXxx` lambdas; `navController` is only used in the graph file. Start destination is `UserAuthRoute`, which auto-logs in from DataStore and navigates away.

### Dependency Injection (Koin)

Five modules, loaded in `App.kt`: `platformModule` (`expect val`, DB + DataStore per platform), `networkModule` (HttpClient, Deezer/GetSongBPM APIs, `SongCatalogRepository`), `repositoryModule` (DAOs + repositories), `useCaseModule` (`factory`), `viewModelModule`. A new use case/ViewModel must be registered in the matching module (constructor args are positional `get()` — keep the order in sync).

### Persistence

- **Room** (`core/data/local/`) — Android, iOS, Desktop only. Currently **version 6**, schemas exported to `composeApp/schemas/` (1..6.json). Entities: User, Band, BandMember, Song, SongNote, Gig. There is **no SetList table**: a gig's sets are stored as JSON in `GigEntity.sets` (list of `GigSet` with ordered song ids). Migrations are hand-written in `SetListSyncDatabase.companion` (2→3 … 5→6; nothing before v2).
  When adding/changing an `@Entity`: register it in `@Database`, bump `version`, write the `Migration`, add it to the migration list **in each of the three platform builders** (`Database.android.kt`, `Database.ios.kt`, `Database.desktop.kt` — duplicated, easy to forget one), and commit the generated schema JSON.
- **DataStore** (`core/data/preferences/`) — session (user id, password), notation preference FR/EN.
- **Remote** (`core/data/remote/`) — Deezer search + GetSongBPM (BPM/key) through Ktor (OkHttp/Darwin/Java engines), exposed as `SongCatalogRepository`.

### Resources / i18n

All strings in `composeApp/src/commonMain/composeResources/values/strings.xml` (EN) and `values-fr/strings.xml` (FR), accessed through `Res.string.*`. Do not hardcode user-facing strings. (Known violations: error messages in `UserAuthViewModel`, `LoginUserUseCase`, `CreateUserUseCase`.) Tonality display goes through `NoteNotation`/`SongKey` (FR Do/Ré/Mi vs EN C/D/E).

## Testing

`composeApp/src/commonTest` — `kotlin.test` + `kotlinx-coroutines-test`, hand-written fakes in `fake/` (no mocking lib, no Turbine, no JUnit5). Base class `feature/BaseViewModelTest`. Covered: User auth, Band detail/edit/members, Songs, SongDetail, GigDetail, PDF generator, layout, document mapper, PNG renderer (jvmTest). **Not covered**: `GigEditViewModel`, `MainViewModel`, `SettingsViewModel`, repositories, DAOs, migrations. Run with `./gradlew :composeApp:jvmTest`. Add a fake in `fake/` whenever a new repository interface is created.

## Known issues / debt (as of 2026-12)

- **Passwords are stored and compared in clear text** (`CreateUserUseCase` has a `TODO: Need to hash password ASAP`; field is even named `passwordHash`). Also persisted in DataStore.
- `ApiConfig.kt` git-ignored without template (see above).
- `README.md` was found out of date on: Room version (says v3, is v6), "SetList entities", Web run instructions, server run instructions, test list.
- `HttpClient` `Logging` is `LogLevel.ALL` in `networkModule`, which logs request URLs including the GetSongBPM `api_key` query parameter.
- Errors are modelled with `kotlin.Result` + `Exception(message)` and hardcoded English strings, not typed errors.
- `settings.gradle.kts` lists neither `:server` nor a Web target.

## Dependency Versions

Everything is centralized in `gradle/libs.versions.toml` (no hardcoded versions in build files). Current (bumped 2026-12-21): Kotlin 2.3.20, KSP 2.3.16, AGP 9.5.3 (new `com.android.kotlin.multiplatform.library` plugin, `kotlin { android { } }` block), Compose Multiplatform 1.13.0 (Material3 1.13.0, hot-reload 1.3.0), Room 2.8.5 + sqlite-bundled 2.7.1, DataStore 1.3.0, Koin 4.2.2, Ktor 3.6.3, Coroutines 1.11.0, Serialization 1.13.0, Lifecycle 2.11.0, `sh.calvin.reorderable` 3.1.0. compileSdk 37.2 (`android-compileSdk` + `android-compileSdkMinor`; Compose 1.13 requires ≥ 37.1), targetSdk 36, minSdk 24, JVM target 11.

## Skills (`.claude/skills/`)

Eight `android-*` skills, **adapted to this project** (each opens with its SetListSync specifics; the remainder is generic reference). When they conflict with the code, the project-specific section wins; the existing code wins over generic text unless the task is an explicit migration.

| Skill | Use for | Key adaptation |
|---|---|---|
| `android-module-structure` | where code lives, package/dependency rules | single module, packages as layers; modularization only a future option |
| `android-presentation-mvi` | ViewModel / UiState / UiEvent / Event / Root+Screen | `UiEvent` = user actions, `Event` = effects; Root and Screen in separate files |
| `android-navigation` | routes + graphs | flat graphs per feature, `SavedStateHandle` args |
| `android-di-koin` | Koin modules | 5 modules in `common/di`, assembled in `App()` |
| `android-data-layer` | repositories, Room, Ktor | `XxxRepositoryImpl` over DAOs, Room checklist, API key handling |
| `android-error-handling` | typed `Result` | **not adopted yet** — target for a planned cleanup |
| `android-testing` | tests | `kotlin.test` + fakes in `commonTest`, no JUnit5/Turbine/AssertK |
| `android-compose-ui` | composables | Compose MP resources (`Res.*`), `app/designsystem`, previews |

There is no Kotlin-specific skill; general Kotlin conventions follow the official style (`kotlin.code.style=official`).
