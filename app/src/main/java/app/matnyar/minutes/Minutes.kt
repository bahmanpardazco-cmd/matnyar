package app.matnyar.minutes

import app.matnyar.data.Meeting
import app.matnyar.text.day
import app.matnyar.text.hour
import org.json.JSONArray
import org.json.JSONObject

/** The single entries of the form. */
enum class Field(val label: String, val hint: String = "") {
    SUBJECT("موضوع جلسه"),
    NUMBER("شمارهٔ جلسه"),
    DATE("تاریخ"),
    TIME("ساعت", "مثلاً ۱۰:۰۰ تا ۱۱:۳۰"),
    PLACE("مکان"),
    CHAIR("رئیس جلسه"),
    SECRETARY("دبیر جلسه"),
    PRESENT("حاضران", "نام‌ها را با ویرگول جدا کنید"),
    ABSENT("غایبان", "نام‌ها را با ویرگول جدا کنید"),
    SUMMARY("خلاصهٔ جلسه"),
    NEXT("جلسهٔ بعدی", "زمان و مکان"),
}

/** The parts of the form that hold any number of items. */
enum class Section(val title: String, val one: String) {
    AGENDA("دستور جلسه", "دستور"),
    TALKS("موارد مطرح‌شده", "مورد"),
    DECISIONS("تصمیم‌ها", "تصمیم"),
    TASKS("کارها و پیگیری‌ها", "کار"),
    OPEN("موارد باز", "مورد باز"),
}

/** One item; [at] is the second of the recording it was said at, negative when unknown. */
data class Item(val text: String, val at: Float = -1f, val who: String = "", val due: String = "")

/** [unchecked] as long as the user has not confirmed what the language model wrote. */
data class Minutes(
    val fields: Map<Field, String> = emptyMap(),
    val items: Map<Section, List<Item>> = emptyMap(),
    val unchecked: Boolean = false,
) {
    operator fun get(field: Field) = fields[field].orEmpty()
    operator fun get(section: Section) = items[section].orEmpty()
    fun filled(section: Section) = get(section).filter { (it.text + it.who + it.due).isNotBlank() }
    fun with(field: Field, text: String) = copy(fields = fields + (field to text))
    fun with(section: Section, list: List<Item>) = copy(items = items + (section to list))
    fun names(field: Field) = get(field).split(Regex("[،,؛;\\n]")).map { it.trim() }.filter { it.isNotEmpty() }
}

/** An empty form with what is already known about the meeting. */
fun formFor(meeting: Meeting) = Minutes(
    mapOf(
        Field.DATE to day(meeting.created),
        Field.TIME to hour(meeting.created),
        Field.PRESENT to meeting.speakers.mapNotNull { meeting.names[it] }.distinct().joinToString("، "),
    ),
)

fun Minutes.toJson(): JSONObject {
    val json = JSONObject().put("unchecked", unchecked)
    for ((field, text) in fields) json.put(field.name, text)
    for ((section, list) in items) {
        json.put(
            section.name,
            JSONArray().also { all ->
                for (i in list) {
                    all.put(JSONObject().put("text", i.text).put("at", i.at.toDouble()).put("who", i.who).put("due", i.due))
                }
            },
        )
    }
    return json
}

fun minutesFrom(json: JSONObject) = Minutes(
    Field.entries.filter { json.has(it.name) }.associateWith { json.getString(it.name) },
    Section.entries.filter { json.has(it.name) }.associateWith { section ->
        val all = json.getJSONArray(section.name)
        List(all.length()) {
            val i = all.getJSONObject(it)
            Item(i.getString("text"), i.optDouble("at", -1.0).toFloat(), i.optString("who"), i.optString("due"))
        }
    },
    json.optBoolean("unchecked"),
)
