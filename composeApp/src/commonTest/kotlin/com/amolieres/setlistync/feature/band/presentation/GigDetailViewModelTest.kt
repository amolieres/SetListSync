package com.amolieres.setlistync.feature.band.presentation

import androidx.lifecycle.SavedStateHandle
import com.amolieres.setlistync.core.domain.band.model.Gig
import com.amolieres.setlistync.core.domain.band.model.GigSet
import com.amolieres.setlistync.core.domain.band.usecase.AddSetToGigUseCase
import com.amolieres.setlistync.core.domain.band.usecase.ComputeSetlistDurationUseCase
import com.amolieres.setlistync.core.domain.band.usecase.DeleteGigUseCase
import com.amolieres.setlistync.core.domain.band.usecase.ObserveGigsForBandUseCase
import com.amolieres.setlistync.core.domain.band.usecase.RemoveSetFromGigUseCase
import com.amolieres.setlistync.core.domain.band.usecase.RenameGigSetUseCase
import com.amolieres.setlistync.core.domain.band.usecase.UpdateGigUseCase
import com.amolieres.setlistync.core.domain.preferences.ObserveNotationUseCase
import com.amolieres.setlistync.core.domain.song.model.Song
import com.amolieres.setlistync.core.domain.song.model.SongId
import com.amolieres.setlistync.core.domain.song.model.SongKey
import com.amolieres.setlistync.core.domain.song.usecase.ObserveSongsUseCase
import com.amolieres.setlistync.core.export.ExportFormat
import com.amolieres.setlistync.fake.FakeGigRepository
import com.amolieres.setlistync.fake.FakeSongRepository
import com.amolieres.setlistync.fake.FakeUserPreferencesRepository
import com.amolieres.setlistync.feature.band.gig.detail.presentation.GigDetailEvent
import com.amolieres.setlistync.feature.band.gig.detail.presentation.GigDetailUiEvent
import com.amolieres.setlistync.feature.band.gig.detail.presentation.GigDetailViewModel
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
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GigDetailViewModelTest {

    private val testScheduler = TestCoroutineScheduler()
    private val testDispatcher = StandardTestDispatcher(testScheduler)

    private val fakeGigRepo = FakeGigRepository()
    private val fakeSongRepo = FakeSongRepository()
    private val fakePrefs = FakeUserPreferencesRepository()

    private val bandId = "band-1"
    private val gigId = "gig-1"

    private val creep = Song(
        id = SongId("s1"), title = "Creep", durationSeconds = 238,
        key = SongKey.A_MINOR, tempo = 92, originalArtist = "Radiohead"
    )
    private val yesterday = Song(id = SongId("s2"), title = "Yesterday", durationSeconds = 125)
    private val wonderwall = Song(id = SongId("s3"), title = "Wonderwall", durationSeconds = 258)

    private val viewModel by lazy {
        GigDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("bandId" to bandId, "gigId" to gigId)),
            observeGigsForBand = ObserveGigsForBandUseCase(fakeGigRepo),
            updateGig = UpdateGigUseCase(fakeGigRepo),
            observeSongs = ObserveSongsUseCase(fakeSongRepo),
            observeNotation = ObserveNotationUseCase(fakePrefs),
            computeSetlistDuration = ComputeSetlistDurationUseCase(),
            deleteGig = DeleteGigUseCase(fakeGigRepo),
            addSetToGig = AddSetToGigUseCase(fakeGigRepo),
            removeSetFromGig = RemoveSetFromGigUseCase(fakeGigRepo),
            renameGigSet = RenameGigSetUseCase(fakeGigRepo)
        )
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeSongRepo.songsFlow.value = listOf(creep, yesterday, wonderwall)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun givenGig(venue: String? = "Le Bataclan", sets: List<GigSet>) {
        fakeGigRepo.addGig(Gig(id = gigId, bandId = bandId, venue = venue, sets = sets))
    }

    private fun TestScope.collectUiState() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
    }

    private fun TestScope.collectEvents(sink: MutableList<GigDetailEvent>) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.event.collect { sink.add(it) }
        }
    }

    // ── State loading ────────────────────────────────────────────────────────

    @Test
    fun `initial state is loading`() {
        assertTrue(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `builds sets with songs, durations and total`() = runTest(testDispatcher) {
        givenGig(
            sets = listOf(
                GigSet("set1", orderedSongIds = listOf(creep.id, yesterday.id)),
                GigSet("set2", title = "Rappel", orderedSongIds = listOf(wonderwall.id))
            )
        )
        collectUiState()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(listOf("Creep", "Yesterday"), state.sets[0].songs.map { it.title })
        assertEquals(238 + 125, state.sets[0].durationSeconds)
        assertEquals("Rappel", state.sets[1].title)
        assertEquals(238 + 125 + 258, state.totalDurationSeconds)
    }

    @Test
    fun `songs missing from the catalog are skipped`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1", orderedSongIds = listOf(creep.id, SongId("deleted")))))
        collectUiState()
        advanceUntilIdle()

        assertEquals(listOf("Creep"), viewModel.uiState.value.sets.single().songs.map { it.title })
    }

    // ── Export ───────────────────────────────────────────────────────────────

    @Test
    fun `export emits a document built from the current state`() = runTest(testDispatcher) {
        givenGig(
            sets = listOf(GigSet("set1", orderedSongIds = listOf(creep.id, yesterday.id)))
        )
        val events = mutableListOf<GigDetailEvent>()
        collectUiState()
        collectEvents(events)
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnExportClicked(ExportFormat.Pdf))
        advanceUntilIdle()

        val export = assertIs<GigDetailEvent.ExportSetlist>(events.single())
        val document = export.document
        assertEquals("Le Bataclan", document.venue)
        assertEquals(2, document.totalSongs)
        assertEquals(listOf("Creep", "Yesterday"), document.sets.single().songs.map { it.title })
        // FakeUserPreferencesRepository uses English notation
        assertEquals("Am", document.sets.single().songs.first().key)
        assertEquals(238 + 125, document.totalDurationSeconds)
    }

    @Test
    fun `export emits nothing when the setlist has no songs`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1"), GigSet("set2")))
        val events = mutableListOf<GigDetailEvent>()
        collectUiState()
        collectEvents(events)
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnExportClicked(ExportFormat.Pdf))
        advanceUntilIdle()

        assertTrue(events.isEmpty())
    }

    @Test
    fun `export click forwards the requested format`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1", orderedSongIds = listOf(creep.id))))
        val events = mutableListOf<GigDetailEvent>()
        collectUiState()
        collectEvents(events)
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnExportClicked(ExportFormat.Image))
        advanceUntilIdle()

        assertEquals(ExportFormat.Image, assertIs<GigDetailEvent.ExportSetlist>(events.single()).format)
    }

    // ── Navigation / editing mode ────────────────────────────────────────────

    @Test
    fun `toggle editing flips the flag`() = runTest(testDispatcher) {
        givenGig(sets = emptyList())
        collectUiState()
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnToggleEditing)
        assertTrue(viewModel.uiState.value.isEditing)
        viewModel.onScreenEvent(GigDetailUiEvent.OnToggleEditing)
        assertFalse(viewModel.uiState.value.isEditing)
    }

    @Test
    fun `edit gig info navigates to the edit screen`() = runTest(testDispatcher) {
        givenGig(sets = emptyList())
        val events = mutableListOf<GigDetailEvent>()
        collectEvents(events)

        viewModel.onScreenEvent(GigDetailUiEvent.OnEditGigInfoClicked)
        advanceUntilIdle()

        assertEquals(listOf<GigDetailEvent>(GigDetailEvent.NavigateToEditGig), events)
    }

    @Test
    fun `delete gig deletes it and navigates back`() = runTest(testDispatcher) {
        givenGig(sets = emptyList())
        val events = mutableListOf<GigDetailEvent>()
        collectEvents(events)

        viewModel.onScreenEvent(GigDetailUiEvent.OnDeleteGigClicked)
        advanceUntilIdle()

        assertEquals(gigId, fakeGigRepo.deletedGigId)
        assertEquals(listOf<GigDetailEvent>(GigDetailEvent.NavigateBack), events)
    }

    // ── Setlist mutations ────────────────────────────────────────────────────

    @Test
    fun `adding a song appends it to the set and removes it from the catalog`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1", orderedSongIds = listOf(creep.id))))
        collectUiState()
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnAddSongsClicked("set1"))
        assertEquals(setOf(yesterday.id, wonderwall.id), viewModel.uiState.value.catalogSongs.map { it.id }.toSet())

        viewModel.onScreenEvent(GigDetailUiEvent.OnSongAddedToSetlist("set1", yesterday.id))
        advanceUntilIdle()

        assertEquals(listOf(creep.id, yesterday.id), fakeGigRepo.getGig(gigId)!!.sets.single().orderedSongIds)
        assertEquals(listOf(wonderwall.id), viewModel.uiState.value.catalogSongs.map { it.id })
    }

    @Test
    fun `adding a song already in the set is ignored`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1", orderedSongIds = listOf(creep.id))))
        collectUiState()
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnSongAddedToSetlist("set1", creep.id))
        advanceUntilIdle()

        assertEquals(listOf(creep.id), fakeGigRepo.getGig(gigId)!!.sets.single().orderedSongIds)
    }

    @Test
    fun `removing a song updates the set`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1", orderedSongIds = listOf(creep.id, yesterday.id))))
        collectUiState()
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnSongRemovedFromSetlist("set1", creep.id))
        advanceUntilIdle()

        assertEquals(listOf(yesterday.id), fakeGigRepo.getGig(gigId)!!.sets.single().orderedSongIds)
        assertEquals(listOf("Yesterday"), viewModel.uiState.value.sets.single().songs.map { it.title })
    }

    @Test
    fun `reordering persists the new order`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1", orderedSongIds = listOf(creep.id, yesterday.id, wonderwall.id))))
        collectUiState()
        advanceUntilIdle()

        val newOrder = listOf(wonderwall.id, creep.id, yesterday.id)
        viewModel.onScreenEvent(GigDetailUiEvent.OnSetlistReordered("set1", newOrder))
        advanceUntilIdle()

        assertEquals(newOrder, fakeGigRepo.getGig(gigId)!!.sets.single().orderedSongIds)
        assertEquals(newOrder, viewModel.uiState.value.sets.single().songs.map { it.id })
    }

    // ── Set management ───────────────────────────────────────────────────────

    @Test
    fun `add set appends an empty set`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1")))
        collectUiState()
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnAddSetClicked)
        advanceUntilIdle()

        assertEquals(2, fakeGigRepo.getGig(gigId)!!.sets.size)
        assertEquals(2, viewModel.uiState.value.sets.size)
    }

    @Test
    fun `remove set deletes only that set`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1"), GigSet("set2")))
        collectUiState()
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnRemoveSetClicked("set1"))
        advanceUntilIdle()

        assertEquals(listOf("set2"), fakeGigRepo.getGig(gigId)!!.sets.map { it.id })
    }

    @Test
    fun `renaming a set trims the title and closes the dialog`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1", title = "Old")))
        collectUiState()
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnEditSetTitleClicked("set1"))
        assertEquals("set1", viewModel.uiState.value.editingSetTitleSetId)
        assertEquals("Old", viewModel.uiState.value.editingSetTitleInput)

        viewModel.onScreenEvent(GigDetailUiEvent.OnSetTitleChanged("  Rappel  "))
        viewModel.onScreenEvent(GigDetailUiEvent.OnSetTitleConfirmed)
        advanceUntilIdle()

        assertEquals(null, viewModel.uiState.value.editingSetTitleSetId)
        assertEquals("Rappel", fakeGigRepo.getGig(gigId)!!.sets.single().title)
    }

    @Test
    fun `blank set title clears the custom title`() = runTest(testDispatcher) {
        givenGig(sets = listOf(GigSet("set1", title = "Old")))
        collectUiState()
        advanceUntilIdle()

        viewModel.onScreenEvent(GigDetailUiEvent.OnEditSetTitleClicked("set1"))
        viewModel.onScreenEvent(GigDetailUiEvent.OnSetTitleChanged("   "))
        viewModel.onScreenEvent(GigDetailUiEvent.OnSetTitleConfirmed)
        advanceUntilIdle()

        assertNotNull(fakeGigRepo.getGig(gigId))
        assertEquals(null, fakeGigRepo.getGig(gigId)!!.sets.single().title)
    }
}
