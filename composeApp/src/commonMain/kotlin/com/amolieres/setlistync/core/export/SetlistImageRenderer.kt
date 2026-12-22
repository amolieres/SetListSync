package com.amolieres.setlistync.core.export

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Renders a setlist as one single, tall image (same layout as the PDF, without pagination).
 * Encode the result with [encodePng].
 */
object SetlistImageRenderer {

    /** Pixels per layout point: 2 gives a 1190 px wide image, crisp on phone screens. */
    private const val SCALE = 2f

    /** System sans-serif fonts (SF, Roboto…) can be ~12% wider than the Helvetica metrics used by the layout. */
    private const val FONT_WIDTH_FACTOR = 1.14f

    fun render(
        document: SetlistDocument,
        labels: SetlistPdfLabels,
        fontFamilyResolver: FontFamily.Resolver
    ): ImageBitmap {
        val page = layoutSetlist(document, labels, paginate = false, widthFactor = FONT_WIDTH_FACTOR).single()
        val width = (PAGE_WIDTH * SCALE).roundToInt()
        val height = (page.height * SCALE).roundToInt()

        // 1 px = 1 dp = 1 sp here, so font sizes are expressed directly in pixels.
        val density = Density(1f)
        val measurer = TextMeasurer(fontFamilyResolver, density, LayoutDirection.Ltr)
        val bitmap = ImageBitmap(width, height)

        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(width.toFloat(), height.toFloat())) {
            drawRect(Color.White)
            for (op in page.ops) when (op) {
                is DrawOp.Line -> drawLine(
                    color = Color(op.gray, op.gray, op.gray),
                    start = Offset(op.x1 * SCALE, op.y1 * SCALE),
                    end = Offset(op.x2 * SCALE, op.y2 * SCALE),
                    strokeWidth = op.width * SCALE
                )
                is DrawOp.Text -> {
                    val layout = measurer.measure(
                        text = op.text,
                        style = TextStyle(
                            color = Color(op.gray, op.gray, op.gray),
                            fontSize = (op.size * SCALE).sp,
                            fontWeight = if (op.style == FontStyle.Bold) FontWeight.Bold else FontWeight.Normal,
                            fontFamily = FontFamily.SansSerif
                        ),
                        overflow = TextOverflow.Clip,
                        softWrap = false,
                        maxLines = 1,
                        density = density,
                        layoutDirection = LayoutDirection.Ltr
                    )
                    val left = op.x * SCALE - if (op.alignRight) layout.size.width else 0
                    // `op.y` is the baseline; text is drawn from its top edge.
                    drawText(layout, topLeft = Offset(left, op.y * SCALE - layout.firstBaseline))
                }
            }
        }
        return bitmap
    }

    fun fileName(document: SetlistDocument): String = setlistFileName(document, "png")
}
