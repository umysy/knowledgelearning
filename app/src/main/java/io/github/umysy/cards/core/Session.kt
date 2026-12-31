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
        val blocked = blocked(recentSubjects)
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

    /**
     * 加练：从还没到期的卡里挑一张。先出这次加练里出得最少的，一样少时先出最早到期的（最快要忘的）。
     * 到期的卡不在这里出，它们要正常复习、正常记录。
     */
    fun practice(
        cards: List<KCard>,
        progress: Map<String, CardProgress>,
        now: Long,
        recentSubjects: List<Subject>,
        exclude: Set<String>,
        timesShown: Map<String, Int>,
    ): KCard? {
        val pool = cards.filter { it.id !in exclude && (progress[it.id]?.fsrs?.due ?: Long.MIN_VALUE) > now }
        val blocked = blocked(recentSubjects)
        return pool.filter { it.subject != blocked }.ifEmpty { pool }
            .minWithOrNull(compareBy({ timesShown[it.id] ?: 0 }, { progress[it.id]!!.fsrs!!.due }))
    }

    /** 刚连着出了两张的学科，下一张先避开。 */
    private fun blocked(recentSubjects: List<Subject>): Subject? =
        recentSubjects.takeLast(2).let { if (it.size == 2 && it[0] == it[1]) it[0] else null }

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
    /** 当前卡是加练：还没到期，刷了不改排期，也不写复习记录。 */
    var currentIsPractice = false; private set
    private var practicing = false
    private val practiceShown = mutableMapOf<String, Int>()
    /** 跳过的卡和加练过的卡，要隔几张再出现。 */
    private val skippedAt = mutableMapOf<String, Int>()

    suspend fun start() {
        progress = store.all()
        // 先保存主卡再清旧标记，中断重试也不会丢收藏。旧排期和日志留在原 ID 上。
        for (card in cards) for (oldId in card.mergedFrom) {
            val old = progress[oldId] ?: continue
            if (!old.starred && !old.flagged) continue
            update(card.id) { it.copy(starred = it.starred || old.starred, flagged = it.flagged || old.flagged) }
            save(old.copy(starred = false, flagged = false))
        }
        resetChangedAnswers()
        advance()
    }

    /**
     * 新卡和到期卡都刷完后继续刷：出还没到期的卡，直到应用关掉。
     * 期间有卡到期，仍然先出到期的，并正常记录。
     */
    fun startPractice() {
        practicing = true
        advance()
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

    /** 当前卡翻走，记下结果，换下一张。返回给用户看的一句提示；加练没什么要说的，返回空字符串。 */
    suspend fun commit(outcome: Outcome): String {
        val card = current ?: return ""
        if (currentIsPractice) {
            // 刚看过的卡容易答对，记进去会高估记忆、把下次复习推得太晚
            skippedAt[card.id] = history.size
            practiceShown[card.id] = (practiceShown[card.id] ?: 0) + 1
            val state = progress[card.id]?.fsrs
            history += HistoryEntry(card, outcome, state, null, null, clock().toEpochMilli())
            advance()
            return ""
        }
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
        advance()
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

    /** 解析备份文本，格式或版本不对时抛异常。 */
    fun parseBackup(text: String): Backup {
        val b = lenient.decodeFromString(Backup.serializer(), text)
        require(b.version == 1) { "不认识的备份版本 ${b.version}" }
        return b
    }

    /** 合并本地与远端备份，返回合并后的 JSON 以及两边的变化情况。 */
    fun mergeBackupJson(localJson: String, remoteJson: String): MergeOutcome {
        val local = parseBackup(localJson)
        val remote = parseBackup(remoteJson)
        val merged = BackupMerge.merge(local, remote, now = clock().toEpochMilli())
        val mergedJson = Json.encodeToString(Backup.serializer(), merged)
        return MergeOutcome(
            mergedJson = mergedJson,
            localChanged = !BackupMerge.sameContent(local, merged),
            remoteChanged = !BackupMerge.sameContent(remote, merged),
            pulledCards = (merged.progress.map { it.cardId }.toSet() - local.progress.map { it.cardId }.toSet()).size,
            pulledLogs = (merged.logs.size - local.logs.size).coerceAtLeast(0),
        )
    }

    private suspend fun update(cardId: String, f: (CardProgress) -> CardProgress) {
        save(f(progress[cardId] ?: CardProgress(cardId)))
    }

    private suspend fun save(p: CardProgress) {
        store.put(p); progress = progress + (p.cardId to p)
    }

    private fun advance() {
        val exclude = skippedAt.filterValues { history.size - it < SKIP_GAP }.keys
        val recent = history.takeLast(2).map { it.card.subject }
        val now = clock().toEpochMilli()
        val normal = FeedPlanner.next(cards, progress, now, recent, exclude, random)
        val practice = if (normal == null && practicing) {
            val lately = history.takeLast(SKIP_GAP).map { it.card.id }.toSet()
            // 卡太少、隔不开时才放宽，最后连刚看过的那张也可以
            listOf(exclude + lately, setOfNotNull(history.lastOrNull()?.card?.id), emptySet())
                .firstNotNullOfOrNull { FeedPlanner.practice(cards, progress, now, recent, it, practiceShown) }
        } else null
        currentIsPractice = practice != null
        // 只剩刚跳过的卡时，也让它出来，免得卡在空页面
        current = normal ?: practice ?: FeedPlanner.next(cards, progress, now, recent, emptySet(), random)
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

data class MergeOutcome(
    val mergedJson: String,
    val localChanged: Boolean,
    val remoteChanged: Boolean,
    val pulledCards: Int,
    val pulledLogs: Int,
)

/**
 * 双向无损合并两份进度备份：
 * - 复习流水（logs）按 (cardId, at) 去重取并集，不丢任何一条记录；
 * - 单卡进度（progress）按卡片 id 合并，取复习时间更晚的一侧，彩蛋已看取并集；
 * - 空手机或刚重装的设备只会把云端合并回来，绝不会把云端盖空。
 */
object BackupMerge {
    fun merge(local: Backup, remote: Backup, now: Long): Backup {
        val localMap = local.progress.associateBy { it.cardId }
        val remoteMap = remote.progress.associateBy { it.cardId }
        val mergedProgress = (localMap.keys + remoteMap.keys).sorted().map { id ->
            val l = localMap[id]
            val r = remoteMap[id]
            when {
                l == null -> r!!
                r == null -> l
                else -> mergeCard(l, r)
            }
        }

        // 按 (cardId, at) 去重合并复习流水；同毫秒冲突时，优先保留导出时间较新或本机的改评分结果
        val logMap = linkedMapOf<Pair<String, Long>, ReviewRecord>()
        val first = if (local.exportedAt >= remote.exportedAt) remote.logs else local.logs
        val second = if (local.exportedAt >= remote.exportedAt) local.logs else remote.logs
        first.forEach { logMap[it.cardId to it.at] = it }
        second.forEach { logMap[it.cardId to it.at] = it }
        val mergedLogs = logMap.values
            .sortedWith(compareBy<ReviewRecord> { it.at }.thenBy { it.cardId })
            .mapIndexed { idx, rec -> rec.copy(id = idx + 1L) }

        return Backup(version = 1, exportedAt = now, progress = mergedProgress, logs = mergedLogs)
    }

    private fun mergeCard(local: CardProgress, remote: CardProgress): CardProgress {
        val localTime = cardActivityTime(local)
        val remoteTime = cardActivityTime(remote)
        // 时间相同时优先本机（例如刚在本机点收藏/标记，还没重新复习）
        val winner = if (localTime >= remoteTime) local else remote
        val maxLapsesSince = listOfNotNull(local.lapsesSince, remote.lapsesSince).maxOrNull()
        return winner.copy(
            seen = local.seen || remote.seen,
            lapsesSince = maxLapsesSince,
        )
    }

    private fun cardActivityTime(p: CardProgress): Long = listOfNotNull(
        p.fsrs?.lastReview,
        p.lapsesSince,
        p.fsrs?.due?.let { Long.MIN_VALUE + 1 }, // 有 fsrs 但没 lastReview 时优先于完全空记录
    ).maxOrNull() ?: Long.MIN_VALUE

    /** 忽略 exportedAt 和本地自增 log.id，比较两份备份的实质内容是否一致。 */
    fun sameContent(a: Backup, b: Backup): Boolean {
        if (a.progress.sortedBy { it.cardId } != b.progress.sortedBy { it.cardId }) return false
        val aLogs = a.logs.map { Triple(it.cardId, it.grade, it.at) }.sortedWith(compareBy({ it.third }, { it.first }))
        val bLogs = b.logs.map { Triple(it.cardId, it.grade, it.at) }.sortedWith(compareBy({ it.third }, { it.first }))
        return aLogs == bLogs
    }
}
