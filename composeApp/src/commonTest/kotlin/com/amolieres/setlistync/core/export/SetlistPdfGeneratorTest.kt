package com.amolieres.setlistync.core.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SetlistPdfGeneratorTest {

    private val labels = SetlistPdfLabels(
        untitled = "Setlist",
        songs = "Songs",
        setTitle = { "Set $it" }
    )

    private fun song(title: String, artist: String? = null) = SetlistDocument.Song(
        title = title, artist = artist, key = "Am", bpm = 120, durationSeconds = 215
    )

    private fun document(sets: List<SetlistDocument.Set>) = SetlistDocument(
        venue = "Le Bataclan", date = "2026-12-22", sets = sets, totalDurationSeconds = 3600
    )

    private fun render(doc: SetlistDocument): String =
        SetlistPdfGenerator.generate(doc, labels).decodeToString()

    @Test
    fun `produces a well-formed single page pdf`() {
        val pdf = render(document(listOf(SetlistDocument.Set(1, null, 215, listOf(song("Creep"))))))

        assertTrue(pdf.startsWith("%PDF-1.4"))
        assertTrue(pdf.trimEnd().endsWith("%%EOF"))
        assertTrue("/Count 1" in pdf)
        assertTrue("(Le Bataclan) Tj" in pdf)
        assertTrue("(Creep) Tj" in pdf)
        assertTrue("(Set 1) Tj" in pdf)
        assertTrue("(3:35) Tj" in pdf)
    }

    @Test
    fun `xref offsets point at their objects`() {
        val bytes = SetlistPdfGenerator.generate(
            document(listOf(SetlistDocument.Set(1, null, 0, listOf(song("A"))))), labels
        )
        val text = bytes.decodeToString() // ASCII only in this document, so indexes match bytes
        val xrefStart = text.substringAfterLast("startxref\n").substringBefore("\n").toInt()
        assertTrue(text.substring(xrefStart).startsWith("xref"))
        val entries = text.substring(xrefStart).lines().filter { it.endsWith(" 00000 n ") }
        entries.forEachIndexed { i, line ->
            val offset = line.substringBefore(" ").toInt()
            assertTrue(text.substring(offset).startsWith("${i + 1} 0 obj"), "object ${i + 1}")
        }
    }

    @Test
    fun `long setlists span several pages`() {
        val songs = (1..80).map { song("Song $it") }
        val pdf = render(document(listOf(SetlistDocument.Set(1, "Main", 3600, songs))))

        val pageCount = Regex("/Count (\\d+)").find(pdf)!!.groupValues[1].toInt()
        assertTrue(pageCount >= 3, "expected several pages, got $pageCount")
        assertEquals(pageCount, Regex("/Type /Page /").findAll(pdf).count())
        assertTrue("(Song 80) Tj" in pdf)
        assertTrue("($pageCount / $pageCount) Tj" in pdf)
    }

    @Test
    fun `accents are encoded as WinAnsi and special characters are escaped`() {
        val bytes = SetlistPdfGenerator.generate(
            document(listOf(SetlistDocument.Set(1, null, 0, listOf(song("Ça (ira) \\ é♭")))))
            , labels
        )
        val latin1 = bytes.map { (it.toInt() and 0xFF).toChar() }.joinToString("")
        // Ç = 0xC7, é = 0xE9, ♭ falls back to "b"
        assertTrue("(\u00C7a \\(ira\\) \\\\ \u00E9b) Tj" in latin1)
    }

    @Test
    fun `very long titles are truncated`() {
        val pdf = render(document(listOf(SetlistDocument.Set(1, null, 0, listOf(song("X".repeat(300)))))))
        assertTrue("...) Tj" in pdf)
        assertTrue("X".repeat(300) !in pdf)
    }

    @Test
    fun `file name is sanitized`() {
        val name = SetlistPdfGenerator.fileName(document(emptyList()).copy(venue = "Le Bataclan / Paris"))
        assertEquals("setlist_Le_Bataclan_Paris_2026-12-22.pdf", name)
    }
}
