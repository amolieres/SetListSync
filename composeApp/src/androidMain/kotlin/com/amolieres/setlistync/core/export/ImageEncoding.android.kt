package com.amolieres.setlistync.core.export

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.ByteArrayOutputStream

actual fun ImageBitmap.encodePng(): ByteArray {
    val out = ByteArrayOutputStream()
    check(asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG encoding failed" }
    return out.toByteArray()
}
