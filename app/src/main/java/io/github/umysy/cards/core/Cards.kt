package io.github.umysy.cards.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class Subject(val key: String, val label: String) {
    PSY("psy", "心理学"),
    LOGIC("logic", "逻辑学"),
    UX("ux", "UX"),
    UI("ui", "UI"),
    AI("ai", "AI 协作"),
    EGG("egg", "每日彩蛋");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: error("未知学科 $key")
    }
}

data class Source(val title: String, val url: String)

data class Recall(val name: String, val hook: String, val question: String, val answer: String)

/** 一张卡片。四种卡型的字段见 content/lint_cards.py 的 schema()。 */
sealed interface KCard {
    val id: String
    val subject: Subject
    val path: String
    val source: Source
    val notes: List<String> get() = emptyList()
    val mergedFrom: List<String> get() = emptyList()
    val recall: Recall? get() = null
    val apply: String?
    val contested: Boolean
    /** 依据没法核实时给读者的提醒；有它就显示「未经核实」。 */
    val caveat: String?
}

data class ConceptCard(
    override val id: String, override val subject: Subject, override val path: String,
    override val source: Source, override val apply: String?, override val contested: Boolean,
    override val caveat: String?,
    val front: String, val title: String, val term: String, val body: String, val example: String,
    override val recall: Recall? = null,
    override val notes: List<String> = emptyList(),
    override val mergedFrom: List<String> = emptyList(),
) : KCard

data class ChoiceCard(
    override val id: String, override val subject: Subject, override val path: String,
    override val source: Source, override val apply: String?, override val contested: Boolean,
    override val caveat: String?,
    val front: String, val options: List<String>, val answer: Int,
    val distractorWhy: List<String?>, val explain: String,
    override val recall: Recall? = null,
    override val notes: List<String> = emptyList(),
    override val mergedFrom: List<String> = emptyList(),
) : KCard

data class AbCard(
    override val id: String, override val subject: Subject, override val path: String,
    override val source: Source, override val apply: String?, override val contested: Boolean,
    override val caveat: String?,
    val front: String, val answer: AbSide, val term: String, val explain: String,
    override val recall: Recall? = null,
    override val notes: List<String> = emptyList(),
    override val mergedFrom: List<String> = emptyList(),
) : KCard {
    fun mockAsset(side: AbSide) = "mocks/$id-${side.key}.png"
}

enum class AbSide(val key: String) { A("a"), B("b") }

/**
 * 这张卡的答案。改了答案，之前记住的是旧答案，复习进度要重来。
 * 只取答案本身：润色讲解、换选项位置都不算改答案。彩蛋卡不复习，没有答案。
 */
val KCard.answerKey: String?
    get() = when (this) {
        is ConceptCard -> title
        is ChoiceCard -> options[answer]
        is AbCard -> "${answer.key}:$term"
        is EggCard -> null
    }

data class EggCard(
    override val id: String, override val subject: Subject, override val path: String,
    override val source: Source, override val apply: String?, override val contested: Boolean,
    override val caveat: String?,
    val title: String, val body: String, val insight: String,
) : KCard

/** 由卡片 JSON 文本解析出卡片库。格式不对直接抛异常：卡片数据在出卡时已经过检查脚本，这里出错说明打包出了问题。 */
object CardLibrary {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(texts: List<String>): List<KCard> {
        val cards = texts.flatMap { t -> json.parseToJsonElement(t).jsonArray.map { parseOne(it.jsonObject) } }
        val dup = cards.groupBy { it.id }.filterValues { it.size > 1 }.keys
        require(dup.isEmpty()) { "卡片 id 重复：$dup" }
        return cards
    }

    private fun parseOne(o: JsonObject): KCard {
        fun s(key: String, from: JsonObject = o) = from[key]?.jsonPrimitive?.contentOrNull
            ?: error("${o.str("id")} 缺 $key")
        fun opt(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull
        fun strings(key: String) = o[key]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        val notes = strings("notes")
        val mergedFrom = strings("mergedFrom")
        val id = s("id")
        val subject = Subject.of(s("subject"))
        val path = s("path")
        val src = o["source"]!!.jsonObject
        val source = Source(s("title", src), s("url", src))
        val apply = opt("apply")
        val recall = o["recall"]?.jsonObject?.let { r ->
            require(!apply.isNullOrBlank() && s("type") != "egg")
            fun field(key: String) = s(key, r).also { require(it.isNotBlank()) }
            Recall(field("name"), field("hook"), field("question"), field("answer"))
        }
        val caveat = opt("caveat")
        val contested = (o["contested"] as? JsonPrimitive)?.booleanOrNull ?: false
        return when (val type = s("type")) {
            "concept" -> {
                val b = o["back"]!!.jsonObject
                ConceptCard(id, subject, path, source, apply, contested, caveat, s("front"),
                    s("title", b), s("term", b), s("body", b), s("example", b), recall, notes, mergedFrom)
            }
            "choice" -> ChoiceCard(id, subject, path, source, apply, contested, caveat, s("front"),
                o["options"]!!.jsonArray.map { it.jsonPrimitive.content },
                o["answer"]!!.jsonPrimitive.intOrNull ?: error("$id answer 不是数字"),
                o["distractorWhy"]!!.jsonArray.map { if (it is JsonNull) null else it.jsonPrimitive.content },
                s("explain"), recall, notes, mergedFrom)
            "ab" -> AbCard(id, subject, path, source, apply, contested, caveat, s("front"),
                AbSide.entries.first { it.key == s("answer") }, s("term"), s("explain"), recall, notes, mergedFrom)
            "egg" -> EggCard(id, subject, path, source, apply, contested, caveat,
                s("title"), s("body"), s("insight"))
            else -> error("$id 未知卡型 $type")
        }
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: "?"
}
