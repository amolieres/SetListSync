package com.amolieres.setlistync.core.export

enum class ExportFormat { Pdf, Image }

/**
 * Hands a generated file over to the user, the way each platform does it:
 * share sheet on Android/iOS, "Save as" dialog on desktop.
 */
interface ExportFileSharer {
    suspend fun share(fileName: String, mimeType: String, bytes: ByteArray)
}
