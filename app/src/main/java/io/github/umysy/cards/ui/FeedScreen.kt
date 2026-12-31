package io.github.umysy.cards.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.abs
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.umysy.cards.core.AbCard
import io.github.umysy.cards.core.AbSide
import io.github.umysy.cards.core.ChoiceCard
import io.github.umysy.cards.core.ConceptCard
import io.github.umysy.cards.core.EggCard
import io.github.umysy.cards.core.Grade
import io.github.umysy.cards.core.KCard
import io.github.umysy.cards.core.Outcome
import io.github.umysy.cards.core.Recall
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal const val EGG_FRONT_HINT = "猜猜为什么，轻点翻面"

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun FeedScreen(ui: FeedUi, actions: FeedActions, onOpenSettings: () -> Unit, onOpenLibrary: () -> Unit = {}) {
    val pal = LocalPalette.current
    // 翻走的方向：-1 往左（下一张），1 往右（上一张）；新卡从反方向进来。点按钮翻页也走这里，和手滑的方向一致
    val leaving = remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(pal.paper).safeDrawingPadding().semantics { testTagsAsResourceId = true }) {
        TopBar(ui, onBack = { leaving.intValue = 1; actions.back() }, onOpenLibrary, onOpenSettings)
        if (ui.peek != null) PeekBar(ui, onExit = { leaving.intValue = -1; actions.exitPeek() })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ui.loading -> {}
                ui.card == null -> EmptyState(ui.nextDue, actions::startPractice, actions::refresh)
                else -> Deck(ui, actions, leaving)
            }
            ToastHost(ui.toast, Modifier.align(Alignment.BottomCenter))
        }
        Footer(ui, actions)
    }
}

@Composable
private fun TopBar(ui: FeedUi, onBack: () -> Unit, onOpenLibrary: () -> Unit, onOpenSettings: () -> Unit) {
    val pal = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "知识卡", color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = 2.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onBack, enabled = ui.canGoBack) {
            Text("↑ 上一张", fontSize = 14.sp, color = if (ui.canGoBack) pal.soft else pal.soft.copy(alpha = 0.35f))
        }
        IconButton(onClick = onOpenLibrary) {
            Icon(Icons.Filled.Search, contentDescription = "卡库与搜索", tint = pal.soft, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Filled.Settings, contentDescription = "设置", tint = pal.soft, modifier = Modifier.size(22.dp))
        }
    }
}

/** 回看时固定在卡片上方：卡片滚到哪儿都看得到自己在回看，也随时能回去。 */
@Composable
private fun PeekBar(ui: FeedUi, onExit: () -> Unit) {
    val pal = LocalPalette.current
    val (what, color) = when (val o = ui.peekOutcome) {
        is Outcome.Rated -> "当时${o.grade.label}" to pal.of(o.grade)
        is Outcome.Answered -> if (o.correct) "当时答对" to pal.good else "当时答错" to pal.bad
        Outcome.Skipped -> "当时跳过" to pal.soft
        Outcome.Read, null -> "已读" to pal.soft
    }
    val due = ui.peekNext?.takeIf { ui.peekOutcome is Outcome.Rated || ui.peekOutcome is Outcome.Answered }?.let { " · ${it}再看" } ?: ""
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 2.dp)
            .border(1.dp, pal.line, RoundedCornerShape(12.dp)).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            buildAnnotatedString {
                append("回看 · ")
                withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) { append(what) }
                append(due)
            },
            color = pal.soft, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f).padding(vertical = 6.dp),
        )
        TextButton(onClick = onExit) { Text("回到当前", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = pal.ink) }
    }
}

private fun Palette.of(g: Grade) = when (g) { Grade.AGAIN -> bad; Grade.HARD -> meh; else -> good }

/** 拖过卡片宽度的这个比例，松手就翻页。 */
internal const val SWIPE_DISTANCE_FRACTION = 0.25f
/** 甩动速度超过这个值，拖得再短也翻页（和 ViewPager 的默认值同一量级）。 */
internal val SWIPE_FLING_VELOCITY = 400.dp

/**
 * 左右滑翻页，手感对齐常见的翻页控件：
 * - 卡片 1:1 跟手；
 * - 拖过 1/4 宽，或者轻快地甩一下，都算翻页；
 * - 斜着滑只要横向多于纵向就算翻页，不会被卡片内的上下滚动抢走；
 * - 按在选项按钮上起滑也能翻页；
 * - 翻页时旧卡滑出去，新卡从另一侧滑进来；
 * - 没有更早的卡时右滑有阻尼，松手弹回；
 * - 拖动时露出来的空白处写着松手会怎样，拖够了变色并轻震一下。
 */
