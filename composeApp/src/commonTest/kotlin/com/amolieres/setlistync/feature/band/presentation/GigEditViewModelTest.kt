package com.amolieres.setlistync.feature.band.presentation

import androidx.lifecycle.SavedStateHandle
import com.amolieres.setlistync.core.domain.band.model.Gig
import com.amolieres.setlistync.core.domain.band.model.GigSet
import com.amolieres.setlistync.core.domain.band.usecase.CreateGigUseCase
import com.amolieres.setlistync.core.domain.band.usecase.GetGigUseCase
import com.amolieres.setlistync.core.domain.band.usecase.ObserveGigsForBandUseCase
import com.amolieres.setlistync.core.domain.band.usecase.UpdateGigUseCase
import com.amolieres.setlistync.fake.FakeGigRepository
import com.amolieres.setlistync.feature.band.gig.edit.presentation.GigEditEvent
import com.amolieres.setlistync.feature.band.gig.edit.presentation.GigEditUiEvent
import com.amolieres.setlistync.feature.band.gig.edit.presentation.GigEditViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class GigEditViewModelTest {

    private val testScheduler = TestCoroutineScheduler()
    private val testDispatcher = StandardTestDispatcher(testScheduler)

    private val gigRepo = FakeGigRepository()
    private val bandId = "band-1"

    private fun viewModel(gigId: String? = null): GigEditViewModel {
        val args = buildMap<String, Any?> {
            put("bandId", bandId)
            if (gigId != null) put("gigId", gigId)
        }
        return GigEditViewModel(
            savedStateHandle = SavedStateHandle(args),
            getGig = GetGigUseCase(gigRepo),
            createGig = CreateGigUseCase(gigRepo),
            updateGig = UpdateGigUseCase(gigRepo),
            observeGigsForBand = ObserveGigsForBandUseCase(gigRepo)
        )
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.collect(vm: GigEditViewModel, events: MutableList<GigEditEvent> = mutableListOf()) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.event.collect { events.add(it) } }
    }

    // ── Create mode ──────────────────────────────────────────────────────────

    @Test
    fun `create mode starts empty and not loading`() = runTest(testDispatcher) {
        val vm = viewModel()
        collect(vm)
        advanceUntilIdle()

        assertFalse(vm.isEditMode)
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("", vm.uiState.value.venueInput)
    }

    @Test
    fun `save in create mode creates a trimmed gig and navigates to its detail`() = runTest(testDispatcher) {
        val vm = viewModel()
        val events = mutableListOf<GigEditEvent>()
        collect(vm, events)
        advanceUntilIdle()

        vm.onScreenEvent(GigEditUiEvent.OnVenueChanged("  Le Bataclan  "))
        vm.onScreenEvent(GigEditUiEvent.OnExpectedDurationChanged("90"))
        vm.onScreenEvent(GigEditUiEvent.OnDateSelected(1_000_000L))
        vm.onScreenEvent(GigEditUiEvent.OnSaveClicked)
        advanceUntilIdle()

        val created = gigRepo.getGigsByBandId(bandId).single()
        assertEquals("Le Bataclan", created.venue)
        assertEquals(90, created.expectedDurationMinutes)
        assertEquals(Instant.fromEpochMilliseconds(1_000_000L), created.date)
        assertEquals(created.id, assertIs<GigEditEvent.NavigateToGigDetail>(events.single()).gigId)
    }

    @Test
    fun `blank venue and non numeric duration are saved as null`() = runTest(testDispatcher) {
        val vm = viewModel()
        collect(vm)
        advanceUntilIdle()

        vm.onScreenEvent(GigEditUiEvent.OnVenueChanged("   "))
        vm.onScreenEvent(GigEditUiEvent.OnExpectedDurationChanged("abc"))
        vm.onScreenEvent(GigEditUiEvent.OnSaveClicked)
        advanceUntilIdle()

        val created = gigRepo.getGigsByBandId(bandId).single()
        assertNull(created.venue)
        assertNull(created.expectedDurationMinutes)
    }

    @Test
    fun `date picker opens and a selection closes it`() = runTest(testDispatcher) {
        val vm = viewModel()
        collect(vm)
        advanceUntilIdle()

        vm.onScreenEvent(GigEditUiEvent.OnDatePickerOpen)
        assertTrue(vm.uiState.value.showDatePicker)

        vm.onScreenEvent(GigEditUiEvent.OnDateSelected(5_000L))
        assertFalse(vm.uiState.value.showDatePicker)
        assertEquals(5_000L, vm.uiState.value.dateMillis)
    }

    // ── Import ───────────────────────────────────────────────────────────────

    @Test
    fun `importing a previous gig copies its fields and sets then saves them`() = runTest(testDispatcher) {
        val sets = listOf(GigSet("set1", orderedSongIds = emptyList()))
        gigRepo.addGig(
            Gig(
                id = "old", bandId = bandId, venue = "Olympia",
                date = Instant.fromEpochMilliseconds(2_000L), expectedDurationMinutes = 60, sets = sets
            )
        )
        val vm = viewModel()
        collect(vm)
        advanceUntilIdle()

        vm.onScreenEvent(GigEditUiEvent.OnImportClicked)
        assertTrue(vm.uiState.value.showImportSheet)
        vm.onScreenEvent(GigEditUiEvent.OnImportGigSelected("old"))

        val state = vm.uiState.value
        assertFalse(state.showImportSheet)
        assertEquals("Olympia", state.venueInput)
        assertEquals(2_000L, state.dateMillis)
        assertEquals("60", state.expectedDurationInput)
        assertEquals(sets, state.importedSets)

        vm.onScreenEvent(GigEditUiEvent.OnSaveClicked)
        advanceUntilIdle()

        val copy = gigRepo.getGigsByBandId(bandId).first { it.id != "old" }
        assertEquals(sets, copy.sets)
    }

    @Test
    fun `importing an unknown gig changes nothing`() = runTest(testDispatcher) {
        val vm = viewModel()
        collect(vm)
        advanceUntilIdle()

        vm.onScreenEvent(GigEditUiEvent.OnImportClicked)
        vm.onScreenEvent(GigEditUiEvent.OnImportGigSelected("missing"))

        assertTrue(vm.uiState.value.showImportSheet)
        assertEquals("", vm.uiState.value.venueInput)
    }

    // ── Edit mode ────────────────────────────────────────────────────────────

    @Test
    fun `edit mode pre-fills the form from the existing gig`() = runTest(testDispatcher) {
        gigRepo.addGig(
            Gig(
                id = "g1", bandId = bandId, venue = "Olympia",
                date = Instant.fromEpochMilliseconds(3_000L), expectedDurationMinutes = 45
            )
        )
        val vm = viewModel("g1")
        assertTrue(vm.uiState.value.isLoading)
        collect(vm)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(vm.isEditMode)
        assertFalse(state.isLoading)
        assertEquals("Olympia", state.venueInput)
        assertEquals(3_000L, state.dateMillis)
        assertEquals("45", state.expectedDurationInput)
    }

    @Test
    fun `save in edit mode updates the gig, keeps its sets and navigates back`() = runTest(testDispatcher) {
        val sets = listOf(GigSet("set1", orderedSongIds = emptyList()))
        gigRepo.addGig(Gig(id = "g1", bandId = bandId, venue = "Olympia", sets = sets))
        val vm = viewModel("g1")
        val events = mutableListOf<GigEditEvent>()
        collect(vm, events)
        advanceUntilIdle()

        vm.onScreenEvent(GigEditUiEvent.OnVenueChanged("Zénith"))
        vm.onScreenEvent(GigEditUiEvent.OnSaveClicked)
        advanceUntilIdle()

        val updated = assertNotNull(gigRepo.getGig("g1"))
        assertEquals("Zénith", updated.venue)
        assertEquals(sets, updated.sets)
        assertIs<GigEditEvent.NavigateBack>(events.single())
    }

    @Test
    fun `unknown gig in edit mode stops loading with an empty form`() = runTest(testDispatcher) {
        val vm = viewModel("missing")
        collect(vm)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isLoading)
        assertEquals("", vm.uiState.value.venueInput)
    }
}
