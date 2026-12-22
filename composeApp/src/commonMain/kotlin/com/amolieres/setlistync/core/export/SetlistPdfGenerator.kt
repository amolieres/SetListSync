package com.amolieres.setlistync.core.export

import com.amolieres.setlistync.core.util.formatDuration
import com.amolieres.setlistync.core.util.formatSetlistDuration
import kotlin.math.roundToInt

/**
 * Minimal dependency-free PDF writer dedicated to setlists (A4, text only).
 *
 * Uses the standard Helvetica / Helvetica-Bold fonts (not embedded) with WinAnsi encoding, so
 * Latin-1 accents (French) render correctly. Characters outside WinAnsi are replaced by `?`.
 */
object SetlistPdfGenerator {

    fun generate(document: SetlistDocument, labels: SetlistPdfLabels): ByteArray {
        val pages = SetlistLayout(document, labels).layout()
        return PdfWriter.write(pages)
    }

    /** File-system friendly name, e.g. `setlist_Le_Bataclan_2026-12-22.pdf`. */
    fun fileName(document: SetlistDocument): String {
        val parts = listOfNotNull("setlist", document.venue, document.date)
        val name = parts.joinToString("_") { part ->
            part.trim().map { if (it.isLetterOrDigit() || it == '-') it else '_' }.joinToString("")
        }.replace(Regex("_+"), "_")
        return "$name.pdf"
    }
}

// ── Layout ───────────────────────────────────────────────────────────────────

private const val PAGE_WIDTH = 595f
private const val PAGE_HEIGHT = 842f
private const val MARGIN = 48f
private const val ROW_HEIGHT = 27f

private const val GRAY_TEXT = 0.42f
private const val GRAY_LINE = 0.8f

private class SetlistLayout(
    private val document: SetlistDocument,
    private val labels: SetlistPdfLabels
) {
    private val pages = mutableListOf<PageContent>()
    private lateinit var page: PageContent
    /** Distance from the top of the page to the next free line. */
    private var y = MARGIN

    private val right = PAGE_WIDTH - MARGIN

    fun layout(): List<PageContent> {
        newPage()
        drawHeader()
        document.sets.forEach { drawSet(it) }
        drawFooters()
        return pages
    }

    private fun newPage() {
        page = PageContent().also { pages += it }
        y = MARGIN
    }

    private fun ensureSpace(height: Float) {
        if (y + height > PAGE_HEIGHT - MARGIN - 20f) newPage()
    }

    private fun drawHeader() {
        y += 24f
        page.text(MARGIN, y, FontStyle.Bold, 24f, document.venue ?: labels.untitled)
        document.date?.let {
            y += 20f
            page.text(MARGIN, y, FontStyle.Regular, 12f, it, GRAY_TEXT)
        }
        y += 18f
        val summary = buildString {
            append("${document.totalSongs} ${labels.songs.lowercase()}")
            append("  ·  ")
            append(document.totalDurationSeconds.formatSetlistDuration())
        }
        page.text(MARGIN, y, FontStyle.Regular, 12f, summary, GRAY_TEXT)
        y += 30f
    }

    private fun drawSet(set: SetlistDocument.Set) {
        // Keep the set header together with its first row.
        ensureSpace(34f + ROW_HEIGHT)
        y += 18f
        page.text(MARGIN, y, FontStyle.Bold, 15f, set.title ?: labels.setTitle(set.index))
        if (set.durationSeconds > 0) {
            val duration = set.durationSeconds.formatSetlistDuration()
            val width = textWidth(duration, FontStyle.Regular, 11f)
            page.text(right - width, y, FontStyle.Regular, 11f, duration, GRAY_TEXT)
        }
        y += 8f
        page.line(MARGIN, y, right, y, 1.2f, 0.2f)
        y += 4f

        set.songs.forEachIndexed { i, song ->
            ensureSpace(ROW_HEIGHT)
            drawSong(i + 1, song)
        }
        y += 16f
    }

    private fun drawSong(position: Int, song: SetlistDocument.Song) {
        val baseline = y + 18f
        val numberText = "$position."
        val numberWidth = textWidth(numberText, FontStyle.Bold, 13f)
        page.text(MARGIN + 22f - numberWidth, baseline, FontStyle.Bold, 13f, numberText, GRAY_TEXT)

        // Right-hand columns: key | bpm | duration
        val durationText = song.durationSeconds.formatDuration()
        page.text(
            right - textWidth(durationText, FontStyle.Regular, 12f), baseline,
            FontStyle.Regular, 12f, durationText
        )
        val bpmRight = right - 58f
        song.bpm?.let {
            val text = "$it bpm"
            page.text(bpmRight - textWidth(text, FontStyle.Regular, 10f), baseline, FontStyle.Regular, 10f, text, GRAY_TEXT)
        }
        val keyRight = bpmRight - 62f
        song.key?.let {
            page.text(keyRight - textWidth(it, FontStyle.Bold, 12f), baseline, FontStyle.Bold, 12f, it)
        }

        // Title (+ original artist if there is room)
        val titleX = MARGIN + 34f
        val maxTitleWidth = keyRight - 44f - titleX
        val title = fit(song.title, FontStyle.Bold, 14f, maxTitleWidth)
        page.text(titleX, baseline, FontStyle.Bold, 14f, title)
        song.artist?.let { artist ->
            val artistX = titleX + textWidth(title, FontStyle.Bold, 14f) + 8f
            val room = maxTitleWidth + titleX - artistX
            if (room > 40f) {
                page.text(artistX, baseline, FontStyle.Regular, 10f, fit(artist, FontStyle.Regular, 10f, room), GRAY_TEXT)
            }
        }

        y += ROW_HEIGHT
        page.line(MARGIN, y, right, y, 0.5f, GRAY_LINE)
    }

    private fun drawFooters() {
        pages.forEachIndexed { i, p ->
            val label = "${i + 1} / ${pages.size}"
            p.text(right - textWidth(label, FontStyle.Regular, 9f), PAGE_HEIGHT - 28f, FontStyle.Regular, 9f, label, GRAY_TEXT)
            p.text(MARGIN, PAGE_HEIGHT - 28f, FontStyle.Regular, 9f, "SetListSync", GRAY_TEXT)
        }
    }

    /** Truncates [text] with an ellipsis so that it fits in [maxWidth]. */
    private fun fit(text: String, style: FontStyle, size: Float, maxWidth: Float): String {
        if (textWidth(text, style, size) <= maxWidth) return text
        var end = text.length
        while (end > 0 && textWidth(text.substring(0, end) + "...", style, size) > maxWidth) end--
        return text.substring(0, end).trimEnd() + "..."
    }
}

