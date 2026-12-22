package com.amolieres.setlistync.fake

import com.amolieres.setlistync.core.data.preferences.NoteNotation
import com.amolieres.setlistync.core.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * In-memory [UserPreferencesRepository]. Starts logged out with English notation;
 * [saveUser] / [clearUser] / [setNotation] update the observable values.
 */
class FakeUserPreferencesRepository : UserPreferencesRepository {
    private val _userId = MutableStateFlow<String?>(null)
    private val _userPassword = MutableStateFlow<String?>(null)
    private val _noteNotation = MutableStateFlow(NoteNotation.EN)

    override val userId: Flow<String?> = _userId
    override val userPassword: Flow<String?> = _userPassword
    override val noteNotation: Flow<NoteNotation> = _noteNotation

    override suspend fun saveUser(id: String, password: String) {
        _userId.value = id
        _userPassword.value = password
    }

    override suspend fun clearUser() {
        _userId.value = null
        _userPassword.value = null
    }

    override suspend fun setNotation(notation: NoteNotation) {
        _noteNotation.value = notation
    }
}
