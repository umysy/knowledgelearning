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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.umysy.cards.core.AbCard
import io.github.umysy.cards.core.AbSide
import io.github.umysy.cards.core.ChoiceCard
import io.github.umysy.cards.core.ConceptCard
import io.github.umysy.cards.core.EggCard
import io.github.umysy.cards.core.Grade
import io.github.umysy.cards.core.KCard
import io.github.umysy.cards.core.Outcome
import io.github.umysy.cards.core.Subject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val Serif = FontFamily.Serif
internal const val EGG_FRONT_HINT = "猜猜为什么，轻点翻面"

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun FeedScreen(ui: FeedUi, actions: FeedActions, onOpenSettings: () -> Unit) {
    val pal = LocalPalette.current
    Column(Modifier.fillMaxSize().background(pal.paper).safeDrawingPadding().semantics { testTagsAsResourceId = true }) {
        TopBar(ui, actions, onOpenSettings)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ui.loading -> {}
                ui.card == null -> EmptyState(ui.nextDue, actions::refresh)
                else -> Deck(ui, actions)
            }
            ToastHost(ui.toast, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
        }
        Footer(ui, actions)
    }
}

@Composable
private fun TopBar(ui: FeedUi, actions: FeedActions, onOpenSettings: () -> Unit) {
    val pal = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ui.card?.let { c ->
            Box(Modifier.size(8.dp).background(pal.subjects.getValue(c.subject), CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(c.subject.label, color = pal.soft, fontSize = 14.sp)
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = actions::back, enabled = ui.canGoBack) {
            Text("↑ 上一张", fontSize = 14.sp, color = if (ui.canGoBack) pal.soft else pal.line)
        }
        IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, contentDescription = "设置", tint = pal.soft) }
    }
}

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
 * - 没有更早的卡时右滑有阻尼，松手弹回。
 */
@Composable
private fun Deck(ui: FeedUi, actions: FeedActions) {
    val card = ui.card!!
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    // 滑走的方向：-1 往左（下一张），1 往右（上一张）；新卡从反方向进来
    var leaving by remember { mutableStateOf(0) }
    var width by remember { mutableStateOf(1f) }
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
                    c.consume()
                    val canBack = latestUi.canGoBack
                    val next = offset.value + d.x
                    // 往右拖但没有更早的卡：阻尼，只跟三分之一
                    val damped = if (next > 0 && !canBack) offset.value + d.x / 3 else next
                    scope.launch { offset.snapTo(damped) }
                }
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
        CardView(ui, actions, Modifier.offset { IntOffset(offset.value.roundToInt(), 0) })
    }
}

private suspend fun leave(dir: Int, offset: Animatable<Float, AnimationVector1D>, width: Float, then: () -> Unit) {
    offset.animateTo(dir * width, tween(140, easing = FastOutLinearInEasing))
    then()
    // 万一换完还是同一张卡（键没变，进场动画不会触发），别让它停在屏幕外
    delay(600)
    if (abs(offset.value) >= width) offset.animateTo(0f, tween(200))
}

