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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.geometry.Offset
import io.github.umysy.cards.ui.EGG_FRONT_HINT
import kotlin.test.assertEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.umysy.cards.core.AbCard
import io.github.umysy.cards.core.CardProgress
import io.github.umysy.cards.core.CardSearch
import io.github.umysy.cards.core.ChoiceCard
import io.github.umysy.cards.core.ConceptCard
import io.github.umysy.cards.core.EggCard
import io.github.umysy.cards.core.Grade
import io.github.umysy.cards.core.KCard
import io.github.umysy.cards.core.LibraryScope
import io.github.umysy.cards.core.Outcome
import io.github.umysy.cards.core.Subject
import io.github.umysy.cards.ui.CardDetailScreen
import io.github.umysy.cards.ui.CardsTheme
import io.github.umysy.cards.ui.DarkPalette
import io.github.umysy.cards.ui.FeedActions
import io.github.umysy.cards.ui.FeedScreen
import io.github.umysy.cards.ui.FeedUi
import io.github.umysy.cards.ui.LightPalette
import io.github.umysy.cards.ui.LibraryScreen
import io.github.umysy.cards.ui.LibraryUi
import io.github.umysy.cards.ui.Palette
import io.github.umysy.cards.ui.SettingsScreen
import io.github.umysy.cards.ui.SettingsUi
import io.github.umysy.cards.ui.Toast
import io.github.umysy.cards.ui.wash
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
    @Test fun a09_egg() = shot("09-彩蛋-正面", FeedUi(loading = false, card = card<EggCard>("egg.waiting.houston-airport")))
    @Test fun a09b_eggBack() = shot("09b-彩蛋-翻面-未核实", FeedUi(loading = false, card = card<EggCard>("egg.waiting.houston-airport"), flipped = true))
    @Test fun a10_contested() = shot("10-争议结论", FeedUi(loading = false, card = card<ConceptCard>("psy.contested.ego-depletion"), flipped = true))
    @Test fun a11_peek() = shot("11-回看-可改评分", conceptBack.copy(peek = 2, peekOutcome = Outcome.Rated(Grade.HARD), peekNext = "1 天后", grade = Grade.HARD))
    @Test fun a12_peekChoice() = shot("12-回看-选择题", choiceWrong.copy(peek = 0, peekOutcome = Outcome.Answered(false, "0"), peekNext = "10 分钟后", canGoBack = false))
    @Test fun a13_empty() = shot("13-空状态", FeedUi(loading = false, card = null, nextDue = "8 分钟后", canGoBack = true))
    @Test fun a13b_emptyFont20() { RuntimeEnvironment.setFontScale(2.0f); shot("13b-空状态-字号2.0", FeedUi(loading = false, card = null, nextDue = "8 分钟后")) }
    @Test fun a13c_emptyDark() = shot("13c-空状态-深色", FeedUi(loading = false, card = null, nextDue = "8 分钟后"), dark = true)
    @Test fun a19_practice() = shot("19-加练-概念卡翻面", conceptBack.copy(practice = true))
    @Test fun a19b_peekPractice() = shot("19b-回看-加练的选择题", choiceWrong.copy(peek = 0, peekOutcome = Outcome.Answered(false, "0")))
    @Test fun a14_toast() = shot("14-提示条", conceptBack.copy(toast = Toast("已记为「记得」· 3 天后再看", 1)))
    @Test fun a15_starredFlagged() = shot("15-已收藏已标记", conceptBack.copy(starred = true, flagged = true))
    @Test fun a16_peekSkippedChoice() = shot("16-回看-当时跳过的选择题", choiceFresh.copy(peek = 0, peekOutcome = Outcome.Skipped, canGoBack = false))
    @Test fun a17_unverifiedConcept() = shot("17-普通卡-未经核实", conceptBack.copy(card = card<ConceptCard>("psy.thinking.functional-fixedness").copy(caveat = "这个例子来自转述，细节无法核实。")))

    @Test fun b01_dark() = shot("21-深色-概念卡翻面", conceptBack, dark = true)
    @Test fun b02_darkChoice() = shot("22-深色-选择题答错", choiceWrong, dark = true)
    @Test fun b03_darkAb() = shot("23-深色-UI二选一", FeedUi(loading = false, card = card<AbCard>("ui.color.contrast-button"), picked = "a"), dark = true)

    @Test fun b04_darkEgg() = shot("24-深色-彩蛋翻面", FeedUi(loading = false, card = card<EggCard>("egg.waiting.houston-airport"), flipped = true), dark = true)
    @Test fun b05_darkPeek() = shot("25-深色-回看", conceptBack.copy(peek = 2, peekOutcome = Outcome.Rated(Grade.HARD), peekNext = "1 天后", grade = Grade.HARD), dark = true)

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

    /** 拖到一半：露出来的地方写着松手会怎样。 */
    @Test fun a18_dragging() {
        rule.setContent { Themed(false) { FeedScreen(conceptBack, FeedActions.None, onOpenSettings = {}) } }
        rule.onNodeWithTag("card").performTouchInput {
            down(center)
            repeat(12) { advanceEventTime(16); moveBy(Offset(with(density) { (-10).dp.toPx() }, 0f)) }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("$OUT/18-拖到一半.png")
    }

    @Test fun f03_settingsDark() = settingsShot("63-设置页-深色", dark = true)
    @Test fun f04_settingsFont20() { RuntimeEnvironment.setFontScale(2.0f); settingsShot("64-设置页-字号2.0", dark = false) }

    private val settingsUi = SettingsUi(
        reviewed = 66, starred = 3, flagged = listOf("logic.fallacy.straw-man" to "稻草人谬误"), version = "0.1.8",
        retention = io.github.umysy.cards.core.Retention(42, 37),
        sync = io.github.umysy.cards.ui.SyncUi(
            config = io.github.umysy.cards.data.GitHubSyncConfig(token = "test-token"),
            lastSyncAt = System.currentTimeMillis() - 180_000L, statusMessage = "上传失败：网络连不上",
        ),
    )

    private fun settingsShot(name: String, dark: Boolean) {
        rule.setContent { Themed(dark) { SettingsScreen(settingsUi, onBack = {}, onExport = {}, onImport = {}) } }
        rule.onRoot().captureRoboImage("$OUT/$name.png")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test fun f01_settings() {
        rule.setContent {
            Themed(false) {
                SettingsScreen(
                    SettingsUi(12, 3, listOf("logic.fallacy.straw-man" to "稻草人谬误", "ui.type.line-length" to "行长"), "0.1.7", io.github.umysy.cards.core.Retention(42, 37), listOf("psy.bias.anchoring" to "总记不住（忘了 9 次）· 锚定效应")),
                    onBack = {}, onExport = {}, onImport = {},
                )
            }
        }
        captureScreenRoboImage("$OUT/61-设置页.png")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test fun f02_settingsWithSync() {
        rule.setContent {
            Themed(false) {
                SettingsScreen(
                    SettingsUi(
                        reviewed = 66,
                        starred = 3,
                        flagged = emptyList(),
                        version = "0.1.8",
                        retention = io.github.umysy.cards.core.Retention(42, 37),
                        sync = io.github.umysy.cards.ui.SyncUi(
                            config = io.github.umysy.cards.data.GitHubSyncConfig(token = "test-token"),
                            lastSyncAt = System.currentTimeMillis() - 180_000L,
                        ),
                    ),
                    onBack = {}, onExport = {}, onImport = {},
                )
            }
        }
        captureScreenRoboImage("$OUT/62-设置页-已配同步.png")
    }

    // ── 卡库 ──

    private val libraryProgress = listOf(
        CardProgress("psy.bias.confirmation", starred = true, seen = true),
        CardProgress("ux.law.fitts", starred = true, flagged = true),
        CardProgress("psy.thinking.functional-fixedness", starred = true),
    ).associateBy { it.cardId }

    private fun library(query: String = "", scope: LibraryScope = LibraryScope.ALL, subject: Subject? = null, progress: Map<String, CardProgress> = libraryProgress) =
        LibraryUi(
            CardSearch.filter(cards, progress, query, scope, subject), cards.size, progress.values.count { it.starred }, query, scope, subject,
        ).let { ui ->
            // 标出已学、收藏、标记都有时的样子
            ui.copy(items = ui.items.mapIndexed { i, it -> if (i == 0) it.copy(studied = true, starred = scope == LibraryScope.STARRED || it.starred) else it })
        }

    private fun libraryShot(name: String, ui: LibraryUi, dark: Boolean = false) {
        rule.setContent { Themed(dark) { LibraryScreen(ui, onBack = {}) } }
        rule.onRoot().captureRoboImage("$OUT/$name.png")
    }

    private fun detailShot(name: String, card: KCard, dark: Boolean = false, starred: Boolean = false, flagged: Boolean = false) {
        rule.setContent { Themed(dark) { CardDetailScreen(card, starred, flagged, onBack = {}) } }
        rule.onNodeWithText("没作答", substring = true).assertDoesNotExist()
        rule.onRoot().captureRoboImage("$OUT/$name.png")
    }

    private val conceptCard get() = card<ConceptCard>("psy.thinking.functional-fixedness")
    private val choiceCard get() = card<ChoiceCard>("psy.bias.confirmation")

    @Test fun i01_library() = libraryShot("71-卡库-全部", library())
    @Test fun i02_libraryStarred() = libraryShot("72-卡库-收藏", library(scope = LibraryScope.STARRED))
    @Test fun i03_libraryStarredEmpty() = libraryShot("73-卡库-还没有收藏", library(scope = LibraryScope.STARRED, progress = emptyMap()))
    @Test fun i04_librarySearch() = libraryShot("74-卡库-搜索结果", library("偏误", subject = Subject.PSY))
    @Test fun i05_libraryNoMatch() = libraryShot("75-卡库-没找到", library("量子纠缠"))
    @Test fun i06_libraryDark() = libraryShot("76-深色-卡库", library(subject = Subject.LOGIC), dark = true)
    @Test fun i07_libraryFont20() { RuntimeEnvironment.setFontScale(2.0f); libraryShot("77-字号2.0-卡库", library("效应")) }
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun i08_librarySmallFont20() { RuntimeEnvironment.setFontScale(2.0f); libraryShot("78-小屏字号2.0-卡库", library()) }
    @Test fun i09_libraryNoMatchDark() = libraryShot("79-深色-卡库没找到", library("量子纠缠"), dark = true)

    @Test fun j01_detailConcept() = detailShot("81-查阅-概念卡", conceptCard, starred = true)
    @Test fun j02_detailChoice() = detailShot("82-查阅-选择题", choiceCard)
    @Test fun j03_detailAb() = detailShot("83-查阅-UI二选一", card<AbCard>("ui.emphasis.von-restorff"), flagged = true)
    @Test fun j04_detailEgg() = detailShot("84-查阅-彩蛋", card<EggCard>("egg.waiting.houston-airport"))
    @Test fun j05_detailDark() = detailShot("85-深色-查阅-选择题", choiceCard, dark = true, starred = true, flagged = true)
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun j06_detailSmallFont20() {
        RuntimeEnvironment.setFontScale(2.0f)
        detailShot("86-小屏字号2.0-查阅", conceptCard, starred = true, flagged = true)
    }
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun j07_feedSmallFont20() { RuntimeEnvironment.setFontScale(2.0f); shot("43-小屏字号2.0-刷卡页", conceptBack) }

    /** 卡库、空状态和查阅页能点的东西都至少 48dp。 */
    @Test fun g04_libraryTouchTargets() {
        val screens = listOf<@Composable () -> Unit>(
            { LibraryScreen(library("偏误"), onBack = {}) },
            { LibraryScreen(library("量子纠缠"), onBack = {}) },
            { CardDetailScreen(choiceCard, starred = true, flagged = false, onBack = {}) },
        )
        val current = mutableStateOf(0)
        rule.setContent { Themed(false) { screens[current.value]() } }
        val min = with(rule.density) { 47.5.dp.toPx() }
        screens.indices.forEach { i ->
            current.value = i
            rule.waitForIdle()
            val nodes = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            assertTrue(nodes.size >= 3, "第 $i 屏只找到 ${nodes.size} 个能点的东西")
            nodes.forEach { n -> assertTrue(max(n.size.width.toFloat(), n.touchBoundsInRoot.width) >= min && max(n.size.height.toFloat(), n.touchBoundsInRoot.height) >= min, "第 $i 屏：${n.config} 只有 ${n.size}") }
        }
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

    private class Recorder : FeedActions by FeedActions.None {
        val log = mutableListOf<String>()
        override fun next() { log += "next" }
        override fun back() { log += "back" }
        override fun pick(choice: String) { log += "pick$choice" }
        override fun flip() { log += "flip" }
        override fun startPractice() { log += "practice" }
    }

    @Test fun h08_emptyStateOffersMore() {
        val rec = Recorder()
        rule.setContent { Themed(false) { FeedScreen(FeedUi(loading = false, card = null, nextDue = "2 天后"), rec, onOpenSettings = {}) } }
        rule.onNodeWithText("继续刷").performClick()
        assertEquals(listOf("practice"), rec.log)
    }

    /** 在卡片上按手势滑一次：dx/dy 是总位移（dp），steps 步，每步 stepMs 毫秒。 */
    private fun swipe(ui: FeedUi, dxDp: Float, dyDp: Float = 0f, steps: Int = 10, stepMs: Long = 16, startTag: String = "card"): List<String> {
        val rec = Recorder()
        rule.setContent { Themed(false) { FeedScreen(ui, rec, onOpenSettings = {}) } }
        rule.onNodeWithTag(startTag).performTouchInput {
            val dx = with(density) { dxDp.dp.toPx() } / steps
            val dy = with(density) { dyDp.dp.toPx() } / steps
            down(center)
            repeat(steps) { advanceEventTime(stepMs); moveBy(Offset(dx, dy)) }
            up()
        }
        rule.waitForIdle()
        return rec.log
    }

    /** 轻快地甩一下，距离很短也要翻页。 */
    @Test fun h01_quickShortFlickTurnsPage() = assertEquals(listOf("next"), swipe(conceptBack, -60f, steps = 5, stepMs = 10))

    /** 慢慢拖一小段再松手，不翻页（可能只是手抖）。 */
    @Test fun h02_slowShortDragDoesNot() = assertEquals(emptyList(), swipe(conceptBack, -50f, steps = 25, stepMs = 40))

    /** 慢慢拖过卡片宽度的 1/4，松手翻页。 */
    @Test fun h03_slowLongDragTurnsPage() = assertEquals(listOf("next"), swipe(conceptBack, -120f, steps = 30, stepMs = 40))

    /** 斜着滑（横向多于纵向）也算翻页，而且从选项按钮上起滑不会选中它。 */
    @Test fun h04_diagonalFromOptionTurnsPage() =
        assertEquals(listOf("next"), swipe(choiceFresh, -150f, dyDp = 80f, steps = 8, startTag = "option-1"))

    /** 往右甩回看上一张。 */
    @Test fun h05_rightFlickGoesBack() = assertEquals(listOf("back"), swipe(conceptBack, 80f, steps = 5, stepMs = 10))

    /** 以纵向为主的滑动留给卡片内滚动，不翻页。 */
    @Test fun h06_verticalScrollDoesNotTurn() = assertEquals(emptyList(), swipe(choiceFresh, -40f, dyDp = -200f, steps = 8))

    /** 彩蛋卡可以轻点翻面。 */
    @Test fun h07_eggFlips() {
        val rec = Recorder()
        rule.setContent { Themed(false) { FeedScreen(FeedUi(loading = false, card = card<EggCard>("egg.memory.peak-end")), rec, onOpenSettings = {}) } }
        rule.onNodeWithText(EGG_FRONT_HINT).performClick()
        assertEquals(listOf("flip"), rec.log)
    }

    /** 设置页能点的东西也至少 48dp，包括已配好同步时多出来的按钮。 */
    @Test fun g03_settingsTouchTargets() {
        rule.setContent { Themed(false) { SettingsScreen(settingsUi, onBack = {}, onExport = {}, onImport = {}) } }
        val min = with(rule.density) { 47.5.dp.toPx() }
        val nodes = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertEquals(8, nodes.size, "返回、收藏、上传、拉取、改配置、导出、导入、一张要修正的卡")
        // 滚到屏幕外的按钮触摸范围会被裁掉，所以量按钮自己的尺寸
        nodes.forEach { n -> assertTrue(max(n.size.width.toFloat(), n.touchBoundsInRoot.width) >= min && max(n.size.height.toFloat(), n.touchBoundsInRoot.height) >= min, "${n.config} 只有 ${n.size}") }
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
        for (bg in listOf("paper" to p.paper, "card" to p.card, "inset" to p.inset)) for ((t, c) in texts) {
            val r = ratio(c, bg.second)
            assertTrue(r >= 4.5, "$name：$t 在 ${bg.first} 上的对比度只有 ${"%.2f".format(r)}")
        }
        // 选项、评分按钮、小标签和学科筛选：强调色的字压在同色浅底上
        for (c in listOf(p.good, p.bad, p.meh, p.ink) + p.subjects.values) {
            val r = ratio(c, p.wash(c))
            assertTrue(r >= 4.5, "$name：$c 在自己的浅底上对比度只有 ${"%.2f".format(r)}")
        }
    }

    @Test fun light() = check("浅色", LightPalette)
    @Test fun dark() = check("深色", DarkPalette)
}