@Composable
private fun Deck(ui: FeedUi, actions: FeedActions, leavingState: MutableIntState) {
    val card = ui.card!!
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var leaving by leavingState
    var width by remember { mutableFloatStateOf(1f) }
    // 手指正在拖；armed：已经拖过翻页线
    var pulling by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(card.id, ui.peek) {
        val from = -leaving
        leaving = 0
        if (from == 0) { offset.snapTo(0f); return@LaunchedEffect }
        offset.snapTo(from * width)
        offset.animateTo(0f, tween(220, easing = LinearOutSlowInEasing))
    }
    val latestUi by rememberUpdatedState(ui)
    Box(
        Modifier.fillMaxSize().onSizeChanged { width = it.width.toFloat() }.pointerInput(Unit) {
            val fling = SWIPE_FLING_VELOCITY.toPx()
            awaitEachGesture {
                // Initial 阶段先于卡片里的按钮和滚动看到手势，确认是横滑后由这里接管
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                var total = Offset.Zero
                var dragging = false
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    tracker.addPosition(c.uptimeMillis, c.position)
                    if (!c.pressed) break
                    val d = c.position - c.previousPosition
                    if (!dragging) {
                        total += d
                        when {
                            abs(total.x) > viewConfiguration.touchSlop && abs(total.x) > abs(total.y) -> dragging = true
                            abs(total.y) > viewConfiguration.touchSlop -> return@awaitEachGesture // 上下滚动
                            c.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis -> return@awaitEachGesture // 长按
                        }
                        if (!dragging) continue
                    }
                    pulling = true
                    c.consume()
                    val canBack = latestUi.canGoBack
                    val next = offset.value + d.x
                    // 往右拖但没有更早的卡：阻尼，只跟三分之一
                    val damped = if (next > 0 && !canBack) offset.value + d.x / 3 else next
                    val past = abs(damped) > width * SWIPE_DISTANCE_FRACTION && (damped < 0 || canBack)
                    if (past && !armed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    armed = past
                    scope.launch { offset.snapTo(damped) }
                }
                pulling = false
                armed = false
                if (!dragging) return@awaitEachGesture
                val v = tracker.calculateVelocity().x
                val x = offset.value
                val far = width * SWIPE_DISTANCE_FRACTION
                val goNext = x < 0 && (v < -fling || (x < -far && v < fling))
                val goBack = x > 0 && (v > fling || (x > far && v > -fling))
                scope.launch {
                    when {
                        goNext -> leave(-1, offset, width) { leaving = -1; actions.next() }
                        goBack && latestUi.canGoBack -> leave(1, offset, width) { leaving = 1; actions.back() }
                        else -> {
                            if (goBack) actions.back() // 没有更早的卡，让它提示一下
                            offset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                        }
                    }
                }
            }
        },
    ) {
        if (pulling) PullHints(ui, armed) { offset.value }
        CardView(
            ui, actions,
            Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }
                .graphicsLayer { alpha = 1f - 0.3f * (abs(offset.value) / width).coerceAtMost(1f) },
        )
    }
}

