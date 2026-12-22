package com.amolieres.setlistync.feature.band.gig.detail.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.amolieres.setlistync.core.export.PdfFileSharer
import com.amolieres.setlistync.core.export.SetlistPdfGenerator
import com.amolieres.setlistync.core.export.SetlistPdfLabels
import com.amolieres.setlistync.feature.band.gig.detail.presentation.GigDetailViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import setlistsync.composeapp.generated.resources.Res
import setlistsync.composeapp.generated.resources.gig_export_error
import setlistsync.composeapp.generated.resources.gig_set_default_title
import setlistsync.composeapp.generated.resources.gig_setlist_section
import setlistsync.composeapp.generated.resources.gig_stats_songs

@Composable
fun GigDetailRoot(
    onNavigateBack: () -> Unit,
    onNavigateToEditGig: (bandId: String, gigId: String) -> Unit
) {
    val viewModel: GigDetailViewModel = koinViewModel()
    val pdfFileSharer: PdfFileSharer = koinInject()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiState by viewModel.uiState.collectAsState()
    GigDetailScreen(
        uiState = uiState,
        eventFlow = viewModel.event,
        onScreenEvent = viewModel::onScreenEvent,
        onNavigateBack = onNavigateBack,
        onNavigateToEditGig = { onNavigateToEditGig(viewModel.bandId, viewModel.gigId) },
        snackbarHostState = snackbarHostState,
        onExportSetlist = { document ->
            scope.launch {
                try {
                    val setTitles = document.sets.associate {
                        it.index to getString(Res.string.gig_set_default_title, it.index)
                    }
                    val labels = SetlistPdfLabels(
                        untitled = getString(Res.string.gig_setlist_section),
                        songs = getString(Res.string.gig_stats_songs),
                        setTitle = { index -> setTitles.getValue(index) }
                    )
                    val bytes = withContext(Dispatchers.Default) {
                        SetlistPdfGenerator.generate(document, labels)
                    }
                    pdfFileSharer.share(SetlistPdfGenerator.fileName(document), bytes)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    snackbarHostState.showSnackbar(getString(Res.string.gig_export_error))
                }
            }
        }
    )
}
