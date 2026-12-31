package io.github.umysy.cards

import io.github.umysy.cards.core.AbCard
import io.github.umysy.cards.core.AbSide
import io.github.umysy.cards.core.CardLibrary
import io.github.umysy.cards.core.CardProgress
import io.github.umysy.cards.core.CardSearch
import io.github.umysy.cards.core.ChoiceCard
import io.github.umysy.cards.core.ConceptCard
import io.github.umysy.cards.core.EggCard
import io.github.umysy.cards.core.FeedPlanner
import io.github.umysy.cards.core.Fsrs
import io.github.umysy.cards.core.FsrsState
import io.github.umysy.cards.core.Grade
import io.github.umysy.cards.core.InMemoryProgressStore
import io.github.umysy.cards.core.KCard
import io.github.umysy.cards.core.Leeches
import io.github.umysy.cards.core.LibraryScope
import io.github.umysy.cards.core.Outcome
import io.github.umysy.cards.core.Retention
import io.github.umysy.cards.core.ReviewRecord
import io.github.umysy.cards.core.Session
import io.github.umysy.cards.core.Source
import io.github.umysy.cards.core.Subject
import kotlinx.coroutines.test.runTest
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 仓库里真实的卡片数据。 */
fun cardFiles(): List<File> =
    File(System.getProperty("contentDir") ?: "../content", "cards").listFiles { f -> f.extension == "json" }!!.sorted()

fun realCards(): List<KCard> = CardLibrary.parse(cardFiles().map { it.readText() })

fun concept(id: String, subject: Subject = Subject.PSY) =
    ConceptCard(id, subject, "测试", Source("s", "u"), null, false, null, "正面$id", "标题", "Term", "定义", "例子")

fun egg(id: String) = EggCard(id, Subject.EGG, "彩蛋", Source("s", "u"), null, false, null, "标题", "正文", "启示")

class CardLibraryTest {
    @Test fun recallKeepsPracticalUseAndDoesNotLeakNames() {
        val cards = realCards()
        assertTrue(cards.any { it.recall == null })
        assertEquals("阿希从众实验", cards.single { it.id == "psy.group.asch-conformity" }.recall?.name)
        cards.forEach { card ->
            card.recall?.let {
                assertFalse(card.apply.isNullOrBlank())
                assertFalse(it.name in it.answer)
                assertTrue(it.question.isNotBlank() && it.hook.isNotBlank())
            }
        }
    }

    @Test fun mergedCardsCarryMarksOnceAndKeepReviewHistory() = runTest {
        val cards = realCards()
        val store = InMemoryProgressStore()
        val session = Session(cards, store)
        val old = "ai.agent.mcp-why"
        val id = "ai.agent.mcp"
        store.put(CardProgress(old, starred = true))
        store.put(CardProgress("ai.agent.mcp-vs-api", flagged = true))
        store.addLog(io.github.umysy.cards.core.ReviewRecord(cardId = old, grade = Grade.GOOD, at = 123))
        session.start()
        val migrated = session.progress.getValue(id)
        assertTrue(migrated.starred && migrated.flagged)
        assertTrue(cards.none { it.id == old })
        assertEquals(id, CardSearch.filter(cards, emptyMap(), "运单号").single().card.id)
        session.toggleStar(id)
        session.importJson(session.exportJson())
        assertFalse(session.progress.getValue(id).starred)
        assertTrue(session.progress.getValue(id).flagged)
        assertEquals(old, store.logs().single().cardId)
    }

    @Test fun parsesAllRealCards() {
        val cards = realCards()
        // 卡片总数随出卡增长：和 JSON 文件里的卡数一致，说明一张都没漏解析
        val raw = cardFiles().sumOf { Regex("\"id\"\\s*:").findAll(it.readText()).count() }
        assertTrue(cards.size >= 30, "${cards.size}")
        assertEquals(raw, cards.size)
        assertEquals(cards.size, cards.map { it.id }.toSet().size)
        assertTrue(cards.any { it is AbCard } && cards.any { it is EggCard })
    }

