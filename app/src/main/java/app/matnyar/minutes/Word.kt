package app.matnyar.minutes

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val TEXT_WIDTH = 9638 // A4 minus margins, in twentieths of a point
private const val NAMESPACES = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
    "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"

/** Writes the document as a right-to-left Word file (.docx), which is a ZIP of XML parts. */
fun writeWord(blocks: List<Block>, out: OutputStream) = ZipOutputStream(out).use { zip ->
    fun part(name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write((XML + content).toByteArray())
        zip.closeEntry()
    }
    part("[Content_Types].xml", TYPES)
    part("_rels/.rels", relations("officeDocument" to "word/document.xml"))
    part("word/_rels/document.xml.rels", relations("styles" to "styles.xml", "footer" to "footer.xml"))
    part("word/styles.xml", STYLES)
    part("word/footer.xml", "<w:ftr $NAMESPACES>$PAGE_NUMBER</w:ftr>")
    part("word/document.xml", "<w:document $NAMESPACES><w:body>${blocks.joinToString("", transform = ::xmlOf)}$PAGE</w:body></w:document>")
}

private fun xmlOf(block: Block): String = when (block) {
    is Block.Title -> paragraph(block.text, "Title")
    is Block.Heading -> paragraph(block.text, "Heading1")
    is Block.Text -> paragraph(block.text)
    is Block.Entry -> paragraph(block.text, "Entry", mark = block.mark)
    is Block.Table -> tableOf(block)
    Block.NewPage -> "<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>"
}

private fun paragraph(text: String, style: String? = null, mark: String? = null, bold: Boolean = false): String {
    val look = if (style == null) "" else "<w:pStyle w:val=\"$style\"/>"
    val lines = text.trim().split('\n').joinToString("<w:r><w:br/></w:r>") { run(it, bold) }
    return "<w:p><w:pPr>$look<w:bidi/></w:pPr>" + (if (mark == null) "" else run(mark, true) + "<w:r><w:tab/></w:r>") + "$lines</w:p>"
}

private fun run(text: String, bold: Boolean) =
    "<w:r><w:rPr>${if (bold) "<w:b/><w:bCs/>" else ""}<w:rtl/></w:rPr><w:t xml:space=\"preserve\">${escaped(text)}</w:t></w:r>"

private fun tableOf(table: Block.Table): String {
    val widths = table.widths.map { it * TEXT_WIDTH / table.widths.sum() }
    val rows = table.rows.mapIndexed { r, cells ->
        val head = table.header && r == 0
        val properties = "<w:trPr><w:cantSplit/>" + (if (table.tall) "<w:trHeight w:val=\"700\"/>" else "") +
            (if (head) "<w:tblHeader/>" else "") + "</w:trPr>"
        "<w:tr>$properties" + cells.mapIndexed { c, text ->
            val label = head || c in table.labels
            val shade = if (label && text.isNotEmpty()) "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"EEF4F2\"/>" else ""
            "<w:tc><w:tcPr><w:tcW w:w=\"${widths[c]}\" w:type=\"dxa\"/>$shade<w:vAlign w:val=\"center\"/></w:tcPr>" +
                "${paragraph(text, "Cell", bold = label)}</w:tc>"
        }.joinToString("") + "</w:tr>"
    }
    val borders = listOf("top", "left", "bottom", "right", "insideH", "insideV")
        .joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"9AA8A3\"/>" }
    return "<w:tbl><w:tblPr><w:bidiVisual/><w:tblW w:w=\"$TEXT_WIDTH\" w:type=\"dxa\"/><w:tblBorders>$borders</w:tblBorders>" +
        "<w:tblLayout w:type=\"fixed\"/></w:tblPr><w:tblGrid>${widths.joinToString("") { "<w:gridCol w:w=\"$it\"/>" }}</w:tblGrid>" +
        rows.joinToString("") + "</w:tbl>" + paragraph("", "Gap") // tables that touch would melt into one
}

/** Also drops control characters, which would make the whole file unreadable. */
private fun escaped(text: String) = text.filter { it >= ' ' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

private fun relations(vararg parts: Pair<String, String>) =
    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" + parts.joinToString("") { (type, file) ->
        "<Relationship Id=\"$type\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/$type\" Target=\"$file\"/>"
    } + "</Relationships>"

private val TYPES = "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
    listOf("document" to "document.main", "styles" to "styles", "footer" to "footer").joinToString("") { (file, type) ->
        "<Override PartName=\"/word/$file.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.$type+xml\"/>"
    } + "</Types>"

private fun style(id: String, size: Int, spacing: String, paragraph: String = "", run: String = "") =
    "<w:style w:type=\"paragraph\" w:styleId=\"$id\"${if (id == "Normal") " w:default=\"1\"" else ""}><w:name w:val=\"$id\"/>" +
        (if (id == "Normal") "" else "<w:basedOn w:val=\"Normal\"/>") +
        "<w:pPr>${paragraph.substringBefore('|')}<w:bidi/><w:spacing $spacing/>${paragraph.substringAfter('|', "")}</w:pPr>" +
        "<w:rPr>$run<w:sz w:val=\"$size\"/><w:szCs w:val=\"$size\"/></w:rPr></w:style>"

private val STYLES = "<w:styles $NAMESPACES><w:docDefaults><w:rPrDefault><w:rPr>" +
    "<w:rFonts w:ascii=\"Tahoma\" w:hAnsi=\"Tahoma\" w:cs=\"Tahoma\" w:eastAsia=\"Tahoma\"/>" +
    "<w:lang w:val=\"fa-IR\" w:bidi=\"fa-IR\"/></w:rPr></w:rPrDefault></w:docDefaults>" +
    style("Normal", 21, "w:after=\"80\" w:line=\"320\" w:lineRule=\"auto\"") +
    style("Title", 32, "w:after=\"200\"", "|<w:jc w:val=\"center\"/>", "<w:b/><w:bCs/>") +
    style("Heading1", 24, "w:before=\"240\" w:after=\"80\"", "<w:keepNext/>|<w:outlineLvl w:val=\"0\"/>", "<w:b/><w:bCs/><w:color w:val=\"0F6B5C\"/>") +
    style("Entry", 21, "w:after=\"60\" w:line=\"320\" w:lineRule=\"auto\"", "<w:tabs><w:tab w:val=\"left\" w:pos=\"700\"/></w:tabs>|<w:ind w:left=\"700\" w:hanging=\"700\"/>") +
    style("Cell", 19, "w:before=\"50\" w:after=\"50\"") +
    style("Gap", 8, "w:after=\"0\"") +
    "</w:styles>"

private const val PAGE_NUMBER = "<w:p><w:pPr><w:bidi/><w:jc w:val=\"center\"/></w:pPr><w:fldSimple w:instr=\" PAGE \">" +
    "<w:r><w:rPr><w:rtl/></w:rPr><w:t>1</w:t></w:r></w:fldSimple></w:p>"

private const val PAGE = "<w:sectPr><w:footerReference w:type=\"default\" r:id=\"footer\"/><w:pgSz w:w=\"11906\" w:h=\"16838\"/>" +
    "<w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"567\" w:footer=\"567\" w:gutter=\"0\"/><w:bidi/></w:sectPr>"
