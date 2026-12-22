package com.amolieres.setlistync.feature.band.gig.detail.presentation

import com.amolieres.setlistync.core.export.ExportFormat
import com.amolieres.setlistync.core.export.SetlistDocument

sealed interface GigDetailEvent {
    data object NavigateBack : GigDetailEvent
    data object NavigateToEditGig : GigDetailEvent
    /** The document is ready; the UI layer renders it (it owns the localized labels) and shares it. */
    data class ExportSetlist(val document: SetlistDocument, val format: ExportFormat) : GigDetailEvent
}
