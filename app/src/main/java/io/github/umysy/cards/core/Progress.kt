package io.github.umysy.cards.core

import io.github.openspacedrepetition.Card
import io.github.openspacedrepetition.Rating
import io.github.openspacedrepetition.Scheduler
import io.github.openspacedrepetition.State
import kotlinx.serialization.Serializable
import java.time.Instant

/** 用户对一次复习的自评。选择题答对记 GOOD、答错记 AGAIN。 */
enum class Grade(val label: String) { AGAIN("忘了"), HARD("模糊"), GOOD("记得") }

/** FSRS 记下的一张卡的记忆状态。字段和 java-fsrs 的 Card 一一对应。 */
@Serializable
data class FsrsState(
    val state: String,
    val step: Int? = null,
    val stability: Double? = null,
    val difficulty: Double? = null,
    val due: Long,
    val lastReview: Long? = null,
)

/** 一张卡的全部用户数据。按卡片 id 保存，卡片库更新时进度不丢。 */
@Serializable
data class CardProgress(
    val cardId: String,
    val fsrs: FsrsState? = null,
    val starred: Boolean = false,
    val flagged: Boolean = false,
    /** 彩蛋卡只看一次，看过就记下来。 */
    val seen: Boolean = false,
    /** 上次复习时这张卡的答案（见 KCard.answerKey）。和现在的答案不同，说明卡改过答案。 */
    val answerKey: String? = null,
)

@Serializable
data class ReviewRecord(val id: Long = 0, val cardId: String, val grade: Grade, val at: Long)

/** 进度的存取。应用里用 Room，测试里用内存版。 */
interface ProgressStore {
    suspend fun all(): Map<String, CardProgress>
    suspend fun put(p: CardProgress)
    suspend fun addLog(r: ReviewRecord): Long
    suspend fun updateLog(r: ReviewRecord)
    /** 记一次复习：卡片新状态和复习记录在同一个事务里写入，返回记录 id。 */
    suspend fun review(p: CardProgress, r: ReviewRecord): Long
    /** 改评分：替换那条复习记录；p 不为空时同时更新卡片状态。同一事务。 */
    suspend fun regrade(p: CardProgress?, r: ReviewRecord)
    suspend fun logs(): List<ReviewRecord>
    suspend fun replaceAll(progress: List<CardProgress>, logs: List<ReviewRecord>)
}

class InMemoryProgressStore : ProgressStore {
    private val progress = mutableMapOf<String, CardProgress>()
    private val logs = mutableListOf<ReviewRecord>()
    override suspend fun all() = progress.toMap()
    override suspend fun put(p: CardProgress) { progress[p.cardId] = p }
    override suspend fun addLog(r: ReviewRecord): Long {
        val id = (logs.maxOfOrNull { it.id } ?: 0) + 1
        logs += r.copy(id = id); return id
    }
    override suspend fun updateLog(r: ReviewRecord) { logs.replaceAll { if (it.id == r.id) r else it } }
    override suspend fun logs() = logs.toList()
    override suspend fun review(p: CardProgress, r: ReviewRecord): Long { put(p); return addLog(r) }
    override suspend fun regrade(p: CardProgress?, r: ReviewRecord) { p?.let { put(it) }; updateLog(r) }
    override suspend fun replaceAll(progress: List<CardProgress>, logs: List<ReviewRecord>) {
        this.progress.clear(); progress.forEach { this.progress[it.cardId] = it }
        this.logs.clear(); this.logs += logs
    }
}

/** 目标保持率：复习安排在「还记得的概率」降到这个值的时候。也是设置页对照的目标。 */
const val DESIRED_RETENTION = 0.9

/** java-fsrs 的薄包装：输入上一次的状态和评分，输出新状态。 */
class Fsrs(fuzz: Boolean = true) {
    private val scheduler = Scheduler.builder().desiredRetention(DESIRED_RETENTION).enableFuzzing(fuzz).build()

    fun review(prev: FsrsState?, grade: Grade, at: Instant): FsrsState {
        val card = prev?.let {
            Card.builder().cardId(0).state(State.valueOf(it.state)).step(it.step)
                .stability(it.stability).difficulty(it.difficulty)
                .due(Instant.ofEpochMilli(it.due)).lastReview(it.lastReview?.let(Instant::ofEpochMilli)).build()
        } ?: Card.builder().cardId(0).due(at).build()
        val rating = when (grade) { Grade.AGAIN -> Rating.AGAIN; Grade.HARD -> Rating.HARD; Grade.GOOD -> Rating.GOOD }
        val c = scheduler.reviewCard(card, rating, at).card()
        return FsrsState(c.state.name, c.step, c.stability, c.difficulty, c.due.toEpochMilli(), c.lastReview?.toEpochMilli())
    }
}

/** 实际保持率：最近一段时间里，隔了至少一天的复习有几成还记得（没选「忘了」、没答错）。 */
data class Retention(val reviews: Int, val remembered: Int) {
    val rate: Double? get() = if (reviews == 0) null else remembered.toDouble() / reviews

    companion object {
        private const val DAY = 24 * 3600 * 1000L

        /**
         * 只算真正考记忆的复习：同一张卡离上一次复习至少一天。第一次学和几分钟内的重学不算，
         * 那时候答对只说明刚看过。
         */
        fun of(logs: List<ReviewRecord>, now: Long, days: Int = 30): Retention {
            var reviews = 0
            var remembered = 0
            logs.groupBy { it.cardId }.values.forEach { card ->
                card.sortedBy { it.at }.zipWithNext().forEach { (prev, r) ->
                    if (r.at >= now - days * DAY && r.at - prev.at >= DAY) {
                        reviews++
                        if (r.grade != Grade.AGAIN) remembered++
                    }
                }
            }
            return Retention(reviews, remembered)
        }
    }
}
