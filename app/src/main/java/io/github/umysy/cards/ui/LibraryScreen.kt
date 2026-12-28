package io.github.umysy.cards.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.umysy.cards.core.CardListItem
import io.github.umysy.cards.core.KCard
import io.github.umysy.cards.core.LibraryScope
import io.github.umysy.cards.core.Subject

/** 卡库列表要画的全部东西；筛选由外面算好，截图测试直接构造它。 */
data class LibraryUi(
    val items: List<CardListItem>,
    /** 整个卡库和全部收藏的张数，不随搜索变。 */
    val total: Int,
    val starredTotal: Int,
    val query: String = "",
    val scope: LibraryScope = LibraryScope.ALL,
    val subject: Subject? = null,
) {
    val filtering get() = query.isNotBlank() || subject != null
}

/** 卡库列表。搜索框固定在上面；范围和学科跟着列表滚走，小屏、大字号时把地方留给卡片。 */
@Composable
fun LibraryScreen(
    ui: LibraryUi,
    onBack: () -> Unit,
    onQuery: (String) -> Unit = {},
    onScope: (LibraryScope) -> Unit = {},
    onSubject: (Subject?) -> Unit = {},
    onClearFilters: () -> Unit = {},
    onOpenCard: (String) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
) {
    val pal = LocalPalette.current
    Column(Modifier.fillMaxSize().background(pal.paper).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, top = 4.dp)) {
            BackButton(onBack)
            Text(
                "卡库", color = pal.ink, fontFamily = Serif, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp).semantics { heading() },
            )
        }
        SearchBox(ui.query, onQuery, Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 8.dp))
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("library-list"),
            state = listState, contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item(key = "scope") { ScopeTabs(ui, onScope) }
            item(key = "subjects") { SubjectChips(ui.subject, onSubject) }
            if (ui.items.isEmpty()) {
                item(key = "empty") {
                    if (ui.scope == LibraryScope.STARRED && ui.starredTotal == 0 && ui.query.isBlank()) {
                        Empty("还没有收藏的卡", "刷卡时长按卡片，点「⭐ 收藏」就会出现在这里。")
                    } else {
                        Empty("没找到匹配的卡", null, onClearFilters)
                    }
                }
            } else {
                if (ui.filtering) item(key = "count") {
                    Text(
                        "找到 ${ui.items.size} 张", color = pal.soft, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                items(ui.items, key = { it.card.id }) { LibraryRow(it) { onOpenCard(it.card.id) } }
            }
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) =
    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = LocalPalette.current.ink) }

