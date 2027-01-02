package app.matnyar.minutes

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import app.matnyar.text.fa
import java.io.OutputStream

// A4 in points
private const val WIDTH = 595
private const val HEIGHT = 842
private const val MARGIN = 48f
private const val INNER = WIDTH - 2 * MARGIN
private const val BOTTOM = HEIGHT - MARGIN - 14
private const val PADDING = 6f
private const val MARK_WIDTH = 44f

/** Draws the document on A4 pages. */
fun writePdf(blocks: List<Block>, regular: Typeface, bold: Typeface, out: OutputStream) {
    val pdf = PdfDocument()
    try {
        val pages = Pages(pdf, regular, bold)
        blocks.forEachIndexed { i, block -> pages.draw(block, blocks.getOrNull(i + 1)) }
        pages.finish()
        pdf.writeTo(out)
    } finally {
        pdf.close()
    }
}

private class Pages(private val pdf: PdfDocument, private val regular: Typeface, private val bold: Typeface) {
    private val stroke = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 0.6f; color = Color.rgb(154, 168, 163) }
    private val shade = Paint().apply { color = Color.rgb(238, 244, 242) }
    private var number = 0
    private var page = newPage()
    private var y = MARGIN

    private fun newPage(): PdfDocument.Page {
        y = MARGIN
        return pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, ++number).create())
    }

    fun finish() {
        val footer = layout(number.fa(), 9f, INNER, center = true)
        page.canvas.save()
        page.canvas.translate(MARGIN, HEIGHT - MARGIN)
        footer.draw(page.canvas)
        page.canvas.restore()
        pdf.finishPage(page)
    }

    private fun turn() {
        finish()
        page = newPage()
    }

    fun draw(block: Block, next: Block?) {
        when (block) {
            is Block.Title -> text(layout(block.text, 17f, INNER, strong = true, center = true), after = 12f)
            is Block.Heading -> {
                // Never leave a heading alone at the foot of a page.
                val follows = if (next is Block.Table) rowHeight(next, next.rows.first()) else 40f
                val title = layout(block.text, 12.5f, INNER, strong = true, color = Color.rgb(15, 107, 92))
                if (y + 12 + title.height + 4 + follows > BOTTOM) turn() else y += 12
                text(title, after = 4f)
            }
            is Block.Text -> text(layout(block.text, 11f, INNER), after = 4f)
            is Block.Entry -> {
                val mark = layout(block.mark, 10.5f, MARK_WIDTH, strong = true)
                if (y + mark.height > BOTTOM) turn()
                at(WIDTH - MARGIN - MARK_WIDTH, y) { mark.draw(page.canvas) }
                text(layout(block.text, 11f, INNER - MARK_WIDTH), after = 3f)
            }
            is Block.Table -> table(block)
            Block.NewPage -> turn()
        }
    }

    private fun at(x: Float, y: Float, draw: () -> Unit) {
        page.canvas.save()
        page.canvas.translate(x, y)
        draw()
        page.canvas.restore()
    }

    /** Draws text from the left margin, going on to the next page where it does not fit. */
    private fun text(whole: StaticLayout, after: Float) {
        var rest = whole
        while (true) {
            var fitting = 0
            while (fitting < rest.lineCount && y + rest.getLineBottom(fitting) <= BOTTOM) fitting++
            if (fitting == rest.lineCount) {
                at(MARGIN, y) { rest.draw(page.canvas) }
                y += rest.height + after
                return
            }
            if (fitting > 0) {
                val cut = rest.getLineStart(fitting)
                at(MARGIN, y) { copy(rest, 0, cut).draw(page.canvas) }
                rest = copy(rest, cut, rest.text.length)
            }
            turn()
        }
    }

    private fun copy(of: StaticLayout, from: Int, to: Int) = build(of.text.subSequence(from, to).trimEnd(), of.paint, of.width, of.alignment)

    private fun table(table: Block.Table) {
        for (row in table.rows) {
            if (y + rowHeight(table, row) > BOTTOM) {
                turn()
                if (table.header && row !== table.rows.first()) row(table, table.rows.first())
            }
            row(table, row)
        }
        y += 8
    }

    private fun cells(table: Block.Table, row: List<String>): List<StaticLayout> = row.mapIndexed { c, text ->
        val strong = c in table.labels || table.header && row === table.rows.first()
        layout(text, 10f, INNER * table.widths[c] / table.widths.sum() - 2 * PADDING, strong = strong)
    }

    private fun rowHeight(table: Block.Table, row: List<String>) =
        maxOf(cells(table, row).maxOf { it.height } + 2 * PADDING, if (table.tall) 36f else 0f)

    private fun row(table: Block.Table, row: List<String>) {
        val height = rowHeight(table, row)
        var right = WIDTH - MARGIN // the first column is the rightmost
        cells(table, row).forEachIndexed { c, cell ->
            val left = right - INNER * table.widths[c] / table.widths.sum()
            val label = c in table.labels || table.header && row === table.rows.first()
            if (label && row[c].isNotEmpty()) page.canvas.drawRect(left, y, right, y + height, shade)
            page.canvas.drawRect(left, y, right, y + height, stroke)
            at(left + PADDING, y + (height - cell.height) / 2) { cell.draw(page.canvas) }
            right = left
        }
        y += height
    }

    private fun layout(
        text: String, size: Float, width: Float, strong: Boolean = false, center: Boolean = false, color: Int = Color.BLACK,
    ): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = size
        paint.typeface = if (strong) bold else regular
        paint.color = color
        return build(text.trim(), paint, width.toInt(), if (center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
    }

    private fun build(text: CharSequence, paint: TextPaint, width: Int, alignment: Layout.Alignment): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(alignment)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setLineSpacing(0f, 1.15f)
            .build()
}
