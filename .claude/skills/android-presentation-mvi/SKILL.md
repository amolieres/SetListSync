---
name: android-presentation-mvi
description: |
  Presentation layer conventions for SetListSync (KMP, MVVM/MVI-style unidirectional flow) - UiState, UiEvent (user actions), Event (one-time effects), ViewModel, Root/Screen composable split, UI models, user-facing error text, and route arguments with SavedStateHandle. Use this skill whenever creating or reviewing a ViewModel, defining screen state, UI events or one-time events, structuring Root/Screen composables, mapping errors to UI strings, or handling process death. Trigger on phrases like "add a ViewModel", "create a screen", "MVI", "UiState", "UiEvent", "state", "event", "screen composable", "UiText", "SavedStateHandle", or "UI model".
---

# SetListSync Presentation Layer

Unidirectional data flow: the ViewModel exposes one `StateFlow<UiState>`, receives user actions through one function, and emits one-time effects on a separate flow. **Follow the naming below, which differs from the generic MVI skill (`Action` → `UiEvent`).**

## Files per screen

In `feature/<feature>/presentation/`:

| File | Content |
|---|---|
| `XxxRoute.kt` | `@Serializable` object / data class (see **android-navigation**) |
| `XxxUiState.kt` | single `data class` with defaults, may expose derived `val`s (e.g. `isFormValid`) |
| `XxxUiEvent.kt` | `sealed interface` of **user actions** (`FirstNameChanged`, `Submit`, `OnGigClicked(gigId)`…) |
| `XxxEvent.kt` | `sealed interface` of **one-time effects** (`NavigateBack`, `NavigateToGigDetail(gigId)`, `OnSubmitSuccess(user)`) |
| `XxxViewModel.kt` | state + `onScreenEvent(UiEvent)` + `event: SharedFlow<Event>` |

In `feature/<feature>/ui/`: `XxxRoot.kt`, `XxxScreen.kt`, plus sub-components, and the feature's `…NavGraph.kt`.

```kotlin
sealed interface BandDetailUiEvent {                 // user actions
    data object OnToggleEditing : BandDetailUiEvent
    data class OnGigClicked(val gigId: String) : BandDetailUiEvent
}
sealed interface BandDetailEvent {                   // one-time effects
    data object NavigateBack : BandDetailEvent
    data class NavigateToGigDetail(val gigId: String) : BandDetailEvent
}
```

Naming of user actions: `On<Thing><Clicked|Changed>` in band screens, `<Field>Changed`/`Submit` in forms — pick the style of the surrounding feature. Prefer `data object` for parameterless cases in new code (existing files use plain `object`).

## ViewModel

```kotlin
class XxxViewModel(
    savedStateHandle: SavedStateHandle,          // only when the route has arguments
    private val doSomething: DoSomethingUseCase  // use cases, not repositories or DAOs
) : ViewModel() {

    val bandId: String = checkNotNull(savedStateHandle.get<String>("bandId"))  // key = route property name

    private val _event = MutableSharedFlow<XxxEvent>()
    val event: SharedFlow<XxxEvent> = _event.asSharedFlow()

    val uiState: StateFlow<XxxUiState> = combine(observeA(bandId), observeB(bandId), _viewState) { a, b, view ->
        XxxUiState(isLoading = false, a = a, b = b, isEditing = view.isEditing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), XxxUiState())

    fun onScreenEvent(event: XxxUiEvent) { when (event) { /* … */ } }
}
```

Rules:
- Depend on **use cases** (`core/domain/*/usecase`), never on repositories/DAOs directly.
- Two common shapes: (a) `MutableStateFlow<UiState>` updated with `.update { it.copy(…) }` (user, settings forms); (b) `combine(observeX…, private _viewState).stateIn(...)` when the screen mostly mirrors Room flows (band detail). Use (b) for reactive data, (a) for forms. Never replace the whole state object.
- Route arguments come from `SavedStateHandle` (Navigation fills it from the route class); expose `val <arg>` if the Root needs it for callbacks.
- Emit effects with `viewModelScope.launch { _event.emit(...) }`. Keep effects for navigation / one-shot UI; everything else is state.
- Use `viewModelScope` directly — don't inject dispatchers into ViewModels.
- Long-running actions: set a loading flag in state, reset it in all outcomes.

## Root / Screen split

