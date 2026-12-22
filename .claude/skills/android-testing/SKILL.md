---
name: android-testing
description: |
  Testing conventions for SetListSync (KMP commonTest) - ViewModel unit tests with kotlin.test, kotlinx-coroutines-test, StandardTestDispatcher, hand-written fake repositories, SavedStateHandle, plus guidance for optional Turbine/AssertK and Compose UI tests. Use this skill whenever writing or reviewing tests for ViewModels, use cases, repositories or Compose screens. Trigger on phrases like "write a test", "unit test the ViewModel", "test a repository", "fake repository", "runTest", "BaseViewModelTest", "Turbine", or "ComposeTestRule".
---

# SetListSync Testing

## Stack (what is actually configured)

| Concern | Library |
|---|---|
| Framework + assertions | `kotlin.test` (`@Test`, `@BeforeTest`, `@AfterTest`, `assertEquals`, `assertTrue`, `assertNull`…) |
| Coroutines | `kotlinx-coroutines-test` (`runTest`, `StandardTestDispatcher`, `Dispatchers.setMain`) |
| Doubles | hand-written **fakes** in `composeApp/src/commonTest/kotlin/…/fake/` — no mocking library |
| DI tests | `koin-test` is on the classpath |

Tests live in **`commonTest`** so they run on every target; run them with `./gradlew :composeApp:jvmTest` (fast). This is why **JUnit5 is not used** (JVM-only). Turbine and AssertK are multiplatform and *could* be added to `commonTest.dependencies` via the version catalog, but are **not adopted** — don't write tests that import them unless you also add them in the same change and the user agrees.

Existing coverage: user auth, band detail/edit/members, songs, song detail, one use-case flow. **Gaps:** `GigDetailViewModel`, `GigEditViewModel`, `MainViewModel`, `SettingsViewModel`, repository impls, DAOs, Room migrations.

## ViewModel tests

Dominant pattern (used by most existing tests): a `StandardTestDispatcher` set as Main in `@BeforeTest` / reset in `@AfterTest`, `runTest(testDispatcher)`, and small helpers that collect `uiState` / `event` in `backgroundScope` so the cold flows are active. `feature/BaseViewModelTest` factors the dispatcher setup out (only `UserAuthViewModelTest` uses it so far) — extend it for new tests rather than copying the boilerplate again.

```kotlin
@OptIn(ExperimentalCoroutinesApi::class)
class BandDetailViewModelTest {
    private val testScheduler = TestCoroutineScheduler()
    private val testDispatcher = StandardTestDispatcher(testScheduler)

    private val fakeRepo = FakeBandRepository()
    private val fakeSongRepo = FakeSongRepository()
    private val fakeGigRepo = FakeGigRepository()
    private val bandId = "band-1"

    private val viewModel by lazy {                       // lazy: seed fakes before init runs
        BandDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("bandId" to bandId)),   // no mocking needed
            observeBand = ObserveBandUseCase(fakeRepo),
            deleteBand = DeleteBandUseCase(fakeRepo),
            observeSongs = ObserveSongsUseCase(fakeSongRepo),
            observeGigs = ObserveGigsForBandUseCase(fakeGigRepo),
            deleteGig = DeleteGigUseCase(fakeGigRepo)
        )
    }

    @BeforeTest fun setUp() { Dispatchers.setMain(testDispatcher) }
    @AfterTest fun tearDown() { Dispatchers.resetMain() }

    private fun TestScope.collectUiState() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }
    private fun TestScope.collectEvents(sink: MutableList<BandDetailEvent>) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.event.collect { sink.add(it) } }
    }

    @Test
    fun `when band emits, state has band and isLoading false`() = runTest(testDispatcher) {
        collectUiState()
        fakeRepo.bandFlow.value = Band(id = bandId, name = "Test Band")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("Test Band", viewModel.uiState.value.band?.name)
    }
}
```

Guidelines:
- The VM's `event` is a `MutableSharedFlow` **without replay** — start collecting **before** triggering the action, otherwise the event is lost.
- `uiState` built with `stateIn(WhileSubscribed)` only runs while collected: subscribe (`launch { viewModel.uiState.collect {} }` or `uiState.first { … }`) before asserting.
- Instantiate use cases with the fakes (`ObserveBandUseCase(fakeRepo)`); don't fake use cases.
- Test user-visible behaviour: state after a `UiEvent`, events emitted, fake side effects (`fakeGigRepo.deletedGigId`).
- One behaviour per test, backtick names.

## Fakes

One fake per repository interface in `commonTest/.../fake/` (`FakeBandRepository`, `FakeGigRepository`, `FakeSongRepository`, `FakeSongNoteRepository`, `FakeSongCatalogRepository`, `FakeUserPreferencesRepository`; a `FakeUserRepository` also sits under `core/data/user`). In-memory map + a `MutableStateFlow` for `observe*` methods, public knobs for failures/inspection:

```kotlin
class FakeGigRepository : GigRepository {
    private val gigs = mutableMapOf<String, Gig>()
    val gigsFlow = MutableStateFlow<List<Gig>>(emptyList())
    var deletedGigId: String? = null
    override suspend fun addGig(gig: Gig) { gigs[gig.id] = gig; gigsFlow.value = gigs.values.toList() }
    override fun observeGigsByBandId(bandId: String): Flow<List<Gig>> = gigsFlow
    /* … */
}
```

**Whenever a repository interface is added or changed, update its fake in the same change** — otherwise `commonTest` stops compiling (it has happened: `build: fix TU compile`).

## Dispatchers

ViewModels use `viewModelScope` → just `Dispatchers.setMain(...)` (done by `BaseViewModelTest`). Only inject a `CoroutineDispatcher` into a non-ViewModel class that switches to `Dispatchers.IO` *and* is unit-tested (a `DispatcherProvider` interface exists in `common/util`).

## Not yet set up (propose before doing)

- **Room/DAO/migration tests**: need an in-memory builder per platform (`androidUnitTest`, `jvmTest`); worth adding for `MIGRATION_2_3…5_6` given the hand-written SQL.
- **Compose UI tests**: Compose Multiplatform `compose.uiTest` (`runComposeUiTest`) would work in `jvmTest`/`commonTest`; the Screen/Root split makes Screens testable with plain `UiState` + `onScreenEvent = {}` + `eventFlow = emptyFlow()`. Use a Robot class only once a screen has ≥ 3 UI tests.
- **CI**: no CI yet; tests are only run locally.

## What to test

- Every ViewModel (state transitions, effects, validation) and every use case with real logic (`ComputeGigDurationUseCase`, import-sets-from-gig, reorder…).
- Repository mappers with non-trivial conversion (`GigEntity.sets` JSON ↔ `GigSet`).
- Prefer fakes over mocks; don't test Compose layout trivia.
