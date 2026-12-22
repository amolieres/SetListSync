package com.amolieres.setlistync.feature.settings.presentation

import com.amolieres.setlistync.core.data.preferences.NoteNotation
import com.amolieres.setlistync.core.data.user.FakeUserRepository
import com.amolieres.setlistync.core.domain.preferences.ObserveNotationUseCase
import com.amolieres.setlistync.core.domain.preferences.SetNotationUseCase
import com.amolieres.setlistync.core.domain.user.model.User
import com.amolieres.setlistync.core.domain.user.usecase.DeleteCurrentUserUseCase
import com.amolieres.setlistync.core.domain.user.usecase.GetCurrentUserUseCase
import com.amolieres.setlistync.core.domain.user.usecase.LogoutUserUseCase
import com.amolieres.setlistync.fake.FakeUserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testScheduler = TestCoroutineScheduler()
    private val testDispatcher = StandardTestDispatcher(testScheduler)

    private val prefs = FakeUserPreferencesRepository()
    private val userRepo = FakeUserRepository()

    private val viewModel by lazy {
        SettingsViewModel(
            getCurrentUser = GetCurrentUserUseCase(prefs, userRepo),
            observeNotation = ObserveNotationUseCase(prefs),
            setNotation = SetNotationUseCase(prefs),
            logoutUser = LogoutUserUseCase(prefs),
            deleteCurrentUser = DeleteCurrentUserUseCase(prefs, userRepo)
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

    private suspend fun givenLoggedInUser() {
        userRepo.createUser(User(id = "u1", firstName = "Alice", lastName = "Martin", email = "alice@band.fr"))
        prefs.saveUser("u1", "secret")
    }

    private fun TestScope.collectUiState() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    private fun TestScope.collectEvents(sink: MutableList<SettingsEvent>) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.collect { sink.add(it) } }
    }

    @Test
    fun `loads the current user and the notation`() = runTest(testDispatcher) {
        givenLoggedInUser()
        collectUiState()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("Alice", state.userName)
        assertEquals("alice@band.fr", state.userEmail)
        assertEquals(NoteNotation.EN, state.notation)
    }

    @Test
    fun `without a session the user fields are empty`() = runTest(testDispatcher) {
        collectUiState()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("", viewModel.uiState.value.userName)
    }

    @Test
    fun `changing the notation persists it and updates the state`() = runTest(testDispatcher) {
        givenLoggedInUser()
        collectUiState()
        advanceUntilIdle()

        viewModel.onScreenEvent(SettingsUiEvent.NotationChanged(NoteNotation.FR))
        advanceUntilIdle()

        assertEquals(NoteNotation.FR, prefs.noteNotation.first())
        assertEquals(NoteNotation.FR, viewModel.uiState.value.notation)
    }

    @Test
    fun `logout asks for confirmation then clears the session and navigates to login`() = runTest(testDispatcher) {
        givenLoggedInUser()
        val events = mutableListOf<SettingsEvent>()
        collectUiState()
        collectEvents(events)
        advanceUntilIdle()

        viewModel.onScreenEvent(SettingsUiEvent.OnLogoutClicked)
        assertEquals(ConfirmDialogType.Logout, viewModel.uiState.value.showConfirmDialog)
        assertTrue(events.isEmpty())

        viewModel.onScreenEvent(SettingsUiEvent.OnLogoutConfirmed)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.showConfirmDialog)
        assertNull(prefs.userId.first())
        assertIs<SettingsEvent.NavigateToLogin>(events.single())
        // The account itself is kept
        assertEquals("u1", userRepo.getUserById("u1")?.id)
    }

    @Test
    fun `delete account removes the user and the session`() = runTest(testDispatcher) {
        givenLoggedInUser()
        val events = mutableListOf<SettingsEvent>()
        collectUiState()
        collectEvents(events)
        advanceUntilIdle()

        viewModel.onScreenEvent(SettingsUiEvent.OnDeleteAccountClicked)
        assertEquals(ConfirmDialogType.DeleteAccount, viewModel.uiState.value.showConfirmDialog)

        viewModel.onScreenEvent(SettingsUiEvent.OnDeleteConfirmed)
        advanceUntilIdle()

        assertNull(userRepo.getUserById("u1"))
        assertNull(prefs.userId.first())
        assertIs<SettingsEvent.NavigateToLogin>(events.single())
    }

    @Test
    fun `dismissing the dialog hides it without side effects`() = runTest(testDispatcher) {
        givenLoggedInUser()
        val events = mutableListOf<SettingsEvent>()
        collectUiState()
        collectEvents(events)
        advanceUntilIdle()

        viewModel.onScreenEvent(SettingsUiEvent.OnDeleteAccountClicked)
        viewModel.onScreenEvent(SettingsUiEvent.OnDialogDismiss)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.showConfirmDialog)
        assertTrue(events.isEmpty())
        assertEquals("u1", prefs.userId.first())
    }
}
