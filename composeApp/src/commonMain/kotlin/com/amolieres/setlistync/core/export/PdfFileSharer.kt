package com.amolieres.setlistync.core.export

/**
 * Hands a generated PDF over to the user, the way each platform does it:
 * share sheet on Android/iOS, "Save as" dialog on desktop.
 */
interface PdfFileSharer {
    suspend fun share(fileName: String, bytes: ByteArray)
}
