package com.amolieres.setlistync.feature.band

import com.amolieres.setlistync.core.data.preferences.NoteNotation
import com.amolieres.setlistync.core.domain.band.model.Gig
import com.amolieres.setlistync.core.domain.song.model.Song
import com.amolieres.setlistync.core.domain.song.model.SongId
import com.amolieres.setlistync.core.domain.song.model.SongKey
import com.amolieres.setlistync.feature.band.gig.detail.presentation.GigDetailUiState
import com.amolieres.setlistync.feature.band.gig.detail.presentation.toSetlistDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SetlistDocumentMapperTest {

    private val song = Song(
        id = SongId("s1"), title = "Creep", durationSeconds = 238,
        key = SongKey.A_MINOR, tempo = 92, originalArtist = "Radiohead"
    )

    private fun state(notation: NoteNotation) = GigDetailUiState(
        isLoading = false,
        gig = Gig(id = "g", bandId = "b", venue = "  "),
        totalDurationSeconds = 238,
        noteNotation = notation,
        sets = listOf(
            GigDetailUiState.GigSetUiState("set1", title = null, songs = listOf(song), durationSeconds = 238),
            GigDetailUiState.GigSetUiState("set2", title = "Rappel", songs = emptyList(), durationSeconds = 0)
        )
    )

    @Test
    fun `maps sets with 1-based index, blank venue dropped, key in user notation`() {
        val doc = state(NoteNotation.FR).toSetlistDocument()

        assertNull(doc.venue)
        assertEquals(listOf(1, 2), doc.sets.map { it.index })
        assertEquals(listOf(null, "Rappel"), doc.sets.map { it.title })
        assertEquals(1, doc.totalSongs)
        val mapped = doc.sets.first().songs.single()
        assertEquals("Creep", mapped.title)
        assertEquals("Radiohead", mapped.artist)
        assertEquals(92, mapped.bpm)
        assertEquals(SongKey.A_MINOR.display(NoteNotation.FR), mapped.key)
    }

    @Test
    fun `key follows english notation`() {
        val doc = state(NoteNotation.EN).toSetlistDocument()
        assertEquals("Am", doc.sets.first().songs.single().key)
    }
}