    @Test fun everyAbCardHasBothMockImages() {
        val mocks = File(System.getProperty("contentDir") ?: "../content", "mocks")
        realCards().filterIsInstance<AbCard>().forEach { c ->
            AbSide.entries.forEach { s -> assertTrue(File(mocks, "${c.id}-${s.key}.png").exists(), "缺图 ${c.mockAsset(s)}") }
        }
    }

    @Test fun uxUiPsyLogicCardsHaveApply() {
        val need = setOf(Subject.UX, Subject.UI, Subject.PSY, Subject.LOGIC)
        realCards().filter { it.subject in need }.forEach { assertNotNull(it.apply, "${it.id} 缺「怎么用」") }
    }
}

class FsrsTest {
    private val t0 = Instant.parse("2026-12-12T00:00:00Z")

    @Test fun againComesBackWithinMinutesGoodWaitsLonger() {
        val f = Fsrs(fuzz = false)
        val again = f.review(null, Grade.AGAIN, t0)
        val good = f.review(null, Grade.GOOD, t0)
        assertTrue(again.due - t0.toEpochMilli() <= Duration.ofMinutes(10).toMillis())
        assertTrue(good.due > again.due)
    }

    @Test fun repeatedGoodGrowsInterval() {
        val f = Fsrs(fuzz = false)
        var s = f.review(null, Grade.GOOD, t0)
        var t = t0
        val gaps = mutableListOf<Long>()
        repeat(4) {
            t = Instant.ofEpochMilli(s.due)
            val next = f.review(s, Grade.GOOD, t)
            gaps += next.due - t.toEpochMilli(); s = next
        }
        assertEquals(gaps.sorted(), gaps, "间隔应该越来越长：$gaps")
    }
}

class FeedPlannerTest {
    @Test fun neverThreeOfTheSameSubjectInARowWhenAvoidable() {
        val cards = (1..6).map { concept("psy.t.$it", Subject.PSY) } + concept("logic.t.1", Subject.LOGIC)
        val next = FeedPlanner.next(cards, emptyMap(), 0, listOf(Subject.PSY, Subject.PSY), emptySet(), Random(1))
        assertEquals(Subject.LOGIC, next!!.subject)
    }

    @Test fun relaxesSubjectRuleWhenNothingElseLeft() {
        val cards = (1..3).map { concept("psy.t.$it") }
        assertNotNull(FeedPlanner.next(cards, emptyMap(), 0, listOf(Subject.PSY, Subject.PSY), emptySet(), Random(1)))
    }

    /** 到期卡还记得的概率已经降到目标，先复习；到期卡清完才出新卡。彩蛋约占两成。 */
    @Test fun dueCardsComeBeforeNewCardsAndEggsStayAboutAFifth() {
        val news = (1..50).map { concept("psy.n.$it", Subject.values()[it % 5]) }
        val dues = (1..50).map { concept("ux.d.$it", Subject.values()[it % 5]) }
        val eggs = (1..50).map { egg("egg.e.$it") }
        val progress = dues.associate { it.id to CardProgress(it.id, FsrsState("REVIEW", null, 1.0, 5.0, 0, 0)) }
        val r = Random(7)
        val counts = (1..1000).map { FeedPlanner.next(news + dues + eggs, progress, 1, emptyList(), emptySet(), r)!! }
            .groupingBy { if (it is EggCard) "egg" else if (it.id.contains(".n.")) "new" else "due" }.eachCount()
        assertEquals(null, counts["new"], "还有到期卡时不该出新卡：$counts")
        assertTrue(counts["egg"]!! in 140..260, "$counts")
        val noDue = (1..100).map { FeedPlanner.next(news + eggs, emptyMap(), 1, emptyList(), emptySet(), r)!! }
        assertTrue(noDue.any { it.id.contains(".n.") }, "没有到期卡时出新卡")
    }

