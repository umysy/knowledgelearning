package io.github.umysy.cards

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.umysy.cards.core.AbCard
import io.github.umysy.cards.core.ChoiceCard
import io.github.umysy.cards.core.ConceptCard
import io.github.umysy.cards.core.EggCard
import io.github.umysy.cards.core.Grade
import io.github.umysy.cards.core.KCard
import io.github.umysy.cards.core.Outcome
import io.github.umysy.cards.ui.CardsTheme
import io.github.umysy.cards.ui.DarkPalette
import io.github.umysy.cards.ui.FeedActions
import io.github.umysy.cards.ui.FeedScreen
import io.github.umysy.cards.ui.FeedUi
import io.github.umysy.cards.ui.LightPalette
import io.github.umysy.cards.ui.Palette
import io.github.umysy.cards.ui.SettingsScreen
import io.github.umysy.cards.ui.SettingsUi
import io.github.umysy.cards.ui.Toast
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.assertTrue

private const val OUT = "build/outputs/roborazzi"

/**
 * 截图验收：每种卡型的正反面、回看、空状态、设置页，
 * 加上深色模式、字号放大、小屏、长文本。图片输出到 app/build/outputs/roborazzi/。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val cards = realCards()
    private inline fun <reified T : KCard> card(id: String) = cards.first { it.id == id } as T

    private fun shot(name: String, ui: FeedUi, dark: Boolean = false) {
        rule.setContent { Themed(dark) { FeedScreen(ui, FeedActions.None, onOpenSettings = {}) } }
        rule.onRoot().captureRoboImage("$OUT/$name.png")
    }

    @Composable private fun Themed(dark: Boolean, content: @Composable () -> Unit) = CardsTheme(dark = dark, content = content)

    private val conceptBack get() = FeedUi(loading = false, card = card<ConceptCard>("psy.thinking.functional-fixedness"), flipped = true, canGoBack = true)
    private val choiceWrong get() = FeedUi(loading = false, card = card<ChoiceCard>("psy.bias.confirmation"), picked = "0", canGoBack = true)
    private val choiceFresh get() = FeedUi(loading = false, card = card<ChoiceCard>("ux.law.fitts"))

    @Test fun a01_conceptFront() = shot("01-概念卡-正面", FeedUi(loading = false, card = card<ConceptCard>("psy.thinking.functional-fixedness")))
    @Test fun a02_conceptBack() = shot("02-概念卡-翻面", conceptBack)
    @Test fun a03_conceptBackGradeChosen() = shot("03-概念卡-点了忘了", conceptBack.copy(grade = Grade.AGAIN))
    @Test fun a04_choiceFresh() = shot("04-选择题-未作答", choiceFresh)
    @Test fun a05_choiceWrong() = shot("05-选择题-答错", choiceWrong)
    @Test fun a06_choiceRight() = shot("06-选择题-答对", choiceFresh.copy(picked = "0", canGoBack = true))
    @Test fun a07_abFresh() = shot("07-UI二选一-未作答", FeedUi(loading = false, card = card<AbCard>("ui.emphasis.von-restorff")))
    @Test fun a08_abAnswered() = shot("08-UI二选一-答后", FeedUi(loading = false, card = card<AbCard>("ui.emphasis.von-restorff"), picked = "b"))
    @Test fun a09_egg() = shot("09-彩蛋-未核实", FeedUi(loading = false, card = card<EggCard>("egg.waiting.houston-airport")))
    @Test fun a10_contested() = shot("10-争议结论", FeedUi(loading = false, card = card<ConceptCard>("psy.contested.ego-depletion"), flipped = true))
    @Test fun a11_peek() = shot("11-回看-可改评分", conceptBack.copy(peek = 2, peekOutcome = Outcome.Rated(Grade.HARD), peekNext = "1 天后", grade = Grade.HARD))
    @Test fun a12_peekChoice() = shot("12-回看-选择题", choiceWrong.copy(peek = 0, peekOutcome = Outcome.Answered(false, "0"), peekNext = "10 分钟后", canGoBack = false))
    @Test fun a13_empty() = shot("13-空状态", FeedUi(loading = false, card = null, nextDue = "8 分钟后", canGoBack = true))
    @Test fun a14_toast() = shot("14-提示条", conceptBack.copy(toast = Toast("已记为「记得」· 3 天后再看", 1)))
    @Test fun a15_starredFlagged() = shot("15-已收藏已标记", conceptBack.copy(starred = true, flagged = true))

    @Test fun b01_dark() = shot("21-深色-概念卡翻面", conceptBack, dark = true)
    @Test fun b02_darkChoice() = shot("22-深色-选择题答错", choiceWrong, dark = true)
    @Test fun b03_darkAb() = shot("23-深色-UI二选一", FeedUi(loading = false, card = card<AbCard>("ui.color.contrast-button"), picked = "a"), dark = true)

    @Test fun c01_font13() { RuntimeEnvironment.setFontScale(1.3f); shot("31-字号1.3-选择题", choiceFresh) }
    @Test fun c02_font20() { RuntimeEnvironment.setFontScale(2.0f); shot("32-字号2.0-选择题", choiceFresh) }
    @Test fun c03_font20Back() { RuntimeEnvironment.setFontScale(2.0f); shot("33-字号2.0-概念卡翻面", conceptBack) }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun d01_small() = shot("41-小屏-选择题答错", choiceWrong)
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun d02_smallConcept() = shot("42-小屏-概念卡翻面", conceptBack)

    @Test fun e01_longestText() {
        val longest = cards.filterIsInstance<ChoiceCard>().maxBy { it.front.length + it.options.sumOf { o -> o.length } + it.explain.length }
        RuntimeEnvironment.setFontScale(1.3f)
        shot("51-最长文本-${longest.id}", FeedUi(loading = false, card = longest, picked = "${(longest.answer + 1) % 4}"))
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test fun f01_settings() {
        rule.setContent {
            Themed(false) {
                SettingsScreen(
                    SettingsUi(12, 3, listOf("logic.fallacy.straw-man" to "稻草人谬误", "ui.type.line-length" to "行长"), "0.1.7"),
                    onBack = {}, onExport = {}, onImport = {},
                )
            }
        }
        captureScreenRoboImage("$OUT/61-设置页.png")
    }

    /** 长按落在选项按钮上也要弹菜单，而且松手时不能顺带选中这个选项。 */
    @Test fun g02_longPressOnOptionOpensMenu() {
        val picks = mutableListOf<String>()
        val actions = object : FeedActions by FeedActions.None { override fun pick(choice: String) { picks += choice } }
        rule.setContent { Themed(false) { FeedScreen(choiceFresh, actions, onOpenSettings = {}) } }
        rule.onNodeWithTag("option-1").performTouchInput { longClick() }
        rule.onNodeWithText("⭐ 收藏").assertExists()
        assertTrue(picks.isEmpty(), "长按不该选中选项：$picks")
    }

    /** 所有能点的东西，触摸区域至少 48dp（Android 无障碍要求）。 */
    @Test fun g01_touchTargets() {
        val state = mutableStateOf(conceptBack)
        rule.setContent { Themed(false) { FeedScreen(state.value, FeedActions.None, onOpenSettings = {}) } }
        val min = with(rule.density) { 47.5.dp.toPx() }
        listOf(conceptBack, choiceFresh, FeedUi(loading = false, card = card<AbCard>("ui.emphasis.von-restorff")),
            conceptBack.copy(peek = 0, peekOutcome = Outcome.Rated(Grade.GOOD), peekNext = "3 天后")).forEach { ui ->
            state.value = ui
            rule.waitForIdle()
            rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { n ->
                val b = n.touchBoundsInRoot
                val label = n.config.getOrElse(SemanticsProperties.ContentDescription) { n.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } }
                assertTrue(b.width >= min && b.height >= min, "${ui.card?.id} 上的「$label」触摸区域只有 ${b.width}x${b.height}px")
            }
        }
    }
}

/** 配色对比度：正文 ≥ 4.5:1（WCAG AA），在纸张底色和卡片底色上都要达标。 */
class ContrastTest {
    private fun lum(c: androidx.compose.ui.graphics.Color): Double {
        fun ch(v: Float) = if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }

    private fun ratio(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
        val (x, y) = lum(a) to lum(b)
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    private fun check(name: String, p: Palette) {
        val texts = mapOf("ink" to p.ink, "soft" to p.soft, "good" to p.good, "bad" to p.bad, "meh" to p.meh) +
            p.subjects.mapKeys { it.key.label }
        for (bg in listOf("paper" to p.paper, "card" to p.card)) for ((t, c) in texts) {
            val r = ratio(c, bg.second)
            assertTrue(r >= 4.5, "$name：$t 在 ${bg.first} 上的对比度只有 ${"%.2f".format(r)}")
        }
    }

    @Test fun light() = check("浅色", LightPalette)
    @Test fun dark() = check("深色", DarkPalette)
}