// ── Page content ─────────────────────────────────────────────────────────────

private enum class FontStyle(val resource: String) { Regular("F1"), Bold("F2") }

/** Accumulates PDF content-stream operators for one page. `y` is measured from the page top. */
private class PageContent {
    val stream = ByteWriter()

    fun text(x: Float, y: Float, style: FontStyle, size: Float, text: String, gray: Float = 0f) {
        stream.ascii("BT /${style.resource} ${num(size)} Tf ${num(gray)} g ${num(x)} ${num(PAGE_HEIGHT - y)} Td (")
        stream.bytes(escape(text.toWinAnsi()))
        stream.ascii(") Tj ET\n")
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, gray: Float) {
        stream.ascii(
            "${num(gray)} G ${num(width)} w " +
                "${num(x1)} ${num(PAGE_HEIGHT - y1)} m ${num(x2)} ${num(PAGE_HEIGHT - y2)} l S\n"
        )
    }

    private fun escape(bytes: ByteArray): ByteArray {
        val out = ByteWriter()
        for (b in bytes) {
            if (b == '\\'.code.toByte() || b == '('.code.toByte() || b == ')'.code.toByte()) {
                out.byte('\\'.code)
            }
            out.byte(b.toInt() and 0xFF)
        }
        return out.toByteArray()
    }
}

/** Fixed-point formatting: never produces scientific notation, whatever the platform. */
private fun num(value: Float): String {
    val scaled = (value * 100f).roundToInt()
    val sign = if (scaled < 0) "-" else ""
    val abs = if (scaled < 0) -scaled else scaled
    return "$sign${abs / 100}.${(abs % 100).toString().padStart(2, '0')}"
}

// ── Text metrics & encoding ──────────────────────────────────────────────────

