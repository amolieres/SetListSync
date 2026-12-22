package com.amolieres.setlistync.core.export

/**
 * Platform-agnostic, already-formatted representation of a gig's setlist, ready to be rendered
 * (PDF today, image later). Contains no localized text: default titles are provided at render
 * time through [SetlistPdfLabels].
 */
data class SetlistDocument(
    val venue: String?,
    val date: String?,
    val sets: List<Set>,
    val totalDurationSeconds: Int
) {
    val totalSongs: Int get() = sets.sumOf { it.songs.size }

    data class Set(
        /** 1-based position of the set in the gig. */
        val index: Int,
        /** Custom title, or null to use [SetlistPdfLabels.setTitle]. */
        val title: String?,
        val durationSeconds: Int,
        val songs: List<Song>
    )

    data class Song(
        val title: String,
        val artist: String?,
        /** Key already formatted according to the user's notation (Do/Ré/Mi vs C/D/E). */
        val key: String?,
        val bpm: Int?,
        val durationSeconds: Int
    )
}

/** Localized strings the renderer needs; resolved by the UI layer from Compose resources. */
class SetlistPdfLabels(
    /** Document title used when the gig has no venue. */
    val untitled: String,
    /** Plural noun for songs ("songs" / "morceaux"); lower-cased by the renderer. */
    val songs: String,
    /** Default title for an untitled set, given its 1-based index. */
    val setTitle: (index: Int) -> String
)
