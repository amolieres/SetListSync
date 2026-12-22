package com.amolieres.setlistync.feature.main.presentation

import com.amolieres.setlistync.core.domain.band.model.Band
import com.amolieres.setlistync.core.domain.band.model.BandMember
import com.amolieres.setlistync.core.domain.band.model.Gig
import com.amolieres.setlistync.core.domain.band.model.Role
import com.amolieres.setlistync.core.domain.band.usecase.ObserveAllBandsUseCase
import com.amolieres.setlistync.core.domain.song.model.Song
import com.amolieres.setlistync.core.domain.song.model.SongId
import com.amolieres.setlistync.fake.FakeBandRepository
import com.amolieres.setlistync.fake.FakeGigRepository
import com.amolieres.setlistync.fake.FakeSongRepository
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
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val testScheduler = TestCoroutineScheduler()
    private val testDispatcher = StandardTestDispatcher(testScheduler)

    private val bandRepo = FakeBandRepository()
    private val songRepo = FakeSongRepository()
    private val gigRepo = FakeGigRepository()

    private val viewModel by lazy {
        MainViewModel(ObserveAllBandsUseCase(bandRepo, songRepo, gigRepo))
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.collectUiState() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    private fun TestScope.collectEvents(sink: MutableList<MainEvent>) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.event.collect { sink.add(it) } }
    }

    @Test
    fun `initial state is loading`() {
        assertTrue(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `no band gives an empty loaded state`() = runTest(testDispatcher) {
        collectUiState()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.bands.isEmpty())
    }

    @Test
    fun `bands are exposed with member, song and gig counts`() = runTest(testDispatcher) {
        bandRepo.seedBand(
            Band(
                id = "b1", name = "The Band",
                members = listOf(
                    BandMember(id = "m1", userId = null, nickname = "Alice", roles = listOf(Role.VOCALS)),
                    BandMember(id = "m2", userId = null, nickname = "Bob", roles = listOf(Role.BASS))
                )
            )
        )
        songRepo.songsFlow.value = listOf(Song(id = SongId("s1"), title = "Creep", durationSeconds = 238))
        gigRepo.addGig(Gig(id = "g1", bandId = "b1"))
        collectUiState()
        advanceUntilIdle()

        val band = viewModel.uiState.value.bands.single()
        assertEquals("The Band", band.bandName)
        assertEquals(2, band.memberCount)
        assertEquals(1, band.songCount)
        assertEquals(1, band.gigCount)
    }

    @Test
    fun `user actions map to navigation events`() = runTest(testDispatcher) {
        val events = mutableListOf<MainEvent>()
        collectEvents(events)
        advanceUntilIdle()

        viewModel.onScreenEvent(MainUiEvent.OnSettingsClicked)
        viewModel.onScreenEvent(MainUiEvent.OnCreateBandClicked)
        viewModel.onScreenEvent(MainUiEvent.OnBandClicked("b1"))
        advanceUntilIdle()

        assertIs<MainEvent.NavigateToSettings>(events[0])
        assertIs<MainEvent.NavigateToBandCreation>(events[1])
        assertEquals("b1", assertIs<MainEvent.NavigateToBandDetail>(events[2]).bandId)
    }
}
