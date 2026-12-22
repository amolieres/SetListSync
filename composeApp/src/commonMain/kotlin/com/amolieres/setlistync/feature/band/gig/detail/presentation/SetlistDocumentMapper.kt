package com.amolieres.setlistync.feature.band.gig.detail.presentation

import com.amolieres.setlistync.core.export.SetlistDocument
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
internal fun GigDetailUiState.toSetlistDocument(): SetlistDocument = SetlistDocument(
    venue = gig?.venue?.takeIf { it.isNotBlank() },
    date = gig?.date?.toString()?.take(10),
    totalDurationSeconds = totalDurationSeconds,
    sets = sets.mapIndexed { index, set ->
        SetlistDocument.Set(
            index = index + 1,
            title = set.title?.takeIf { it.isNotBlank() },
            durationSeconds = set.durationSeconds,
            songs = set.songs.map { song ->
                SetlistDocument.Song(
                    title = song.title,
                    artist = song.originalArtist?.takeIf { it.isNotBlank() },
                    key = song.key?.display(noteNotation),
                    bpm = song.tempo,
                    durationSeconds = song.durationSeconds
                )
            }
        )
    }
)
