package io.github.umysy.cards.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

/** 刷完一张卡的结果。 */
sealed interface Outcome {
    /** 没翻面或没作答就翻走了：不计入复习，稍后再出现。 */
    data object Skipped : Outcome
    /** 概念卡：自评。 */
    data class Rated(val grade: Grade) : Outcome
    /** 选择题或 UI 二选一：答对记 GOOD，答错记 AGAIN。picked 是选项下标或 "a"/"b"。 */
    data class Answered(val correct: Boolean, val picked: String) : Outcome
    /** 彩蛋卡：看过即可，不安排复习。 */
    data object Read : Outcome
}

/** 已经翻过去的一张卡，用来回看和改评分。before 是这次复习之前的状态。 */
data class HistoryEntry(
    val card: KCard,
    val outcome: Outcome,
    val before: FsrsState?,
    val after: FsrsState?,
    val logId: Long?,
    val reviewedAt: Long,
)

/**
 * 决定下一张出什么。约 20% 是彩蛋；其余的先出到期复习，没有到期的才出新卡。
 * 到期的卡「还记得的概率」已经降到目标保持率，拖着不复习就会忘，所以排在新卡前面；
 * 新卡多少由复习量自己决定，不写死比例。同一学科不连续出现超过 2 张。
 */
object FeedPlanner {
    private val weights = listOf(Pool.STUDY to 80, Pool.EGG to 20)

    enum class Pool { STUDY, EGG }

    fun next(
        cards: List<KCard>,
        progress: Map<String, CardProgress>,
        now: Long,
        recentSubjects: List<Subject>,
        exclude: Set<String>,
        random: Random,
    ): KCard? {
        val open = cards.filter { it.id !in exclude }
        val due = open.filter { it !is EggCard && (progress[it.id]?.fsrs?.due ?: Long.MAX_VALUE) <= now }
        val new = open.filter { it !is EggCard && progress[it.id]?.fsrs == null }
        val eggs = open.filter { it is EggCard && progress[it.id]?.seen != true }
        val blocked = recentSubjects.takeLast(2).let { if (it.size == 2 && it[0] == it[1]) it[0] else null }
        fun ok(c: KCard) = c.subject != blocked
        // 换学科比先复习更要紧：被挡住的学科只有到期卡时，先出别的学科的新卡
        val study = due.filter(::ok).ifEmpty { new.filter(::ok) }
        pick(study, eggs.filter(::ok), progress, random)?.let { return it }
        return pick(due.ifEmpty { new }, eggs, progress, random) // 只剩同一学科的卡时，放宽限制
    }

    private fun pick(study: List<KCard>, eggs: List<KCard>, progress: Map<String, CardProgress>, random: Random): KCard? {
        val pools = mapOf(Pool.STUDY to study, Pool.EGG to eggs)
        val live = weights.filter { pools[it.first]!!.isNotEmpty() }
        if (live.isEmpty()) return null
        var r = random.nextInt(live.sumOf { it.second })
        val list = pools[live.first { r -= it.second; r < 0 }.first]!!
        // 到期卡先出最早到期的；新卡和彩蛋随机抽，免得按文件顺序一个学科刷到底
        val dueFirst = list.filter { progress[it.id]?.fsrs != null }.minByOrNull { progress[it.id]!!.fsrs!!.due }
        return dueFirst ?: list.random(random)
    }

    /** 没有可刷的卡时，下一张最早什么时候到期（学习中的卡几分钟后就会回来）。 */
    fun nextDue(cards: List<KCard>, progress: Map<String, CardProgress>): Long? =
        cards.mapNotNull { progress[it.id]?.fsrs?.due }.minOrNull()
}