@Composable
private fun CardView(ui: FeedUi, actions: FeedActions, modifier: Modifier) {
    val pal = LocalPalette.current
    val card = ui.card!!
    var menu by remember(card.id) { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val canFlip = ui.peek == null && (card is ConceptCard || card is EggCard) && !ui.flipped
    Box(
        modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)
            .background(pal.card, RoundedCornerShape(20.dp))
            .border(1.dp, pal.line, RoundedCornerShape(20.dp))
            .testTag("card")
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("下一张") { actions.next(); true },
                    CustomAccessibilityAction("上一张") { actions.back(); true },
                    CustomAccessibilityAction(if (ui.starred) "取消收藏" else "收藏") { actions.toggleStar(); true },
                    CustomAccessibilityAction(if (ui.flagged) "取消标记" else "标记这张有问题") { actions.toggleFlag(); true },
                )
            }
            .longPressAnywhere(card.id) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }
            .clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClickLabel = if (canFlip) "翻面" else null,
                onClick = { if (canFlip) actions.flip() },
            ),
    ) {
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 22.dp, vertical = 24.dp)) {
            if (ui.peek != null) PeekBanner(ui, actions)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${card.subject.label} · ${card.path}", color = pal.soft, fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (ui.starred) Text("⭐", fontSize = 13.sp, modifier = Modifier.semantics { contentDescription = "已收藏" })
                if (ui.flagged) Text("🚩", fontSize = 13.sp, modifier = Modifier.semantics { contentDescription = "已标记有问题" })
            }
            Spacer(Modifier.height(14.dp))
            if (card.contested) Badge("争议结论")
            if (card.caveat != null) Badge("未经核实")
            when (card) {
                is ConceptCard -> ConceptFace(card, ui.flipped || ui.peek != null)
                is ChoiceCard -> ChoiceFace(card, ui.picked, ui.peek != null, actions)
                is AbCard -> AbFace(card, ui.picked, ui.peek != null, actions)
                is EggCard -> EggFace(card, ui.flipped || ui.peek != null)
            }
            val revealed = when (card) {
                is ConceptCard -> ui.flipped || ui.peek != null
                is ChoiceCard, is AbCard -> ui.picked != null || ui.peek != null
                is EggCard -> ui.flipped || ui.peek != null
            }
            if (revealed) {
                card.apply?.let { ApplyBox(it) }
                card.caveat?.let { Text(it, color = pal.soft, fontSize = 14.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 12.dp)) }
                Spacer(Modifier.height(14.dp))
                Text("出处：${card.source.title}", color = pal.soft, fontSize = 12.sp)
            }
            // 答完题自动滚到讲解，免得「怎么用」藏在下面看不到
            LaunchedEffect(ui.picked) { if (ui.picked != null && ui.peek == null) scroll.animateScrollTo(scroll.maxValue) }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(if (ui.starred) "取消收藏" else "⭐ 收藏") }, onClick = { menu = false; actions.toggleStar() })
            DropdownMenuItem(text = { Text(if (ui.flagged) "取消标记" else "🚩 这张有问题") }, onClick = { menu = false; actions.toggleFlag() })
        }
    }
}

@Composable
private fun PeekBanner(ui: FeedUi, actions: FeedActions) {
    val pal = LocalPalette.current
    val what = when (val o = ui.peekOutcome) {
        is Outcome.Rated -> "当时${o.grade.label} · ${ui.peekNext}再看"
        is Outcome.Answered -> (if (o.correct) "当时答对" else "当时答错") + " · ${ui.peekNext}再看"
        Outcome.Skipped -> "当时跳过"
        Outcome.Read, null -> "已读"
    }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 14.dp).background(pal.paper, RoundedCornerShape(10.dp)).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("回看 · $what", color = pal.soft, fontSize = 13.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = actions::exitPeek) { Text("回到当前", fontSize = 13.sp, color = pal.ink) }
    }
}