/** 垫在卡片下面的两句话，拖开才露出来：右边是左滑的结果，左边是右滑的结果。 */
@Composable
private fun PullHints(ui: FeedUi, armed: Boolean, pulled: () -> Float) {
    val pal = LocalPalette.current
    val card = ui.card
    val (next, color) = when {
        ui.peek != null || card is EggCard -> "下一张" to pal.ink
        card is ConceptCard && ui.flipped && ui.practice -> "下一张" to pal.ink
        card is ConceptCard && ui.flipped -> "记为\n「${ui.grade.label}」" to pal.of(ui.grade)
        card is ConceptCard || ui.picked == null -> "跳过" to pal.ink
        else -> "下一张" to pal.ink
    }
    // 读屏有「下一张 / 上一张」动作，这里只给眼睛看
    Row(Modifier.fillMaxSize().padding(horizontal = 8.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
        PullHint(if (ui.canGoBack) "上一张" else "前面\n没有了", if (armed) pal.ink else pal.soft, armed) { pulled() }
        Spacer(Modifier.weight(1f))
        PullHint(next, if (armed) color else pal.soft, armed) { -pulled() }
    }
}

@Composable
private fun PullHint(text: String, color: Color, armed: Boolean, exposed: () -> Float) = Text(
    text, color = color, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
    fontWeight = if (armed) FontWeight.Bold else FontWeight.Normal,
    // 卡片让开多少就显出多少，不会从卡片底下透出来
    modifier = Modifier.width(72.dp).graphicsLayer { alpha = ((exposed() - 24.dp.toPx()) / 48.dp.toPx()).coerceIn(0f, 1f) },
)

private suspend fun leave(dir: Int, offset: Animatable<Float, AnimationVector1D>, width: Float, then: () -> Unit) {
    offset.animateTo(dir * width, tween(140, easing = FastOutLinearInEasing))
    then()
    // 万一换完还是同一张卡（键没变，进场动画不会触发），别让它停在屏幕外
    delay(600)
    if (abs(offset.value) >= width) offset.animateTo(0f, tween(200))
}

internal val CardShape = RoundedCornerShape(16.dp)
internal val ControlShape = RoundedCornerShape(12.dp)

/** 卡片的纸面：四周留白、影子、底色和细边。卡片流和卡库详情共用。 */
internal fun Modifier.cardPaper(pal: Palette): Modifier = fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)
    .shadow(if (pal.shadow == Color.Transparent) 0.dp else 5.dp, CardShape, ambientColor = pal.shadow, spotColor = pal.shadow)
    .background(pal.card, CardShape)
    .border(1.dp, pal.line, CardShape)

@Composable
private fun CardView(ui: FeedUi, actions: FeedActions, modifier: Modifier) {
    val pal = LocalPalette.current
    val card = ui.card!!
    val egg = card is EggCard
    /** 长按的位置；菜单就在手指旁边弹出来。 */
    var menuAt by remember(card.id) { mutableStateOf<Offset?>(null) }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val canFlip = ui.peek == null && (card is ConceptCard || egg) && !ui.flipped
    val revealed = ui.peek != null || if (card is ConceptCard || egg) ui.flipped else ui.picked != null
    // 答案淡入并轻轻上浮。换卡时直接到位，只有当着面翻开才有动画
    val reveal = remember(card.id, ui.peek) { Animatable(if (revealed) 1f else 0f) }
    LaunchedEffect(reveal, revealed) { if (revealed) reveal.animateTo(1f, tween(280, easing = LinearOutSlowInEasing)) }
    Box(
        modifier.cardPaper(pal)
            .testTag("card")
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("下一张") { actions.next(); true },
                    CustomAccessibilityAction("上一张") { actions.back(); true },
                    CustomAccessibilityAction(if (ui.starred) "取消收藏" else "收藏") { actions.toggleStar(); true },
                    CustomAccessibilityAction(if (ui.flagged) "取消标记" else "标记这张有问题") { actions.toggleFlag(); true },
                )
            }
            .longPressAnywhere(card.id) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menuAt = it }
            .clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClickLabel = if (canFlip) "翻面" else null,
                onClick = { if (canFlip) actions.flip() },
            ),
    ) {
        // 每张卡从头看起，不沿用上一张滚到的位置
        val scroll = remember(card.id, ui.peek) { ScrollState(0) }
        var answerTop by remember(card.id) { mutableFloatStateOf(0f) }
        CardContent(
            card, revealed, scroll, picked = ui.picked, starred = ui.starred, flagged = ui.flagged,
            revealProgress = { reveal.value }, onAnswerPlaced = { answerTop = it }, onPick = actions::pick,
        )
        // 答完题滚到讲解：一屏放得下就露出「怎么用」，放不下就停在对错那一行，不滚过头
        LaunchedEffect(scroll, ui.picked) {
            if (ui.picked != null && ui.peek == null) {
                withFrameNanos {} // 等讲解排好版，才知道能滚多远
                val top = answerTop + with(density) { (CARD_PAD_TOP - 8.dp).toPx() }
                scroll.animateScrollTo(top.roundToInt().coerceIn(0, scroll.maxValue), tween(360))
            }
        }
        Box(Modifier.offset { menuAt?.let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } ?: IntOffset.Zero }) {
            DropdownMenu(
                expanded = menuAt != null, onDismissRequest = { menuAt = null },
                shape = ControlShape, containerColor = pal.card, border = BorderStroke(1.dp, pal.line),
            ) {
                DropdownMenuItem(text = { Text(if (ui.starred) "取消收藏" else "⭐ 收藏", fontSize = 16.sp) }, onClick = { menuAt = null; actions.toggleStar() })
                DropdownMenuItem(text = { Text(if (ui.flagged) "取消标记" else "🚩 这张有问题", fontSize = 16.sp) }, onClick = { menuAt = null; actions.toggleFlag() })
            }
        }
    }
}

