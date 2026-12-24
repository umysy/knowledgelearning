package io.github.umysy.cards

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.umysy.cards.core.AbCard
import io.github.umysy.cards.core.CardProgress
import io.github.umysy.cards.core.ChoiceCard
import io.github.umysy.cards.core.ConceptCard
import io.github.umysy.cards.core.EggCard
import io.github.umysy.cards.core.FsrsState
import io.github.umysy.cards.core.answerKey
import io.github.umysy.cards.data.CardsDb
import io.github.umysy.cards.data.RoomProgressStore
import kotlinx.coroutines.runBlocking
import io.github.umysy.cards.ui.CardsTheme
import io.github.umysy.cards.ui.FeedScreen
import io.github.umysy.cards.ui.FeedViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 真实的 ViewModel + 真实的 Room 数据库，从点击一路走到写入进度。
 * 截图测试直接摆好画面；这里验证真实操作能走到那些画面，并且数据真的存下来了。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class FlowTest {
    @get:Rule val rule = createComposeRule()
    private fun idleMain() { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    private fun open(): FeedViewModel {
        val vm = FeedViewModel(app)
        rule.setContent { CardsTheme(dark = false) { FeedScreen(vm.ui, vm, onOpenSettings = {}) } }
        rule.waitUntil(20_000) { idleMain(); !vm.ui.loading }
        return vm
    }

    /** 在当前卡上作答：概念卡翻面并点「模糊」，选择题选第 2 项，二选一选 A，彩蛋翻面。 */
    private fun act(vm: FeedViewModel) {
        when (vm.ui.card) {
            is ConceptCard -> { rule.onNodeWithTag("card").performClick(); rule.onNodeWithTag("grade-hard").performClick() }
            is ChoiceCard -> rule.onNodeWithTag("option-1").performClick()
            is AbCard -> rule.onNodeWithTag("ab-a").performClick()
            is EggCard -> rule.onNodeWithTag("card").performClick()
            null -> error("没有卡")
        }
        rule.waitForIdle()
    }

    private fun commit(vm: FeedViewModel) {
        val before = vm.historySize
        rule.runOnUiThread { vm.next() }
        rule.waitUntil(20_000) { idleMain(); vm.historySize == before + 1 && !vm.ui.loading }
        rule.waitForIdle()
    }

    @Test fun lookingBackKeepsWhatYouDidOnTheCurrentCard() {
        val vm = open()
        act(vm); commit(vm)
        act(vm)
        val did = vm.ui
        assertTrue(did.flipped || did.picked != null, "作答后应该有状态：$did")
        rule.onNodeWithText("↑ 上一张").performClick()
        rule.waitForIdle()
        assertNotNull(vm.ui.peek, "应该在回看")
        rule.onNodeWithText("回到当前").performClick()
        rule.waitForIdle()
        assertEquals(did.card?.id, vm.ui.card?.id)
        assertEquals(Triple(did.flipped, did.picked, did.grade), Triple(vm.ui.flipped, vm.ui.picked, vm.ui.grade), "回来后作答状态丢了")
    }

    @Test fun swipingTwiceQuicklyRecordsTheCardOnce() {
        val vm = open()
        act(vm)
        rule.runOnUiThread { vm.next(); vm.next() }
        rule.waitUntil(20_000) { idleMain(); vm.historySize >= 1 }
        rule.waitForIdle()
        assertEquals(1, vm.historySize, "连着滑两下只该记一张")
    }

    /** 全刷完 → 空页面点「继续刷」→ 接着刷，数据库里的进度和复习记录不变。 */
    @Test fun keepGoingAfterEverythingIsDone() {
        val store = RoomProgressStore(CardsDb.open(app))
        val now = System.currentTimeMillis()
        val done = realCards().mapIndexed { i, c ->
            if (c is EggCard) CardProgress(c.id, seen = true)
            else CardProgress(c.id, FsrsState("REVIEW", null, 20.0, 5.0, now + (i + 1) * 86_400_000L, now), answerKey = c.answerKey)
        }
        runBlocking { store.replaceAll(done, emptyList()) }
        val vm = open()
        assertEquals(null, vm.ui.card)
        rule.onNodeWithText("继续刷").performClick()
        rule.waitForIdle()
        repeat(8) {
            assertTrue(vm.ui.practice, "第 $it 张应该是加练")
            when (vm.ui.card) {
                is ConceptCard -> { rule.onNodeWithTag("card").performClick(); rule.onNodeWithTag("grade-again").assertDoesNotExist() }
                else -> act(vm)
            }
            commit(vm)
        }
        runBlocking {
            assertEquals(done.associateBy { it.cardId }, store.all())
            assertEquals(emptyList(), store.logs())
        }
    }

    @Test fun ratingSurvivesReopeningTheApp() {
        val vm = open()
        // 找一张概念卡评「忘了」
        repeat(20) { if (vm.ui.card !is ConceptCard) { commit(vm) } }
        val card = assertNotNull(vm.ui.card as? ConceptCard, "刷了 20 张都没遇到概念卡")
        rule.onNodeWithTag("card").performClick()
        rule.onNodeWithTag("grade-again").performClick()
        commit(vm)
        rule.waitUntil(20_000) { idleMain(); vm.progress[card.id]?.fsrs != null }
        val again = FeedViewModel(app)
        rule.waitUntil(20_000) { idleMain(); !again.ui.loading }
        val saved = again.progress[card.id]?.fsrs
        assertNotNull(saved, "重新打开后进度丢了")
        assertEquals(vm.progress[card.id]?.fsrs, saved)
    }
}
