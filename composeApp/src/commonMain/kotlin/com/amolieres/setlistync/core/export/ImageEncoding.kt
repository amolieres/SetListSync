package com.amolieres.setlistync.core.export

import androidx.compose.ui.graphics.ImageBitmap

/** Encodes the bitmap as a PNG file. */
expect fun ImageBitmap.encodePng(): ByteArray
