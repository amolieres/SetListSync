package com.amolieres.setlistync.common.util

import com.amolieres.setlistync.core.export.ExportFileSharer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** Asks where to save the file ("Save as" dialog), writes it, then opens it in the default viewer. */
class DesktopExportFileSharer : ExportFileSharer {

    override suspend fun share(fileName: String, mimeType: String, bytes: ByteArray) {
        val target = withContext(Dispatchers.Swing) {
            val dialog = FileDialog(null as Frame?, fileName, FileDialog.SAVE).apply {
                file = fileName
                isVisible = true // blocks until the dialog is closed
            }
            val name = dialog.file ?: return@withContext null
            File(dialog.directory, name)
        } ?: return // cancelled

        withContext(Dispatchers.IO) { target.writeBytes(bytes) }
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            withContext(Dispatchers.IO) { Desktop.getDesktop().open(target) }
        }
    }
}