private val CARD_PAD_TOP = 20.dp

/**
 * 纸面上的全部内容：眉标、题目、答案、「怎么用」、助记、出处，放在 [cardPaper] 的 Box 里。
 * 卡片流和卡库详情都画这一份，改版式只改这里。
 *
 * [referenceMode] 是卡库的查阅模式：亮出正确答案和讲解，但没人在答题，所以不说「答对了 / 没作答」。
 */
@Composable
internal fun BoxScope.CardContent(
    card: KCard,
    revealed: Boolean,
    scroll: ScrollState,
    picked: String? = null,
    starred: Boolean = false,
    flagged: Boolean = false,
    referenceMode: Boolean = false,
    revealProgress: () -> Float = { 1f },
    onAnswerPlaced: (Float) -> Unit = {},
    onPick: (String) -> Unit = {},
) {
    val pal = LocalPalette.current
    val egg = card is EggCard
    // 彩蛋卡多一圈细内框，像藏书票；文字只在框里滚动
    val frame = if (egg) 8.dp else 1.dp
    if (egg) Box(Modifier.matchParentSize().padding(7.dp).border(1.dp, pal.subjects.getValue(card.subject).copy(alpha = 0.4f), RoundedCornerShape(10.dp)))
    Column(
        Modifier.fillMaxSize().padding(frame).verticalScroll(scroll)
            .padding(horizontal = if (egg) 16.dp else 22.dp).padding(top = CARD_PAD_TOP, bottom = 24.dp),
    ) {
        Kicker(card, starred, flagged)
        Badges(card)
        when (card) {
            is ConceptCard -> if (!revealed) Front("先在心里想一想，轻点翻面") { Question(card.front) } else SmallQuestion(card.front)
            is ChoiceCard -> ChoiceFace(card, picked, revealed, onPick)
            is AbCard -> AbFace(card, picked, revealed, onPick)
            is EggCard -> if (!revealed) Front(EGG_FRONT_HINT) { EggTitle(card.title) } else EggTitle(card.title)
        }
        if (revealed) {
            Column(
                Modifier.fillMaxWidth().onPlaced { onAnswerPlaced(it.positionInParent().y) }
                    .graphicsLayer { alpha = revealProgress(); translationY = (1f - revealProgress()) * 18.dp.toPx() },
            ) {
                if (card is ChoiceCard || card is AbCard) {
                    if (referenceMode) Spacer(Modifier.height(16.dp)) else Verdict(card.isRight(picked))
                }
                when (card) {
                    is ConceptCard -> ConceptAnswer(card)
                    is ChoiceCard -> ChoiceAnswer(card, picked?.toInt())
                    is AbCard -> AbAnswer(card)
                    is EggCard -> EggAnswer(card)
                }
                card.apply?.let { ApplyBox(it, pal.subjects.getValue(card.subject)) }
                if (card.notes.isNotEmpty()) Aside("辨析与应用", card.notes.joinToString("\n") { "· $it" })
                card.recall?.let { key(card.id) { RecallNote(it, card.apply, pal.subjects.getValue(card.subject)) } }
                card.caveat?.let { Text(it, color = pal.soft, fontSize = 14.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 16.dp)) }
                Text("出处：${card.source.title}", color = pal.soft, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 18.dp))
            }
        }
    }
    // 下面还有内容时，底边渐隐
    if (scroll.canScrollForward) {
        Box(
            Modifier.align(Alignment.BottomCenter).padding(frame).fillMaxWidth().height(36.dp)
                .clip(RoundedCornerShape(bottomStart = 15.dp, bottomEnd = 15.dp))
                .background(Brush.verticalGradient(listOf(pal.card.copy(alpha = 0f), pal.card))),
        )
    }
}

/** 选得对不对；没作答是 null。 */
private fun KCard.isRight(picked: String?): Boolean? = when (this) {
    is ChoiceCard -> picked?.let { it.toInt() == answer }
    is AbCard -> picked?.let { it == answer.key }
    else -> null
}