@Composable
private fun SearchBox(query: String, onQuery: (String) -> Unit, modifier: Modifier) {
    val pal = LocalPalette.current
    val focus = LocalFocusManager.current
    BasicTextField(
        value = query, onValueChange = onQuery, singleLine = true,
        textStyle = TextStyle(color = pal.ink, fontSize = 16.sp), cursorBrush = SolidColor(pal.ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        modifier = modifier.fillMaxWidth().testTag("library-search"),
    ) { field ->
        // 整个框都在输入框里，点哪儿都能开始输入
        Row(
            Modifier.fillMaxWidth().heightIn(min = 50.dp).background(pal.card, ControlShape).border(1.dp, pal.line, ControlShape)
                .padding(start = 14.dp, end = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = pal.soft, modifier = Modifier.size(20.dp))
            Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text("搜概念、术语、例子、怎么用…", color = pal.soft, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
            if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) {
                Icon(Icons.Filled.Close, contentDescription = "清空搜索", tint = pal.soft, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** 全部 / 收藏：和卡片眉标同一套画法，细线上一小段粗线标出现在在哪。 */
@Composable
private fun ScopeTabs(ui: LibraryUi, onScope: (LibraryScope) -> Unit) {
    val pal = LocalPalette.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.BottomStart) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
        // 小屏加大字号时两个标签放不下，横着滑，不折行
        Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LibraryScope.entries.forEach { s ->
                val sel = s == ui.scope
                val n = if (s == LibraryScope.STARRED) ui.starredTotal else ui.total
                Box(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                        .selectable(selected = sel, role = Role.Tab) { onScope(s) }.testTag("scope-${s.name.lowercase()}"),
                ) {
                    Text(
                        "${s.label} ($n)", color = if (sel) pal.ink else pal.soft, fontFamily = Serif, fontSize = 16.sp, maxLines = 1,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                    if (sel) Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().height(3.dp).background(pal.ink))
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectChips(selected: Subject?, onSubject: (Subject?) -> Unit) {
    val pal = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp).horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Chip("全部学科", selected == null, pal.ink, "all") { onSubject(null) }
        Subject.entries.forEach { s -> Chip(s.label, selected == s, pal.subjects.getValue(s), s.key) { onSubject(s) } }
    }
}

/** 看上去是个小标签，能点的范围仍有 48dp 高。学科色只在选中时出现。 */
@Composable
private fun Chip(label: String, selected: Boolean, accent: Color, tag: String, onClick: () -> Unit) {
    val pal = LocalPalette.current
    Box(
        Modifier.heightIn(min = 48.dp).clip(ControlShape).selectable(selected = selected, role = Role.RadioButton, onClick = onClick).testTag("subject-$tag"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.heightIn(min = 36.dp).background(if (selected) pal.wash(accent) else Color.Transparent, ControlShape)
                .border(if (selected) 2.dp else 1.dp, if (selected) accent else pal.line, ControlShape)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, color = if (selected) accent else pal.soft, fontSize = 14.sp, maxLines = 1, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

@Composable
private fun LibraryRow(item: CardListItem, onClick: () -> Unit) {
    val pal = LocalPalette.current
    val card = item.card
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).heightIn(min = 48.dp)
            .clip(CardShape).background(pal.card).border(1.dp, pal.line, CardShape)
            .clickable(onClickLabel = "查看", role = Role.Button, onClick = onClick).testTag("row-${card.id}")
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = pal.subjects.getValue(card.subject), fontWeight = FontWeight.Bold)) { append(card.subject.label) }
                    append(" · ${card.path}")
                },
                color = pal.soft, fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 0.5.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (item.studied) Text("已学", color = pal.soft, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(start = 8.dp))
            if (item.starred) Text("⭐", fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(start = 6.dp).semantics { contentDescription = "已收藏" })
            if (item.flagged) Text("🚩", fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(start = 6.dp).semantics { contentDescription = "已标记有问题" })
        }
        Text(
            item.headline, color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 27.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            item.subtitle, color = pal.soft, fontSize = 14.sp, lineHeight = 22.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** 空列表，样子和刷完时的空页面一致。[onClear] 不为 null 时给「清空筛选」。 */
@Composable
private fun Empty(title: String, body: String?, onClear: (() -> Unit)? = null) {
    val pal = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 64.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            title, color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 32.sp, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Box(Modifier.padding(vertical = 16.dp).width(28.dp).height(2.dp).background(pal.ink))
        if (body != null) Text(body, color = pal.soft, fontSize = 15.sp, lineHeight = 25.sp, textAlign = TextAlign.Center)
        if (onClear != null) OutlinedButton(
            onClick = onClear, shape = ControlShape, border = BorderStroke(1.dp, pal.ink),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = pal.ink),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp), modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp),
        ) { Text("清空筛选", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

/** 查阅一张卡：正反面全展开，不答题、不评分，也不影响复习安排。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardDetailScreen(
    card: KCard,
    starred: Boolean,
    flagged: Boolean,
    onBack: () -> Unit,
    onToggleStar: () -> Unit = {},
    onToggleFlag: () -> Unit = {},
) {
    val pal = LocalPalette.current
    Column(Modifier.fillMaxSize().background(pal.paper).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.Top) {
            BackButton(onBack)
            // 实在放不下时换行，不挤掉文字
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                ToggleChip("⭐", if (starred) "已收藏" else "收藏", if (starred) "取消收藏" else "收藏", starred, pal.meh, onToggleStar)
                ToggleChip("🚩", if (flagged) "已标记" else "有问题", if (flagged) "取消标记" else "标记这张有问题", flagged, pal.bad, onToggleFlag)
            }
        }
        // 收藏和标记的状态已经在上面的按钮里，眉标里不再重复
        Box(Modifier.weight(1f).cardPaper(pal).testTag("detail")) {
            CardContent(card, revealed = true, scroll = rememberScrollState(), referenceMode = true)
        }
        Text(
            "查阅模式 · 不影响复习安排", color = pal.soft, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp),
        )
    }
}

/** 开关按钮：状态同时用文字、底色和边框粗细表示，不只靠颜色。[action] 给读屏念，说的是点了会怎样。 */
@Composable
private fun ToggleChip(emoji: String, label: String, action: String, on: Boolean, accent: Color, onClick: () -> Unit) {
    val pal = LocalPalette.current
    Box(
        Modifier.heightIn(min = 48.dp).clip(ControlShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = action; if (on) stateDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.heightIn(min = 38.dp).background(if (on) pal.wash(accent) else Color.Transparent, ControlShape)
                .border(if (on) 2.dp else 1.dp, if (on) accent else pal.line, ControlShape).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 字号放大后只留文字，两个按钮才能并排，不占掉卡片的高度
            if (LocalDensity.current.fontScale < 1.5f) Text(emoji, fontSize = 13.sp, modifier = Modifier.padding(end = 6.dp))
            Text(
                label, color = if (on) accent else pal.soft, fontSize = 14.sp, maxLines = 1,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}