    @Test fun earliestDueCardComesFirst() {
        val a = concept("psy.a"); val b = concept("ux.b", Subject.UX)
        val progress = mapOf(
            a.id to CardProgress(a.id, FsrsState("REVIEW", null, 1.0, 5.0, 50, 0)),
            b.id to CardProgress(b.id, FsrsState("REVIEW", null, 1.0, 5.0, 10, 0)),
        )
        assertEquals(b.id, FeedPlanner.next(listOf(a, b), progress, 100, emptyList(), emptySet(), Random(1))!!.id)
    }

    /** 500 张卡按学科分文件（每科 100 张排在一起），刷起来也要几个学科轮着出。 */
    @Test fun subjectsInterleaveEvenWhenFilesAreGroupedBySubject() = runTest {
        val subjects = listOf(Subject.PSY, Subject.LOGIC, Subject.UX, Subject.UI, Subject.AI)
        val cards = subjects.flatMap { sub -> (1..100).map { concept("${sub.key}.t.$it", sub) } }
        val s = Session(cards, InMemoryProgressStore(), Fsrs(fuzz = false), { Instant.parse("2026-12-12T08:00:00Z") }, Random(11))
        s.start()
        val seen = (1..150).map { s.current!!.subject.also { s.commit(Outcome.Rated(Grade.GOOD)) } }
        seen.chunked(30).forEach { block ->
            val counts = block.groupingBy { it }.eachCount()
            assertTrue(counts.size == 5 && counts.values.all { it in 2..12 }, "每 30 张里五个学科都该出现且不偏科：$counts")
        }
    }
}

class SessionTest {
    private var now = Instant.parse("2026-12-12T08:00:00Z")
    private fun session(cards: List<KCard>, store: InMemoryProgressStore = InMemoryProgressStore()) =
        Session(cards, store, Fsrs(fuzz = false), { now }, Random(3))

    @Test fun skipDoesNotScheduleAndCardReturnsLater() = runTest {
        val cards = (1..8).map { concept("psy.t.$it", Subject.values()[it % 4]) }
        val s = session(cards); s.start()
        val first = s.current!!
        assertEquals("跳过了 · 稍后再出现", s.commit(Outcome.Skipped))
        assertNull(s.progress[first.id]?.fsrs)
        val seen = mutableListOf<String>()
        repeat(Session.SKIP_GAP - 1) { seen += s.current!!.id; s.commit(Outcome.Rated(Grade.GOOD)) }
        assertFalse(first.id in seen, "跳过的卡不该马上回来")
        val later = (1..cards.size).mapNotNull { s.current?.id?.also { s.commit(Outcome.Rated(Grade.GOOD)) } }
        assertTrue(first.id in later, "隔几张后跳过的卡应该回来：$later")
    }

    @Test fun ratingRecordsReviewAndToastSaysWhen() = runTest {
        val s = session(listOf(concept("psy.t.1"), concept("logic.t.2", Subject.LOGIC))); s.start()
        val msg = s.commit(Outcome.Rated(Grade.AGAIN))
        assertTrue(msg.startsWith("已记为「忘了」"), msg)
        assertEquals(1, s.history.size)
    }

    @Test fun changingGradeRecomputesFromStateBeforeReview() = runTest {
        val store = InMemoryProgressStore()
        val s = session(listOf(concept("psy.t.1"), concept("logic.t.2", Subject.LOGIC)), store); s.start()
        val id = s.current!!.id
        s.commit(Outcome.Rated(Grade.AGAIN))
        val againDue = s.progress[id]!!.fsrs!!.due
        s.changeGrade(0, Grade.GOOD)
        val goodDue = s.progress[id]!!.fsrs!!.due
        assertEquals(Fsrs(fuzz = false).review(null, Grade.GOOD, now).due, goodDue)
        assertTrue(goodDue > againDue)
        assertEquals(Grade.GOOD, store.logs().single().grade, "改评分是替换那条记录，不是多记一次")
    }