/** 眉标：学科和主题，下面一条细线，线头是学科色。 */
@Composable
private fun Kicker(card: KCard, starred: Boolean, flagged: Boolean) {
    val pal = LocalPalette.current
    val accent = pal.subjects.getValue(card.subject)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) { append(card.subject.label) }
                append(" · ${card.path}")
            },
            color = pal.soft, fontSize = 13.sp, lineHeight = 20.sp, letterSpacing = 0.5.sp, modifier = Modifier.weight(1f),
        )
        if (starred) Text("⭐", fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp).semantics { contentDescription = "已收藏" })
        if (flagged) Text("🚩", fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp).semantics { contentDescription = "已标记有问题" })
    }
    Box(Modifier.padding(top = 10.dp, bottom = 20.dp).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
        Box(Modifier.width(28.dp).height(3.dp).background(accent))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Badges(card: KCard) {
    if (!card.contested && card.caveat == null) return
    val pal = LocalPalette.current
    FlowRow(
        Modifier.padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (card.contested) Badge("⚠\uFE0E 争议结论", pal.bad)
        if (card.caveat != null) Badge("未经核实", pal.meh)
    }
}

@Composable
private fun Badge(text: String, color: Color) = Text(
    text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
    modifier = Modifier.background(LocalPalette.current.wash(color), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
)

/** 只有问题的正面：停在卡片中间偏上，四周留白。 */
@Composable
private fun ColumnScope.Front(hint: String, content: @Composable () -> Unit) {
    Spacer(Modifier.weight(0.7f))
    content()
    Text(hint, color = LocalPalette.current.soft, fontSize = 14.sp, modifier = Modifier.padding(top = 28.dp))
    Spacer(Modifier.weight(1.3f))
}

/** 题目常写成「情景 + 空行 + 问题」：情景用常规字重，问题加粗，一眼看到要答什么。 */
@Composable
private fun Question(text: String) {
    val pal = LocalPalette.current
    val parts = text.split(Regex("\\n\\s*\\n")).filter { it.isNotBlank() }
    parts.forEachIndexed { i, p ->
        if (i < parts.lastIndex) {
            Text(p, color = pal.ink, fontFamily = Serif, fontSize = 18.sp, lineHeight = 31.sp, modifier = Modifier.padding(bottom = 16.dp))
        } else {
            Text(p, color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 34.sp)
        }
    }
}

@Composable
private fun SmallQuestion(text: String) {
    val pal = LocalPalette.current
    Text(text.replace(Regex("\\n\\s*\\n"), "\n"), color = pal.soft, fontFamily = Serif, fontSize = 15.sp, lineHeight = 25.sp)
}

@Composable
private fun ConceptAnswer(c: ConceptCard) {
    val pal = LocalPalette.current
    Text(
        c.title, color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 29.sp, lineHeight = 40.sp,
        modifier = Modifier.padding(top = 20.dp),
    )
    Text(c.term, color = pal.subjects.getValue(c.subject), fontFamily = Serif, fontSize = 15.sp, letterSpacing = 0.3.sp, modifier = Modifier.padding(top = 2.dp))
    Text(c.body, color = pal.ink, fontFamily = Serif, fontSize = 18.sp, lineHeight = 31.sp, modifier = Modifier.padding(top = 16.dp))
    Aside("例子", c.example)
}

/** 细线隔开的附注：概念卡的例子、彩蛋的启示、各类卡的辨析与应用。 */
@Composable
private fun Aside(label: String, text: String) {
    val pal = LocalPalette.current
    Box(Modifier.padding(top = 18.dp, bottom = 12.dp).fillMaxWidth().height(1.dp).background(pal.line))
    Text(label, color = pal.soft, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    Text(text, color = pal.ink, fontSize = 15.sp, lineHeight = 25.sp, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun ApplyBox(text: String, accent: Color) {
    val pal = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(top = 18.dp).background(pal.inset, ControlShape).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text("怎么用", color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(text, color = pal.ink, fontSize = 15.sp, lineHeight = 25.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** 助记联想：只帮忙记住，不是知识本身，所以写得比「怎么用」轻。点「反过来考我」进入反向自测。 */
@Composable
private fun RecallNote(recall: Recall, apply: String?, accent: Color) {
    val pal = LocalPalette.current
    var testing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        Text("助记联想", color = pal.soft, fontSize = 12.sp, lineHeight = 18.sp)
        Text(recall.name, color = pal.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 25.sp, modifier = Modifier.padding(top = 2.dp))
        Text(recall.hook, color = pal.soft, fontSize = 14.sp, lineHeight = 23.sp)
        TextButton(
            onClick = { testing = true }, contentPadding = PaddingValues(0.dp),
            modifier = Modifier.heightIn(min = 48.dp).testTag("recall-open"),
        ) { Text("反过来考我", color = accent, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
    }
    if (testing) RecallDialog(recall, apply, accent, onClose = { testing = false })
}

/** 反向自测，两个方向：看人名答含义，看含义猜人名。铺满整屏且不透明，挡住底下卡片上的答案和助记；每次打开都从没揭晓开始，不影响复习安排。 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun RecallDialog(recall: Recall, apply: String?, accent: Color, onClose: () -> Unit) {
    val pal = LocalPalette.current
    var guessName by remember { mutableStateOf(false) }
    // 换方向就重新盖上答案
    var revealed by remember(guessName) { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            // 对话框是单独的窗口，testTag 要在这里再打开一次
            Modifier.fillMaxSize().background(pal.paper).safeDrawingPadding().semantics { testTagsAsResourceId = true }.testTag("recall-dialog"),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("反向自测", color = pal.soft, fontSize = 14.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭自测", tint = pal.soft, modifier = Modifier.size(22.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "看人名，答含义", true to "看含义，猜人名").forEach { (toName, label) ->
                    val sel = guessName == toName
                    OutlinedButton(
                        onClick = { guessName = toName }, shape = ControlShape,
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (sel) pal.wash(accent) else pal.card),
                        border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) accent else pal.line),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag(if (toName) "recall-to-name" else "recall-to-meaning").semantics { selected = sel },
                    ) { Text(label, color = if (sel) accent else pal.soft, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp) }
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(remember(guessName) { ScrollState(0) }).padding(horizontal = 22.dp, vertical = 20.dp)) {
                if (!guessName) Text(recall.name, color = accent, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 28.sp, modifier = Modifier.padding(bottom = 16.dp))
                Question(if (guessName) "${recall.answer}\n\n这对应哪个人名术语？" else recall.question)
                if (revealed) {
                    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
                        if (guessName) {
                            Text(recall.name, color = accent, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 34.sp, modifier = Modifier.padding(top = 20.dp))
                            Aside("助记联想", recall.hook)
                        } else Aside("答案", recall.answer)
                        apply?.let { ApplyBox(it, accent) }
                    }
                } else {
                    OutlinedButton(
                        onClick = { revealed = true }, shape = ControlShape, border = BorderStroke(1.dp, pal.line),
                        modifier = Modifier.fillMaxWidth().padding(top = 28.dp).heightIn(min = 50.dp).testTag("recall-reveal"),
                    ) { Text("想好了，揭晓", color = pal.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                }
            }
        }
    }
}

@Composable
private fun ChoiceFace(c: ChoiceCard, picked: String?, reveal: Boolean, onPick: (String) -> Unit) {
    val pal = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    Question(c.front)
    Spacer(Modifier.height(18.dp))
    // 回看时（包括当时跳过的题）直接亮出答案和讲解
    c.options.forEachIndexed { i, opt ->
        val p = picked?.toInt()
        val mark = Mark.of(reveal, right = i == c.answer, picked = i == p)
        val color = mark.color(pal)
        OutlinedButton(
            onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onPick(i.toString()) },
            enabled = !reveal,
            shape = ControlShape,
            colors = mark.buttonColors(pal),
            border = BorderStroke(if (mark == Mark.RIGHT) 2.dp else 1.dp, color ?: pal.line),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 54.dp)
                .testTag("option-$i").semantics { selected = p == i; mark.spoken?.let { stateDescription = it } },
        ) {
            MarkDot('A' + i, mark)
            Text(
                opt, modifier = Modifier.weight(1f).padding(start = 12.dp), fontSize = 16.sp, lineHeight = 24.sp,
                color = color ?: if (reveal) pal.soft else pal.ink,
                fontWeight = if (mark == Mark.RIGHT) FontWeight.Bold else FontWeight.Normal,
                textDecoration = if (mark == Mark.WRONG) TextDecoration.LineThrough else null,
            )
        }
    }
}

/** 作答后一个选项的样子。对错同时用颜色、图标和读屏文字表示，不只靠颜色。 */
private enum class Mark(val spoken: String?, val icon: ImageVector?) {
    NONE(null, null), RIGHT("正确答案", Icons.Filled.Check), WRONG("你选的，不对", Icons.Filled.Close);

    fun color(pal: Palette): Color? = when (this) { NONE -> null; RIGHT -> pal.good; WRONG -> pal.bad }

    @Composable
    fun buttonColors(pal: Palette) = (color(pal)?.let { pal.wash(it) } ?: Color.Transparent)
        .let { ButtonDefaults.outlinedButtonColors(containerColor = it, disabledContainerColor = it) }

    companion object {
        fun of(reveal: Boolean, right: Boolean, picked: Boolean) = when { !reveal -> NONE; right -> RIGHT; picked -> WRONG; else -> NONE }
    }
}

/** 选项前的小圆：作答前是 A / B / C / D，作答后变成勾或叉。 */
@Composable
private fun MarkDot(letter: Char, mark: Mark) {
    val pal = LocalPalette.current
    val color = mark.color(pal)
    // 圆跟着字号一起放大，字母不会被切掉
    val size = with(LocalDensity.current) { 26.sp.toDp() }
    Box(
        Modifier.size(size).background(color ?: pal.inset, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (mark.icon != null) Icon(mark.icon, contentDescription = null, tint = pal.card, modifier = Modifier.size(size * 0.65f))
        else Text(letter.toString(), color = pal.soft, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
    }
}

/** 讲解的第一行：先说对没对。 */
@Composable
private fun Verdict(correct: Boolean?) {
    val pal = LocalPalette.current
    Text(
        when (correct) { true -> "答对了"; false -> "没选对"; null -> "当时没作答" },
        color = when (correct) { true -> pal.good; false -> pal.bad; null -> pal.soft },
        fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 28.sp,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun ChoiceAnswer(c: ChoiceCard, picked: Int?) {
    val pal = LocalPalette.current
    if (picked != null && picked != c.answer) c.distractorWhy[picked]?.let {
        Text("你选的「${c.options[picked]}」：$it", color = pal.bad, fontSize = 15.sp, lineHeight = 25.sp, modifier = Modifier.padding(bottom = 8.dp))
    }
    Text(c.explain, color = pal.ink, fontSize = 16.sp, lineHeight = 27.sp)
}

@Composable
private fun AbFace(c: AbCard, picked: String?, reveal: Boolean, onPick: (String) -> Unit) {
    val pal = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    Question(c.front)
    Spacer(Modifier.height(18.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AbSide.entries.forEach { side ->
            val mark = Mark.of(reveal, right = side == c.answer, picked = picked == side.key)
            OutlinedButton(
                onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onPick(side.key) },
                enabled = !reveal,
                shape = ControlShape,
                colors = mark.buttonColors(pal),
                border = BorderStroke(if (mark == Mark.RIGHT) 2.dp else 1.dp, mark.color(pal) ?: pal.line),
                contentPadding = PaddingValues(8.dp),
                modifier = Modifier.weight(1f).testTag("ab-${side.key}")
                    .semantics { role = Role.Button; selected = picked == side.key; mark.spoken?.let { stateDescription = it } },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MarkDot(side.key.uppercase().first(), mark)
                    Spacer(Modifier.height(8.dp))
                    MockImage(c.mockAsset(side), "${side.key.uppercase()} 方案的界面图")
                }
            }
        }
    }
}

@Composable
private fun AbAnswer(c: AbCard) {
    val pal = LocalPalette.current
    Text(c.term, color = pal.subjects.getValue(c.subject), fontFamily = Serif, fontSize = 15.sp, letterSpacing = 0.3.sp, modifier = Modifier.padding(bottom = 6.dp))
    Text(c.explain, color = pal.ink, fontSize = 16.sp, lineHeight = 27.sp)
}

@Composable
private fun MockImage(asset: String, description: String) {
    val ctx = LocalContext.current
    val bmp = remember(asset) {
        runCatching { ctx.assets.open(asset).use { BitmapFactory.decodeStream(it).asImageBitmap() } }.getOrNull()
    }
    if (bmp != null) Image(bmp, description, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)))
    else Text("（缺图 $asset）", color = LocalPalette.current.bad, fontSize = 12.sp)
}

@Composable
private fun EggTitle(text: String) =
    Text(text, color = LocalPalette.current.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 39.sp)

@Composable
private fun EggAnswer(c: EggCard) {
    val pal = LocalPalette.current
    Text(c.body, color = pal.ink, fontFamily = Serif, fontSize = 18.sp, lineHeight = 31.sp, modifier = Modifier.padding(top = 16.dp))
    Aside("启示", c.insight)
}

@Composable
private fun Footer(ui: FeedUi, actions: FeedActions) {
    val pal = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp)) {
        AnimatedVisibility(ui.showGrades, enter = fadeIn(tween(200)) + expandVertically(tween(200)), exit = fadeOut(tween(120)) + shrinkVertically(tween(160))) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Grade.AGAIN, Grade.HARD, Grade.GOOD).forEach { g ->
                    val color = pal.of(g)
                    val sel = ui.grade == g
                    OutlinedButton(
                        // 收起动画期间按到的不算，免得记到下一张卡上
                        onClick = { if (ui.showGrades) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); actions.grade(g) } },
                        shape = ControlShape,
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (sel) pal.wash(color) else pal.card),
                        border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) color else pal.line),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("grade-${g.name.lowercase()}").semantics { selected = sel },
                    ) { Text(g.label, color = color, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, fontSize = 15.sp) }
                }
            }
        }
        Text(
            hint(ui), color = pal.soft, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}

internal fun hint(ui: FeedUi): String {
    val c = ui.card ?: return ""
    if (ui.peek != null) return (if (ui.showGrades) "可改评分　·　" else "") + "右滑看更早　·　左滑回来"
    if (ui.practice) return "加练，不影响复习安排　·　← 左滑下一页"
    return when (c) {
        is ConceptCard -> if (ui.flipped) "默认「记得」，不对就点一下　·　← 左滑" else "← 左滑跳过"
        is ChoiceCard, is AbCard -> if (ui.picked == null) "选一项，或 ← 左滑跳过" else "← 左滑，下一页"
        is EggCard -> if (ui.flipped) "← 左滑，下一页" else "轻点翻面　·　← 左滑下一页"
    }
}

@Composable
private fun EmptyState(nextDue: String?, onPractice: () -> Unit, onRefresh: () -> Unit) {
    val pal = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("新卡刷完了", color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp)
        Box(Modifier.padding(vertical = 18.dp).width(28.dp).height(2.dp).background(pal.ink))
        Text(
            if (nextDue != null) "下一张复习卡 ${nextDue}到期。\n还想刷，就接着刷以前的卡。" else "更新应用后会有新的卡。",
            color = pal.soft, fontSize = 15.sp, lineHeight = 25.sp, textAlign = TextAlign.Center,
        )
        // 有排期就说明有学过的卡可以加练
        if (nextDue != null) {
            Spacer(Modifier.height(22.dp))
            OutlinedButton(
                onClick = onPractice, shape = ControlShape, border = BorderStroke(1.dp, pal.ink),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = pal.ink),
                contentPadding = PaddingValues(horizontal = 32.dp, vertical = 12.dp), modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("继续刷", color = pal.paper, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        }
    }
    // 学习中的卡几分钟后就到期，停在这页时定时检查
    LaunchedEffect(nextDue) { while (true) { delay(60_000); onRefresh() } }
}

@Composable
private fun ToastHost(toast: Toast?, modifier: Modifier) {
    val pal = LocalPalette.current
    var visible by remember { mutableStateOf(false) }
    // 淡出时 toast 可能已经换了，留着最后一句话把动画放完
    var text by remember { mutableStateOf("") }
    LaunchedEffect(toast) { if (toast != null) { text = toast.text; visible = true; delay(1800); visible = false } }
    AnimatedVisibility(
        visible, modifier,
        enter = fadeIn(tween(160)) + slideInVertically(tween(220, easing = LinearOutSlowInEasing)) { it / 2 },
        exit = fadeOut(tween(200)),
    ) {
        Text(
            text, color = pal.paper, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 20.dp)
                .background(pal.ink, ControlShape).padding(horizontal = 16.dp, vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/**
 * 整张卡上任何位置长按都弹菜单，包括按在选项按钮上。
 * 在 Initial 阶段先于子控件看到手势；长按触发后吃掉剩下的事件，松手时不会顺带点中按钮。
 */
private fun Modifier.longPressAnywhere(key: Any, onLongPress: (Offset) -> Unit) = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            }
        }
        if (ended == null) {
            onLongPress(down.position)
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                e.changes.forEach { it.consume() }
                if (e.changes.none { it.pressed }) break
            }
        }
    }
}
