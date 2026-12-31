package io.github.umysy.cards.core

/** 卡库的范围筛选：全部卡片或已收藏的卡片。 */
enum class LibraryScope(val label: String) {
    ALL("全部"),
    STARRED("收藏"),
}

/** 卡库列表里的一条卡片摘要。 */
data class CardListItem(
    val card: KCard,
    val headline: String,
    val subtitle: String,
    val starred: Boolean,
    val flagged: Boolean,
    val studied: Boolean,
)

/**
 * 卡库筛选与全文搜索。
 * 纯本地内存计算，不影响 FSRS 复习排期和复习记录。
 */
object CardSearch {
    fun filter(
        cards: List<KCard>,
        progress: Map<String, CardProgress>,
        query: String,
        scope: LibraryScope = LibraryScope.ALL,
        subject: Subject? = null,
    ): List<CardListItem> {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val indexed = cards.withIndex().filter { (_, card) ->
            val p = progress[card.id]
            val scopeOk = when (scope) {
                LibraryScope.ALL -> true
                LibraryScope.STARRED -> p?.starred == true
            }
            val subjectOk = subject == null || card.subject == subject
            scopeOk && subjectOk
        }

        if (tokens.isEmpty()) {
            return indexed
                .sortedWith(compareBy<IndexedValue<KCard>>({ it.value.subject.ordinal }, { it.value.path }, { it.index }))
                .map { (_, card) -> toItem(card, progress[card.id]) }
        }

        return indexed
            .mapNotNull { (idx, card) ->
                val rank = matchRank(card, tokens) ?: return@mapNotNull null
                Triple(rank, idx, card)
            }
            .sortedWith(compareBy<Triple<Int, Int, KCard>>({ it.first }, { it.third.subject.ordinal }, { it.second }))
            .map { (_, _, card) -> toItem(card, progress[card.id]) }
    }

    fun headlineOf(card: KCard): String = when (card) {
        is ConceptCard -> card.title
        is ChoiceCard -> {
            val sep = card.explain.indexOf('：').takeIf { it in 2..36 }
            if (sep != null) card.explain.substring(0, sep).trim()
            else card.front.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: card.id
        }
        is AbCard -> card.term
        is EggCard -> card.title
    }

    fun subtitleOf(card: KCard): String = when (card) {
        is ConceptCard -> card.term.ifBlank { card.body }
        is ChoiceCard -> {
            val sep = card.explain.indexOf('：').takeIf { it in 2..36 }
            if (sep != null) card.explain.substring(sep + 1).trim()
            else card.explain
        }
        is AbCard -> card.front.replace(Regex("\\s+"), " ").trim()
        is EggCard -> card.insight
    }

    private fun toItem(card: KCard, p: CardProgress?): CardListItem = CardListItem(
        card = card,
        headline = headlineOf(card),
        subtitle = subtitleOf(card),
        starred = p?.starred == true,
        flagged = p?.flagged == true,
        studied = if (card is EggCard) p?.seen == true else p?.fsrs != null,
    )

    private fun matchRank(card: KCard, tokens: List<String>): Int? {
        val primary = primaryText(card).lowercase()
        val meta = "${card.subject.label} ${card.subject.key} ${card.path}".lowercase()
        val full = fullText(card).lowercase()
        if (!tokens.all { it in full }) return null
        return when {
            tokens.all { it in primary } -> 0
            tokens.any { it in primary || it in meta } -> 1
            else -> 2
        }
    }

    private fun primaryText(card: KCard): String = when (card) {
        is ConceptCard -> "${card.title} ${card.term}"
        is ChoiceCard -> headlineOf(card)
        is AbCard -> "${card.term} ${card.front}"
        is EggCard -> card.title
    }

    private fun fullText(card: KCard): String = buildString {
        append(card.id).append(' ')
        append(card.subject.label).append(' ')
        append(card.subject.key).append(' ')
        append(card.path).append(' ')
        card.notes.forEach { append(it).append(' ') }
        card.recall?.let { append("${it.name} ${it.hook} ${it.question} ${it.answer} ") }
        card.apply?.let { append(it).append(' ') }
        append(card.source.title).append(' ')
        when (card) {
            is ConceptCard -> {
                append(card.front).append(' ')
                append(card.title).append(' ')
                append(card.term).append(' ')
                append(card.body).append(' ')
                append(card.example)
            }
            is ChoiceCard -> {
                append(card.front).append(' ')
                card.options.forEach { append(it).append(' ') }
                append(card.explain)
            }
            is AbCard -> {
                append(card.front).append(' ')
                append(card.term).append(' ')
                append(card.explain)
            }
            is EggCard -> {
                append(card.title).append(' ')
                append(card.body).append(' ')
                append(card.insight)
            }
        }
    }
}