/** 一次刷卡：当前卡、翻过去的历史、评分和改评分。所有进度变化都经过这里写进 ProgressStore。 */
class Session(
    val cards: List<KCard>,
    private val store: ProgressStore,
    private val fsrs: Fsrs = Fsrs(),
    private val clock: () -> Instant = Instant::now,
    private val random: Random = Random.Default,
) {
    var progress: Map<String, CardProgress> = emptyMap(); private set
    val history = mutableListOf<HistoryEntry>()
    var current: KCard? = null; private set
    /** 跳过的卡要隔几张再出现。 */
    private val skippedAt = mutableMapOf<String, Int>()

    suspend fun start() {
        progress = store.all()
        resetChangedAnswers()
        current = pickNext()
    }

    /**
     * 卡片库更新后，答案改了的卡回到新卡：之前记住的是旧答案。复习记录留着。
     * 老版本存的进度没有答案（null），按现在的答案补上，不重置。
     */
    private suspend fun resetChangedAnswers() {
        cards.forEach { card ->
            val p = progress[card.id] ?: return@forEach
            if (p.fsrs == null) return@forEach
            when (p.answerKey) {
                card.answerKey -> Unit
                null -> save(p.copy(answerKey = card.answerKey))
                else -> save(p.copy(fsrs = null, answerKey = null, lapsesSince = clock().toEpochMilli()))
            }
        }
    }

    /** 最近 30 天的实际保持率，设置页显示。 */
    suspend fun retention(): Retention = Retention.of(store.logs(), clock().toEpochMilli())

    /** 顽固卡：卡片 id → 忘了几次。 */
    suspend fun leeches(): Map<String, Int> = Leeches.of(store.logs(), progress)

    /** 当前卡翻走，记下结果，换下一张。返回给用户看的一句提示。 */
    suspend fun commit(outcome: Outcome): String {
        val card = current ?: return ""
        val now = clock()
        val before = progress[card.id]?.fsrs
        var after: FsrsState? = before
        var logId: Long? = null
        val p = progress[card.id] ?: CardProgress(card.id)
        val grade = when (outcome) {
            is Outcome.Rated -> outcome.grade
            is Outcome.Answered -> if (outcome.correct) Grade.GOOD else Grade.AGAIN
            else -> null
        }
        when {
            grade != null -> {
                after = fsrs.review(before, grade, now)
                val np = p.copy(fsrs = after, answerKey = card.answerKey)
                // 卡片状态和复习记录一起写，不会只写进去一半
                logId = store.review(np, ReviewRecord(cardId = card.id, grade = grade, at = now.toEpochMilli()))
                progress = progress + (np.cardId to np)
            }
            outcome == Outcome.Read -> save(p.copy(seen = true))
            outcome == Outcome.Skipped -> skippedAt[card.id] = history.size
        }
        history += HistoryEntry(card, outcome, before, after, logId, now.toEpochMilli())
        current = pickNext()
        return when (outcome) {
            Outcome.Skipped -> "跳过了 · 稍后再出现"
            Outcome.Read -> "彩蛋已读"
            is Outcome.Rated -> "已记为「${outcome.grade.label}」· ${until(after!!.due, now)}再看"
            is Outcome.Answered -> (if (outcome.correct) "答对了" else "记下了") + " · ${until(after!!.due, now)}再看"
        }
    }

    /** 回看时改概念卡的评分：从这次复习之前的状态重新算。 */
    suspend fun changeGrade(index: Int, grade: Grade): String {
        val e = history[index]
        require(e.outcome is Outcome.Rated && e.logId != null) { "只有自评过的概念卡能改评分" }
        val at = Instant.ofEpochMilli(e.reviewedAt)
        val after = fsrs.review(e.before, grade, at)
        // 改的是最近一次复习时才写回卡片状态；之后又复习过的话，以后面那次为准。
        val latest = history.indexOfLast { it.card.id == e.card.id && it.logId != null } == index
        val np = if (latest) (progress[e.card.id] ?: CardProgress(e.card.id)).copy(fsrs = after) else null
        store.regrade(np, ReviewRecord(e.logId, e.card.id, grade, e.reviewedAt))
        if (np != null) progress = progress + (np.cardId to np)
        history[index] = e.copy(outcome = Outcome.Rated(grade), after = after)
        return "已改为「${grade.label}」· ${until(after.due, at)}再看"
    }

    suspend fun toggleStar(cardId: String) = update(cardId) { it.copy(starred = !it.starred) }
    suspend fun toggleFlag(cardId: String) = update(cardId) { it.copy(flagged = !it.flagged) }

    /** 没有可刷的卡时，下一张什么时候到期。 */
    fun nextDueText(): String? = FeedPlanner.nextDue(cards, progress)?.let { until(it, clock()) }

    suspend fun exportJson(): String = Json.encodeToString(
        Backup.serializer(),
        Backup(1, clock().toEpochMilli(), progress.values.sortedBy { it.cardId }, store.logs()),
    )

    suspend fun importJson(text: String) {
        val b = lenient.decodeFromString(Backup.serializer(), text)
        require(b.version == 1) { "不认识的备份版本 ${b.version}" }
        store.replaceAll(b.progress, b.logs)
        history.clear(); skippedAt.clear()
        start()
    }

    private suspend fun update(cardId: String, f: (CardProgress) -> CardProgress) {
        save(f(progress[cardId] ?: CardProgress(cardId)))
    }

    private suspend fun save(p: CardProgress) {
        store.put(p); progress = progress + (p.cardId to p)
    }

    private fun pickNext(): KCard? {
        val exclude = skippedAt.filterValues { history.size - it < SKIP_GAP }.keys
        val recent = history.takeLast(2).map { it.card.subject }
        val now = clock().toEpochMilli()
        return FeedPlanner.next(cards, progress, now, recent, exclude, random)
            // 只剩刚跳过的卡时，也让它出来，免得卡在空页面
            ?: FeedPlanner.next(cards, progress, now, recent, emptySet(), random)
    }

    companion object {
        const val SKIP_GAP = 5
        private val lenient = Json { ignoreUnknownKeys = true }

        fun until(due: Long, now: Instant): String {
            val d = Duration.ofMillis((due - now.toEpochMilli()).coerceAtLeast(0))
            return when {
                d.toMinutes() < 1 -> "马上"
                d.toHours() < 1 -> "${d.toMinutes()} 分钟后"
                d.toDays() < 1 -> "${d.toHours()} 小时后"
                else -> "${d.toDays()} 天后"
            }
        }
    }
}

@Serializable
data class Backup(val version: Int, val exportedAt: Long, val progress: List<CardProgress>, val logs: List<ReviewRecord>)
