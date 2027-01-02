package app.matnyar.minutes

import app.matnyar.data.Meeting
import app.matnyar.text.clock
import app.matnyar.text.day
import app.matnyar.text.fa
import app.matnyar.text.inText

/** What goes on the page, the same for Word, PDF and plain text. */
sealed interface Block {
    data class Title(val text: String) : Block
    data class Heading(val text: String) : Block
    data class Text(val text: String) : Block

    /** An entry with its number or time in front. */
    data class Entry(val mark: String, val text: String) : Block

    /** [widths] are shares of the page width; [labels] are the columns to print in bold. */
    data class Table(
        val widths: List<Int>,
        val rows: List<List<String>>,
        val labels: Set<Int> = emptySet(),
        val header: Boolean = false,
        val tall: Boolean = false,
    ) : Block

    data object NewPage : Block
}

/** What a document holds. */
enum class Content(val label: String) { MINUTES("صورت‌جلسه"), TRANSCRIPT("متن گفت‌وگو"), BOTH("هر دو") }

fun documentOf(meeting: Meeting, content: Content): List<Block> = buildList {
    if (content != Content.TRANSCRIPT) addAll(formOf(meeting))
    if (content == Content.BOTH) add(Block.NewPage)
    if (content != Content.MINUTES) {
        add(Block.Title("متن گفت‌وگو"))
        add(Block.Text("${meeting.title.inText()}، ${day(meeting.created)}"))
        for (line in meeting.lines) {
            val speaker = if (line.speaker > 0) meeting.nameOf(line.speaker).inText() + ": " else ""
            add(Block.Entry(clock(line.start), speaker + line.text))
        }
    }
}

/** The filled form as an official document with a place for signatures. */
private fun formOf(meeting: Meeting): List<Block> = buildList {
    val m = meeting.minutes ?: formFor(meeting)
    add(Block.Title("صورت‌جلسه"))
    add(
        Block.Table(
            widths = listOf(16, 34, 16, 34),
            labels = setOf(0, 2),
            rows = listOf(
                listOf(Field.NUMBER, Field.DATE), listOf(Field.TIME, Field.PLACE), listOf(Field.CHAIR, Field.SECRETARY),
            ).map { pair -> pair.flatMap { listOf(it.label, m[it]) } },
        ),
    )
    val wide = listOf(Field.SUBJECT, Field.PRESENT, Field.ABSENT).filter { it == Field.SUBJECT || m[it].isNotBlank() }
    add(Block.Table(widths = listOf(16, 84), labels = setOf(0), rows = wide.map { listOf(it.label, m[it]) }))
    if (m[Field.SUMMARY].isNotBlank()) {
        add(Block.Heading(Field.SUMMARY.label))
        add(Block.Text(m[Field.SUMMARY]))
    }
    for (section in Section.entries) {
        val items = m.filled(section)
        if (items.isEmpty()) continue
        add(Block.Heading(section.title))
        if (section == Section.TASKS) {
            add(
                Block.Table(
                    widths = listOf(8, 52, 20, 20),
                    header = true,
                    rows = listOf(listOf("ردیف", "شرح", "مسئول", "مهلت")) +
                        items.mapIndexed { i, item -> listOf((i + 1).fa(), item.text, item.who, item.due) },
                ),
            )
        } else {
            items.forEachIndexed { i, item -> add(Block.Entry("${i + 1}.".fa(), item.text)) }
        }
    }
    if (m[Field.NEXT].isNotBlank()) {
        add(Block.Heading(Field.NEXT.label))
        add(Block.Text(m[Field.NEXT]))
    }
    val signers = (listOf(m[Field.CHAIR].trim(), m[Field.SECRETARY].trim()) + m.names(Field.PRESENT))
        .filter { it.isNotEmpty() }.distinct()
    if (signers.isNotEmpty()) {
        add(Block.Heading("امضای حاضران"))
        add(
            Block.Table(
                widths = listOf(25, 25, 25, 25),
                labels = setOf(0, 2),
                tall = true,
                rows = signers.chunked(2).map { pair -> listOf(pair[0], "", pair.getOrElse(1) { "" }, "") },
            ),
        )
    }
}

/** The form as plain text, for messengers; empty entries are left out. */
fun Minutes.plainText(): String = buildList {
    add("صورت‌جلسه")
    for (field in Field.entries - Field.NEXT) if (get(field).isNotBlank()) add("${field.label}: ${get(field)}")
    for (section in Section.entries) {
        val items = filled(section)
        if (items.isEmpty()) continue
        add("")
        add("${section.title}:")
        items.forEachIndexed { i, item ->
            val who = if (item.who.isBlank()) "" else "، مسئول: ${item.who.inText()}"
            val due = if (item.due.isBlank()) "" else "، مهلت: ${item.due}"
            add("${i + 1}. ".fa() + item.text + who + due)
        }
    }
    if (get(Field.NEXT).isNotBlank()) {
        add("")
        add("${Field.NEXT.label}: ${get(Field.NEXT)}")
    }
}.joinToString("\n")
