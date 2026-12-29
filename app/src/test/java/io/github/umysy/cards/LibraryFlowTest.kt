package io.github.umysy.cards

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 真实的 MainActivity：刷卡页、卡库、查阅、设置之间来回走，返回时要回到原来的地方。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class LibraryFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun settle(cond: () -> Unit) = rule.waitUntil(20_000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10)
        runCatching(cond).isSuccess
    }
    private fun tap(description: String) { rule.onNodeWithContentDescription(description).performClick(); rule.waitForIdle() }
    private fun systemBack() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun openLibrary() { settle { rule.onNodeWithTag("card").assertExists() }; tap("卡库与搜索") }

    @Test fun recallFromLibraryCanSwitchDirectionsAndReveal() {
        openLibrary()
        rule.onNodeWithTag("library-search").performTextInput("阿希从众实验")
        rule.onNodeWithTag("row-psy.group.asch-conformity").performClick()
        rule.onNodeWithTag("recall-open").performScrollTo().performClick()
        rule.onNodeWithTag("recall-dialog").assertIsDisplayed()
        rule.onNodeWithTag("recall-reveal").performScrollTo().performClick()
        rule.onNodeWithTag("recall-reveal").assertDoesNotExist()
        rule.onNodeWithTag("recall-to-name").performClick()
        rule.onNodeWithTag("recall-to-name").assertIsSelected()
        rule.onNodeWithTag("recall-reveal").performScrollTo().performClick()
        rule.onNodeWithTag("recall-reveal").assertDoesNotExist()
    }

    @Test fun searchAndFilterSurviveOpeningACard() {
        openLibrary()
        rule.onNodeWithTag("subject-psy").performClick()
        rule.onNodeWithTag("library-search").performTextInput("功能固着")
        rule.onNodeWithTag("row-psy.thinking.functional-fixedness").performClick()
        rule.onNodeWithTag("detail").assertIsDisplayed()
        systemBack()
        rule.onNodeWithTag("library-search").assertTextContains("功能固着")
        rule.onNodeWithTag("subject-psy").assertIsSelected()
        systemBack()
        rule.onNodeWithTag("card").assertIsDisplayed()
    }

    @Test fun scrollPositionSurvivesButNewFilterStartsAtTop() {
        openLibrary()
        val far = "row-ux.law.fitts"
        rule.onNodeWithTag("library-list").performScrollToNode(hasTestTag(far))
        rule.onNodeWithTag(far).performClick()
        tap("返回")
        rule.onNodeWithTag(far).assertIsDisplayed()
        // 从列表中间开始搜索，结果要从头显示
        rule.onNodeWithTag("library-search").performTextInput("效应")
        rule.waitForIdle()
        rule.onNodeWithTag("scope-all").assertIsDisplayed()
        tap("清空搜索")
        rule.onNodeWithTag("scope-all").assertIsDisplayed()
    }

    @Test fun starAndFlagShowUpInSettingsAndBackReturnsThere() {
        openLibrary()
        rule.onNodeWithTag("library-search").performTextInput("功能固着")
        rule.onNodeWithTag("row-psy.thinking.functional-fixedness").performClick()
        tap("收藏"); settle { rule.onNodeWithContentDescription("取消收藏").assertExists() }
        tap("标记这张有问题"); settle { rule.onNodeWithContentDescription("取消标记").assertExists() }
        systemBack(); systemBack()

        tap("设置")
        rule.onNodeWithText("收藏 ›").performClick()
        rule.onNodeWithTag("scope-starred").assertIsSelected()
        rule.onNodeWithTag("row-psy.thinking.functional-fixedness").performClick()
        rule.onNodeWithTag("detail").assertIsDisplayed()
        tap("返回"); tap("返回")
        rule.onNodeWithText("要修正的卡").assertExists()

        rule.onNodeWithText("psy.thinking.functional-fixedness", substring = true).performScrollTo().performClick()
        rule.onNodeWithTag("detail").assertIsDisplayed()
        systemBack()
        rule.onNodeWithText("要修正的卡").assertIsDisplayed()
        systemBack()
        rule.onNodeWithTag("card").assertIsDisplayed()
    }
}
