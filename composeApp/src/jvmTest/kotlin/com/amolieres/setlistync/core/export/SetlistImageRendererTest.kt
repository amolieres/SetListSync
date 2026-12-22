package com.amolieres.setlistync.core.export

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class SetlistImageRendererTest {

    @Test
    fun `renders a PNG as wide as the A4 layout at 2x`() {
        var resolver: FontFamily.Resolver? = null
        ImageComposeScene(100, 100) { resolver = LocalFontFamilyResolver.current }.render()
        val document = SetlistDocument(
            venue = "Le Bataclan", date = "2026-12-22",
            sets = listOf(SetlistDocument.Set(1, null, 215, listOf(SetlistDocument.Song("Creep", "Radiohead", "Am", 92, 215)))),
            totalDurationSeconds = 215
        )

        val bitmap = SetlistImageRenderer.render(document, SetlistPdfLabels("Setlist", "Songs") { "Set $it" }, resolver!!)
        val png = bitmap.encodePng()

        assertEquals((PAGE_WIDTH * 2).toInt(), bitmap.width)
        assertContentEquals(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()), png.copyOfRange(0, 4))
        assertTrue(png.size > 1000)
    }
}