    @Test fun eggIsReadOnceAndNeverScheduled() = runTest {
        val s = session(listOf(egg("egg.t.1"))); s.start()
        s.commit(Outcome.Read)
        assertTrue(s.progress["egg.t.1"]!!.seen)
        assertNull(s.progress["egg.t.1"]!!.fsrs)
        assertNull(s.current)
    }

    @Test fun emptyStateTellsWhenNextCardIsDue() = runTest {
        val s = session(listOf(concept("psy.t.1"))); s.start()
        s.commit(Outcome.Rated(Grade.AGAIN))
        assertNull(s.current)
        assertTrue(s.nextDueText()!!.endsWith("分钟后"), s.nextDueText())
        now = now.plus(Duration.ofMinutes(11)); s.start()
        assertEquals("psy.t.1", s.current!!.id)
    }

    /** 都刷完后点「继续刷」：一直有卡，每张轮着来，排期和复习记录一点不动。 */
    @Test fun practiceKeepsGoingWithoutTouchingTheSchedule() = runTest {
        val store = InMemoryProgressStore()
        val cards = (1..12).map { concept("psy.t.$it", Subject.values()[it % 4]) }
        val s = session(cards, store); s.start()
        repeat(12) { s.commit(Outcome.Rated(Grade.GOOD)); now = now.plusSeconds(5) }
        assertNull(s.current, "刷完应该停在空页面")
        val saved = store.all(); val logs = store.logs()
        s.startPractice()
        val seen = (1..36).map {
            assertTrue(s.currentIsPractice)
            s.current!!.id.also { s.commit(if (it.endsWith("1")) Outcome.Answered(false, "0") else Outcome.Read) }
        }
        assertEquals(saved, store.all()); assertEquals(saved, s.progress); assertEquals(logs, store.logs())
        assertTrue(seen.groupingBy { it }.eachCount().let { it.size == 12 && it.values.all { n -> n in 2..4 } }, "每张卡该轮着出：$seen")
        seen.windowed(4).forEach { assertEquals(4, it.toSet().size, "刚看过的不该马上回来：$seen") }
    }

    /** 加练途中有卡到期：先出到期的，照常记录。 */
    @Test fun dueCardInterruptsPracticeAndIsRecorded() = runTest {
        val store = InMemoryProgressStore()
        val s = session((1..3).map { concept("psy.t.$it", Subject.values()[it]) }, store); s.start()
        val forgot = s.current!!.id
        s.commit(Outcome.Rated(Grade.AGAIN))
        repeat(2) { s.commit(Outcome.Rated(Grade.GOOD)) }
        s.startPractice()
        repeat(6) { assertTrue(s.currentIsPractice); s.commit(Outcome.Read) }
        now = now.plus(Duration.ofMinutes(2))
        repeat(Session.SKIP_GAP + 1) { if (s.currentIsPractice) s.commit(Outcome.Read) }
        assertEquals(forgot, s.current!!.id); assertFalse(s.currentIsPractice)
        s.commit(Outcome.Rated(Grade.GOOD))
        assertEquals(4, store.logs().size)
    }

    @Test fun practiceWorksWithASingleCard() = runTest {
        val s = session(listOf(concept("psy.t.1"))); s.start()
        s.commit(Outcome.Rated(Grade.GOOD)); s.startPractice()
        repeat(3) { assertEquals("psy.t.1", s.current?.id); s.commit(Outcome.Skipped) }
    }

    @Test fun exportImportRoundTrip() = runTest {
        val cards = listOf(concept("psy.t.1"), concept("logic.t.2", Subject.LOGIC))
        val a = session(cards); a.start()
        a.commit(Outcome.Rated(Grade.HARD)); a.toggleStar("logic.t.2"); a.toggleFlag("psy.t.1")
        val json = a.exportJson()
        val b = session(cards); b.start(); b.importJson(json)
        assertEquals(a.progress, b.progress)
        assertTrue(b.progress["logic.t.2"]!!.starred && b.progress["psy.t.1"]!!.flagged)
    }
}

