package com.amolieres.setlistync.core.export

import kotlin.math.roundToInt

/**
 * Minimal dependency-free PDF writer dedicated to setlists (A4, text only).
 *
 * Uses the standard Helvetica / Helvetica-Bold fonts (not embedded) with WinAnsi encoding, so
 * Latin-1 accents (French) render correctly. Characters outside WinAnsi are replaced by `?`.
 */
object SetlistPdfGenerator {

    fun generate(document: SetlistDocument, labels: SetlistPdfLabels): ByteArray =
        PdfWriter.write(layoutSetlist(document, labels, paginate = true))

    /** File-system friendly name, e.g. `setlist_Le_Bataclan_2026-12-22.pdf`. */
    fun fileName(document: SetlistDocument): String = setlistFileName(document, "pdf")
}

/** File-system friendly export name, e.g. `setlist_Le_Bataclan_2026-12-22.<extension>`. */
internal fun setlistFileName(document: SetlistDocument, extension: String): String {
    val parts = listOfNotNull("setlist", document.venue, document.date)
    val name = parts.joinToString("_") { part ->
        part.trim().map { if (it.isLetterOrDigit() || it == '-') it else '_' }.joinToString("")
    }.replace(Regex("_+"), "_")
    return "$name.$extension"
}

// ── PDF file structure ───────────────────────────────────────────────────────

private val FontStyle.resource: String get() = if (this == FontStyle.Bold) "F2" else "F1"

private object PdfWriter {
    // Object numbers: 1 catalog, 2 pages, 3 regular font, 4 bold font, then (page, content) pairs.
    fun write(pages: List<LayoutPage>): ByteArray {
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
                    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${num(PAGE_WIDTH)} ${num(page.height)}] " +
                        "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents $contentObj 0 R >>\n"
                )
            }
            obj {
                val content = contentStream(page)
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

    /** Translates drawing ops (top-left origin) into PDF operators (bottom-left origin). */
    private fun contentStream(page: LayoutPage): ByteArray {
        val s = ByteWriter()
        for (op in page.ops) when (op) {
            is DrawOp.Text -> {
                val x = if (op.alignRight) op.x - textWidth(op.text, op.style, op.size) else op.x
                s.ascii("BT /${op.style.resource} ${num(op.size)} Tf ${num(op.gray)} g ${num(x)} ${num(page.height - op.y)} Td (")
                s.bytes(escape(op.text))
                s.ascii(") Tj ET\n")
            }
            is DrawOp.Line -> s.ascii(
                "${num(op.gray)} G ${num(op.width)} w " +
                    "${num(op.x1)} ${num(page.height - op.y1)} m ${num(op.x2)} ${num(page.height - op.y2)} l S\n"
            )
        }
        return s.toByteArray()
    }

    /** WinAnsi-encodes [text] and escapes the characters that are special in PDF strings. */
    private fun escape(text: String): ByteArray {
        val out = ByteWriter()
        for (c in text) {
            val code = winAnsiCode(c)
            if (code == '\\'.code || code == '('.code || code == ')'.code) out.byte('\\'.code)
            out.byte(code)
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
