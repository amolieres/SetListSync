package com.amolieres.setlistync.core.export

import com.amolieres.setlistync.core.util.formatDuration
import com.amolieres.setlistync.core.util.formatSetlistDuration

/**
 * Format-agnostic page layout of a setlist, expressed as drawing instructions in a top-left
 * origin, point-based coordinate space (A4 width = 595). Both the PDF writer and the image
 * renderer consume it, so every export looks the same.
 */
internal const val PAGE_WIDTH = 595f
internal const val PAGE_HEIGHT = 842f
private const val MARGIN = 48f
private const val ROW_HEIGHT = 27f

private const val GRAY_TEXT = 0.42f
private const val GRAY_LINE = 0.8f

internal enum class FontStyle { Regular, Bold }

internal sealed interface DrawOp {
    /** Text whose baseline is at [y]. [x] is the left edge, or the right edge if [alignRight]. */
    data class Text(
        val x: Float,
        val y: Float,
        val style: FontStyle,
        val size: Float,
        val text: String,
        val gray: Float = 0f,
        val alignRight: Boolean = false
    ) : DrawOp

    data class Line(
        val x1: Float, val y1: Float, val x2: Float, val y2: Float,
        val width: Float, val gray: Float
    ) : DrawOp
}

internal class LayoutPage(var height: Float) {
    val ops = mutableListOf<DrawOp>()
}

/**
 * @param paginate true: A4 pages with page numbers (PDF). false: one single, tall page that
 * fits the whole setlist (image).
 * @param widthFactor safety margin applied to estimated text widths (used for truncation and for
 * placing the artist after the title). 1 is exact for the PDF's Helvetica; renderers that use
 * the system font should pass a larger value.
 */
internal fun layoutSetlist(
    document: SetlistDocument,
    labels: SetlistPdfLabels,
    paginate: Boolean,
    widthFactor: Float = 1f
): List<LayoutPage> = SetlistLayout(document, labels, paginate, widthFactor).layout()