/** 卡片库更新后，答案改了的卡要重新学；只改讲解的不动。 */
class AnswerChangeTest {
    private val now = Instant.parse("2026-12-16T08:00:00Z")
    private val learned = FsrsState("REVIEW", null, 20.0, 5.0, now.plus(Duration.ofDays(10)).toEpochMilli(), now.toEpochMilli())

    private suspend fun reopen(card: KCard, stored: CardProgress): CardProgress? {
        val store = InMemoryProgressStore().apply {
            put(stored)
            addLog(ReviewRecord(cardId = stored.cardId, grade = Grade.GOOD, at = now.toEpochMilli()))
        }
        Session(listOf(card), store, Fsrs(fuzz = false), { now }, Random(1)).start()
        assertEquals(1, store.logs().size, "复习记录要留着")
        return store.all()[card.id]
    }

    @Test fun changedAnswerStartsOver() = runTest {
        val p = reopen(concept("psy.x").copy(title = "新答案"), CardProgress("psy.x", learned, answerKey = "旧答案"))
        assertNull(p!!.fsrs)
    }

    @Test fun rewordedExplanationKeepsProgress() = runTest {
        val p = reopen(concept("psy.x").copy(body = "润色过的定义"), CardProgress("psy.x", learned, answerKey = "标题"))
        assertEquals(learned, p!!.fsrs)
    }

    @Test fun movedOptionIsNotAChangedAnswer() = runTest {
        val c = ChoiceCard("ux.c", Subject.UX, "t", Source("s", "u"), null, false, null, "题", listOf("甲", "乙", "丙", "丁"), 2, listOf("1", "2", null, "4"), "讲解")
        val p = reopen(c, CardProgress(c.id, learned, answerKey = "丙"))
        assertEquals(learned, p!!.fsrs)
    }

    @Test fun progressFromOlderVersionIsKeptAndStamped() = runTest {
        val p = reopen(concept("psy.x"), CardProgress("psy.x", learned, answerKey = null))
        assertEquals(learned, p!!.fsrs)
        assertEquals("标题", p.answerKey)
    }

    @Test fun reviewingStampsTheAnswer() = runTest {
        val store = InMemoryProgressStore()
        val s = Session(listOf(concept("psy.x")), store, Fsrs(fuzz = false), { now }, Random(1))
        s.start(); s.commit(Outcome.Rated(Grade.GOOD))
        assertEquals("标题", store.all()["psy.x"]!!.answerKey)
    }
}

class RetentionTest {
    private val day = 24 * 3600 * 1000L
    private val now = 100 * day

    @Test fun countsOnlyReviewsADayOrMoreApartWithinThirtyDays() {
        val logs = listOf(
            ReviewRecord(cardId = "a", grade = Grade.GOOD, at = now - 10 * day),           // 第一次学：不算
            ReviewRecord(cardId = "a", grade = Grade.AGAIN, at = now - 10 * day + 60_000), // 几分钟后：不算
            ReviewRecord(cardId = "a", grade = Grade.GOOD, at = now - 8 * day),            // 隔天，记得
            ReviewRecord(cardId = "a", grade = Grade.AGAIN, at = now - 3 * day),           // 隔天，忘了
            ReviewRecord(cardId = "b", grade = Grade.HARD, at = now - 60 * day),
            ReviewRecord(cardId = "b", grade = Grade.GOOD, at = now - 40 * day),           // 30 天以前：不算
            ReviewRecord(cardId = "b", grade = Grade.HARD, at = now - 2 * day),            // 隔天，「模糊」算记得
        )
        val r = Retention.of(logs, now)
        assertEquals(3, r.reviews)
        assertEquals(2, r.remembered)
    }