**Separate files** in this project (`XxxRoot.kt`, `XxxScreen.kt`).

```kotlin
// XxxRoot.kt — only place that knows the ViewModel and navigation callbacks
@Composable
fun BandDetailRoot(
    onNavigateBack: () -> Unit,
    onNavigateToMembers: (String) -> Unit
) {
    val viewModel: BandDetailViewModel = koinViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()   // new code; existing Roots use collectAsState()
    BandDetailScreen(
        uiState = uiState,
        eventFlow = viewModel.event,
        onScreenEvent = viewModel::onScreenEvent,
        onNavigateBack = onNavigateBack,
        onNavigateToMembers = { onNavigateToMembers(viewModel.bandId) }
    )
}

// XxxScreen.kt — stateless, previewable
@Composable
fun BandDetailScreen(
    uiState: BandDetailUiState,
    eventFlow: Flow<BandDetailEvent>,
    onScreenEvent: (BandDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToMembers: () -> Unit
) {
    LaunchedEffect(eventFlow) {
        eventFlow.collect { event ->
            when (event) {
                BandDetailEvent.NavigateBack -> onNavigateBack()
                BandDetailEvent.NavigateToMembers -> onNavigateToMembers()
            }
        }
    }
    /* UI */
}
```

Conventions: the Screen receives the event `Flow` and collects it in a `LaunchedEffect` (this is the project's pattern — there is no `ObserveAsEvents` helper); previews pass `eventFlow = emptyFlow()`. Navigation lambdas given to the Screen are argument-free; the Root binds the ids.
Use `collectAsStateWithLifecycle()` (dependency `lifecycle-runtime-compose` is already present) for new Roots; migrating the 11 existing `collectAsState()` calls is a separate cleanup.

## UI models

Only create a `XxxUi` model when a domain model needs UI-specific formatting. Most screens today put domain models (`Band`, `Gig`, `Song`) directly in the state — acceptable; formatting helpers live in `core/util` (`DurationFormatter`) or are computed in the state's derived `val`s. Notation-dependent display (FR Do/Ré/Mi vs EN C/D/E) goes through `NoteNotation` / `SongKey`.

## User-facing text and errors

**Rule for new code: no hardcoded user-facing strings.** Text lives in `composeResources/values/strings.xml` (EN) + `values-fr/strings.xml` (FR) and is read with `stringResource(Res.string.x)` in composables.

Current reality: ViewModels/use cases still put raw English strings in `error: String?` (`UserAuthViewModel`, `LoginUserUseCase`, `CreateUserUseCase`). Fixing it is a tracked cleanup. Until then, when touching such code, prefer exposing a small error type/enum in the state and mapping it to `stringResource` in the Screen, rather than adding more `String` messages. If a `UiText` wrapper is introduced, it should wrap `org.jetbrains.compose.resources.StringResource` (not Android `R.string` ids).

## Process death

Route arguments already survive via `SavedStateHandle`. For long forms (song detail, gig edit) persist only essential fields in `savedStateHandle`, not the whole state. Note this app targets desktop/iOS too, where process death is not an Android-style concern — don't add it speculatively.

## Naming

| Thing | Convention | Example |
|---|---|---|
| ViewModel | `<Screen>ViewModel` | `BandDetailViewModel` |
| State | `<Screen>UiState` | `BandDetailUiState` |
| User action | `<Screen>UiEvent` | `BandDetailUiEvent` |
| One-time effect | `<Screen>Event` | `BandDetailEvent` |
| Route | `<Screen>Route` | `BandDetailRoute` |
| Root / Screen | `<Screen>Root` / `<Screen>Screen` | `BandDetailRoot` |
| ViewModel handler | `onScreenEvent(event)` | |

## Checklist: adding a screen

- [ ] `XxxRoute`, `XxxUiState`, `XxxUiEvent`, `XxxEvent`, `XxxViewModel` in `feature/…/presentation`
- [ ] `XxxRoot` + `XxxScreen` (+ ≥ 1 realistic `@Preview` per meaningful state) in `feature/…/ui`
- [ ] Register `viewModel` in `viewModelModule` (**android-di-koin**) and the destination in the feature's nav graph (**android-navigation**)
- [ ] Strings added to both `values/strings.xml` and `values-fr/strings.xml`
- [ ] ViewModel test with fakes (**android-testing**)
