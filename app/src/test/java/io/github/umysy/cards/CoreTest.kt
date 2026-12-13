package io.github.umysy.cards

import io.github.umysy.cards.core.AbCard
import io.github.umysy.cards.core.AbSide
import io.github.umysy.cards.core.CardLibrary
import io.github.umysy.cards.core.ConceptCard
import io.github.umysy.cards.core.EggCard
import io.github.umysy.cards.core.FeedPlanner
import io.github.umysy.cards.core.Fsrs
import io.github.umysy.cards.core.Grade
import io.github.umysy.cards.core.InMemoryProgressStore
import io.github.umysy.cards.core.KCard
import io.github.umysy.cards.core.Outcome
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

    @Test fun mixesNewDueAndEggsRoughlyByWeight() {
        val news = (1..50).map { concept("psy.n.$it", Subject.values()[it % 5]) }
        val dues = (1..50).map { concept("ux.d.$it", Subject.values()[it % 5]) }
        val eggs = (1..50).map { egg("egg.e.$it") }
        val progress = dues.associate { it.id to io.github.umysy.cards.core.CardProgress(it.id, io.github.umysy.cards.core.FsrsState("REVIEW", null, 1.0, 5.0, 0, 0)) }
        val r = Random(7)
        val counts = (1..1000).map { FeedPlanner.next(news + dues + eggs, progress, 1, emptyList(), emptySet(), r)!! }
            .groupingBy { if (it is EggCard) "egg" else if (it.id.contains(".n.")) "new" else "due" }.eachCount()
        assertTrue(counts["new"]!! in 430..570 && counts["due"]!! in 230..370 && counts["egg"]!! in 140..260, "$counts")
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