@Composable
private fun Badge(text: String) {
    val pal = LocalPalette.current
    Text(
        text, color = pal.bad, fontSize = 12.sp,
        modifier = Modifier.padding(bottom = 10.dp).border(1.dp, pal.bad, RoundedCornerShape(99.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

private val qStyle = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 33.sp)

@Composable
private fun Question(text: String, small: Boolean = false) {
    val pal = LocalPalette.current
    Text(
        text, color = if (small) pal.soft else pal.ink,
        style = if (small) qStyle.copy(fontSize = 15.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal) else qStyle,
    )
}

@Composable
private fun ConceptFace(c: ConceptCard, back: Boolean) {
    val pal = LocalPalette.current
    if (!back) {
        Question(c.front)
        Spacer(Modifier.height(24.dp))
        Text("先在心里想一想，轻点翻面", color = pal.soft, fontSize = 14.sp)
        return
    }
    Question(c.front, small = true)
    Spacer(Modifier.height(18.dp))
    Text(c.title, color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 34.sp)
    Text(c.term, color = pal.subjects.getValue(c.subject), fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
    Spacer(Modifier.height(14.dp))
    Text(c.body, color = pal.ink, fontFamily = Serif, fontSize = 17.sp, lineHeight = 28.sp)
    Spacer(Modifier.height(12.dp))
    Example(c.example)
}

@Composable
private fun Example(text: String) {
    val pal = LocalPalette.current
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.width(3.dp).heightIn(min = 24.dp).background(pal.subjects.getValue(Subject.EGG)))
        Text(text, color = pal.ink, fontSize = 15.sp, lineHeight = 25.sp, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun ApplyBox(text: String) {
    val pal = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).background(pal.paper, RoundedCornerShape(10.dp)).padding(12.dp),
    ) {
        Text("怎么用", color = pal.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 23.sp)
        Text(text, color = pal.ink, fontSize = 14.sp, lineHeight = 23.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun ChoiceFace(c: ChoiceCard, picked: String?, peek: Boolean, actions: FeedActions) {
    val pal = LocalPalette.current
    Question(c.front)
    Spacer(Modifier.height(18.dp))
    // 回看时（包括当时跳过的题）直接亮出答案和讲解
    val reveal = picked != null || peek
    c.options.forEachIndexed { i, opt ->
        val p = picked?.toInt()
        val right = reveal && i == c.answer
        val wrong = p != null && i == p && i != c.answer
        val color = when { right -> pal.good; wrong -> pal.bad; else -> pal.line }
        OutlinedButton(
            onClick = { actions.pick(i.toString()) },
            enabled = picked == null && !peek,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(if (right) 2.dp else 1.dp, color),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 52.dp)
                .testTag("option-$i").semantics { selected = p == i },
        ) {
            Text(
                opt, modifier = Modifier.fillMaxWidth(), fontSize = 16.sp,
                color = when { right -> pal.good; wrong -> pal.bad; else -> pal.ink },
                fontWeight = if (right) FontWeight.Bold else FontWeight.Normal,
                textDecoration = if (wrong) TextDecoration.LineThrough else null,
            )
        }
    }
    if (reveal) {
        val p = picked?.toInt()
        Spacer(Modifier.height(12.dp))
        if (p != null && p != c.answer) c.distractorWhy[p]?.let { Text("你选的「${c.options[p]}」：$it", color = pal.bad, fontSize = 14.sp, lineHeight = 23.sp) }
        Spacer(Modifier.height(6.dp))
        Text(c.explain, color = pal.ink, fontSize = 15.sp, lineHeight = 25.sp)
    }
}

@Composable
private fun AbFace(c: AbCard, picked: String?, peek: Boolean, actions: FeedActions) {
    val pal = LocalPalette.current
    Question(c.front)
    Spacer(Modifier.height(18.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AbSide.entries.forEach { side ->
            val right = (picked != null || peek) && side == c.answer
            val wrong = picked == side.key && side != c.answer
            val color = when { right -> pal.good; wrong -> pal.bad; else -> pal.line }
            OutlinedButton(
                onClick = { actions.pick(side.key) },
                enabled = picked == null && !peek,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(if (right) 2.dp else 1.dp, color),
                contentPadding = PaddingValues(8.dp),
                modifier = Modifier.weight(1f).testTag("ab-${side.key}").semantics { role = Role.Button; selected = picked == side.key },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(side.key.uppercase(), color = pal.soft, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    MockImage(c.mockAsset(side), "${side.key.uppercase()} 方案的界面图")
                }
            }
        }
    }
    if (picked != null || peek) {
        Spacer(Modifier.height(14.dp))
        Text(c.term, color = pal.subjects.getValue(c.subject), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(c.explain, color = pal.ink, fontSize = 15.sp, lineHeight = 25.sp)
    }
}

@Composable
private fun MockImage(asset: String, description: String) {
    val ctx = LocalContext.current
    val bmp = remember(asset) {
        runCatching { ctx.assets.open(asset).use { BitmapFactory.decodeStream(it).asImageBitmap() } }.getOrNull()
    }
    if (bmp != null) Image(bmp, description, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
    else Text("（缺图 $asset）", color = Color.Red, fontSize = 12.sp)
}

@Composable
private fun EggFace(c: EggCard, back: Boolean) {
    val pal = LocalPalette.current
    Text(c.title, color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 34.sp)
    if (!back) {
        Spacer(Modifier.height(24.dp))
        Text(EGG_FRONT_HINT, color = pal.soft, fontSize = 14.sp)
        return
    }
    Spacer(Modifier.height(16.dp))
    Text(c.body, color = pal.ink, fontFamily = Serif, fontSize = 17.sp, lineHeight = 29.sp)
    Spacer(Modifier.height(14.dp))
    Example(c.insight)
}

@Composable
private fun Footer(ui: FeedUi, actions: FeedActions) {
    val pal = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp)) {
        if (ui.showGrades) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Grade.AGAIN to pal.bad, Grade.HARD to pal.meh, Grade.GOOD to pal.good).forEach { (g, color) ->
                    val sel = ui.grade == g
                    OutlinedButton(
                        onClick = { actions.grade(g) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) color else pal.line),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("grade-${g.name.lowercase()}").semantics { selected = sel },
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
    return when (c) {
        is ConceptCard -> if (ui.flipped) "默认「记得」，不对就点一下　·　← 左滑" else "← 左滑跳过"
        is ChoiceCard, is AbCard -> if (ui.picked == null) "选一项，或 ← 左滑跳过" else "← 左滑，下一页"
        is EggCard -> if (ui.flipped) "← 左滑，下一页" else "轻点翻面　·　← 左滑下一页"
    }
}

@Composable
private fun EmptyState(nextDue: String?, onRefresh: () -> Unit) {
    val pal = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("今天到这儿", color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 26.sp)
        Spacer(Modifier.height(10.dp))
        Text(
            if (nextDue != null) "新卡都刷完了。下一张复习卡 ${nextDue}到期。" else "新卡都刷完了。",
            color = pal.soft, fontSize = 15.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        OutlinedButton(onClick = onRefresh, modifier = Modifier.heightIn(min = 48.dp)) { Text("再看看有没有到期的", color = pal.ink) }
    }
    // 学习中的卡几分钟后就到期，停在这页时定时检查
    LaunchedEffect(nextDue) { while (true) { delay(60_000); onRefresh() } }
}

@Composable
private fun ToastHost(toast: Toast?, modifier: Modifier) {
    val pal = LocalPalette.current
    var visible by remember { mutableStateOf<Toast?>(null) }
    LaunchedEffect(toast) { if (toast != null) { visible = toast; delay(1800); if (visible == toast) visible = null } }
    visible?.let {
        Text(
            it.text, color = pal.paper, fontSize = 14.sp,
            modifier = modifier.background(pal.ink.copy(alpha = 0.88f), RoundedCornerShape(99.dp)).padding(horizontal = 16.dp, vertical = 9.dp),
        )
    }
}

/**
 * 整张卡上任何位置长按都弹菜单，包括按在选项按钮上。
 * 在 Initial 阶段先于子控件看到手势；长按触发后吃掉剩下的事件，松手时不会顺带点中按钮。
 */
private fun Modifier.longPressAnywhere(key: Any, onLongPress: () -> Unit) = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            }
        }
        if (ended == null) {
            onLongPress()
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                e.changes.forEach { it.consume() }
                if (e.changes.none { it.pressed }) break
            }
        }
    }
}