    @Test fun noReviewsMeansNoRate() = assertNull(Retention.of(emptyList(), now).rate)
}

class LeechTest {
    private val day = 24 * 3600 * 1000L

    /** 先学一次，然后隔天复习 n 次，每次都忘了。 */
    private fun forgot(id: String, n: Int, from: Long = 0) =
        listOf(ReviewRecord(cardId = id, grade = Grade.GOOD, at = from)) +
            (1..n).map { ReviewRecord(cardId = id, grade = Grade.AGAIN, at = from + it * 2 * day) }

    @Test fun eightLapsesMakeALeechSevenDoNot() {
        val logs = forgot("a", 8) + forgot("b", 7)
        assertEquals(mapOf("a" to 8), Leeches.of(logs, emptyMap()))
    }

    @Test fun forgettingMinutesAfterLearningIsNotALapse() {
        val logs = listOf(ReviewRecord(cardId = "a", grade = Grade.GOOD, at = 0)) +
            (1..10).map { ReviewRecord(cardId = "a", grade = Grade.AGAIN, at = it * 60_000L) }
        assertEquals(emptyMap(), Leeches.of(logs, emptyMap()))
    }

    @Test fun fixedCardCountsLapsesOnlyAfterItsReset() = runTest {
        val now = Instant.parse("2026-12-16T08:00:00Z")
        val store = InMemoryProgressStore()
        forgot("psy.x", 9, now.toEpochMilli() - 30 * day).forEach { store.addLog(it) }
        store.put(CardProgress("psy.x", FsrsState("REVIEW", null, 1.0, 9.0, now.toEpochMilli(), 0), answerKey = "旧答案"))
        val s = Session(listOf(concept("psy.x")), store, Fsrs(fuzz = false), { now }, Random(1))
        s.start()
        assertEquals(emptyMap(), s.leeches(), "改过答案的卡，之前忘的次数不再算")
    }
}

class CardSearchTest {
    private val cards = realCards()

    @Test fun listsAllCardsSortedBySubjectThenPath() {
        val items = CardSearch.filter(cards, emptyMap(), "")
        assertEquals(cards.size, items.size)
        val subjects = items.map { it.card.subject.ordinal }
        assertEquals(subjects.sorted(), subjects)
    }

    @Test fun filtersStarredAndSubjectTogether() {
        val psyId = cards.first { it.subject == Subject.PSY }.id
        val uxId = cards.first { it.subject == Subject.UX }.id
        val progress = mapOf(
            psyId to CardProgress(psyId, starred = true),
            uxId to CardProgress(uxId, starred = true),
        )
        val allStarred = CardSearch.filter(cards, progress, "", scope = LibraryScope.STARRED)
        assertEquals(setOf(psyId, uxId), allStarred.map { it.card.id }.toSet())

        val uxStarred = CardSearch.filter(cards, progress, "", scope = LibraryScope.STARRED, subject = Subject.UX)
        assertEquals(listOf(uxId), uxStarred.map { it.card.id })
    }

    @Test fun searchesCaseInsensitiveMultiTokenAndRanksTitleFirst() {
        val results = CardSearch.filter(cards, emptyMap(), "functional fixedness")
        assertTrue(results.isNotEmpty())
        assertEquals("psy.thinking.functional-fixedness", results.first().card.id)
    }

    @Test fun searchesInsideExplainAndApply() {
        val results = CardSearch.filter(cards, emptyMap(), "CLAUDE.md")
        assertTrue(results.isNotEmpty(), "应能搜到正文/怎么用里提到 CLAUDE.md 的卡")
        assertTrue(results.all { it.card.subject == Subject.AI })
    }

    @Test fun extractsCleanHeadlineForChoiceCards() {
        val miller = cards.first { it.id == "ux.law.miller-chunking" }
        assertTrue(CardSearch.headlineOf(miller).contains("米勒定律"))
    }
}