/** Helvetica advance widths (1/1000 em) for ASCII 32..126. */
private val HELVETICA_WIDTHS = intArrayOf(
    278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
    556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
    1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
    667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
    333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
    556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584
)

private fun textWidth(text: String, style: FontStyle, size: Float): Float {
    var total = 0
    for (byte in text.toWinAnsi()) {
        val code = byte.toInt() and 0xFF
        total += if (code in 32..126) HELVETICA_WIDTHS[code - 32] else 556
    }
    // Helvetica-Bold is slightly wider; a flat factor is accurate enough for truncation/alignment.
    val factor = if (style == FontStyle.Bold) 1.06f else 1f
    return total * size / 1000f * factor
}

private val WIN_ANSI_SPECIALS = mapOf(
    '€' to 0x80, '‚' to 0x82, 'ƒ' to 0x83, '„' to 0x84, '…' to 0x85, '†' to 0x86, '‡' to 0x87,
    'ˆ' to 0x88, '‰' to 0x89, 'Š' to 0x8A, '‹' to 0x8B, 'Œ' to 0x8C, 'Ž' to 0x8E,
    '‘' to 0x91, '’' to 0x92, '“' to 0x93, '”' to 0x94, '•' to 0x95, '–' to 0x96, '—' to 0x97,
    '˜' to 0x98, '™' to 0x99, 'š' to 0x9A, '›' to 0x9B, 'œ' to 0x9C, 'ž' to 0x9E, 'Ÿ' to 0x9F,
    // Musical accidentals have no WinAnsi glyph: fall back to their ASCII spelling.
    '♭' to 'b'.code, '♯' to '#'.code
)

private fun String.toWinAnsi(): ByteArray {
    val out = ByteWriter()
    for (c in this) {
        val code = when {
            c.code in 0x20..0x7E -> c.code
            c.code in 0xA0..0xFF -> c.code
            else -> WIN_ANSI_SPECIALS[c] ?: '?'.code
        }
        out.byte(code)
    }
    return out.toByteArray()
}

// ── PDF file structure ───────────────────────────────────────────────────────

private object PdfWriter {
    // Object numbers: 1 catalog, 2 pages, 3 regular font, 4 bold font, then (page, content) pairs.
    fun write(pages: List<PageContent>): ByteArray {
        val out = ByteWriter()
        val offsets = mutableListOf<Int>()
        fun obj(body: () -> Unit) {
            offsets += out.size
            out.ascii("${offsets.size} 0 obj\n")
            body()
            out.ascii("endobj\n")
        }

        out.ascii("%PDF-1.4\n")
        obj { out.ascii("<< /Type /Catalog /Pages 2 0 R >>\n") }
        obj {
            val kids = pages.indices.joinToString(" ") { "${5 + it * 2} 0 R" }
            out.ascii("<< /Type /Pages /Kids [$kids] /Count ${pages.size} >>\n")
        }
        obj { out.ascii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\n") }
        obj { out.ascii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>\n") }
        pages.forEachIndexed { i, page ->
            val contentObj = 6 + i * 2
            obj {
                out.ascii(
                    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${num(PAGE_WIDTH)} ${num(PAGE_HEIGHT)}] " +
                        "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents $contentObj 0 R >>\n"
                )
            }
            obj {
                val content = page.stream.toByteArray()
                out.ascii("<< /Length ${content.size} >>\nstream\n")
                out.bytes(content)
                out.ascii("\nendstream\n")
            }
        }

        val xrefOffset = out.size
        out.ascii("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { out.ascii("${it.toString().padStart(10, '0')} 00000 n \n") }
        out.ascii("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return out.toByteArray()
    }
}

/** Tiny growable byte buffer (no `ByteArrayOutputStream` in common code). */
private class ByteWriter {
    private var buffer = ByteArray(4096)
    var size = 0
        private set

    fun byte(value: Int) {
        if (size == buffer.size) buffer = buffer.copyOf(buffer.size * 2)
        buffer[size++] = value.toByte()
    }

    fun bytes(values: ByteArray) {
        for (b in values) byte(b.toInt() and 0xFF)
    }

    /** For strings known to be ASCII (PDF syntax, numbers). */
    fun ascii(text: String) {
        for (c in text) byte(c.code)
    }

    fun toByteArray(): ByteArray = buffer.copyOf(size)
}