private class SetlistLayout(
    private val document: SetlistDocument,
    private val labels: SetlistPdfLabels,
    private val paginate: Boolean,
    private val widthFactor: Float
) {
    private val pages = mutableListOf<LayoutPage>()
    private lateinit var page: LayoutPage
    /** Distance from the top of the page to the next free line. */
    private var y = MARGIN

    private val right = PAGE_WIDTH - MARGIN

    fun layout(): List<LayoutPage> {
        newPage()
        drawHeader()
        document.sets.forEach { drawSet(it) }
        if (!paginate) page.height = y + MARGIN + 20f
        drawFooters()
        return pages
    }

    private fun newPage() {
        page = LayoutPage(PAGE_HEIGHT).also { pages += it }
        y = MARGIN
    }

    private fun ensureSpace(height: Float) {
        if (paginate && y + height > PAGE_HEIGHT - MARGIN - 20f) newPage()
    }

    private fun text(
        x: Float, y: Float, style: FontStyle, size: Float, text: String,
        gray: Float = 0f, alignRight: Boolean = false
    ) {
        page.ops += DrawOp.Text(x, y, style, size, text, gray, alignRight)
    }

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, gray: Float) {
        page.ops += DrawOp.Line(x1, y1, x2, y2, width, gray)
    }

    private fun width(text: String, style: FontStyle, size: Float) =
        textWidth(text, style, size) * widthFactor

    private fun drawHeader() {
        y += 24f
        text(MARGIN, y, FontStyle.Bold, 24f, document.venue ?: labels.untitled)
        document.date?.let {
            y += 20f
            text(MARGIN, y, FontStyle.Regular, 12f, it, GRAY_TEXT)
        }
        y += 18f
        val summary = "${document.totalSongs} ${labels.songs.lowercase()}" +
            "  ·  ${document.totalDurationSeconds.formatSetlistDuration()}"
        text(MARGIN, y, FontStyle.Regular, 12f, summary, GRAY_TEXT)
        y += 30f
    }

    private fun drawSet(set: SetlistDocument.Set) {
        // Keep the set header together with its first row.
        ensureSpace(34f + ROW_HEIGHT)
        y += 18f
        text(MARGIN, y, FontStyle.Bold, 15f, set.title ?: labels.setTitle(set.index))
        if (set.durationSeconds > 0) {
            text(right, y, FontStyle.Regular, 11f, set.durationSeconds.formatSetlistDuration(), GRAY_TEXT, alignRight = true)
        }
        y += 8f
        line(MARGIN, y, right, y, 1.2f, 0.2f)
        y += 4f

        set.songs.forEachIndexed { i, song ->
            ensureSpace(ROW_HEIGHT)
            drawSong(i + 1, song)
        }
        y += 16f
    }

    private fun drawSong(position: Int, song: SetlistDocument.Song) {
        val baseline = y + 18f
        text(MARGIN + 22f, baseline, FontStyle.Bold, 13f, "$position.", GRAY_TEXT, alignRight = true)

        // Right-hand columns: key | bpm | duration
        text(right, baseline, FontStyle.Regular, 12f, song.durationSeconds.formatDuration(), alignRight = true)
        val bpmRight = right - 58f
        song.bpm?.let {
            text(bpmRight, baseline, FontStyle.Regular, 10f, "$it bpm", GRAY_TEXT, alignRight = true)
        }
        val keyRight = bpmRight - 62f
        song.key?.let {
            text(keyRight, baseline, FontStyle.Bold, 12f, it, alignRight = true)
        }

        // Title (+ original artist if there is room)
        val titleX = MARGIN + 34f
        val maxTitleWidth = keyRight - 44f - titleX
        val title = fit(song.title, FontStyle.Bold, 14f, maxTitleWidth)
        text(titleX, baseline, FontStyle.Bold, 14f, title)
        song.artist?.let { artist ->
            val artistX = titleX + width(title, FontStyle.Bold, 14f) + 8f
            val room = maxTitleWidth + titleX - artistX
            if (room > 40f) {
                text(artistX, baseline, FontStyle.Regular, 10f, fit(artist, FontStyle.Regular, 10f, room), GRAY_TEXT)
            }
        }

        y += ROW_HEIGHT
        line(MARGIN, y, right, y, 0.5f, GRAY_LINE)
    }

    private fun drawFooters() {
        pages.forEachIndexed { i, p ->
            val baseline = p.height - 28f
            page = p
            text(MARGIN, baseline, FontStyle.Regular, 9f, "SetListSync", GRAY_TEXT)
            if (paginate) {
                text(right, baseline, FontStyle.Regular, 9f, "${i + 1} / ${pages.size}", GRAY_TEXT, alignRight = true)
            }
        }
    }

    /** Truncates [text] with an ellipsis so that it fits in [maxWidth]. */
    private fun fit(text: String, style: FontStyle, size: Float, maxWidth: Float): String {
        if (width(text, style, size) <= maxWidth) return text
        var end = text.length
        while (end > 0 && width(text.substring(0, end) + "...", style, size) > maxWidth) end--
        return text.substring(0, end).trimEnd() + "..."
    }
}

// ── Text metrics ─────────────────────────────────────────────────────────────

/** Helvetica advance widths (1/1000 em) for ASCII 32..126. */
private val HELVETICA_WIDTHS = intArrayOf(
    278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
    556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
    1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
    667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
    333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
    556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584
)

/** Approximate rendered width in points. Exact for the PDF's Helvetica, a close estimate elsewhere. */
internal fun textWidth(text: String, style: FontStyle, size: Float): Float {
    var total = 0
    for (c in text) {
        val code = winAnsiCode(c)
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

/** WinAnsi (cp1252) code of [c]; `?` when the character has no equivalent. */
internal fun winAnsiCode(c: Char): Int = when {
    c.code in 0x20..0x7E -> c.code
    c.code in 0xA0..0xFF -> c.code
    else -> WIN_ANSI_SPECIALS[c] ?: '?'.code
}
