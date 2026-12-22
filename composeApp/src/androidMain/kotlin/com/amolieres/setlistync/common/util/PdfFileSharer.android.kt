package com.amolieres.setlistync.common.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.amolieres.setlistync.core.export.PdfFileSharer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Writes the PDF to `cacheDir/exports` and opens the system share sheet.
 * The `${applicationId}.fileprovider` provider is declared in `androidApp`'s manifest.
 */
class AndroidPdfFileSharer(private val context: Context) : PdfFileSharer {

    override suspend fun share(fileName: String, bytes: ByteArray) {
        val uri = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            // Drop previous exports so the cache doesn't grow.
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, fileName).apply { writeBytes(bytes) }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, null).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        withContext(Dispatchers.Main) { context.startActivity(chooser) }
    }
}
